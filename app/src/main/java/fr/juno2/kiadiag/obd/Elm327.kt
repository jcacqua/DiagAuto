package fr.juno2.kiadiag.obd

import java.io.IOException

/** Type de code défaut selon le mode OBD utilisé pour le lire. */
enum class DtcKind(val mode: Int, val label: String) {
    STORED(0x03, "Mémorisé"),
    PENDING(0x07, "En attente"),
    PERMANENT(0x0A, "Permanent"),
}

data class Dtc(val code: String, val kind: DtcKind, val description: String)

/**
 * Pilote d'un adaptateur ELM327 (ou compatible : Vgate, OBDLink...).
 * Méthodes bloquantes et thread-safe : à appeler sur Dispatchers.IO.
 */
class Elm327(
    private val transport: ObdTransport,
    private val log: (String) -> Unit = {},
) {
    var version: String = ""
        private set
    var protocol: String = ""
        private set

    private val lock = Any()

    /** Marque du véhicule, pour les pistes de recherche des codes non répertoriés. */
    var brand: String = ""
    private var useResponseCount = true

    /** Envoie une commande et renvoie la réponse nettoyée (lignes séparées par \n). */
    fun execute(cmd: String, timeoutMs: Long = 3000): String = synchronized(lock) {
        log("→ $cmd")
        transport.write("$cmd\r".toByteArray(Charsets.US_ASCII))
        val sb = StringBuilder()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val chunk = transport.read(200)
            if (chunk.isNotEmpty()) {
                sb.append(String(chunk, Charsets.US_ASCII))
                if (sb.contains('>')) break
            }
        }
        if (sb.isEmpty()) {
            log("← (aucune réponse)")
            throw IOException("L'adaptateur ne répond pas")
        }
        val lines = sb.toString()
            .replace(">", "")
            .replace("\u0000", "")
            .split('\r', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(cmd, ignoreCase = true) && !it.startsWith("SEARCHING", true) }
        val result = lines.joinToString("\n")
        log("← " + result.replace("\n", " | ").ifEmpty { "(vide)" })
        result
    }

    /** Vide ce qui reste dans le tampon de réception. */
    private fun drain() {
        repeat(5) { if (transport.read(100).isEmpty()) return }
    }

    /** Réinitialise l'adaptateur et établit la communication avec la voiture. */
    fun initialize(preferredProtocol: String = "6") {
        val reset = execute("ATZ", 5000)
        version = reset.lines().lastOrNull { it.contains("ELM", true) || it.contains("v", true) } ?: reset
        Thread.sleep(300)
        drain()
        for (cmd in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATAT1")) execute(cmd)

        // Protocole conseillé pour le véhicule (6 = CAN 11 bits 500 kbit/s), sinon auto-détection.
        execute("ATSP$preferredProtocol")
        var r = execute("0100", if (preferredProtocol == "0") 15000 else 8000)
        if (ObdParser.supportedPids(r, 0x00).isEmpty() && preferredProtocol != "0") {
            log("Protocole $preferredProtocol sans réponse, détection automatique…")
            execute("ATSP0")
            r = execute("0100", 15000)
        }
        if (ObdParser.supportedPids(r, 0x00).isEmpty()) {
            throw IOException("La voiture ne répond pas. Le contact est-il mis ?")
        }
        protocol = runCatching { execute("ATDP") }.getOrDefault("")
    }

    fun supportedPids(): Set<Int> {
        val out = mutableSetOf<Int>()
        var base = 0x00
        while (base <= 0xA0) {
            val r = runCatching { execute("01%02X".format(base), 4000) }.getOrNull() ?: break
            val set = ObdParser.supportedPids(r, base)
            if (set.isEmpty()) break
            out += set
            if ((base + 0x20) !in set) break
            base += 0x20
        }
        return out
    }

    /** Lit les octets bruts d'un PID du mode 01, ou null si non disponible. */
    fun queryPid(pid: Int): IntArray? {
        val base = "01%02X".format(pid)
        // Le suffixe "1" indique à l'ELM d'attendre une seule réponse : plus rapide.
        var r = execute(if (useResponseCount) "${base}1" else base, 2000)
        if (useResponseCount && r.trim() == "?") {
            useResponseCount = false
            r = execute(base, 2000)
        }
        return ObdParser.pidData(r, pid)
    }

    fun readVin(): String? = ObdParser.parseVin(execute("0902", 5000))

    fun readVoltage(): Double? = ObdParser.parseVoltage(execute("ATRV", 2000))

    fun readMilStatus(): Pair<Boolean, Int>? = ObdParser.parseMilStatus(execute("0101", 3000))

    fun readMonitors(): List<ObdParser.Monitor>? = ObdParser.parseMonitors(execute("0101", 3000))

    data class FreezeFrame(val dtc: String?, val values: List<Pair<PidDef, Double>>)

    /** Valeurs moteur figées au moment du défaut (mode 02, trame 0). Null si aucun freeze frame. */
    fun readFreezeFrame(supported: Set<Int>): FreezeFrame? = synchronized(lock) {
        val dtc = ObdParser.parseFreezeDtc(execute("020200", 3000))
        val values = mutableListOf<Pair<PidDef, Double>>()
        for (def in Pids.all) {
            if (def.pid !in supported) continue
            val d = ObdParser.freezeData(execute("02%02X00".format(def.pid), 2000), def.pid) ?: continue
            values += def to def.decode(d)
        }
        if (dtc == null && values.isEmpty()) null else FreezeFrame(dtc, values)
    }

    fun readDtcs(kind: DtcKind): List<Dtc> {
        val r = execute("%02X".format(kind.mode), 6000)
        return ObdParser.parseDtcs(r, kind.mode).map { Dtc(it, kind, DtcDescriptions.describe(it, brand)) }
    }

    /** Efface les codes défaut (mode 04). Renvoie true si la voiture a confirmé. */
    fun clearDtcs(): Boolean {
        val r = execute("04", 8000)
        return ObdParser.payloads(r).any { it.isNotEmpty() && it[0] == 0x44 }
    }

    // ---- Calculateurs constructeur -----------------------------------------

    private fun selectEcu(ecu: EcuDef) {
        execute("ATSH" + ecu.address)
        execute("ATCRA%03X".format(ecu.responseId))
        execute("ATSTFF") // délai de réponse ~1 s : certains calculateurs sont lents
    }

    /** Revient aux requêtes OBD standard (diffusion 7DF, tous les calculateurs). */
    fun resetToBroadcast() = synchronized(lock) {
        runCatching { execute("ATSH7DF") }
        runCatching { execute("ATCRA") }
        runCatching { execute("ATST32") }
    }

    private fun requestWithPending(cmd: String): String {
        var r = execute(cmd, 4000)
        // 7F xx 78 = « réponse en préparation » : on redemande après une pause.
        repeat(2) {
            if (ObdParser.negativeResponse(r)?.second != 0x78) return r
            Thread.sleep(1000)
            r = execute(cmd, 5000)
        }
        return r
    }

    /** Interroge un calculateur (UDS 19 02, sinon KWP 18 02). Appeler resetToBroadcast() à la fin du scan. */
    fun scanEcu(ecu: EcuDef): EcuResult = synchronized(lock) {
        selectEcu(ecu)
        val r = requestWithPending("1902FF")
        if (ObdParser.payloads(r).isEmpty()) return EcuResult(ecu, present = false)

        ObdParser.parseUdsDtcs(r)?.let { list ->
            return EcuResult(ecu, true, EcuProtocol.UDS, list.map { Ecus.toEcuDtc(it, brand) })
        }
        val nrc = ObdParser.negativeResponse(r)?.second

        val k = requestWithPending("1802FF00")
        ObdParser.parseKwpDtcs(k)?.let { list ->
            return EcuResult(ecu, true, EcuProtocol.KWP, list.map { Ecus.toEcuDtc(it, brand) })
        }
        val why = nrc?.let { ObdParser.nrcLabel(it) } ?: "réponse inattendue"
        EcuResult(ecu, true, null, emptyList(), "Répond, mais refuse la lecture des codes ($why)")
    }

    /** Exécute [block] en adressant directement [ecu], puis revient à la diffusion OBD. */
    fun <T> withEcu(ecu: EcuDef, block: () -> T): T = synchronized(lock) {
        try {
            selectEcu(ecu)
            block()
        } finally {
            resetToBroadcast()
        }
    }

    /** Lit un identifiant de données UDS (service 22). À appeler dans withEcu. */
    fun readDid(did: Int): IntArray? = ObdParser.parseDid(requestWithPending("22%04X".format(did)), did)

    /** Lit un identifiant local KWP2000 (service 21, utilisé par les Kia / Hyundai plus anciennes). */
    fun readLocalId(id: Int): IntArray? = ObdParser.parseLocalId(requestWithPending("21%02X".format(id)), id)

    /** Identification standard d'un calculateur (UDS ISO 14229, identifiants F1xx). */
    fun identifyEcu(ecu: EcuDef): List<Pair<String, String>> = withEcu(ecu) {
        IDENT_DIDS.mapNotNull { (did, label) ->
            val d = runCatching { readDid(did) }.getOrNull() ?: return@mapNotNull null
            val text = ObdParser.ascii(d)
            label to (if (text.length >= 2) text else ObdParser.hex(d))
        }
    }

    // ---- Scan complet des adresses -------------------------------------------

    /** Prépare le balayage : en-têtes visibles, pas de filtre, délai de réponse court (~130 ms). */
    fun beginProbe() = synchronized(lock) {
        execute("ATH1")
        execute("ATCRA")
        execute("ATST20")
    }

    fun endProbe() = synchronized(lock) {
        runCatching { execute("ATH0") }
        resetToBroadcast()
    }

    /**
     * Envoie « Tester Present » (UDS 3E 00) à [requestId].
     * Renvoie l'identifiant de réponse du calculateur s'il existe, sinon null.
     */
    fun probe(requestId: Int): Int? = synchronized(lock) {
        execute("ATSH%03X".format(requestId))
        ObdParser.firstResponseHeader(execute("3E00", 1500))
    }

    /** Efface les codes d'un calculateur. Renvoie un message d'erreur, ou null si c'est réussi. */
    fun clearEcu(ecu: EcuDef, protocol: EcuProtocol): String? = synchronized(lock) {
        try {
            selectEcu(ecu)
            val r = requestWithPending(if (protocol == EcuProtocol.UDS) "14FFFFFF" else "14FF00")
            if (ObdParser.payloads(r).any { it.isNotEmpty() && it[0] == 0x54 }) null
            else ObdParser.negativeResponse(r)?.let { "Refusé : " + ObdParser.nrcLabel(it.second) }
                ?: "Pas de confirmation du calculateur"
        } finally {
            resetToBroadcast()
        }
    }

    companion object {
        val IDENT_DIDS = listOf(
            0xF187 to "Référence pièce",
            0xF18A to "Fournisseur",
            0xF189 to "Version logiciel",
            0xF191 to "Référence matériel",
            0xF18C to "N° de série",
            0xF190 to "VIN",
        )
    }
}
