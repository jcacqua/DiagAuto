package fr.juno2.kiadiag.obd

/** Un calculateur joignable en CAN 11 bits : requêtes vers [requestId], réponses depuis requestId + 8. */
data class EcuDef(val requestId: Int, val name: String, val responseOverride: Int? = null) {
    val responseId get() = responseOverride ?: (requestId + 8)
    val address get() = "%03X".format(requestId)
}

enum class EcuProtocol { UDS, KWP }

data class EcuDtc(
    val code: String,          // ex. "C1235-13"
    val baseCode: String,      // ex. "C1235"
    val description: String,
    val status: Int,
) {
    val active get() = status and 0x01 != 0
    val pending get() = status and 0x04 != 0
    val confirmed get() = status and 0x08 != 0
    val statusLabel: String
        get() = when {
            active -> "Actif"
            confirmed -> "Confirmé"
            pending -> "En attente"
            else -> "Historique"
        }
}

data class EcuResult(
    val ecu: EcuDef,
    val present: Boolean,
    val protocol: EcuProtocol? = null,
    val dtcs: List<EcuDtc> = emptyList(),
    val note: String? = null,
)

object Ecus {

    /** Codes OBD standard (7E0–7E7) : présents sur toutes les voitures récentes. */
    private val obdRange = listOf(
        EcuDef(0x7E0, "Moteur"),
        EcuDef(0x7E1, "Boîte de vitesses"),
        EcuDef(0x7E2, "Calculateur 7E2"),
        EcuDef(0x7E3, "Calculateur 7E3"),
        EcuDef(0x7E4, "Calculateur 7E4"),
        EcuDef(0x7E5, "Calculateur 7E5"),
        EcuDef(0x7E6, "Calculateur 7E6"),
        EcuDef(0x7E7, "Calculateur 7E7"),
    )

    /**
     * Adresses usuelles chez Kia / Hyundai (sources communautaires : à confirmer sur la voiture,
     * le scan affiche seulement ceux qui répondent).
     */
    private val kia = listOf(
        EcuDef(0x7E0, "Moteur (ECM)"),
        EcuDef(0x7E1, "Boîte DCT (TCM)"),
        EcuDef(0x7D1, "ABS / ESP"),
        EcuDef(0x7D2, "Airbags (SRS)"),
        EcuDef(0x7D4, "Direction assistée (MDPS)"),
        EcuDef(0x7C6, "Combiné d'instruments"),
        EcuDef(0x770, "Boîtier carrosserie (BCM / IBU)"),
        EcuDef(0x7A0, "Clé intelligente (SMK)"),
        EcuDef(0x7B3, "Climatisation"),
        EcuDef(0x7C4, "Caméra avant (LKA / FCA)"),
        EcuDef(0x7D0, "Radar avant (SCC)"),
        EcuDef(0x7A5, "Aide au stationnement"),
        EcuDef(0x7C7, "Multimédia / navigation"),
    )

    /** Adresses usuelles chez Toyota (plateforme TNGA, diagnostic UDS). */
    private val toyota = listOf(
        EcuDef(0x7E0, "Moteur (ECM)"),
        EcuDef(0x7E2, "Système hybride (HV ECU)"),
        EcuDef(0x7E3, "Batterie hybride"),
        EcuDef(0x7B0, "ABS / freinage (VSC)"),
        EcuDef(0x780, "Airbags (SRS)"),
        EcuDef(0x7A1, "Direction assistée (EPS)"),
        EcuDef(0x7C0, "Combiné d'instruments"),
        EcuDef(0x7C4, "Climatisation"),
        EcuDef(0x791, "Caméra avant (Safety Sense)"),
        EcuDef(0x7D0, "Multimédia"),
    )

    /** Nom connu d'une adresse pour ce véhicule, sinon « Calculateur XXX ». */
    fun nameFor(v: Vehicle, requestId: Int): String =
        forVehicle(v).firstOrNull { it.requestId == requestId }?.name ?: "Calculateur %03X".format(requestId)

    /** Adresses balayées par le scan complet (CAN 11 bits, hors diffusion 7DF). */
    val fullRange: List<Int> = (0x700..0x7F7).filter { it != 0x7DF }

    fun forVehicle(v: Vehicle): List<EcuDef> {
        val specific = when (v) {
            Vehicle.KIA_XCEED -> kia
            Vehicle.TOYOTA_YARIS_CROSS -> toyota
            Vehicle.GENERIC -> emptyList()
        }
        val ids = specific.map { it.requestId }.toSet()
        return specific + obdRange.filter { it.requestId !in ids }
    }

    /** Signification du 3e octet des codes UDS (« failure type byte », norme ISO 15031-6). */
    private val failureTypes = mapOf(
        0x00 to null,
        0x01 to "défaut électrique",
        0x11 to "court-circuit à la masse",
        0x12 to "court-circuit au +12 V",
        0x13 to "circuit ouvert",
        0x14 to "court-circuit masse ou circuit ouvert",
        0x15 to "court-circuit +12 V ou circuit ouvert",
        0x16 to "tension trop basse",
        0x17 to "tension trop haute",
        0x1C to "tension hors plage",
        0x29 to "signal invalide",
        0x2F to "signal instable",
        0x31 to "pas de signal",
        0x49 to "défaut interne",
        0x4B to "surchauffe",
        0x54 to "calibration manquante",
        0x55 to "non configuré",
        0x62 to "signal incohérent",
        0x64 to "signal non plausible",
        0x68 to "événement de dépassement",
        0x71 to "actionneur bloqué",
        0x86 to "message invalide",
        0x87 to "message manquant (communication)",
        0x96 to "défaut interne du composant",
    )

    fun describe(baseCode: String, ftb: Int?, brand: String): String {
        val base = DtcDescriptions.describe(baseCode, brand)
        val type = ftb?.let { failureTypes[it] }
        return if (type != null) "$base — $type" else base
    }

    fun toEcuDtc(raw: ObdParser.RawEcuDtc, brand: String = ""): EcuDtc {
        val code = if (raw.ftb != null) "%s-%02X".format(raw.code, raw.ftb) else raw.code
        return EcuDtc(code, raw.code, describe(raw.code, raw.ftb, brand), raw.status)
    }
}
