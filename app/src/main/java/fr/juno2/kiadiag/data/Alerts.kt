package fr.juno2.kiadiag.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import fr.juno2.kiadiag.MainActivity
import fr.juno2.kiadiag.R

/** Notifications d'alerte (surchauffe, batterie faible, nouveau code défaut). */
class Alerts(private val context: Context) {

    private val channelId = "alertes"
    private val lastSent = mutableMapOf<String, Long>()

    init {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(channelId, "Alertes véhicule", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Surchauffe, batterie faible, nouveau code défaut"
            }
        )
    }

    /**
     * Envoie l'alerte [key] si elle n'a pas été envoyée depuis [cooldownMs].
     * Renvoie true si elle a été émise (à afficher aussi dans l'appli).
     */
    fun notify(key: String, title: String, text: String, cooldownMs: Long = 5 * 60_000): Boolean {
        val now = System.currentTimeMillis()
        if (now - (lastSent[key] ?: 0L) < cooldownMs) return false
        lastSent[key] = now

        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) {
            val intent = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(intent)
                .setAutoCancel(true)
                .build()
            context.getSystemService(NotificationManager::class.java)?.notify(key.hashCode(), n)
        }
        return true
    }
}
