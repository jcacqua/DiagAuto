package fr.juno2.kiadiag.obd

/** Définition d'un paramètre OBD-II standard (mode 01). */
data class PidDef(
    val pid: Int,
    val label: String,
    val unit: String,
    val decimals: Int,
    val fast: Boolean,
    val decode: (IntArray) -> Double,
)

private fun a(d: IntArray) = d.getOrElse(0) { 0 }.toDouble()
private fun ab(d: IntArray) = (d.getOrElse(0) { 0 } * 256 + d.getOrElse(1) { 0 }).toDouble()

object Pids {
    const val LOAD = 0x04
    const val COOLANT = 0x05
    const val STFT = 0x06
    const val LTFT = 0x07
    const val MAP = 0x0B
    const val RPM = 0x0C
    const val SPEED = 0x0D
    const val TIMING = 0x0E
    const val IAT = 0x0F
    const val MAF = 0x10
    const val THROTTLE = 0x11
    const val FUEL_LEVEL = 0x2F
    const val BARO = 0x33
    const val ECU_VOLTAGE = 0x42
    const val AMBIENT = 0x46
    const val OIL_TEMP = 0x5C

    val all: List<PidDef> = listOf(
        PidDef(RPM, "Régime", "tr/min", 0, true) { ab(it) / 4 },
        PidDef(SPEED, "Vitesse", "km/h", 0, true) { a(it) },
        PidDef(MAP, "Pression admission", "kPa", 0, true) { a(it) },
        PidDef(LOAD, "Charge moteur", "%", 0, true) { a(it) * 100 / 255 },
        PidDef(THROTTLE, "Papillon", "%", 0, true) { a(it) * 100 / 255 },
        PidDef(MAF, "Débit d'air", "g/s", 1, true) { ab(it) / 100 },
        PidDef(TIMING, "Avance allumage", "°", 1, true) { a(it) / 2 - 64 },
        PidDef(COOLANT, "Temp. liquide", "°C", 0, false) { a(it) - 40 },
        PidDef(OIL_TEMP, "Temp. huile", "°C", 0, false) { a(it) - 40 },
        PidDef(IAT, "Temp. admission", "°C", 0, false) { a(it) - 40 },
        PidDef(AMBIENT, "Temp. extérieure", "°C", 0, false) { a(it) - 40 },
        PidDef(STFT, "Correction court terme", "%", 1, false) { a(it) * 100 / 128 - 100 },
        PidDef(LTFT, "Correction long terme", "%", 1, false) { a(it) * 100 / 128 - 100 },
        PidDef(FUEL_LEVEL, "Carburant", "%", 0, false) { a(it) * 100 / 255 },
        PidDef(ECU_VOLTAGE, "Tension calculateur", "V", 2, false) { ab(it) / 1000 },
        PidDef(BARO, "Pression atmosphérique", "kPa", 0, false) { a(it) },
    )

    val byPid: Map<Int, PidDef> = all.associateBy { it.pid }
}
