package fr.juno2.kiadiag.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.core.content.FileProvider
import android.content.Intent
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.juno2.kiadiag.obd.Dtc
import fr.juno2.kiadiag.obd.DtcKind
import fr.juno2.kiadiag.obd.EcuDtc
import fr.juno2.kiadiag.obd.EcuResult
import fr.juno2.kiadiag.obd.Vehicle
import fr.juno2.kiadiag.data.HistEntry
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: MainViewModel, onScanRequested: () -> Unit) {
    val state by vm.state.collectAsState()
    val connected = state.connection as? ConnState.Connected

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BrandMark(state.vehicle, 18.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            state.vehicle.label.substringAfter(' ', state.vehicle.label),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                        )
                    }
                },
                actions = {
                    when (val c = state.connection) {
                        is ConnState.Connected -> StatusPill(if (c.label.startsWith("Simul")) "Simulation" else "Connecté", StatusOk)
                        is ConnState.Connecting -> StatusPill("Connexion…", StatusWarn)
                        else -> StatusPill("Hors ligne", MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (connected != null) {
                        IconButton(onClick = { vm.disconnect() }) {
                            Icon(Icons.Default.Close, contentDescription = "Déconnecter")
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (connected != null) {
                NavigationBar {
                    NavigationBarItem(
                        selected = state.tab == 0, onClick = { vm.selectTab(0) },
                        icon = { Icon(Icons.Default.Home, null) }, label = { Text("Direct") },
                    )
                    NavigationBarItem(
                        selected = state.tab == 1, onClick = { vm.selectTab(1) },
                        icon = { Icon(Icons.Default.Warning, null) }, label = { Text("Codes") },
                    )
                    NavigationBarItem(
                        selected = state.tab == 2, onClick = { vm.selectTab(2) },
                        icon = { Icon(Icons.Default.Build, null) }, label = { Text("Calculateurs") },
                    )
                    NavigationBarItem(
                        selected = state.tab == 3, onClick = { vm.selectTab(3) },
                        icon = { Icon(Icons.Default.Menu, null) }, label = { Text("Plus") },
                    )
                }
            }
        },
    ) { padding ->
        ShareFileEffect(state.sharedFile, vm::consumeSharedFile)
        Column(Modifier.padding(padding).fillMaxSize()) {
            state.alert?.let { msg ->
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clickable { vm.dismissAlert() },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Spacer(Modifier.width(8.dp))
                        Text(msg, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
                        Icon(Icons.Default.Close, "Fermer", tint = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
            state.info?.let { msg ->
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clickable { vm.dismissInfo() },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(msg, Modifier.weight(1f))
                        Icon(Icons.Default.Close, "Fermer")
                    }
                }
            }
            state.chrono?.let { c ->
                ChronoDialog(c, onRestart = { vm.startChrono(c.mode) }, onClose = vm::closeChrono)
            }
            state.tripSummary?.let { t ->
                TripSummaryDialog(
                    t,
                    onShare = { vm.shareFile(t.file); vm.dismissTripSummary() },
                    onView = { vm.openTripViewer(t.file) },
                    onClose = vm::dismissTripSummary,
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
            if (connected == null) {
                var showHistory by remember { mutableStateOf(false) }
                if (showHistory) {
                    Column {
                        TextButton(onClick = { showHistory = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Retour")
                        }
                        MoreScreen(state, vm)
                    }
                } else {
                    ConnectScreen(state, vm, onScanRequested, onOpenHistory = { showHistory = true })
                }
            } else {
                when (state.tab) {
                    0 -> DashboardScreen(state, connected, vm::toggleRecording, vm::startChrono)
                    1 -> DtcScreen(state, vm)
                    2 -> EcuScreen(state, vm)
                    else -> MoreScreen(state, vm)
                }
            }
            }
        }
    }
}

/** Ouvre le menu de partage Android pour un fichier produit par l'appli (CSV, PDF...). */
@Composable
fun ShareFileEffect(file: java.io.File?, onDone: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(file) {
        val f = file ?: return@LaunchedEffect
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fichiers", f)
        val mime = when (f.extension.lowercase()) {
            "csv" -> "text/csv"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            else -> "*/*"
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, f.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(send, f.name)) }
        onDone()
    }
}

// ---------------------------------------------------------------------------
// Connexion
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VehiclePicker(selected: Vehicle, enabled: Boolean, onSelect: (Vehicle) -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BrandMark(selected, 40.dp)
        Spacer(Modifier.height(12.dp))
        Text(selected.label, style = MaterialTheme.typography.titleLarge)
        Text(selected.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Vehicle.entries.forEach { v ->
                FilterChip(
                    selected = v == selected,
                    onClick = { onSelect(v) },
                    enabled = enabled,
                    label = { Text(v.label) },
                )
            }
        }
    }
    }
}

@Composable
private fun ConnectScreen(state: UiState, vm: MainViewModel, onScanRequested: () -> Unit, onOpenHistory: () -> Unit) {
    val connecting = state.connection is ConnState.Connecting
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { VehiclePicker(state.vehicle, enabled = !connecting, onSelect = vm::selectVehicle) }
        state.lastDevice?.let { last ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { vm.connect(last) },
                        enabled = !connecting,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text("Se connecter à ${last.name}", style = MaterialTheme.typography.titleMedium) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Connexion automatique au démarrage",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Switch(checked = state.autoConnect, onCheckedChange = vm::setAutoConnect)
                    }
                }
            }
        }
        item {
            Column {
                SectionTitle(if (state.lastDevice != null) "Autre adaptateur" else "Connexion")
                Text(
                    "1. Branche l'adaptateur sur la prise OBD (sous le volant, à gauche)\n" +
                        "2. Mets le contact\n" +
                        "3. Recherche l'adaptateur et touche-le dans la liste",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        (state.connection as? ConnState.Failed)?.let { f ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(f.message, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
        if (connecting) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Connexion et initialisation…")
                }
            }
        }
        item {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onScanRequested, enabled = !state.scanning && !connecting) {
                        Icon(Icons.Default.Search, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (state.scanning) "Recherche…" else "Rechercher")
                    }
                    OutlinedButton(onClick = { vm.connect(null) }, enabled = !connecting) {
                        Icon(Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Simulation")
                    }
                }
                if (state.scanning) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        state.btMessage?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (state.devices.isEmpty() && !state.scanning) {
            item {
                Text(
                    "Adaptateur Bluetooth classique : appaire-le d'abord dans les réglages Bluetooth du téléphone " +
                        "(code souvent 1234 ou 0000). Adaptateur BLE (Vgate iCar Pro BLE…) : pas d'appairage, " +
                        "il apparaîtra dans la recherche.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (state.history.isNotEmpty() || state.trips.isNotEmpty()) {
            item(key = "history") {
                OutlinedButton(onClick = onOpenHistory, modifier = Modifier.fillMaxWidth()) {
                    Text("Historique (${state.history.size}) · Trajets (${state.trips.size})")
                }
            }
        }
        items(state.devices, key = { it.address }) { d ->
            Card(
                Modifier.fillMaxWidth().clickable(enabled = !connecting) { vm.connect(d) },
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(d.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${d.address} · ${if (d.isBle) "Bluetooth LE" else "Bluetooth classique"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Tableau de bord
// ---------------------------------------------------------------------------

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** Regroupement des valeurs du tableau de bord par thème. */
private val dashSections = listOf(
    "Températures" to listOf("Temp. liquide", "Temp. huile", "Temp. admission", "Temp. extérieure"),
    "Moteur" to listOf(
        "Moteur thermique", "Pression turbo", "Pression admission", "Charge moteur", "Papillon",
        "Avance allumage", "Débit d'air", "Correction court terme", "Correction long terme",
    ),
    "Carburant et électrique" to listOf("Conso. instantanée", "Conso. à l'arrêt", "Carburant", "Batterie", "Tension calculateur"),
)

@Composable
private fun DashboardScreen(
    state: UiState,
    c: ConnState.Connected,
    onToggleRecording: () -> Unit,
    onChrono: (fr.juno2.kiadiag.obd.Chrono.Mode) -> Unit,
) {
    KeepScreenOn()
    val byLabel = state.gauges.associateBy { it.label }
    // Trois grands cadrans : régime, vitesse, puis turbo (Kia) ou température moteur.
    val third = if (state.vehicle.hasTurbo) "Pression turbo" else "Temp. liquide"
    val inArcs = setOf("Régime", "Vitesse", third)
    var showInfo by remember { mutableStateOf(false) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val rpm = byLabel["Régime"]
                    ArcGauge("Régime", rpm?.value ?: "–", "tr/min", rpm?.raw, 0.0, 7000.0, 6000.0, Modifier.weight(1f))
                    val spd = byLabel["Vitesse"]
                    ArcGauge("Vitesse", spd?.value ?: "–", "km/h", spd?.raw, 0.0, 200.0, null, Modifier.weight(1f))
                    val t = byLabel[third]
                    if (state.vehicle.hasTurbo) {
                        ArcGauge("Turbo", t?.value ?: "–", "bar", t?.raw, -1.0, 1.8, 1.5, Modifier.weight(1f))
                    } else {
                        ArcGauge("Moteur", t?.value ?: "–", "°C", t?.raw, 40.0, 130.0, 110.0, Modifier.weight(1f))
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.recording) {
                    Button(
                        onClick = onToggleRecording,
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = StatusAlert),
                    ) { Text("■ Arrêter · ${state.recordedRows}") }
                } else {
                    OutlinedButton(onClick = onToggleRecording) { Text("● Trajet") }
                }
                OutlinedButton(onClick = { onChrono(fr.juno2.kiadiag.obd.Chrono.Mode.ZERO_100) }) { Text("⏱ 0–100") }
                OutlinedButton(onClick = { onChrono(fr.juno2.kiadiag.obd.Chrono.Mode.R80_120) }) { Text("80–120") }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { BatteryCard(state) }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showInfo = !showInfo }) { Text(if (showInfo) "Masquer infos" else "Infos véhicule") }
            }
        }
        if (showInfo) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        InfoLine("VIN", c.vin ?: "non lu")
                        InfoLine("Protocole", c.protocol.ifEmpty { "?" })
                        InfoLine("Adaptateur", "${c.label} · ${c.adapterVersion}")
                        InfoLine("Capteurs disponibles", c.supportedCount.toString())
                    }
                }
            }
        }
        if (state.gauges.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Lecture des capteurs…")
                }
            }
        }
        if (state.vehicle.isHybrid) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Hybride : moteur thermique arrêté = régime et débit d'air à 0. C'est normal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val shown = mutableSetOf<String>()
        shown += inArcs
        dashSections.forEach { (title, labels) ->
            val gauges = labels.mapNotNull { byLabel[it] }.filter { it.label !in inArcs }
            if (gauges.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle(title) }
                items(gauges, key = { it.label }) { g -> GaugeCard(g) }
                shown += gauges.map { it.label }
            }
        }
        val others = state.gauges.filter { it.label !in shown }
        if (others.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Autres") }
            items(others, key = { it.label }) { g -> GaugeCard(g) }
        }
    }
}


