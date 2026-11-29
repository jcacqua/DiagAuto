package fr.juno2.kiadiag.obd

/**
 * Canal de communication brut avec l'adaptateur ELM327
 * (Bluetooth classique, Bluetooth Low Energy ou simulateur).
 * Toutes les méthodes sont bloquantes : à appeler hors du thread UI.
 */
interface ObdTransport {
    val label: String

    /** Ouvre la connexion. Lève une IOException en cas d'échec. */
    fun open()

    fun write(data: ByteArray)

    /**
     * Renvoie les octets reçus, en attendant au plus [timeoutMs] ms.
     * Renvoie un tableau vide si rien n'est arrivé.
     */
    fun read(timeoutMs: Long): ByteArray

    fun close()
}
