package fr.juno2.kiadiag.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import fr.juno2.kiadiag.MainActivity
import fr.juno2.kiadiag.R

/**
 * Service « de premier plan » : garde l'appli active (lecture OBD, alertes, enregistrement,
 * Android Auto) quand l'écran est éteint ou qu'une autre appli est au premier plan.
 * La connexion elle-même reste gérée par le ViewModel ; ce service affiche la notification
 * permanente qui empêche Android de suspendre l'appli.
 */
class ObdService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = intent?.getStringExtra(EXTRA_TEXT) ?: "Connecté"
        val n = buildNotification(this, text)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(ID, n)
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val ID = 42
        private const val CHANNEL = "connexion"
        private const val EXTRA_TEXT = "texte"

        private fun buildNotification(ctx: Context, text: String): Notification {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(CHANNEL, "Connexion OBD", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Indique que la lecture du véhicule continue en arrière-plan"
                }
            )
            val open = PendingIntent.getActivity(
                ctx, 0,
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            return NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Diag Auto")
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(open)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }

        fun start(ctx: Context, text: String) {
            runCatching {
                ContextCompat.startForegroundService(ctx, Intent(ctx, ObdService::class.java).putExtra(EXTRA_TEXT, text))
            }
        }

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, ObdService::class.java)) }
        }
    }
}
