package fr.juno2.kiadiag.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.juno2.kiadiag.R
import fr.juno2.kiadiag.obd.Vehicle

// ---------------------------------------------------------------------------
// Marque du véhicule
// ---------------------------------------------------------------------------

/** Logo (Kia) ou nom de marque stylisé, teinté selon le thème. */
@Composable
fun BrandMark(vehicle: Vehicle, height: Dp, tint: Color = MaterialTheme.colorScheme.onSurface) {
    when (vehicle) {
        Vehicle.KIA_XCEED -> Image(
            painter = painterResource(R.drawable.logo_kia),
            contentDescription = "Kia",
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.height(height).aspectRatio(600f / 140f),
        )
        Vehicle.TOYOTA_YARIS_CROSS -> Text(
            "TOYOTA",
            color = tint,
            fontWeight = FontWeight.Black,
            fontSize = (height.value * 0.85f).sp,
            letterSpacing = 2.sp,
        )
        Vehicle.GENERIC -> Icon(Icons.Default.Build, null, tint = tint, modifier = Modifier.size(height))
    }
}

// ---------------------------------------------------------------------------
// États (vert / orange / rouge)
// ---------------------------------------------------------------------------

enum class Level { NONE, OK, WARN, ALERT }

fun Level.color(): Color? = when (this) {
    Level.OK -> StatusOk
    Level.WARN -> StatusWarn
    Level.ALERT -> StatusAlert
    Level.NONE -> null
}

/**
 * Seuils d'une valeur : orange (attention) et rouge (critique), vers le haut et/ou vers le bas.
 * [normal] : plage normale affichée sous la courbe. [indicative] : seuil estimé, à confirmer.
 */
data class Thresholds(
    val warnHigh: Double? = null,
    val alertHigh: Double? = null,
    val warnLow: Double? = null,
    val alertLow: Double? = null,
    val normal: String? = null,
    val indicative: Boolean = false,
) {
    fun level(v: Double): Level = when {
        alertHigh != null && v >= alertHigh -> Level.ALERT
        alertLow != null && v <= alertLow -> Level.ALERT
        warnHigh != null && v >= warnHigh -> Level.WARN
        warnLow != null && v <= warnLow -> Level.WARN
        else -> Level.OK
    }

    /** Toutes les limites, pour les tracer sur la courbe. */
    fun lines(): List<Pair<Double, Level>> = listOfNotNull(
        warnHigh?.let { it to Level.WARN }, alertHigh?.let { it to Level.ALERT },
        warnLow?.let { it to Level.WARN }, alertLow?.let { it to Level.ALERT },
    )
}

private fun n(v: Double): String =
    if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.FRANCE, "%.1f", v)

/** Texte court des seuils, ex. « Attention ≥ 103 · Critique ≥ 110 °C ». */
fun Thresholds.summary(unit: String): String {
    val parts = mutableListOf<String>()
    val warn = listOfNotNull(warnLow?.let { "≤ ${n(it)}" }, warnHigh?.let { "≥ ${n(it)}" })
    val alert = listOfNotNull(alertLow?.let { "≤ ${n(it)}" }, alertHigh?.let { "≥ ${n(it)}" })
    if (warn.isNotEmpty()) parts += "Attention " + warn.joinToString(" ou ")
    if (alert.isNotEmpty()) parts += "Critique " + alert.joinToString(" ou ")
    return parts.joinToString(" · ") + (if (parts.isNotEmpty()) " $unit" else "") + if (indicative) " (indicatif)" else ""
}

