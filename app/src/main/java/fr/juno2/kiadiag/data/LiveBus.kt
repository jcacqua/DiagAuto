package fr.juno2.kiadiag.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Une valeur affichable ailleurs que dans l'appli (Android Auto). */
data class LiveValue(val label: String, val value: String, val unit: String, val warning: Boolean)

data class LiveSnapshot(
    val vehicle: String = "",
    val status: String = "Non connecté",
    val connected: Boolean = false,
    val values: List<LiveValue> = emptyList(),
    val engineCodes: Int? = null,
    val alert: String? = null,
    val alertTime: Long = 0L,
)

/** Pont entre la connexion OBD (dans l'appli) et l'écran Android Auto. */
object LiveBus {
    private val _snapshot = MutableStateFlow(LiveSnapshot())
    val snapshot: StateFlow<LiveSnapshot> = _snapshot.asStateFlow()

    fun publish(transform: (LiveSnapshot) -> LiveSnapshot) {
        _snapshot.value = transform(_snapshot.value)
    }
}
