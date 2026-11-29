package fr.juno2.kiadiag.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.juno2.kiadiag.obd.BatteryMonitor
import fr.juno2.kiadiag.obd.Chrono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private fun f1(v: Double) = "%.1f".format(Locale.FRANCE, v)

fun BatteryMonitor.Health.color() = when (this) {
    BatteryMonitor.Health.GOOD -> StatusOk
    BatteryMonitor.Health.FAIR -> StatusWarn
    BatteryMonitor.Health.WEAK -> StatusAlert
}

// ---------------------------------------------------------------------------
// Carte batterie (tableau de bord)
// ---------------------------------------------------------------------------

@Composable
fun BatteryCard(state: UiState) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Batterie 12 V", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                state.batteryVoltage?.let { Text(it, fontWeight = FontWeight.Bold) }
            }
            when {
                state.vehicle.isHybrid -> Text(
                    "Hybride : le moteur est relancé par le moteur électrique, la batterie 12 V ne sert pas au démarrage. " +
                        "Seule la tension au repos est surveillée.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.engineStopped -> Text(
                    "Moteur arrêté : mesure en cours, le prochain démarrage (clé ou Stop & Start) sera analysé.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                )
                else -> {
                    val ev = state.lastCrank
                    if (ev == null) {
                        Text(
                            "Pour tester : coupe le moteur (contact mis) puis redémarre. Les redémarrages du Stop & Start sont aussi mesurés.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusDot(ev.health.color())
                            Spacer(Modifier.width(8.dp))
                            Text("${ev.kind.label} : batterie ${ev.health.label.lowercase()}", fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            "Creux ${f1(ev.minV)} V · repos ${ev.restingV?.let { f1(it) } ?: "?"} V · charge ${ev.chargeV?.let { f1(it) } ?: "?"} V" +
                                (if (ev.kind == BatteryMonitor.Kind.STOP_START) " · arrêt ${ev.stopSeconds} s" else ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Chrono
// ---------------------------------------------------------------------------

@Composable
fun ChronoDialog(c: ChronoUi, onRestart: () -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(Modifier.fillMaxWidth().padding(16.dp)) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(c.mode.label, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(16.dp))
                val color = when (c.state) {
                    Chrono.State.DONE -> StatusOk
                    Chrono.State.CANCELLED -> StatusAlert
                    Chrono.State.RUNNING -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Text("%.2f s".format(Locale.FRANCE, c.seconds), fontSize = 64.sp, fontWeight = FontWeight.Bold, color = color, fontFamily = FontFamily.Monospace)
                Text("${c.speed?.toInt() ?: "–"} km/h", fontSize = 28.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Text(c.message, style = MaterialTheme.typography.bodyLarge)
                c.best?.let { Text("Record : ${"%.2f".format(Locale.FRANCE, it)} s", style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(16.dp))
                Text(
                    "À faire uniquement sur circuit ou route dégagée, en respectant les limitations. " +
                        "Ne regarde pas l'écran pendant l'accélération. Précision ≈ 0,2 s (lecture OBD).",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (c.state == Chrono.State.DONE || c.state == Chrono.State.CANCELLED) {
                        Button(onClick = onRestart) { Text("Recommencer") }
                    }
                    OutlinedButton(onClick = onClose) { Text("Fermer") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Bilan de trajet
// ---------------------------------------------------------------------------

@Composable
fun TripSummaryDialog(t: TripSummary, onShare: () -> Unit, onView: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Bilan du trajet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val scoreColor = when {
                    t.ecoScore >= 75 -> StatusOk
                    t.ecoScore >= 50 -> StatusWarn
                    else -> StatusAlert
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${t.ecoScore}", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = scoreColor)
                    Text(" /100 éco-conduite", modifier = Modifier.padding(bottom = 8.dp))
                }
                StatRow("Distance", "${f1(t.distanceKm)} km")
                StatRow("Durée", "${t.durationS / 60} min ${t.durationS % 60} s")
                StatRow("Vitesse moyenne / max", "${t.avgSpeed.toInt()} / ${t.maxSpeed.toInt()} km/h")
                t.avgConsumption?.let { StatRow("Consommation estimée", "${f1(it)} L/100 km") }
                if (t.fuelLitres > 0) StatRow("Carburant estimé", "%.2f L".format(Locale.FRANCE, t.fuelLitres))
                StatRow("Régime max", "${t.maxRpm.toInt()} tr/min")
                t.maxCoolant?.let { StatRow("Liquide max", "${it.toInt()} °C") }
                StatRow("Accélérations brusques", "${t.harshAccel}")
                StatRow("Freinages brusques", "${t.harshBrake}")
                Text(
                    "Consommation estimée à partir du débit d'air : écart possible de ±10 % avec l'ordinateur de bord.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onView) { Text("Courbes") } },
        dismissButton = {
            Row {
                TextButton(onClick = onShare) { Text("Partager CSV") }
                TextButton(onClick = onClose) { Text("Fermer") }
            }
        },
    )
}

@Composable
private fun StatRow(label: String, value: String) {
    Row {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

// ---------------------------------------------------------------------------
// Visionneuse de trajet (CSV)
// ---------------------------------------------------------------------------

private data class TripData(val columns: List<String>, val series: List<List<Double?>>)

private fun parseTrip(f: File): TripData? = runCatching {
    val lines = f.readLines(Charsets.UTF_8).map { it.removePrefix("﻿") }.filter { it.isNotBlank() }
    if (lines.size < 2) return null
    val header = lines.first().split(';').drop(1)
    val rows = lines.drop(1).map { l -> l.split(';').drop(1).map { it.replace(',', '.').toDoubleOrNull() } }
    TripData(header, header.indices.map { i -> rows.map { it.getOrNull(i) } })
}.getOrNull()

@Composable
fun TripViewer(file: File, onBack: () -> Unit) {
    var data by remember(file) { mutableStateOf<TripData?>(null) }
    var selected by remember(file) { mutableStateOf(0) }
    LaunchedEffect(file) { data = withContext(Dispatchers.IO) { parseTrip(file) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                Spacer(Modifier.width(6.dp))
                Text("Retour")
            }
            Text(file.nameWithoutExtension, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        val d = data
        if (d == null) {
            Text("Lecture du fichier…", Modifier.padding(16.dp))
            return@Column
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(d.columns.indices.toList()) { i ->
                FilterChip(selected = i == selected, onClick = { selected = i }, label = { Text(d.columns[i], maxLines = 1) })
            }
        }
        val values = d.series.getOrNull(selected).orEmpty().filterNotNull()
        if (values.size < 2) {
            Text("Pas assez de mesures pour cette valeur.", Modifier.padding(16.dp))
            return@Column
        }
        val min = values.min()
        val max = values.max()
        val avg = values.average()
        Card(Modifier.fillMaxWidth().padding(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(12.dp)) {
                Text(d.columns[selected], style = MaterialTheme.typography.titleSmall)
                Text("min ${f1(min)} · moyenne ${f1(avg)} · max ${f1(max)} · ${values.size} mesures", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                val label = d.columns[selected].substringBefore(" (")
                TripChart(values, thresholdsFor(label), Modifier.fillMaxWidth().height(240.dp))
            }
        }
    }
}

@Composable
private fun TripChart(values: List<Double>, th: Thresholds?, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    // Réduction à ~600 points pour l'affichage (moyenne par paquet).
    val pts = if (values.size <= 600) values else values.chunked(values.size / 600 + 1).map { it.average() }
    val lines = th?.lines().orEmpty()
    Canvas(modifier) {
        val all = pts + lines.map { it.first }
        val lo = all.min()
        val hi = all.max()
        val range = (hi - lo).takeIf { it > 1e-6 } ?: 1.0
        fun y(v: Double) = (size.height - (v - lo) / range * size.height).toFloat()
        for (k in 0..4) {
            val yy = size.height * k / 4f
            drawLine(grid, Offset(0f, yy), Offset(size.width, yy), strokeWidth = 1f)
        }
        val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
        lines.forEach { (v, lvl) ->
            drawLine((lvl.color() ?: color), Offset(0f, y(v)), Offset(size.width, y(v)), strokeWidth = 2f, pathEffect = dash)
        }
        val step = size.width / (pts.size - 1)
        val path = Path()
        pts.forEachIndexed { i, v -> if (i == 0) path.moveTo(0f, y(v)) else path.lineTo(i * step, y(v)) }
        drawPath(path, color, style = Stroke(width = 2.5f))
    }
}
