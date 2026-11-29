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
                    Column {
                        Text("Diag · ${state.vehicle.label}", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = when (val c = state.connection) {
                                is ConnState.Connected -> "Connecté · ${c.label}"
                                is ConnState.Connecting -> "Connexion à ${c.label}…"
                                is ConnState.Failed -> "Non connecté"
                                ConnState.Disconnected -> "Non connecté"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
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
                        icon = { Icon(Icons.AutoMirrored.Filled.List, null) }, label = { Text("Journal") },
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
            Box(Modifier.weight(1f).fillMaxWidth()) {
            if (connected == null) {
                ConnectScreen(state, vm, onScanRequested)
            } else {
                when (state.tab) {
                    0 -> DashboardScreen(state, connected, vm::toggleRecording)
                    1 -> DtcScreen(state, vm)
                    2 -> EcuScreen(state, vm)
                    else -> LogScreen(state.log, vm::clearLog)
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
    Column {
        Text("Véhicule", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Vehicle.entries.forEach { v ->
                FilterChip(
                    selected = v == selected,
                    onClick = { onSelect(v) },
                    enabled = enabled,
                    label = { Text(v.label) },
                )
            }
        }
        Text(selected.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ConnectScreen(state: UiState, vm: MainViewModel, onScanRequested: () -> Unit) {
    val connecting = state.connection is ConnState.Connecting
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { VehiclePicker(state.vehicle, enabled = !connecting, onSelect = vm::selectVehicle) }
        state.lastDevice?.let { last ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Dernier adaptateur : ${last.name}", fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Connexion auto au démarrage", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = state.autoConnect, onCheckedChange = vm::setAutoConnect)
                        }
                        Button(onClick = { vm.connect(last) }, enabled = !connecting) { Text("Se connecter") }
                    }
                }
            }
        }
        item {
            Text(
                "Branche l'adaptateur sur la prise OBD (sous le volant, côté gauche), mets le contact, " +
                    "puis choisis l'adaptateur ci-dessous.",
                style = MaterialTheme.typography.bodyMedium,
            )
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

@Composable
private fun DashboardScreen(state: UiState, c: ConnState.Connected, onToggleRecording: () -> Unit) {
    KeepScreenOn()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    InfoLine("VIN", c.vin ?: "non lu")
                    InfoLine("Protocole", c.protocol.ifEmpty { "?" })
                    InfoLine("Adaptateur", c.adapterVersion)
                    InfoLine("Batterie (prise OBD)", state.batteryVoltage ?: "…")
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.recording) {
                    Button(
                        onClick = onToggleRecording,
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) { Text("■ Arrêter et partager") }
                    Spacer(Modifier.width(12.dp))
                    Text("${state.recordedRows} mesures", style = MaterialTheme.typography.bodySmall)
                } else {
                    OutlinedButton(onClick = onToggleRecording) { Text("● Enregistrer le trajet (CSV)") }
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
                    "Hybride : quand le moteur thermique est arrêté, régime et débit d'air tombent à 0 " +
                        "et certains capteurs ne répondent plus. C'est normal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(state.gauges, key = { it.label }) { g -> GaugeCard(g) }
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
    val colors = if (g.warning) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    else CardDefaults.cardColors()
    Card(Modifier.fillMaxWidth(), colors = colors) {
        Column(Modifier.padding(14.dp)) {
            Text(g.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(g.value, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                Text(g.unit, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 5.dp))
            }
            if (g.history.size >= 2) {
                Spacer(Modifier.height(6.dp))
                Sparkline(g.history, Modifier.fillMaxWidth().height(34.dp))
            }
        }
    }
}

/** Petite courbe des dernières valeurs (environ une à deux minutes). */
@Composable
private fun Sparkline(values: List<Float>, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val min = values.min()
        val max = values.max()
        val range = (max - min).takeIf { it > 1e-6f } ?: 1f
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val p = Offset(i * stepX, size.height - (v - min) / range * size.height)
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
                }
                if (state.dtcBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        state.dtcMessage?.let { msg -> item { Text(msg, color = MaterialTheme.colorScheme.primary) } }

        if (report != null) {
            item {
                val milText = when (report.milOn) {
                    true -> "Voyant moteur ALLUMÉ"
                    false -> "Voyant moteur éteint"
                    null -> "État du voyant inconnu"
                }
                Text(
                    "$milText · lu à ${report.readAt}",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (report.milOn == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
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
            items(report.codes, key = { it.kind.name + it.code }) { DtcCard(it) }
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
private fun DtcCard(d: Dtc) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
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
    var toClear by remember { mutableStateOf<EcuResult?>(null) }
    val present = state.ecuResults.filter { it.present }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Button(onClick = vm::scanEcus, enabled = !state.ecuScanning) {
                    Icon(Icons.Default.Search, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.ecuResults.isEmpty()) "Scanner tous les calculateurs" else "Relancer le scan")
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
                    "Contact mis, moteur arrêté de préférence. Le scan interroge un par un les calculateurs " +
                        "connus pour ${state.vehicle.label} (boîte, ABS, airbags, direction, combiné…) : " +
                        "compter 20 à 40 secondes.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        state.ecuMessage?.let { msg -> item { Text(msg, color = MaterialTheme.colorScheme.primary) } }
        items(present, key = { it.ecu.address }) { r -> EcuCard(r, enabled = !state.ecuScanning, onClear = { toClear = r }) }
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
private fun EcuCard(r: EcuResult, enabled: Boolean, onClear: () -> Unit) {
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
            if (r.dtcs.isNotEmpty() && r.protocol != null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onClear, enabled = enabled) {
                    Icon(Icons.Default.Delete, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Effacer les codes")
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
