package fr.juno2.kiadiag.obd

/**
 * Décodage des réponses texte de l'ELM327 (espaces désactivés : ATS0, en-têtes masqués : ATH0).
 * Code sans dépendance Android, testable sur la JVM.
 */
object ObdParser {

    private val ERRORS = listOf(
        "NO DATA", "UNABLE TO CONNECT", "CAN ERROR", "BUS ERROR", "BUS INIT", "STOPPED",
        "ERROR", "FB ERROR", "DATA ERROR", "BUFFER FULL", "?"
    )

    fun isError(response: String): Boolean {
        val r = response.trim().uppercase()
        if (r.isEmpty()) return true
        return ERRORS.any { r.contains(it) } && payloads(r).isEmpty()
    }

    private fun isHex(s: String) = s.isNotEmpty() && s.all { it in '0'..'9' || it in 'A'..'F' }

    private fun hexBytes(s: String): List<Int> =
        if (s.length % 2 != 0) emptyList() else s.chunked(2).map { it.toInt(16) }

    private val frameRe = Regex("^([0-9A-F]):([0-9A-F]+)$")
    private val lengthRe = Regex("^[0-9A-F]{3}$")

    /**
     * Découpe une réponse en messages (tableaux d'octets).
     * Gère les réponses simples ("410C1AF8") et les réponses CAN multi-trames :
     *   014
     *   0:490201534D49
     *   1:4D554C41544555
     */
    fun payloads(response: String): List<IntArray> {
        val lines = response.split('\n', '\r')
            .map { it.trim().replace(" ", "").uppercase() }
            .filter { it.isNotEmpty() }

        val result = mutableListOf<IntArray>()
        var current: MutableList<Int>? = null
        var expected = -1

        fun flush() {
            current?.let { bytes ->
                val out = if (expected > 0 && bytes.size > expected) bytes.take(expected) else bytes
                if (out.isNotEmpty()) result += out.toIntArray()
            }
            current = null
            expected = -1
        }

        for (line in lines) {
            val frame = frameRe.matchEntire(line)
            when {
                frame != null -> {
                    val index = frame.groupValues[1]
                    if (index == "0" && !current.isNullOrEmpty()) {
                        val keep = expected
                        flush()
                        expected = keep
                    }
                    val list = current ?: mutableListOf<Int>().also { current = it }
                    list.addAll(hexBytes(frame.groupValues[2]))
                }
                lengthRe.matches(line) -> {
                    flush()
                    expected = line.toInt(16)
                    current = mutableListOf()
                }
                isHex(line) && line.length % 2 == 0 -> {
                    flush()
                    result += hexBytes(line).toIntArray()
                }
                else -> Unit // "SEARCHING...", "OK", etc.
            }
        }
        flush()
        return result
    }

    /** Octets de données d'un PID en mode 01 (sans 41 et le numéro du PID), ou null. */
    fun pidData(response: String, pid: Int): IntArray? {
        val p = payloads(response).firstOrNull { it.size >= 3 && it[0] == 0x41 && it[1] == pid } ?: return null
        return p.copyOfRange(2, p.size)
    }

    /** PIDs supportés à partir d'une réponse 0100 / 0120 / 0140... */
    fun supportedPids(response: String, base: Int): Set<Int> {
        val out = mutableSetOf<Int>()
        for (p in payloads(response)) {
            if (p.size < 6 || p[0] != 0x41 || p[1] != base) continue
            val word = (p[2].toLong() shl 24) or (p[3].toLong() shl 16) or (p[4].toLong() shl 8) or p[5].toLong()
            for (i in 0 until 32) {
                if ((word shr (31 - i)) and 1L == 1L) out += base + i + 1
            }
        }
        return out
    }

    /** Convertit deux octets en code défaut lisible, ex. 0x03 0x01 -> P0301. */
    fun decodeDtc(a: Int, b: Int): String {
        val type = "PCBU"[(a shr 6) and 0x03]
        val d1 = (a shr 4) and 0x03
        return "%c%d%X%02X".format(type, d1, a and 0x0F, b)
    }

