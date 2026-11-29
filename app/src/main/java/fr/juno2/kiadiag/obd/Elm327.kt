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

    fun readDtcs(kind: DtcKind): List<Dtc> {
        val r = execute("%02X".format(kind.mode), 6000)
        return ObdParser.parseDtcs(r, kind.mode).map { Dtc(it, kind, DtcDescriptions.describe(it)) }
    }

    /** Efface les codes défaut (mode 04). Renvoie true si la voiture a confirmé. */
    fun clearDtcs(): Boolean {
        val r = execute("04", 8000)
        return ObdParser.payloads(r).any { it.isNotEmpty() && it[0] == 0x44 }
    }
}
