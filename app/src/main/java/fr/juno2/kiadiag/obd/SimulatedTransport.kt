package fr.juno2.kiadiag.obd

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Imite un ELM327 branché sur le véhicule choisi (XCeed turbo, Yaris Cross hybride…) qui roule.
 * Permet de tester toute l'appli sans voiture ni adaptateur.
 */
class SimulatedTransport(private val vehicle: Vehicle = Vehicle.KIA_XCEED) : ObdTransport {
    override val label = "Simulateur ${vehicle.label}"

    private val queue = LinkedBlockingQueue<ByteArray>()
    private val start = System.currentTimeMillis()
    private var open = false

    private val stored = mutableListOf(0x03 to 0x01)   // P0301 : ratés cylindre 1
    private val pending =
        if (vehicle.isHybrid) mutableListOf(0x0A to 0x80) // P0A80 : batterie hybride
        else mutableListOf(0x01 to 0x71)                   // P0171 : mélange pauvre
    /** Calculateurs simulés : adresse -> (UDS ?, codes [octet1, octet2, type, statut]). */
    private class SimEcu(val uds: Boolean, val codes: MutableList<IntArray>)

    private val ecus: Map<Int, SimEcu> = when (vehicle) {
        Vehicle.KIA_XCEED -> mapOf(
            0x7E0 to SimEcu(true, mutableListOf()),
            0x7E1 to SimEcu(true, mutableListOf(intArrayOf(0x07, 0x15, 0x00, 0x08))),      // P0715-00
            0x7D1 to SimEcu(true, mutableListOf(intArrayOf(0x52, 0x35, 0x13, 0x0B))),      // C1235-13
            0x7D2 to SimEcu(true, mutableListOf()),
            0x7D4 to SimEcu(true, mutableListOf()),
            0x7C6 to SimEcu(true, mutableListOf(intArrayOf(0xC1, 0x21, 0x87, 0x08))),      // U0121-87
            0x770 to SimEcu(false, mutableListOf(intArrayOf(0x96, 0x02, 0x00, 0x08))),     // B1602 (KWP)
            0x7A0 to SimEcu(true, mutableListOf()),
            0x7A6 to SimEcu(true, mutableListOf()), // absent de la liste connue : trouvé par le scan complet
        )
        Vehicle.TOYOTA_YARIS_CROSS -> mapOf(
            0x7E0 to SimEcu(true, mutableListOf()),
            0x7E2 to SimEcu(true, mutableListOf(intArrayOf(0x0A, 0x80, 0x00, 0x0C))),      // P0A80-00
            0x7E3 to SimEcu(true, mutableListOf()),
            0x7B0 to SimEcu(true, mutableListOf(intArrayOf(0x52, 0x41, 0x16, 0x08))),      // C1241-16
            0x780 to SimEcu(true, mutableListOf()),
            0x7A1 to SimEcu(true, mutableListOf()),
            0x7C0 to SimEcu(true, mutableListOf()),
        )
        Vehicle.GENERIC -> mapOf(
            0x7E0 to SimEcu(true, mutableListOf()),
            0x7E1 to SimEcu(true, mutableListOf()),
        )
    }
    private var header = 0x7DF
    private var headersOn = false
    private var monitorsReset = false
    /** Valeurs « figées » au moment du défaut P0301 (moteur chaud, en charge). */
    private val freeze = mapOf(
        Pids.RPM to intArrayOf(0x2E, 0xE0), Pids.SPEED to intArrayOf(87), Pids.COOLANT to intArrayOf(131),
        Pids.LOAD to intArrayOf(178), Pids.MAP to intArrayOf(152), Pids.THROTTLE to intArrayOf(120),
        Pids.STFT to intArrayOf(137), Pids.LTFT to intArrayOf(138), Pids.IAT to intArrayOf(70),
    )

    private val vin = when (vehicle) {
        Vehicle.KIA_XCEED -> "SIMULATEUR0XCEED1"
        Vehicle.TOYOTA_YARIS_CROSS -> "SIMULATEUR0YARIS1"
        Vehicle.GENERIC -> "SIMULATEUR0OBD2X1"
    }