    /**
     * Codes défaut d'une réponse mode 03 (mémorisés), 07 (en attente) ou 0A (permanents).
     * [mode] = 0x03, 0x07 ou 0x0A.
     */
    fun parseDtcs(response: String, mode: Int): List<String> {
        val respMode = mode + 0x40
        val codes = linkedSetOf<String>()
        for (p in payloads(response)) {
            if (p.isEmpty() || p[0] != respMode) continue
            var body = p.drop(1)
            // En CAN, le premier octet est le nombre de codes.
            if (body.size % 2 == 1) body = body.drop(1)
            var i = 0
            while (i + 1 < body.size) {
                val a = body[i]
                val b = body[i + 1]
                if (a != 0 || b != 0) codes += decodeDtc(a, b)
                i += 2
            }
        }
        return codes.toList()
    }

    /** Numéro de série (VIN) à partir d'une réponse 0902. */
    fun parseVin(response: String): String? {
        val bytes = mutableListOf<Int>()
        for (p in payloads(response)) {
            if (p.size > 3 && p[0] == 0x49 && p[1] == 0x02) bytes.addAll(p.drop(3))
        }
        val vin = bytes.filter { it in 0x21..0x7E }.map { it.toChar() }.joinToString("")
        return if (vin.length >= 17) vin.takeLast(17) else vin.ifEmpty { null }
    }

    /** Statut moteur (PID 0101) : voyant allumé et nombre de codes mémorisés. */
    fun parseMilStatus(response: String): Pair<Boolean, Int>? {
        val d = pidData(response, 0x01) ?: return null
        if (d.isEmpty()) return null
        return Pair(d[0] and 0x80 != 0, d[0] and 0x7F)
    }

    /** Tension renvoyée par ATRV, ex. "12.4V" -> 12.4 */
    fun parseVoltage(response: String): Double? =
        Regex("(\\d+(?:\\.\\d+)?)\\s*V", RegexOption.IGNORE_CASE).find(response)?.groupValues?.get(1)?.toDoubleOrNull()

    // ---- Moniteurs antipollution (PID 0101) et freeze frame (mode 02) -------

    data class Monitor(val name: String, val complete: Boolean)

    /**
     * Tests antipollution disponibles sur ce véhicule et leur état (terminé ou non).
     * Codage SAE J1979, moteur essence (allumage commandé).
     */
    fun parseMonitors(response: String): List<Monitor>? {
        val d = pidData(response, 0x01) ?: return null
        if (d.size < 4) return null
        val b = d[1]; val c = d[2]; val e = d[3]
        val out = mutableListOf<Monitor>()
        val continuous = listOf("Ratés d'allumage", "Système d'alimentation", "Composants")
        for (i in 0..2) if (b and (1 shl i) != 0) out += Monitor(continuous[i], b and (1 shl (i + 4)) == 0)
        val diesel = b and 0x08 != 0
        val names = if (!diesel) listOf(
            "Catalyseur", "Catalyseur chauffé", "Vapeurs d'essence (EVAP)", "Air secondaire",
            "Climatisation", "Sondes lambda", "Chauffage des sondes lambda", "EGR / distribution variable",
        ) else listOf(
            "Catalyseur NMHC", "Catalyseur NOx / SCR", "Monitor 2", "Pression de suralimentation",
            "Monitor 4", "Capteur de gaz d'échappement", "Filtre à particules", "EGR / distribution variable",
        )
        for (i in 0..7) if (c and (1 shl i) != 0) out += Monitor(names[i], e and (1 shl i) == 0)
        return out
    }

    /** Code défaut qui a déclenché l'enregistrement du freeze frame (réponse à 020200). */
    fun parseFreezeDtc(response: String): String? {
        val p = payloads(response).firstOrNull { it.size >= 5 && it[0] == 0x42 && it[1] == 0x02 } ?: return null
        if (p[3] == 0 && p[4] == 0) return null
        return decodeDtc(p[3], p[4])
    }

    /** Octets d'un PID dans le freeze frame (réponse 42 <pid> <trame> <données>). */
    fun freezeData(response: String, pid: Int): IntArray? {
        val p = payloads(response).firstOrNull { it.size >= 4 && it[0] == 0x42 && it[1] == pid } ?: return null
        return p.copyOfRange(3, p.size)
    }

