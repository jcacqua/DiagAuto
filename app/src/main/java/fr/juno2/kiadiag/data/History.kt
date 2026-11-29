package fr.juno2.kiadiag.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Un code défaut tel qu'enregistré dans l'historique. */
data class HistCode(val source: String, val code: String, val status: String, val description: String)

/** Un diagnostic enregistré (lecture des codes moteur et/ou scan des calculateurs). */
data class HistEntry(
    val time: Long,
    val vehicle: String,
    val vin: String?,
    val kind: String,            // « Codes moteur » ou « Scan calculateurs »
    val milOn: Boolean?,
    val codes: List<HistCode>,
    val notes: List<String>,     // ex. tests antipollution non terminés
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("time", time); put("vehicle", vehicle); put("vin", vin ?: JSONObject.NULL); put("kind", kind)
        put("milOn", milOn ?: JSONObject.NULL)
        put("codes", JSONArray().apply {
            codes.forEach { c ->
                put(JSONObject().put("source", c.source).put("code", c.code).put("status", c.status).put("description", c.description))
            }
        })
        put("notes", JSONArray(notes))
    }

    companion object {
        fun fromJson(o: JSONObject): HistEntry {
            val codes = o.optJSONArray("codes") ?: JSONArray()
            val notes = o.optJSONArray("notes") ?: JSONArray()
            return HistEntry(
                time = o.getLong("time"),
                vehicle = o.optString("vehicle"),
                vin = if (o.isNull("vin")) null else o.optString("vin"),
                kind = o.optString("kind"),
                milOn = if (o.isNull("milOn")) null else o.optBoolean("milOn"),
                codes = (0 until codes.length()).map {
                    val c = codes.getJSONObject(it)
                    HistCode(c.optString("source"), c.optString("code"), c.optString("status"), c.optString("description"))
                },
                notes = (0 until notes.length()).map { notes.getString(it) },
            )
        }
    }
}

/** Historique local des diagnostics (fichiers JSON dans l'espace privé de l'appli). */
class History(context: Context) {
    private val dir = File(context.filesDir, "historique").apply { mkdirs() }

    fun save(entry: HistEntry) {
        File(dir, "${entry.time}.json").writeText(entry.toJson().toString(), Charsets.UTF_8)
    }

    fun list(): List<HistEntry> =
        dir.listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { f -> runCatching { HistEntry.fromJson(JSONObject(f.readText(Charsets.UTF_8))) }.getOrNull() }
            .sortedByDescending { it.time }

    fun delete(entry: HistEntry) {
        File(dir, "${entry.time}.json").delete()
    }

    /**
     * Pour chaque code, date de la première apparition dans l'historique
     * (permet de voir si un défaut est nouveau ou revient).
     */
    fun firstSeen(): Map<String, Long> {
        val out = mutableMapOf<String, Long>()
        list().sortedBy { it.time }.forEach { e -> e.codes.forEach { c -> out.putIfAbsent(c.code, e.time) } }
        return out
    }
}