@Composable
private fun InfoLine(label: String, value: String) {
    Row {
        Text("$label : ", style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun GaugeCard(g: Gauge) {
    val level = if (g.warning) Level.ALERT else levelFor(g.label, g.raw)
    val colors = if (level == Level.ALERT) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    else CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    Card(Modifier.fillMaxWidth(), colors = colors) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                level.color()?.let { StatusDot(it, 8.dp) }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(g.value, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                Text(g.unit, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 5.dp))
            }
            val th = thresholdsFor(g.label)
            if (g.history.size >= 2) {
                Spacer(Modifier.height(6.dp))
                Sparkline(g.history, Modifier.fillMaxWidth().height(36.dp), level.color(), th)
            }
            th?.let { t ->
                val summary = t.summary(g.unit)
                if (summary.isNotBlank()) {
                    Text(summary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                t.normal?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f))
                }
            }
        }
    }
}

/**
 * Petite courbe des dernières valeurs (une à deux minutes), avec les seuils
 * d'attention (orange) et critiques (rouge) en pointillés.
 */
@Composable
private fun Sparkline(
    values: List<Float>,
    modifier: Modifier,
    levelColor: androidx.compose.ui.graphics.Color? = null,
    thresholds: Thresholds? = null,
) {
    val color = levelColor ?: MaterialTheme.colorScheme.primary
    val lines = thresholds?.lines().orEmpty()
    Canvas(modifier) {
        // L'échelle inclut les seuils pour qu'ils soient toujours visibles.
        val all = values.map { it.toDouble() } + lines.map { it.first }
        val min = all.min()
        val max = all.max()
        val range = (max - min).takeIf { it > 1e-6 } ?: 1.0
        fun y(v: Double) = (size.height - (v - min) / range * size.height).toFloat()
        val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
        lines.forEach { (v, lvl) ->
            drawLine(
                (lvl.color() ?: color).copy(alpha = 0.8f),
                Offset(0f, y(v)), Offset(size.width, y(v)),
                strokeWidth = 1.dp.toPx(), pathEffect = dash,
            )
        }
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val p = Offset(i * stepX, y(v.toDouble()))
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
    }
}