/** Seuils par valeur (moteur essence ; valeurs usuelles, à adapter si besoin). */
fun thresholdsFor(label: String, vehicle: Vehicle? = null): Thresholds? = when (label) {
    "Temp. liquide" -> Thresholds(warnHigh = 103.0, alertHigh = 110.0, normal = "Normal : 85–100 °C moteur chaud")
    "Temp. huile" -> Thresholds(warnHigh = 120.0, alertHigh = 135.0, normal = "Normal : 90–115 °C moteur chaud")
    "Temp. admission" -> Thresholds(warnHigh = 60.0, alertHigh = 75.0, normal = "Normal : température extérieure + 5 à 30 °C")
    "Temp. extérieure" -> Thresholds(warnLow = 3.0, normal = "Risque de verglas sous 3 °C")
    "Batterie", "Tension calculateur" -> Thresholds(
        warnLow = 12.2, alertLow = 11.8, warnHigh = 14.9, alertHigh = 15.3,
        normal = "Normal : 12,4–12,8 V moteur arrêté · 13,5–14,8 V en marche",
    )
    "Pression turbo" -> Thresholds(
        warnHigh = 1.3, alertHigh = 1.5, indicative = true,
        normal = "Normal : ≈ 0 au ralenti, jusqu'à ~1,2 bar en pleine charge",
    )
    "Régime" -> Thresholds(warnHigh = 5500.0, alertHigh = 6000.0, normal = "Ralenti : 650–900 tr/min moteur chaud")
    "Correction court terme" -> Thresholds(
        warnHigh = 10.0, alertHigh = 20.0, warnLow = -10.0, alertLow = -20.0,
        normal = "Normal : entre −10 et +10 % (oscille en permanence)",
    )
    "Correction long terme" -> Thresholds(
        warnHigh = 10.0, alertHigh = 20.0, warnLow = -10.0, alertLow = -20.0,
        normal = "Normal : entre −10 et +10 % · positif = mélange pauvre",
    )
    "Carburant" -> Thresholds(warnLow = 20.0, alertLow = 10.0)
    "Charge moteur" -> Thresholds(normal = "Ralenti : 15–35 %")
    "Avance allumage" -> Thresholds(warnLow = -5.0, normal = "Négative en charge = le moteur retarde (cliquetis ?)", indicative = true)
    else -> null
}

/** Couleur d'état d'une valeur selon ses seuils. */
fun levelFor(label: String, v: Double?): Level {
    v ?: return Level.NONE
    val t = thresholdsFor(label) ?: return Level.NONE
    if (t.lines().isEmpty()) return Level.NONE
    // Moteur encore froid : pas d'alerte « basse » sur les températures.
    return t.level(v)
}

@Composable
fun StatusDot(color: Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

/** Pastille d'état de connexion. */
@Composable
fun StatusPill(text: String, color: Color) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(color, 8.dp)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier.padding(top = 8.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = 1.5.sp,
    )
}

// ---------------------------------------------------------------------------
// Cadran circulaire
// ---------------------------------------------------------------------------

/**
 * Cadran en arc de 240° : [value] entre [min] et [max], zone rouge à partir de [redFrom].
 */
@Composable
fun ArcGauge(
    label: String,
    display: String,
    unit: String,
    value: Double?,
    min: Double,
    max: Double,
    redFrom: Double? = null,
    modifier: Modifier = Modifier,
) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val accent = MaterialTheme.colorScheme.primary
    val frac = value?.let { ((it - min) / (max - min)).coerceIn(0.0, 1.0).toFloat() } ?: 0f
    val inRed = redFrom != null && value != null && value >= redFrom
    val barColor = if (inRed) StatusAlert else accent
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSizeCompat()) {
            val stroke = size.minDimension * 0.085f
            val inset = stroke / 2 + 2
            val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
            val topLeft = Offset(inset, inset)
            drawArc(track, 150f, 240f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            redFrom?.let {
                val start = (((it - min) / (max - min)).coerceIn(0.0, 1.0) * 240).toFloat()
                drawArc(StatusAlert.copy(alpha = 0.35f), 150f + start, 240f - start, false, topLeft, arcSize, style = Stroke(stroke))
            }
            if (frac > 0f) {
                drawArc(barColor, 150f, 240f * frac, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                display,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = if (inRed) StatusAlert else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** Équivalent de matchParentSize() utilisable hors du scope BoxScope explicite. */
private fun Modifier.matchParentSizeCompat(): Modifier = this.then(Modifier.fillMaxWidth().aspectRatio(1f))
