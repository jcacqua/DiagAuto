package fr.juno2.kiadiag.data

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Rapport de diagnostic au format PDF (A4), à montrer ou envoyer au garagiste. */
class PdfReport(private val context: Context) {

    /** Une section du rapport : titre + lignes (texte, [true] = ligne en rouge). */
    data class Section(val title: String, val lines: List<Pair<String, Boolean>>)

    fun build(title: String, subtitle: List<String>, sections: List<Section>): File {
        val doc = PdfDocument()
        val pageW = 595
        val pageH = 842
        val margin = 40f
        val maxW = pageW - 2 * margin

        val titlePaint = Paint().apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val h2 = Paint().apply { textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true; color = Color.rgb(5, 20, 31) }
        val body = Paint().apply { textSize = 11f; isAntiAlias = true }
        val red = Paint(body).apply { color = Color.rgb(180, 30, 30) }
        val grey = Paint(body).apply { color = Color.DKGRAY; textSize = 10f }
        val rule = Paint().apply { color = Color.LTGRAY; strokeWidth = 1f }

        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f

        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
            y = margin + 10
            page!!.canvas.drawText("Diag Auto · page $pageNo", margin, pageH - 20f, grey)
        }

        fun ensure(h: Float) {
            if (page == null || y + h > pageH - 40) newPage()
        }

        fun wrap(text: String, paint: Paint): List<String> {
            val out = mutableListOf<String>()
            var line = ""
            for (word in text.split(' ')) {
                val test = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(test) <= maxW) line = test else {
                    if (line.isNotEmpty()) out += line
                    line = word
                }
            }
            if (line.isNotEmpty()) out += line
            return out
        }

        fun text(t: String, paint: Paint, gap: Float = 4f) {
            for (l in wrap(t, paint)) {
                ensure(paint.textSize + gap)
                y += paint.textSize
                page!!.canvas.drawText(l, margin, y, paint)
                y += gap
            }
        }

        newPage()
        text(title, titlePaint, 8f)
        subtitle.forEach { text(it, grey, 3f) }
        y += 6
        page!!.canvas.drawLine(margin, y, pageW - margin, y, rule)
        y += 8

        for (s in sections) {
            ensure(40f)
            y += 6
            text(s.title, h2, 6f)
            if (s.lines.isEmpty()) text("Rien à signaler.", body)
            s.lines.forEach { (line, alert) -> text(line, if (alert) red else body) }
        }
        y += 10
        text(
            "Rapport généré par l'appli Diag Auto via un adaptateur OBD-II. Les descriptions des codes " +
                "constructeur sont indicatives : faire confirmer le diagnostic par un professionnel.",
            grey,
        )
        page?.let { doc.finishPage(it) }

        val dir = File(context.cacheDir, "rapports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.FRANCE).format(Date())
        val f = File(dir, "diagnostic_$stamp.pdf")
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        return f
    }
}
