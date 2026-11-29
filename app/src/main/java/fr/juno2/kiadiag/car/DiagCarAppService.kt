package fr.juno2.kiadiag.car

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import fr.juno2.kiadiag.data.LiveBus
import fr.juno2.kiadiag.data.LiveSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Point d'entrée Android Auto : affiche les valeurs en direct sur l'écran de la voiture. */
class DiagCarAppService : CarAppService() {
    // Appli personnelle (hors Play Store) : tous les hôtes Android Auto sont acceptés.
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = LiveScreen(carContext)
    }
}

class LiveScreen(carContext: CarContext) : Screen(carContext) {

    private var snapshot = LiveBus.snapshot.value
    private var lastAlertShown = 0L

    /** Ordre d'affichage : les valeurs les plus utiles en conduite d'abord. */
    private val priority = listOf(
        "Pression turbo", "Temp. liquide", "Temp. huile", "Batterie", "Conso. instantanée", "Conso. à l'arrêt",
        "Moteur thermique", "Régime", "Vitesse", "Charge moteur", "Temp. admission",
    )

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                LiveBus.snapshot.collect { s ->
                    snapshot = s
                    if (s.alert != null && s.alertTime > lastAlertShown) {
                        lastAlertShown = s.alertTime
                        CarToast.makeText(carContext, s.alert, CarToast.LENGTH_LONG).show()
                    }
                    invalidate()
                    delay(1000) // l'hôte Android Auto limite la fréquence de rafraîchissement
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val s: LiveSnapshot = snapshot
        val list = ItemList.Builder()
        if (!s.connected) {
            list.addItem(
                Row.Builder()
                    .setTitle(s.status)
                    .addText("Ouvre Diag Auto sur le téléphone et connecte l'adaptateur OBD.")
                    .build()
            )
        } else {
            val ordered = s.values.sortedBy { v -> priority.indexOf(v.label).let { if (it < 0) 99 else it } }
            ordered.take(5).forEach { v ->
                val row = Row.Builder()
                    .setTitle(v.label)
                    .addText(listOf(v.value, v.unit).filter { it.isNotEmpty() }.joinToString(" "))
                if (v.warning) {
                    row.addText(
                        androidx.car.app.model.CarText.Builder("⚠ À surveiller").build()
                    )
                }
                list.addItem(row.build())
            }
            s.engineCodes?.let { n ->
                list.addItem(
                    Row.Builder()
                        .setTitle("Codes défaut moteur")
                        .addText(if (n == 0) "Aucun (dernier relevé)" else "$n code(s) – voir le téléphone")
                        .build()
                )
            }
        }
        return ListTemplate.Builder()
            .setTitle((if (s.vehicle.isNotEmpty()) "Diag · ${s.vehicle}" else "Diag Auto") + if (s.connected) "" else " (déconnecté)")
            .setHeaderAction(Action.APP_ICON)
            .setSingleList(list.build())
            .build()
    }
}
