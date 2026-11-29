package fr.juno2.kiadiag.data

import android.content.Context
import java.io.BufferedWriter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Enregistre les valeurs du tableau de bord dans un fichier CSV (séparateur « ; », lisible par Excel). */
class TripRecorder(private val context: Context) {

    private var writer: BufferedWriter? = null
    private var columns: List<String> = emptyList()
    var file: File? = null
        private set
    var rows = 0
        private set

    val isRecording get() = writer != null

    fun dir(): File = File(context.getExternalFilesDir(null) ?: context.filesDir, "trajets").apply { mkdirs() }

    fun start(vehicleLabel: String) {
        stop()
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.FRANCE).format(Date())
        val safe = vehicleLabel.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')
        val f = File(dir(), "trajet_${safe}_$stamp.csv")
        file = f
        rows = 0
        columns = emptyList()
        writer = f.bufferedWriter(Charsets.UTF_8).also { it.write("﻿") } // BOM pour Excel
    }

    /** [values] : libellé (avec unité) -> valeur. Les colonnes sont fixées par la première ligne. */
    @Synchronized
    fun write(values: Map<String, Double>) {
        val w = writer ?: return
        if (columns.isEmpty()) {
            columns = values.keys.toList()
            w.write("Heure;" + columns.joinToString(";"))
            w.newLine()
        }
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.FRANCE).format(Date())
        w.write(time + ";" + columns.joinToString(";") { c ->
            values[c]?.let { String.format(Locale.FRANCE, "%.2f", it) } ?: ""
        })
        w.newLine()
        rows++
        if (rows % 20 == 0) w.flush()
    }

    @Synchronized
    fun stop(): File? {
        val w = writer ?: return null
        runCatching { w.flush(); w.close() }
        writer = null
        return file
    }

    fun list(): List<File> = dir().listFiles { f -> f.extension == "csv" }?.sortedByDescending { it.lastModified() }.orEmpty()
}