    override fun open() {
        Thread.sleep(400)
        open = true
    }

    override fun close() {
        open = false
        queue.clear()
    }

    override fun write(data: ByteArray) {
        if (!open) throw java.io.IOException("Simulateur fermé")
        val cmd = String(data, Charsets.US_ASCII).trim().uppercase().replace(" ", "")
        Thread.sleep(25)
        queue.put((respond(cmd) + "\r\r>").toByteArray(Charsets.US_ASCII))
    }

    override fun read(timeoutMs: Long): ByteArray =
        queue.poll(timeoutMs, TimeUnit.MILLISECONDS) ?: ByteArray(0)

    // ---- Simulation -------------------------------------------------------

    private fun t() = (System.currentTimeMillis() - start) / 1000.0

    /** Accélérations / décélérations régulières, entre 0 et 1. */
    private fun throttle(): Double = max(0.0, sin(t() * 2 * PI / 12)).let { it * it }

    /** Hybride : le moteur thermique s'arrête environ un tiers du temps. */
    private fun engineOn() = !vehicle.isHybrid || sin(t() * 2 * PI / 20) > -0.5

    /**
     * Scénario thermique (hors hybride) : moteur coupé les 6 premières secondes puis démarrage
     * à la clé, et un arrêt Stop & Start de 8 s toutes les 60 s, pour tester la mesure batterie.
     */
    private enum class Phase { OFF, CRANK_KEY, STOP, CRANK_SS, RUN }

    private fun phase(): Phase {
        if (vehicle.isHybrid) return Phase.RUN
        val t = t()
        if (t < 6.0) return Phase.OFF
        if (t < 6.8) return Phase.CRANK_KEY
        val c = t % 60
        return when {
            c >= 40.0 && c < 48.0 -> Phase.STOP
            c >= 48.0 && c < 48.4 -> Phase.CRANK_SS
            else -> Phase.RUN
        }
    }

    private fun rpm() = when (phase()) {
        Phase.OFF, Phase.STOP -> 0.0
        Phase.CRANK_KEY, Phase.CRANK_SS -> 250.0
        Phase.RUN -> if (!engineOn()) 0.0 else 800 + 3600 * throttle()
    }

    private fun speed(): Double {
        if (phase() != Phase.RUN) return 0.0
        val c = t() % 60
        // Ralentissement avant l'arrêt Stop & Start, puis départ arrêté (bon pour le chrono 0-100).
        if (c in 36.0..40.0) return (40.0 - c) * 8
        if (c in 48.4..60.0) return min(130.0, (c - 48.4) * 9.5)
        return min(130.0, rpm() / 40 + 20 * sin(t() / 30).let { it * it })
    }

    private fun voltage(): Double = when (phase()) {
        Phase.OFF -> 12.62
        Phase.CRANK_KEY -> 9.9
        Phase.STOP -> if (t() % 60 < 42.0) 12.9 else 12.35
        Phase.CRANK_SS -> 10.7
        Phase.RUN -> 14.0 + 0.2 * sin(t())
    }
    private fun coolant() = min(90.0, 25 + t() * 1.5)

    private fun hex(vararg bytes: Int) = bytes.joinToString("") { "%02X".format(it and 0xFF) }

