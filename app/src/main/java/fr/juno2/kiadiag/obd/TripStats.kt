package fr.juno2.kiadiag.obd

import kotlin.math.max

/** Statistiques d'un trajet, calculées au fil des mesures. Pur Kotlin. */
class TripStats {
    private var startTime = 0L
    private var lastTime = 0L
    private var lastSpeed: Double? = null
    var distanceKm = 0.0; private set
    var fuelLitres = 0.0; private set
    var maxSpeed = 0.0; private set
    var maxRpm = 0.0; private set
    var maxCoolant: Double? = null; private set
    var harshAccel = 0; private set
    var harshBrake = 0; private set
    private var movingMs = 0L
    private var ecoMs = 0L
    private var hasFuel = false

    /** [fuelLph] : débit de carburant estimé en L/h (null si inconnu). */
    fun add(t: Long, speed: Double?, rpm: Double?, load: Double?, fuelLph: Double?, coolant: Double?) {
        if (startTime == 0L) { startTime = t; lastTime = t }
        val dt = (t - lastTime).coerceIn(0, 5000) // trou de plus de 5 s : ignoré
        lastTime = t
        val hours = dt / 3_600_000.0
        speed?.let { s ->
            distanceKm += s * hours
            maxSpeed = max(maxSpeed, s)
            lastSpeed?.let { prev ->
                if (dt in 200..3000) {
                    val accel = (s - prev) / 3.6 / (dt / 1000.0) // m/s²
                    if (accel > 3.0) harshAccel++
                    if (accel < -3.5) harshBrake++
                }
            }
            if (s > 3) {
                movingMs += dt
                val eco = (rpm == null || rpm < 3000) && (load == null || load < 70)
                if (eco) ecoMs += dt
            }
            lastSpeed = s
        }
        rpm?.let { maxRpm = max(maxRpm, it) }
        coolant?.let { maxCoolant = max(maxCoolant ?: it, it) }
        fuelLph?.let { fuelLitres += it * hours; hasFuel = true }
    }

    val durationSeconds get() = ((lastTime - startTime) / 1000).toInt()
    val avgSpeed get() = if (durationSeconds > 0) distanceKm / (durationSeconds / 3600.0) else 0.0
    val avgConsumption: Double? get() = if (hasFuel && distanceKm > 0.5) fuelLitres * 100 / distanceKm else null

    /** Score d'éco-conduite sur 100 : part du temps « souple », moins les à-coups. */
    val ecoScore: Int
        get() {
            if (movingMs < 10_000) return 100
            val base = 100.0 * ecoMs / movingMs
            return (base - 3 * harshAccel - 3 * harshBrake).coerceIn(0.0, 100.0).toInt()
        }
}