    // ---- Diagnostic constructeur (UDS / KWP2000) ---------------------------

    data class RawEcuDtc(val code: String, val ftb: Int?, val status: Int)

    /** Réponse négative 7F <service> <code NRC>, ou null. */
    fun negativeResponse(response: String): Pair<Int, Int>? =
        payloads(response).firstOrNull { it.size >= 3 && it[0] == 0x7F }?.let { it[1] to it[2] }

    /** Réponse UDS 59 02 <masque> puis enregistrements de 4 octets (DTC sur 3 octets + statut). */
    fun parseUdsDtcs(response: String): List<RawEcuDtc>? {
        val p = payloads(response).firstOrNull { it.size >= 3 && it[0] == 0x59 && it[1] == 0x02 } ?: return null
        val out = mutableListOf<RawEcuDtc>()
        var i = 3
        while (i + 3 < p.size) {
            val a = p[i]; val b = p[i + 1]; val c = p[i + 2]; val st = p[i + 3]
            if (a != 0 || b != 0 || c != 0) out += RawEcuDtc(decodeDtc(a, b), c, st)
            i += 4
        }
        return out
    }

    /** Réponse KWP2000 58 <nombre> puis enregistrements de 3 octets (DTC sur 2 octets + statut). */
    fun parseKwpDtcs(response: String): List<RawEcuDtc>? {
        val p = payloads(response).firstOrNull { it.size >= 2 && it[0] == 0x58 } ?: return null
        val out = mutableListOf<RawEcuDtc>()
        var i = 2
        while (i + 2 < p.size) {
            val a = p[i]; val b = p[i + 1]; val st = p[i + 2]
            if (a != 0 || b != 0) out += RawEcuDtc(decodeDtc(a, b), null, st)
            i += 3
        }
        return out
    }

    /** Données d'une réponse UDS 62 <DID haut> <DID bas> <données>, ou null. */
    fun parseDid(response: String, did: Int): IntArray? {
        val p = payloads(response).firstOrNull {
            it.size >= 3 && it[0] == 0x62 && it[1] == (did shr 8) && it[2] == (did and 0xFF)
        } ?: return null
        return p.copyOfRange(3, p.size)
    }

    /** Données d'une réponse KWP 61 <identifiant local> <données>, ou null. */
    fun parseLocalId(response: String, id: Int): IntArray? {
        val p = payloads(response).firstOrNull { it.size >= 2 && it[0] == 0x61 && it[1] == id } ?: return null
        return p.copyOfRange(2, p.size)
    }

    /** Texte lisible d'une donnée (références, versions...) : caractères imprimables seulement. */
    fun ascii(data: IntArray): String =
        data.filter { it in 0x20..0x7E }.map { it.toChar() }.joinToString("").trim()

    fun hex(data: IntArray): String = data.joinToString(" ") { "%02X".format(it) }

    /**
     * Avec les en-têtes affichés (ATH1, ATS0), renvoie l'identifiant CAN du premier
     * calculateur qui a répondu, ex. « 7E9027E00 » -> 0x7E9.
     */
    fun firstResponseHeader(response: String): Int? {
        for (raw in response.split('\n', '\r')) {
            val line = raw.trim().replace(" ", "").uppercase()
            if (line.length < 7 || !line.all { it in '0'..'9' || it in 'A'..'F' }) continue
            return line.substring(0, 3).toInt(16)
        }
        return null
    }

    /** Libellé français d'un code de réponse négative UDS. */
    fun nrcLabel(nrc: Int): String = when (nrc) {
        0x10 -> "refus général"
        0x11 -> "service non supporté"
        0x12 -> "fonction non supportée"
        0x13 -> "longueur de message incorrecte"
        0x22 -> "conditions non remplies"
        0x31 -> "valeur hors plage"
        0x33 -> "accès sécurisé requis"
        0x7E, 0x7F -> "non disponible dans cette session"
        else -> "code %02X".format(nrc)
    }
}