    private fun pidBytes(pid: Int): IntArray? {
        val th = throttle()
        return when (pid) {
            Pids.LOAD -> intArrayOf(((20 + 70 * th) * 255 / 100).roundToInt())
            Pids.COOLANT -> intArrayOf(coolant().roundToInt() + 40)
            Pids.STFT -> intArrayOf(128 + (3 * sin(t())).roundToInt())
            Pids.LTFT -> intArrayOf(138) // +7,8 % : cohérent avec P0171
            Pids.MAP -> intArrayOf(
                when {
                    !engineOn() -> 101.0
                    vehicle.hasTurbo -> 35 + 135 * th
                    else -> 30 + 68 * th
                }.roundToInt()
            )
            Pids.RPM -> (rpm() * 4).roundToInt().let { intArrayOf(it shr 8, it and 0xFF) }
            Pids.SPEED -> intArrayOf(speed().roundToInt())
            Pids.TIMING -> intArrayOf(((12 - 8 * th + 64) * 2).roundToInt())
            Pids.IAT -> intArrayOf(28 + 40)
            Pids.MAF -> ((if (engineOn()) 3 + 70 * th else 0.0) * 100).roundToInt().let { intArrayOf(it shr 8, it and 0xFF) }
            Pids.THROTTLE -> intArrayOf(((8 + 80 * th) * 255 / 100).roundToInt())
            Pids.FUEL_LEVEL -> intArrayOf((62 * 255 / 100.0).roundToInt())
            Pids.BARO -> intArrayOf(101)
            Pids.ECU_VOLTAGE -> 14120.let { intArrayOf(it shr 8, it and 0xFF) }
            Pids.AMBIENT -> intArrayOf(9 + 40)
            Pids.OIL_TEMP -> intArrayOf((coolant() - 5).roundToInt() + 40)
            0x01 -> intArrayOf(
                (if (stored.isNotEmpty()) 0x80 else 0) or stored.size,
                0x07, 0x65,
                if (monitorsReset) 0x25 else 0x00, // après effacement : catalyseur, EVAP, lambda à refaire
            )
            else -> null
        }
    }

    private fun supportedMask(base: Int): IntArray {
        val supported = Pids.all.map { it.pid } + 0x01
        var word = 0L
        for (pid in supported) {
            if (pid in (base + 1)..(base + 32)) word = word or (1L shl (31 - (pid - base - 1)))
        }
        // Bit "plage suivante supportée"
        if (supported.any { it > base + 0x20 }) word = word or 1L
        return intArrayOf((word shr 24).toInt(), (word shr 16).toInt(), (word shr 8).toInt(), word.toInt())
    }

    private fun dtcResponse(mode: Int, codes: List<Pair<Int, Int>>): String =
        hex(mode + 0x40, codes.size, *codes.flatMap { listOf(it.first, it.second) }.toIntArray())

    /** Formate un message long en trames CAN comme le fait l'ELM327 (ATS0, ATH0). */
    private fun multiFrame(bytes: IntArray): String {
        val sb = StringBuilder("%03X".format(bytes.size))
        var index = 0
        var pos = 0
        while (pos < bytes.size) {
            val size = if (index == 0) 6 else 7
            val chunk = bytes.copyOfRange(pos, min(bytes.size, pos + size))
            sb.append("\r").append("%X:".format(index and 0xF)).append(hex(*chunk))
            pos += size
            index++
        }
        return sb.toString()
    }

