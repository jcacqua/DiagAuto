package fr.juno2.kiadiag.obd

/**
 * Descriptions françaises des codes défaut génériques les plus courants,
 * avec une sélection utile pour un moteur essence turbo à injection directe (1.5 T-GDi).
 */
object DtcDescriptions {

    private val map: Map<String, String> = mapOf(
        // Calage distribution variable
        "P0010" to "Actionneur d'arbre à cames admission (banc 1) – circuit",
        "P0011" to "Calage arbre à cames admission trop avancé / performances (banc 1)",
        "P0012" to "Calage arbre à cames admission trop retardé (banc 1)",
        "P0013" to "Actionneur d'arbre à cames échappement (banc 1) – circuit",
        "P0014" to "Calage arbre à cames échappement trop avancé / performances (banc 1)",
        "P0016" to "Corrélation vilebrequin / arbre à cames admission (banc 1)",
        "P0017" to "Corrélation vilebrequin / arbre à cames échappement (banc 1)",
        // Sondes lambda (chauffage)
        "P0030" to "Chauffage sonde lambda amont (banc 1) – circuit",
        "P0036" to "Chauffage sonde lambda aval (banc 1) – circuit",
        // Injection directe / pression carburant
        "P0087" to "Pression de rampe d'injection trop basse",
        "P0088" to "Pression de rampe d'injection trop haute",
        "P0089" to "Régulateur de pression carburant – performances",
        "P0090" to "Régulateur de pression carburant – circuit",
        "P0191" to "Capteur de pression de rampe – plage / performances",
        "P0192" to "Capteur de pression de rampe – signal bas",
        "P0193" to "Capteur de pression de rampe – signal haut",
        // Air / admission
        "P0068" to "Incohérence pression admission / position papillon",
        "P0100" to "Débitmètre d'air – circuit",
        "P0101" to "Débitmètre d'air – plage / performances",
        "P0102" to "Débitmètre d'air – signal bas",
        "P0103" to "Débitmètre d'air – signal haut",
        "P0105" to "Capteur de pression d'admission (MAP) – circuit",
        "P0106" to "Capteur de pression d'admission (MAP) – plage / performances",
        "P0107" to "Capteur de pression d'admission (MAP) – signal bas",
        "P0108" to "Capteur de pression d'admission (MAP) – signal haut",
        "P0110" to "Capteur de température d'air d'admission – circuit",
        "P0111" to "Capteur de température d'air d'admission – plage / performances",
        "P0112" to "Capteur de température d'air d'admission – signal bas",
        "P0113" to "Capteur de température d'air d'admission – signal haut",
        // Refroidissement
        "P0115" to "Capteur de température moteur – circuit",
        "P0116" to "Capteur de température moteur – plage / performances",
        "P0117" to "Capteur de température moteur – signal bas",
        "P0118" to "Capteur de température moteur – signal haut",
        "P0125" to "Température moteur insuffisante pour la régulation de richesse",
        "P0128" to "Thermostat : température moteur sous le seuil (thermostat bloqué ouvert ?)",
        // Papillon
        "P0120" to "Capteur de position papillon / pédale A – circuit",
        "P0121" to "Capteur de position papillon A – plage / performances",
        "P0122" to "Capteur de position papillon A – signal bas",
        "P0123" to "Capteur de position papillon A – signal haut",
        "P2135" to "Incohérence capteurs de position papillon A / B",
        // Sondes lambda
        "P0130" to "Sonde lambda amont (banc 1) – circuit",
        "P0131" to "Sonde lambda amont (banc 1) – tension basse",
        "P0132" to "Sonde lambda amont (banc 1) – tension haute",
        "P0133" to "Sonde lambda amont (banc 1) – réponse lente",
        "P0134" to "Sonde lambda amont (banc 1) – pas d'activité",
        "P0136" to "Sonde lambda aval (banc 1) – circuit",
        "P0137" to "Sonde lambda aval (banc 1) – tension basse",
        "P0138" to "Sonde lambda aval (banc 1) – tension haute",
        "P0139" to "Sonde lambda aval (banc 1) – réponse lente",
        "P0140" to "Sonde lambda aval (banc 1) – pas d'activité",
        // Richesse
        "P0171" to "Mélange trop pauvre (banc 1) – prise d'air, injecteur, pression carburant ?",
        "P0172" to "Mélange trop riche (banc 1)",
        // Injecteurs
        "P0201" to "Injecteur cylindre 1 – circuit",
        "P0202" to "Injecteur cylindre 2 – circuit",
        "P0203" to "Injecteur cylindre 3 – circuit",
        "P0204" to "Injecteur cylindre 4 – circuit",
        // Turbo
        "P0234" to "Surpression du turbo (overboost)",
        "P0236" to "Capteur de pression de suralimentation – plage / performances",
        "P0237" to "Capteur de pression de suralimentation – signal bas",
        "P0238" to "Capteur de pression de suralimentation – signal haut",
        "P0243" to "Électrovanne de wastegate – circuit",
        "P0245" to "Électrovanne de wastegate – signal bas",
        "P0246" to "Électrovanne de wastegate – signal haut",
        "P0299" to "Pression de suralimentation insuffisante (underboost)",
        // Ratés d'allumage
        "P0300" to "Ratés d'allumage aléatoires / multiples cylindres",
        "P0301" to "Ratés d'allumage cylindre 1",
        "P0302" to "Ratés d'allumage cylindre 2",
        "P0303" to "Ratés d'allumage cylindre 3",
        "P0304" to "Ratés d'allumage cylindre 4",
        "P0325" to "Capteur de cliquetis 1 – circuit",
        "P0326" to "Capteur de cliquetis 1 – plage / performances",
        "P0335" to "Capteur de position vilebrequin – circuit",
        "P0336" to "Capteur de position vilebrequin – plage / performances",
        "P0340" to "Capteur de position arbre à cames – circuit",
        "P0341" to "Capteur de position arbre à cames – plage / performances",
        "P0351" to "Bobine d'allumage A (cylindre 1) – circuit",
        "P0352" to "Bobine d'allumage B (cylindre 2) – circuit",
        "P0353" to "Bobine d'allumage C (cylindre 3) – circuit",
        "P0354" to "Bobine d'allumage D (cylindre 4) – circuit",
        // Dépollution
        "P0420" to "Efficacité du catalyseur sous le seuil (banc 1)",
        "P0441" to "Système EVAP (vapeurs d'essence) – débit de purge incorrect",
        "P0442" to "Système EVAP – petite fuite détectée",
        "P0443" to "Électrovanne de purge EVAP – circuit",
        "P0455" to "Système EVAP – grosse fuite détectée (bouchon de réservoir ?)",
        "P0456" to "Système EVAP – très petite fuite détectée",
        "P0457" to "Système EVAP – fuite (bouchon de réservoir mal serré ?)",
        // Vitesse / ralenti
        "P0500" to "Capteur de vitesse véhicule – défaut",
        "P0506" to "Régime de ralenti plus bas que prévu",
        "P0507" to "Régime de ralenti plus haut que prévu",
        // Électrique / calculateur
        "P0560" to "Tension système – défaut",
        "P0562" to "Tension système trop basse (batterie / alternateur ?)",
        "P0563" to "Tension système trop haute",
        "P0601" to "Calculateur moteur – erreur de mémoire",
        "P0606" to "Calculateur moteur – défaut processeur",
        "P0627" to "Commande de pompe à carburant – circuit ouvert",
        "P0700" to "Défaut boîte de vitesses (voir calculateur de boîte)",
        "P0715" to "Capteur de vitesse d'entrée boîte – circuit",
        "P0720" to "Capteur de vitesse de sortie boîte – circuit",
        "P0850" to "Contacteur de position neutre / parking – circuit",
        // Hybride (codes génériques P0Axx)
        "P0A0F" to "Le moteur thermique n'a pas démarré (système hybride)",
        "P0A7F" to "Batterie hybride – dégradation des performances",
        "P0A80" to "Batterie hybride : remplacement conseillé (cellules déséquilibrées)",
        "P0A93" to "Refroidissement de l'onduleur – performances",
        "P0A94" to "Convertisseur DC/DC – performances",
        // Réseau
        "U0001" to "Bus CAN haute vitesse – défaut de communication",
        "U0100" to "Perte de communication avec le calculateur moteur",
        "U0101" to "Perte de communication avec le calculateur de boîte",
        "U0121" to "Perte de communication avec le calculateur ABS",
        "U0140" to "Perte de communication avec le boîtier de carrosserie (BCM)",
        "U0155" to "Perte de communication avec le combiné d'instruments",
    )

    fun describe(code: String, brand: String = ""): String = map[code] ?: genericFor(code, brand)

    private fun genericFor(code: String, brand: String): String {
        val system = when (code.firstOrNull()) {
            'P' -> "Groupe motopropulseur"
            'C' -> "Châssis"
            'B' -> "Carrosserie"
            'U' -> "Réseau de communication"
            else -> "Système inconnu"
        }
        val kind = if (code.getOrNull(1) == '0') "code générique" else "code spécifique constructeur"
        return "$system – $kind non répertorié (à rechercher : « ${"$brand $code".trim()} »)"
    }
}
