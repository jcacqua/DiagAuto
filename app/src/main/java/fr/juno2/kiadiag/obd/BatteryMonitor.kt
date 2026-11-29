package fr.juno2.kiadiag.obd

import kotlin.math.min

/**
 * Détecte les démarrages du moteur (clé ou Stop & Start) et mesure la batterie 12 V :
 * tension au repos pendant l'arrêt, creux de tension pendant le démarreur, tension de charge après.
 * Pur Kotlin : alimenté par des échantillons (temps, régime, vitesse, tension).
 */
class BatteryMonitor {

    enum class Kind(val label: String) { START("Démarrage"), STOP_START("Stop & Start") }

    enum class Health(val label: String) { GOOD("Bonne"), FAIR("Moyenne"), WEAK("Faible") }

    data class CrankEvent(
        val time: Long,
        val kind: Kind,
        val restingV: Double?,   // tension juste avant le démarreur
        val minV: Double,        // creux pendant le démarreur
        val chargeV: Double?,    // tension quelques secondes après (alternateur)
        val stopSeconds: Int?,   // durée de l'arrêt (Stop & Start)
        val lowestRestV: Double?, // tension la plus basse pendant l'arrêt
    ) {
        val health: Health
            get() {
                val (good, fair) = if (kind == Kind.STOP_START) 10.5 to 10.0 else 10.0 to 9.6
                val crank = when {
                    minV >= good -> Health.GOOD
                    minV >= fair -> Health.FAIR
                    else -> Health.WEAK
                }
                val rest = when {
                    lowestRestV == null -> Health.GOOD
                    lowestRestV >= 12.2 -> Health.GOOD
                    lowestRestV >= 11.9 -> Health.FAIR
                    else -> Health.WEAK
                }
                return if (crank.ordinal >= rest.ordinal) crank else rest
            }
    }

    private enum class State { UNKNOWN, RUNNING, STOPPED, STARTED }

    private var state = State.UNKNOWN
    private var lastMoving = 0L
    private var stopTime = 0L
    private var stopKind = Kind.START
    private var prevV: Double? = null
    private var restingV: Double? = null
    private var lowestRest: Double? = null
    private var crankMin: Double? = null
    private var startTime = 0L

    /**
     * Vrai quand il faut lire la tension très souvent : moteur arrêté contact mis
     * (le démarreur peut être lancé à tout moment) et la seconde qui suit le démarrage.
     */
    fun wantsFastSampling(now: Long): Boolean =
        state == State.STOPPED || (state == State.STARTED && now - startTime < 1500)

    /** Moteur arrêté contact mis (arrêt Stop & Start ou avant démarrage). */
    val engineStopped get() = state == State.STOPPED

    /**
     * Ajoute un échantillon. [rpm], [speed], [volt] peuvent être null s'ils n'ont pas été lus à cet instant.
     * Renvoie un événement quand un démarrage complet a été mesuré.
     */
    fun onSample(t: Long, rpm: Double?, speed: Double?, volt: Double?): CrankEvent? {
        if (speed != null && speed > 3) lastMoving = t

        when (state) {
            State.UNKNOWN, State.RUNNING -> {
                if (rpm != null && rpm < 100) {
                    state = State.STOPPED
                    stopTime = t
                    // Arrêt juste après avoir roulé (< 30 s) : Stop & Start.
                    stopKind = if (lastMoving > 0 && t - lastMoving < 30_000) Kind.STOP_START else Kind.START
                    restingV = null; lowestRest = null; crankMin = null; prevV = null
                } else if (rpm != null) {
                    state = State.RUNNING
                }
            }
            State.STOPPED -> {
                if (volt != null) {
                    val p = prevV
                    if (p != null && volt < p - 0.8) {
                        // Chute brutale : le démarreur tourne.
                        if (restingV == null) restingV = p
                        crankMin = min(crankMin ?: volt, volt)
                    } else if (crankMin == null) {
                        // Tension de repos (après 2 s, pour ignorer la fin de charge de l'alternateur).
                        if (t - stopTime > 2000) lowestRest = min(lowestRest ?: volt, volt)
                    } else {
                        crankMin = min(crankMin ?: volt, volt)
                    }
                    prevV = volt
                }
                if (rpm != null && rpm >= 400) {
                    state = State.STARTED
                    startTime = t
                }
            }
            State.STARTED -> {
                if (volt != null && t - startTime < 1500) {
                    // Le creux peut être lu juste après que le régime est monté.
                    val p = prevV
                    if (crankMin != null || (p != null && volt < p - 0.8)) crankMin = min(crankMin ?: volt, volt)
                    prevV = volt
                }
                if (rpm != null && rpm < 100) {
                    // Calage ou nouvel arrêt avant la mesure de charge : on repart de zéro.
                    state = State.RUNNING
                    return onSample(t, rpm, speed, volt)
                }
                if (volt != null && t - startTime >= 3000) {
                    state = State.RUNNING
                    val m = crankMin ?: return null // creux non capté : pas de mesure fiable
                    return CrankEvent(
                        time = t,
                        kind = stopKind,
                        restingV = restingV ?: lowestRest,
                        minV = m,
                        chargeV = volt,
                        stopSeconds = ((startTime - stopTime) / 1000).toInt(),
                        lowestRestV = lowestRest,
                    )
                }
            }
        }
        return null
    }
}