    private fun respond(cmd: String): String {
        if (cmd.startsWith("AT")) {
            return when {
                cmd.startsWith("ATSH") -> { header = cmd.substring(4).toIntOrNull(16) ?: 0x7DF; "OK" }
                cmd == "ATH1" -> { headersOn = true; "OK" }
                cmd == "ATH0" -> { headersOn = false; "OK" }
                cmd == "ATZ" || cmd == "ATI" -> "ELM327 v1.5"
                cmd == "ATRV" -> "%.1fV".format(java.util.Locale.US, voltage())
                cmd == "ATDP" -> "ISO 15765-4 (CAN 11/500)"
                cmd == "ATDPN" -> "6"
                else -> "OK"
            }
        }
        if (header != 0x7DF) {
            val ecu = ecus[header] ?: return "NO DATA"
            return when {
                cmd == "3E00" -> if (headersOn) "%03X027E00".format(header + 8) else "7E00"
                cmd == "1902FF" ->
                    if (!ecu.uds) "7F1911"
                    else {
                        val codes = ecu.codes.toMutableList()
                        // Le calculateur moteur remonte aussi le défaut OBD mémorisé.
                        if (header == 0x7E0) stored.forEach { codes += intArrayOf(it.first, it.second, 0x00, 0x09) }
                        val bytes = intArrayOf(0x59, 0x02, 0xFF) + codes.flatMap { it.toList() }.toIntArray()
                        if (bytes.size <= 7) hex(*bytes) else multiFrame(bytes)
                    }
                cmd == "1802FF00" ->
                    if (ecu.uds) "7F1811"
                    else hex(0x58, ecu.codes.size, *ecu.codes.flatMap { listOf(it[0], it[1], it[3]) }.toIntArray())
                cmd == "14FFFFFF" || cmd == "14FF00" -> {
                    ecu.codes.clear()
                    if (header == 0x7E0) { stored.clear(); pending.clear() }
                    "54"
                }
                cmd.length == 6 && cmd.startsWith("22") -> {
                    val did = cmd.substring(2).toInt(16)
                    simDid(header, did)?.let { data ->
                        val bytes = intArrayOf(0x62, did shr 8, did and 0xFF) + data
                        if (bytes.size <= 7) hex(*bytes) else multiFrame(bytes)
                    } ?: "7F2231"
                }
                cmd.length == 4 && cmd.startsWith("21") -> {
                    val id = cmd.substring(2).toInt(16)
                    if (id == 0x01 && header == 0x7E1) multiFrame(intArrayOf(0x61, 0x01) + IntArray(20) { (it * 37 + 11) and 0xFF })
                    else "7F2112"
                }
                // Le calculateur moteur répond aussi aux requêtes OBD en adressage direct.
                header == 0x7E0 -> respondObd(cmd)
                else -> "7F" + cmd.take(2) + "11"
            }
        }
        return respondObd(cmd)
    }

    /** Identification et quelques données « constructeur » fictives pour tester l'explorateur. */
    private fun simDid(ecu: Int, did: Int): IntArray? {
        fun ascii(s: String) = s.map { it.code }.toIntArray()
        val addr = "%03X".format(ecu)
        return when (did) {
            0xF187 -> ascii("SIM$addr-0001")
            0xF189 -> ascii("SW 1.0.${ecu and 0xF}")
            0xF18A -> ascii(if (vehicle == Vehicle.TOYOTA_YARIS_CROSS) "DENSO" else "HYUNDAI KEFICO")
            0xF18C -> ascii("SN${ecu}2024")
            0xF190 -> ascii(vin)
            0xF191 -> ascii("HW-$addr-A")
            in 0x0100..0x0104 -> if (ecu == 0x7E1 || ecu == 0x7E2) intArrayOf(did and 0xFF, 0x5A, (t() * 10).toInt() and 0xFF) else null
            else -> null
        }
    }

    private fun respondObd(cmd: String): String {
        return when {
            cmd == "03" -> dtcResponse(0x03, stored)
            cmd == "07" -> dtcResponse(0x07, pending)
            cmd == "0A" -> dtcResponse(0x0A, emptyList())
            cmd == "04" -> { stored.clear(); pending.clear(); monitorsReset = true; "44" }
            cmd == "020200" -> if (stored.isEmpty()) "4202000000" else hex(0x42, 0x02, 0x00, stored[0].first, stored[0].second)
            cmd.startsWith("02") && cmd.length == 6 -> {
                val pid = cmd.substring(2, 4).toIntOrNull(16) ?: return "?"
                val data = if (stored.isEmpty()) null else freeze[pid]
                if (data == null) "NO DATA" else hex(0x42, pid, 0x00, *data)
            }
            cmd == "0902" -> multiFrame(intArrayOf(0x49, 0x02, 0x01) + vin.map { it.code }.toIntArray())
            cmd.startsWith("01") && cmd.length >= 4 -> {
                val pid = cmd.substring(2, 4).toIntOrNull(16) ?: return "?"
                if (pid % 0x20 == 0) return hex(0x41, pid, *supportedMask(pid))
                val data = pidBytes(pid) ?: return "NO DATA"
                hex(0x41, pid, *data)
            }
            else -> "NO DATA"
        }
    }
}
