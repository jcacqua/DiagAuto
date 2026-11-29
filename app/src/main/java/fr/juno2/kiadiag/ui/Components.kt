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

/** Seuils indicatifs pour colorer les valeurs du tableau de bord. */
fun levelFor(label: String, v: Double?): Level {
    v ?: return Level.NONE
    return when (label) {
        "Temp. liquide" -> when {
            v >= 110 -> Level.ALERT
            v >= 103 -> Level.WARN
            v >= 75 -> Level.OK
            else -> Level.NONE // moteur encore froid
        }
        "Temp. huile" -> when {
            v >= 135 -> Level.ALERT
            v >= 120 -> Level.WARN
            v >= 70 -> Level.OK
            else -> Level.NONE
        }
        "Batterie" -> when {
            v < 11.8 -> Level.ALERT
            v < 12.2 -> Level.WARN
            v > 15.0 -> Level.ALERT
            else -> Level.OK
        }
        "Correction long terme", "Correction court terme" -> when {
            kotlin.math.abs(v) >= 20 -> Level.ALERT
            kotlin.math.abs(v) >= 10 -> Level.WARN
            else -> Level.OK
        }
        "Carburant" -> if (v < 10) Level.ALERT else if (v < 20) Level.WARN else Level.NONE
        else -> Level.NONE
    }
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
