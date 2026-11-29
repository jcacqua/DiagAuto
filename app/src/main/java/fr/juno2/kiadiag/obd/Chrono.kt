package fr.juno2.kiadiag.obd

/**
 * Chronomètre de performances à partir de la vitesse OBD.
 * 0–100 : départ arrêté, le chrono part dès que la vitesse dépasse 0.
 * 80–120 : reprise, le chrono part au passage de 80 km/h.
 * Pur Kotlin ; précision limitée par la fréquence de lecture de la vitesse (interpolation linéaire).
 */
class Chrono(val mode: Mode) {

    enum class Mode(val label: String, val from: Double, val to: Double) {
        ZERO_100("0 – 100 km/h", 0.0, 100.0),
        R80_120("80 – 120 km/h", 80.0, 120.0),
    }

    enum class State { WAITING, ARMED, RUNNING, DONE, CANCELLED }

    var state = State.WAITING; private set
    var resultSeconds: Double? = null; private set
    var message: String = consigne(); private set
    private var startT: Long = 0
    private var lastT: Long = 0
    private var lastV: Double = 0.0

    private fun consigne() = when (mode) {
        Mode.ZERO_100 -> "Arrête-toi complètement : le chrono démarre au premier mouvement."
        Mode.R80_120 -> "Stabilise-toi sous 80 km/h : le chrono démarre au passage de 80."
    }

    /** Temps écoulé depuis le départ (pour l'affichage en direct). */
    fun elapsed(now: Long): Double = if (state == State.RUNNING) (now - startT) / 1000.0 else resultSeconds ?: 0.0

    fun onSpeed(t: Long, v: Double) {
        when (state) {
            State.WAITING -> {
                val ready = if (mode == Mode.ZERO_100) v < 0.5 else v < mode.from - 3
                if (ready) { state = State.ARMED; message = "Prêt ! Accélère." }
            }
            State.ARMED -> {
                if (mode == Mode.ZERO_100 && v > 0.5) {
                    // Départ au premier mouvement, interpolé entre les deux mesures.
                    startT = interpolate(lastT, lastV, t, v, 0.5)
                    state = State.RUNNING; message = "Chrono lancé…"
                } else if (mode == Mode.R80_120 && v >= mode.from) {
                    startT = interpolate(lastT, lastV, t, v, mode.from)
                    state = State.RUNNING; message = "Chrono lancé…"
                }
            }
            State.RUNNING -> {
                when {
                    v >= mode.to -> {
                        val end = interpolate(lastT, lastV, t, v, mode.to)
                        resultSeconds = (end - startT) / 1000.0
                        state = State.DONE
                        message = "%.1f s".format(java.util.Locale.FRANCE, resultSeconds)
                    }
                    v < lastV - 8 || (t - startT) > 60_000 -> {
                        state = State.CANCELLED; message = "Annulé (freinage ou trop long)."
                    }
                }
            }
            State.DONE, State.CANCELLED -> Unit
        }
        lastT = t
        lastV = v
    }

    /** Instant où la vitesse a franchi [target] entre deux mesures (interpolation linéaire). */
    private fun interpolate(t0: Long, v0: Double, t1: Long, v1: Double, target: Double): Long {
        if (t0 == 0L || v1 == v0) return t1
        val f = ((target - v0) / (v1 - v0)).coerceIn(0.0, 1.0)
        return t0 + ((t1 - t0) * f).toLong()
    }
}