// ---------------------------------------------------------------------------
// Codes défaut
// ---------------------------------------------------------------------------

@Composable
private fun DtcScreen(state: UiState, vm: MainViewModel) {
    var confirmClear by remember { mutableStateOf(false) }
    val report = state.dtcReport

    LaunchedEffect(Unit) { if (state.dtcReport == null) vm.readCodes() }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::readCodes, enabled = !state.dtcBusy) {
                        Icon(Icons.Default.Refresh, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Lire")
                    }
                    FilledTonalButton(onClick = { confirmClear = true }, enabled = !state.dtcBusy && report != null) {
                        Icon(Icons.Default.Delete, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Effacer")
                    }
                    OutlinedButton(onClick = vm::generateReport, enabled = !state.dtcBusy && report != null) {
                        Icon(Icons.Default.Share, null)
                        Spacer(Modifier.width(6.dp))
                        Text("PDF")
                    }
                }
                if (state.dtcBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        state.dtcMessage?.let { msg -> item { Text(msg, color = MaterialTheme.colorScheme.primary) } }

        if (report != null) {
            item {
                val bad = report.milOn == true || report.codes.isNotEmpty()
                val color = when {
                    report.milOn == true -> StatusAlert
                    report.codes.isNotEmpty() -> StatusWarn
                    else -> StatusOk
                }
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.14f)),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (bad) Icons.Default.Warning else Icons.Default.CheckCircle, null,
                            tint = color, modifier = Modifier.size(40.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(
                                when {
                                    report.milOn == true -> "Voyant moteur allumé"
                                    report.codes.isNotEmpty() -> "${report.codes.size} code(s), voyant éteint"
                                    else -> "Aucun défaut moteur"
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val pendingMon = report.monitors?.count { !it.complete } ?: 0
                            Text(
                                "Relevé à ${report.readAt}" +
                                    (if (report.monitors != null) " · " + (if (pendingMon == 0) "prêt pour le CT" else "$pendingMon test(s) antipollution en cours") else ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (report.codes.isEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 24.dp)) {
                        Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Aucun code défaut dans le calculateur moteur.")
                    }
                }
            }
            items(report.codes, key = { it.kind.name + it.code }) { DtcCard(it, state.firstSeen[it.code]) }
            report.freeze?.let { ff -> item { FreezeFrameCard(ff) } }
            report.monitors?.let { m -> item { MonitorsCard(m) } }
            item {
                Text(
                    "Ici : codes OBD standard du calculateur moteur. " +
                        "Pour la boîte, l'ABS, les airbags, etc. : onglet Calculateurs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Effacer les codes ?") },
            text = {
                Text(
                    "Moteur arrêté, contact mis.\n\n" +
                        "L'effacement éteint le voyant moteur et remet à zéro les tests antipollution : " +
                        "il faut ensuite rouler quelques jours pour qu'ils soient à nouveau prêts " +
                        "(à éviter juste avant un contrôle technique).\n\n" +
                        "Si le défaut est toujours là, le code reviendra. Les codes permanents ne s'effacent pas."
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; vm.clearCodes() }) { Text("Effacer") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun FreezeFrameCard(ff: fr.juno2.kiadiag.obd.Elm327.FreezeFrame) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Freeze frame" + (ff.dtc?.let { " · $it" } ?: ""), fontWeight = FontWeight.SemiBold)
            Text(
                "Valeurs enregistrées par le calculateur au moment où le défaut est apparu.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            ff.values.forEach { (def, v) ->
                Row {
                    Text(def.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("%.${def.decimals}f %s".format(java.util.Locale.FRANCE, v, def.unit), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun MonitorsCard(monitors: List<fr.juno2.kiadiag.obd.ObdParser.Monitor>) {
    val incomplete = monitors.count { !it.complete }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Tests antipollution (contrôle technique)", fontWeight = FontWeight.SemiBold)
            Text(
                if (incomplete == 0) "Tous les tests sont terminés : prêt pour le contrôle."
                else "$incomplete test(s) pas encore terminé(s) : roule encore (ville + route) avant le contrôle.",
                style = MaterialTheme.typography.bodySmall,
                color = if (incomplete == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(6.dp))
            monitors.forEach { m ->
                Row {
                    Text(m.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(if (m.complete) "✓ terminé" else "… en cours", color = if (m.complete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun DtcCard(d: Dtc, firstSeen: Long? = null) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (firstSeen != null && System.currentTimeMillis() - firstSeen > 3_600_000) {
                Text(
                    "Déjà relevé le " + java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE).format(java.util.Date(firstSeen)),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(d.code, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.width(12.dp))
                AssistChip(onClick = {}, label = { Text(d.kind.label) })
            }
            Spacer(Modifier.height(4.dp))
            Text(d.description, style = MaterialTheme.typography.bodyMedium)
            if (d.kind == DtcKind.PENDING) {
                Text(
                    "Détecté une fois, pas encore confirmé : le voyant ne s'allume qu'après confirmation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Calculateurs constructeur
// ---------------------------------------------------------------------------

@Composable
private fun EcuScreen(state: UiState, vm: MainViewModel) {
    state.explorer?.let { ExplorerScreen(it, vm); return }
    var toClear by remember { mutableStateOf<EcuResult?>(null) }
    val present = state.ecuResults.filter { it.present }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::scanEcus, enabled = !state.ecuScanning) {
                        Icon(Icons.Default.Search, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Scan rapide")
                    }
                    if (state.ecuScanning) {
                        OutlinedButton(onClick = vm::stopEcuScan) { Text("Arrêter") }
                    } else {
                        OutlinedButton(onClick = vm::fullScan) { Text("Scan complet") }
                    }
                }
                if (state.ecuScanning) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    state.ecuProgress?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
        }
        if (state.ecuResults.isEmpty() && !state.ecuScanning) {
            item {
                Text(
                    "Voiture à l'arrêt, moteur coupé, contact mis.\n\n" +
                        "Scan rapide (20–40 s) : les calculateurs connus pour ${state.vehicle.label} " +
                        "(boîte, ABS, airbags, direction, combiné…).\n\n" +
                        "Scan complet (3–4 min) : toutes les adresses possibles, pour trouver aussi les " +
                        "calculateurs non répertoriés (pression des pneus, par exemple). Ensuite, « Infos / données » " +
                        "sur un calculateur pour l'identifier et explorer ses valeurs.\n\n" +
                        "Lecture seule : rien n'est modifié dans la voiture. Bloqué si la voiture roule.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        state.ecuMessage?.let { msg -> item { Text(msg, color = MaterialTheme.colorScheme.primary) } }
        items(present, key = { it.ecu.address }) { r ->
            EcuCard(r, enabled = !state.ecuScanning, onClear = { toClear = r }, onExplore = { vm.openExplorer(r.ecu) })
        }
        val absent = state.ecuResults.filter { !it.present }
        if (absent.isNotEmpty() && !state.ecuScanning) {
            item {
                Text(
                    "Sans réponse : " + absent.joinToString { "${it.ecu.name} (${it.ecu.address})" } +
                        ". Normal si la voiture n'a pas cet équipement ou utilise une autre adresse.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    toClear?.let { r ->
        val isAirbag = r.ecu.name.contains("Airbag", ignoreCase = true)
        AlertDialog(
            onDismissRequest = { toClear = null },
            title = { Text("Effacer : ${r.ecu.name} ?") },
            text = {
                Text(
                    "Moteur arrêté, contact mis.\n\n" +
                        "Effacer ne répare rien : si le défaut est toujours là, le code reviendra." +
                        if (isAirbag) "\n\nAirbags : un défaut actif ici peut empêcher un airbag de se déclencher. " +
                            "Fais vérifier le système plutôt que d'effacer sans comprendre." else ""
                )
            },
            confirmButton = { TextButton(onClick = { toClear = null; vm.clearEcu(r) }) { Text("Effacer") } },
            dismissButton = { TextButton(onClick = { toClear = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun EcuCard(r: EcuResult, enabled: Boolean, onClear: () -> Unit, onExplore: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.ecu.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Adresse ${r.ecu.address}" + (r.protocol?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (r.dtcs.isEmpty() && r.note == null) {
                    Icon(Icons.Default.CheckCircle, contentDescription = "Aucun code", tint = MaterialTheme.colorScheme.primary)
                } else if (r.dtcs.isNotEmpty()) {
                    Text("${r.dtcs.size} code(s)", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            }
            r.note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            r.dtcs.forEach { d ->
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                EcuDtcRow(d)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r.dtcs.isNotEmpty() && r.protocol != null) {
                    OutlinedButton(onClick = onClear, enabled = enabled) {
                        Icon(Icons.Default.Delete, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Effacer")
                    }
                }
                OutlinedButton(onClick = onExplore, enabled = enabled) {
                    Icon(Icons.Default.Search, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Infos / données")
                }
            }
        }
    }
}

@Composable
private fun EcuDtcRow(d: EcuDtc) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(d.code, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.width(8.dp))
            Text(
                d.statusLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (d.active) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(d.description, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ExplorerScreen(ex: ExplorerState, vm: MainViewModel) {
    var start by remember { mutableStateOf("0100") }
    var end by remember { mutableStateOf("01FF") }
    var kwp by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::closeExplorer) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
                Column {
                    Text(ex.ecu.name, fontWeight = FontWeight.SemiBold)
                    Text("Adresse ${ex.ecu.address}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Identification", fontWeight = FontWeight.SemiBold)
                    if (ex.ident.isEmpty() && !ex.running) Text("Non disponible pour ce calculateur.", style = MaterialTheme.typography.bodySmall)
                    ex.ident.forEach { (k, v) ->
                        Row {
                            Text(k, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(v, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Explorateur de données", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Interroge une plage d'identifiants et liste ceux qui répondent. Sert à trouver les données " +
                            "propres au constructeur (températures de la boîte, batterie hybride, pression des pneus…). " +
                            "Lecture seule : rien n'est modifié dans la voiture.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !kwp, onClick = { kwp = false; start = "0100"; end = "01FF" }, label = { Text("UDS (22)") })
                        FilterChip(selected = kwp, onClick = { kwp = true; start = "01"; end = "3F" }, label = { Text("KWP (21)") })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(start, { start = it.uppercase() }, Modifier.weight(1f), label = { Text("De") }, singleLine = true)
                        OutlinedTextField(end, { end = it.uppercase() }, Modifier.weight(1f), label = { Text("À") }, singleLine = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ex.running) {
                            Button(onClick = vm::stopExplore) { Text("Arrêter") }
                        } else {
                            Button(onClick = { vm.explore(start, end, kwp) }) { Text("Explorer") }
                        }
                        OutlinedButton(onClick = vm::shareExplorer, enabled = !ex.running && (ex.results.isNotEmpty() || ex.ident.isNotEmpty())) {
                            Icon(Icons.Default.Share, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Partager")
                        }
                    }
                    if (ex.running) LinearProgressIndicator(Modifier.fillMaxWidth())
                    ex.progress?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        items(ex.results) { line ->
            Text(line, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        }
    }
}

// ---------------------------------------------------------------------------
// Plus : historique, trajets, journal
// ---------------------------------------------------------------------------

@Composable
private fun MoreScreen(state: UiState, vm: MainViewModel) {
    var section by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { vm.refreshHistory() }
    state.viewTrip?.let { f ->
        TripViewer(f, onBack = vm::closeTripViewer)
        return
    }
    Column(Modifier.fillMaxSize()) {
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { FilterChip(selected = section == 0, onClick = { section = 0 }, label = { Text("Historique") }) }
            item { FilterChip(selected = section == 1, onClick = { section = 1 }, label = { Text("Trajets") }) }
            item { FilterChip(selected = section == 2, onClick = { section = 2 }, label = { Text("Batterie") }) }
            item { FilterChip(selected = section == 3, onClick = { section = 3 }, label = { Text("Journal") }) }
        }
        when (section) {
            0 -> HistoryList(state.history.filter { it.kind != "Test batterie" }, vm::deleteHistory)
            1 -> TripsList(state.trips, vm::openTripViewer, vm::shareFile, vm::deleteTrip)
            2 -> BatteryHistory(state.history.filter { it.kind == "Test batterie" }, vm::deleteHistory)
            else -> LogScreen(state.log, vm::clearLog)
        }
    }
}

@Composable
private fun HistoryList(entries: List<HistEntry>, onDelete: (HistEntry) -> Unit) {
    val fmt = remember { java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.FRANCE) }
    if (entries.isEmpty()) {
        Text(
            "Aucun diagnostic enregistré. Chaque lecture des codes ou scan des calculateurs est ajouté ici.",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(entries, key = { it.time }) { e ->
            var open by remember { mutableStateOf(false) }
            Card(Modifier.fillMaxWidth().clickable { open = !open }) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${fmt.format(java.util.Date(e.time))} · ${e.kind}", fontWeight = FontWeight.SemiBold)
                            Text(e.vehicle, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            if (e.codes.isEmpty()) "OK" else "${e.codes.size} code(s)",
                            color = if (e.codes.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (open) {
                        e.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        e.codes.forEach { c ->
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            Text("${c.code} · ${c.status} · ${c.source}", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(c.description, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { onDelete(e) }) { Text("Supprimer") }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryHistory(entries: List<HistEntry>, onDelete: (HistEntry) -> Unit) {
    val fmt = remember { java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE) }
    if (entries.isEmpty()) {
        Text(
            "Aucune mesure. Chaque démarrage (clé ou Stop & Start) est mesuré automatiquement quand l'appli est connectée.",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(
                "Repères (indicatifs) : creux au démarrage ≥ 10 V = bon, 9,6–10 V = moyen, < 9,6 V = faible. " +
                    "Stop & Start : creux ≥ 10,5 V et repos ≥ 12,2 V attendus. Une tendance à la baisse sur plusieurs semaines " +
                    "annonce une batterie en fin de vie.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(entries, key = { it.time }) { e ->
            val line = e.notes.firstOrNull().orEmpty()
            val color = when {
                line.endsWith("faible") -> StatusAlert
                line.endsWith("moyenne") -> StatusWarn
                else -> StatusOk
            }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(color)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fmt.format(java.util.Date(e.time)), style = MaterialTheme.typography.labelMedium)
                        Text(line, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onDelete(e) }) { Icon(Icons.Default.Delete, "Supprimer") }
                }
            }
        }
    }
}

@Composable
private fun TripsList(
    trips: List<java.io.File>,
    onOpen: (java.io.File) -> Unit,
    onShare: (java.io.File) -> Unit,
    onDelete: (java.io.File) -> Unit,
) {
    if (trips.isEmpty()) {
        Text(
            "Aucun trajet enregistré. Lance « Enregistrer le trajet » depuis l'onglet Direct.",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(trips, key = { it.name }) { f ->
            Card(Modifier.fillMaxWidth().clickable { onOpen(f) }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text("${f.length() / 1024} Ko · toucher pour voir les courbes", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onShare(f) }) { Icon(Icons.Default.Share, "Partager") }
                    IconButton(onClick = { onDelete(f) }) { Icon(Icons.Default.Delete, "Supprimer") }
                }
            }
        }
    }
}


// ---------------------------------------------------------------------------
// Journal
// ---------------------------------------------------------------------------

@Composable
private fun LogScreen(lines: List<String>, onClear: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.scrollToItem(lines.size - 1) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(lines.joinToString("\n"))) }) { Text("Copier") }
            OutlinedButton(onClick = onClear) { Text("Vider") }
        }
        HorizontalDivider()
        LazyColumn(state = listState, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
            items(lines) { line ->
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp)
            }
        }
    }
}
