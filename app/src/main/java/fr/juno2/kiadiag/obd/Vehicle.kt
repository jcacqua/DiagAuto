package fr.juno2.kiadiag.obd

/**
 * Profils de véhicules : adaptent le tableau de bord et le simulateur.
 * [protocol] = protocole ELM327 essayé en premier (6 = ISO 15765-4 CAN 11 bits 500 kbit/s),
 * avec repli automatique sur la détection.
 */
enum class Vehicle(
    val brand: String,
    val label: String,
    val detail: String,
    val hasTurbo: Boolean,
    val isHybrid: Boolean,
    val protocol: String,
) {
    KIA_XCEED("Kia", "Kia XCeed", "2024 · 1.5 T-GDi 160 ch · DCT7", hasTurbo = true, isHybrid = false, protocol = "6"),
    TOYOTA_YARIS_CROSS("Toyota", "Toyota Yaris Cross", "Hybride essence", hasTurbo = false, isHybrid = true, protocol = "6"),
    GENERIC("", "Autre véhicule", "OBD-II générique", hasTurbo = false, isHybrid = false, protocol = "0");

    companion object {
        fun fromName(name: String?): Vehicle = entries.firstOrNull { it.name == name } ?: KIA_XCEED
    }
}
