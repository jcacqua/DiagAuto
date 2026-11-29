package fr.juno2.kiadiag.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.juno2.kiadiag.bt.BleTransport
import fr.juno2.kiadiag.bt.ClassicBtTransport
import fr.juno2.kiadiag.data.Alerts
import fr.juno2.kiadiag.data.HistCode
import fr.juno2.kiadiag.data.LiveBus
import fr.juno2.kiadiag.data.ObdService
import fr.juno2.kiadiag.obd.BatteryMonitor
import fr.juno2.kiadiag.obd.Chrono
import fr.juno2.kiadiag.obd.TripStats
import fr.juno2.kiadiag.data.LiveValue
import fr.juno2.kiadiag.data.HistEntry
import fr.juno2.kiadiag.data.History
import fr.juno2.kiadiag.data.PdfReport
import fr.juno2.kiadiag.obd.EcuDef
import fr.juno2.kiadiag.data.TripRecorder
import fr.juno2.kiadiag.obd.Dtc
import fr.juno2.kiadiag.obd.DtcKind
import fr.juno2.kiadiag.obd.EcuResult
import fr.juno2.kiadiag.obd.Ecus
import fr.juno2.kiadiag.obd.Elm327
import fr.juno2.kiadiag.obd.ObdParser
import fr.juno2.kiadiag.obd.ObdTransport
import fr.juno2.kiadiag.obd.Pids
import fr.juno2.kiadiag.obd.SimulatedTransport
import fr.juno2.kiadiag.obd.Vehicle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DeviceItem(val name: String, val address: String, val isBle: Boolean) {
    fun encode() = "$name|$address|$isBle"

    companion object {
        fun decode(s: String?): DeviceItem? {
            val p = s?.split('|') ?: return null
            if (p.size != 3) return null
            return DeviceItem(p[0], p[1], p[2].toBoolean())
        }
    }
}

sealed interface ConnState {
    data object Disconnected : ConnState
    data class Connecting(val label: String) : ConnState
    data class Connected(
        val label: String,
        val adapterVersion: String,
        val protocol: String,
        val vin: String?,
        val supportedCount: Int,
    ) : ConnState
    data class Failed(val message: String) : ConnState
}

/** Une valeur du tableau de bord, avec son historique récent pour la courbe. */
data class Gauge(
    val label: String,
    val value: String,
    val unit: String,
    val history: List<Float> = emptyList(),
    val warning: Boolean = false,
    val raw: Double? = null,
)

data class DtcReport(
    val milOn: Boolean?,
    val storedCount: Int?,
    val codes: List<Dtc>,
    val readAt: String,
    val monitors: List<ObdParser.Monitor>? = null,
    val freeze: Elm327.FreezeFrame? = null,
)

/** Explorateur de données d'un calculateur (pour trouver les valeurs constructeur). */
data class ExplorerState(
    val ecu: EcuDef,
    val ident: List<Pair<String, String>> = emptyList(),
    val running: Boolean = false,
    val progress: String? = null,
    val results: List<String> = emptyList(),
)

/** Résumé d'un trajet enregistré. */
data class TripSummary(
    val file: File,
    val distanceKm: Double,
    val durationS: Int,
    val avgSpeed: Double,
    val maxSpeed: Double,
    val avgConsumption: Double?,
    val fuelLitres: Double,
    val maxRpm: Double,
    val maxCoolant: Double?,
    val harshAccel: Int,
    val harshBrake: Int,
    val ecoScore: Int,
)

data class ChronoUi(
    val mode: Chrono.Mode,
    val state: Chrono.State,
    val message: String,
    val seconds: Double,
    val speed: Double?,
    val best: Double?,
)

data class UiState(
    val vehicle: Vehicle = Vehicle.KIA_XCEED,
    val connection: ConnState = ConnState.Disconnected,
    val devices: List<DeviceItem> = emptyList(),
    val lastDevice: DeviceItem? = null,
    val autoConnect: Boolean = true,
    val scanning: Boolean = false,
    val btMessage: String? = null,
    val tab: Int = 0,
    val gauges: List<Gauge> = emptyList(),
    val batteryVoltage: String? = null,
    val alert: String? = null,
    val recording: Boolean = false,
    val recordedRows: Int = 0,
    val sharedFile: File? = null,
    val dtcBusy: Boolean = false,
    val dtcReport: DtcReport? = null,
    val dtcMessage: String? = null,
    val log: List<String> = emptyList(),
    val ecuScanning: Boolean = false,
    val ecuProgress: String? = null,
    val ecuResults: List<EcuResult> = emptyList(),
    val ecuMessage: String? = null,
    val explorer: ExplorerState? = null,
    val history: List<HistEntry> = emptyList(),
    val firstSeen: Map<String, Long> = emptyMap(),
    val trips: List<File> = emptyList(),
    val info: String? = null,
    val lastCrank: BatteryMonitor.CrankEvent? = null,
    val engineStopped: Boolean = false,
    val tripSummary: TripSummary? = null,
    val chrono: ChronoUi? = null,
    val viewTrip: File? = null,
)

@SuppressLint("MissingPermission")
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("diag", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        UiState(
            vehicle = Vehicle.fromName(prefs.getString("vehicle", null)),
            lastDevice = DeviceItem.decode(prefs.getString("lastDevice", null)),
            autoConnect = prefs.getBoolean("autoConnect", true),
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val btAdapter = app.getSystemService(BluetoothManager::class.java)?.adapter
    private val alerts = Alerts(app)
    private val recorder = TripRecorder(app)
    private val historyStore = History(app)
    private var isSimulation = false

    private var transport: ObdTransport? = null
    private var elm: Elm327? = null
    private var currentDevice: DeviceItem? = null
    private var supported: Set<Int> = emptySet()
    private var pollJob: Job? = null
    private var connectJob: Job? = null
    private var ecuJob: Job? = null
    private var userDisconnected = false

    private val history = mutableMapOf<String, ArrayDeque<Float>>()
    private var battery = BatteryMonitor()
    private var tripStats: TripStats? = null
    private var chrono: Chrono? = null
    private var lastMilCount: Int? = null

    private val logLines = ArrayDeque<String>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.FRANCE)

    init {
        refreshHistory()
        tryAutoConnect()
        // Recopie l'état utile vers Android Auto.
        viewModelScope.launch {
            var lastAlert: String? = null
            state.collect { s ->
                val newAlert = s.alert != null && s.alert != lastAlert
                lastAlert = s.alert
                LiveBus.publish { live ->
                    live.copy(
                        vehicle = s.vehicle.label,
                        connected = s.connection is ConnState.Connected,
                        status = when (val c = s.connection) {
                            is ConnState.Connected -> "Connecté · ${c.label}"
                            is ConnState.Connecting -> "Connexion à ${c.label}…"
                            is ConnState.Failed -> c.message
                            ConnState.Disconnected -> "Non connecté"
                        },
                        values = s.gauges.map { LiveValue(it.label, it.value, it.unit, it.warning) },
                        engineCodes = s.dtcReport?.codes?.size,
                        alert = s.alert,
                        alertTime = if (newAlert) System.currentTimeMillis() else live.alertTime,
                    )
                }
            }
        }
    }

    private fun log(line: String) {
        val snapshot = synchronized(logLines) {
            logLines.addLast("${timeFmt.format(Date())}  $line")
            while (logLines.size > 400) logLines.removeFirst()
            logLines.toList()
        }
        _state.update { it.copy(log = snapshot) }
    }

    fun clearLog() {
        synchronized(logLines) { logLines.clear() }
        _state.update { it.copy(log = emptyList()) }
    }

    // ---- Réglages ----------------------------------------------------------

    fun selectVehicle(v: Vehicle) {
        prefs.edit().putString("vehicle", v.name).apply()
        _state.update { it.copy(vehicle = v) }
    }

    fun setAutoConnect(on: Boolean) {
        prefs.edit().putBoolean("autoConnect", on).apply()
        _state.update { it.copy(autoConnect = on) }
    }

    fun dismissAlert() = _state.update { it.copy(alert = null) }
    fun dismissInfo() = _state.update { it.copy(info = null) }
    fun dismissTripSummary() = _state.update { it.copy(tripSummary = null) }
    fun openTripViewer(f: File) = _state.update { it.copy(viewTrip = f, tripSummary = null, tab = 3) }
    fun closeTripViewer() = _state.update { it.copy(viewTrip = null) }

    // ---- Appareils Bluetooth ---------------------------------------------

    fun isBluetoothEnabled() = btAdapter?.isEnabled == true

    private fun hasBtPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_CONNECT else Manifest.permission.BLUETOOTH
        return ContextCompat.checkSelfPermission(getApplication(), perm) == PackageManager.PERMISSION_GRANTED
    }

    /** Au lancement : reconnexion automatique au dernier adaptateur utilisé. */
    fun tryAutoConnect() {
        val s = _state.value
        val last = s.lastDevice ?: return
        if (!s.autoConnect || s.connection is ConnState.Connected || s.connection is ConnState.Connecting) return
        if (!hasBtPermission() || !isBluetoothEnabled()) return
        log("Reconnexion automatique à ${last.name}")
        connect(last)
    }

    fun scanDevices() {
        val adapter = btAdapter
        if (adapter == null) {
            _state.update { it.copy(btMessage = "Ce téléphone n'a pas de Bluetooth.") }
            return
        }
        if (!adapter.isEnabled) {
            _state.update { it.copy(btMessage = "Active le Bluetooth puis relance la recherche.") }
            return
        }
        val found = linkedMapOf<String, DeviceItem>()
        try {
            adapter.bondedDevices.orEmpty().forEach { d ->
                val ble = d.type == BluetoothDevice.DEVICE_TYPE_LE
                found[d.address] = DeviceItem(d.name ?: d.address, d.address, ble)
            }
        } catch (e: SecurityException) {
            _state.update { it.copy(btMessage = "Autorisation Bluetooth refusée.") }
            return
        }
        _state.update { it.copy(devices = sortDevices(found.values), scanning = true, btMessage = null) }

        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            _state.update { it.copy(scanning = false) }
            return
        }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val d = result.device
                val name = result.scanRecord?.deviceName ?: d.name ?: return
                if (found.containsKey(d.address)) return
                found[d.address] = DeviceItem(name, d.address, true)
                _state.update { it.copy(devices = sortDevices(found.values)) }
            }
        }
        viewModelScope.launch {
            try {
                scanner.startScan(cb)
                delay(10_000)
            } catch (e: SecurityException) {
                _state.update { it.copy(btMessage = "Autorisation de recherche refusée.") }
            } finally {
                runCatching { scanner.stopScan(cb) }
                _state.update { it.copy(scanning = false) }
            }
        }
    }

    private val obdHints = listOf("obd", "elm", "vgate", "icar", "vlink", "obdlink", "v-link", "konnwei", "carista")

    private fun sortDevices(list: Collection<DeviceItem>) =
        list.sortedBy { d -> if (obdHints.any { d.name.lowercase().contains(it) }) 0 else 1 }

    // ---- Connexion --------------------------------------------------------

    private fun openSession(device: DeviceItem?, vehicle: Vehicle): Pair<ObdTransport, Elm327> {
        val t = when {
            device == null -> SimulatedTransport(vehicle)
            device.isBle -> BleTransport(getApplication(), btAdapter!!.getRemoteDevice(device.address))
            else -> ClassicBtTransport(btAdapter!!.getRemoteDevice(device.address))
        }
        try {
            runCatching { btAdapter?.cancelDiscovery() }
            t.open()
            log("Lien établi, initialisation de l'ELM327…")
            val e = Elm327(t, ::log)
            e.brand = vehicle.brand
            e.initialize(vehicle.protocol)
            return t to e
        } catch (ex: Exception) {
            runCatching { t.close() }
            throw ex
        }
    }

    /** [device] = null pour le simulateur. */
    fun connect(device: DeviceItem?) {
        if (_state.value.connection is ConnState.Connecting) return
        userDisconnected = false
        val vehicle = _state.value.vehicle
        val label = device?.name ?: "Simulateur"
        _state.update {
            it.copy(
                connection = ConnState.Connecting(label), dtcReport = null, gauges = emptyList(),
                ecuResults = emptyList(), ecuMessage = null,
            )
        }
        connectJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                log("Connexion à $label…")
                val (t, e) = openSession(device, vehicle)
                supported = e.supportedPids()
                log("PIDs supportés : " + supported.sorted().joinToString(" ") { "%02X".format(it) })
                val vin = runCatching { e.readVin() }.getOrNull()
                Vehicle.fromVin(vin)?.let { detected ->
                    if (detected != _state.value.vehicle) {
                        selectVehicle(detected)
                        e.brand = detected.brand
                        log("VIN $vin : véhicule détecté ${detected.label}")
                        _state.update { it.copy(info = "Véhicule reconnu par son VIN : ${detected.label}") }
                    }
                }
                battery = BatteryMonitor()
                transport = t
                elm = e
                currentDevice = device
                isSimulation = device == null
                history.clear()
                lastMilCount = runCatching { e.readMilStatus()?.second }.getOrNull()
                if (device != null) {
                    prefs.edit().putString("lastDevice", device.encode()).apply()
                    _state.update { it.copy(lastDevice = device) }
                }
                _state.update {
                    it.copy(connection = ConnState.Connected(label, e.version, e.protocol, vin, supported.size))
                }
                if (hasBtPermission()) ObdService.start(getApplication(), "Connecté · ${_state.value.vehicle.label}")
                startPolling()
            } catch (ex: Exception) {
                log("Échec : ${ex.message}")
                _state.update { it.copy(connection = ConnState.Failed(ex.message ?: ex.javaClass.simpleName)) }
            }
        }
    }

    fun disconnect(message: String? = null) {
        userDisconnected = message == null
        ObdService.stop(getApplication())
        chrono = null
        _state.update { it.copy(chrono = null) }
        pollJob?.cancel()
        connectJob?.cancel()
        stopRecording()
        runCatching { transport?.close() }
        transport = null
        elm = null
        log(message ?: "Déconnecté")
        _state.update {
            it.copy(
                connection = if (message != null) ConnState.Failed(message) else ConnState.Disconnected,
                gauges = emptyList(),
                batteryVoltage = null,
            )
        }
    }

    /** Connexion perdue pendant la lecture : jusqu'à 3 tentatives avant d'abandonner. */
    private suspend fun reconnectAfterLoss(reason: String) {
        val device = currentDevice
        val vehicle = _state.value.vehicle
        runCatching { transport?.close() }
        elm = null
        for (attempt in 1..3) {
            if (userDisconnected) return
            log("Connexion perdue ($reason) – tentative $attempt/3…")
            _state.update { it.copy(connection = ConnState.Connecting("${device?.name ?: "Simulateur"} (reprise $attempt/3)")) }
            delay(3000L * attempt)
            try {
                val (t, e) = openSession(device, vehicle)
                transport = t
                elm = e
                _state.update { s ->
                    s.copy(
                        connection = ConnState.Connected(
                            device?.name ?: "Simulateur", e.version, e.protocol,
                            (s.connection as? ConnState.Connected)?.vin, supported.size,
                        )
                    )
                }
                log("Reconnecté")
                startPolling()
                return
            } catch (ex: Exception) {
                log("Échec : ${ex.message}")
            }
        }
        disconnect("Connexion perdue : $reason")
    }

    fun selectTab(tab: Int) = _state.update { it.copy(tab = tab) }

    // ---- Lecture continue des capteurs ------------------------------------

    private fun startPolling() {
        if (pollJob?.isActive == true) return
        val e = elm ?: return
        val fast = Pids.all.filter { it.fast && it.pid in supported }
        val slow = Pids.all.filter { !it.fast && it.pid in supported }
        val values = mutableMapOf<Int, Double>()
        pollJob = viewModelScope.launch(Dispatchers.IO) {
            var cycle = 0
            var voltage: Double? = null
            val thermal = !_state.value.vehicle.isHybrid
            try {
                while (isActive) {
                    // Chrono en cours : on ne lit que la vitesse, le plus vite possible.
                    val c = chrono
                    if (c != null && c.state in setOf(Chrono.State.WAITING, Chrono.State.ARMED, Chrono.State.RUNNING)) {
                        val v = e.queryPid(Pids.SPEED)?.let { Pids.byPid.getValue(Pids.SPEED).decode(it) }
                        if (v != null) {
                            c.onSpeed(System.currentTimeMillis(), v)
                            publishChrono(c, v)
                        }
                        continue
                    }
                    // Moteur arrêté contact mis : on lit la tension en rafale pour capter le démarreur.
                    if (thermal && battery.wantsFastSampling(System.currentTimeMillis())) {
                        repeat(6) {
                            val v = e.readVoltage()
                            battery.onSample(System.currentTimeMillis(), null, null, v)?.let(::onCrank)
                            v?.let { voltage = it }
                        }
                        val rpm = e.queryPid(Pids.RPM)?.let { Pids.byPid.getValue(Pids.RPM).decode(it) }
                        rpm?.let { values[Pids.RPM] = it }
                        battery.onSample(System.currentTimeMillis(), rpm, null, null)?.let(::onCrank)
                        voltage?.let { v -> _state.update { it.copy(batteryVoltage = "%.1f V".format(Locale.FRANCE, v)) } }
                        _state.update { it.copy(engineStopped = battery.engineStopped, gauges = buildGauges(values, voltage).first) }
                        cycle++
                        continue
                    }
                    val batch = if (cycle % 5 == 0) fast + slow else fast
                    for (def in batch) {
                        if (!isActive) break
                        e.queryPid(def.pid)?.let { values[def.pid] = def.decode(it) }
                    }
                    if (cycle % 5 == 0) {
                        voltage = e.readVoltage()
                        voltage?.let { v -> _state.update { it.copy(batteryVoltage = "%.1f V".format(Locale.FRANCE, v)) } }
                    }
                    if (cycle % 30 == 15) checkNewDtc(e)
                    val now = System.currentTimeMillis()
                    if (thermal) {
                        battery.onSample(now, values[Pids.RPM], values[Pids.SPEED], if (cycle % 5 == 0) voltage else null)
                            ?.let(::onCrank)
                    }
                    tripStats?.add(
                        now, values[Pids.SPEED], values[Pids.RPM], values[Pids.LOAD],
                        values[Pids.MAF]?.let { it * 3600 / (14.7 * 745) }, values[Pids.COOLANT],
                    )
                    val (gauges, raw) = buildGauges(values, voltage)
                    checkAlerts(values, voltage)
                    if (recorder.isRecording) {
                        recorder.write(raw)
                        _state.update { it.copy(recordedRows = recorder.rows) }
                    }
                    _state.update { it.copy(gauges = gauges, engineStopped = battery.engineStopped) }
                    cycle++
                }
            } catch (ex: Exception) {
                // Hors de pollJob : sinon startPolling() verrait l'ancien job encore actif.
                if (isActive) viewModelScope.launch(Dispatchers.IO) { reconnectAfterLoss(ex.message ?: "erreur") }
            }
        }
    }

    /** Suspend la lecture continue le temps d'une opération longue (scan, effacement...). */
    private suspend fun <T> withPollingPaused(block: suspend () -> T): T {
        pollJob?.cancelAndJoin()
        try {
            return block()
        } finally {
            if (elm != null) startPolling()
        }
    }

    private fun fmt(v: Double, decimals: Int) = "%.${decimals}f".format(Locale.FRANCE, v)

    private fun remember(label: String, value: Double): List<Float> {
        val q = history.getOrPut(label) { ArrayDeque() }
        q.addLast(value.toFloat())
        while (q.size > 90) q.removeFirst()
        return q.toList()
    }

    /** Construit les cartes du tableau de bord et les valeurs brutes (pour l'enregistrement). */
    private fun buildGauges(v: Map<Int, Double>, voltage: Double?): Pair<List<Gauge>, Map<String, Double>> {
        val out = mutableListOf<Gauge>()
        val raw = linkedMapOf<String, Double>()
        fun put(label: String, value: Double, decimals: Int, unit: String, forceWarning: Boolean = false) {
            raw["$label ($unit)"] = value
            val warning = forceWarning || thresholdsFor(label)?.level(value) == Level.ALERT
            out += Gauge(label, fmt(value, decimals), unit, remember(label, value), warning, value)
        }
        fun add(pid: Int, warnAbove: Double? = null) {
            val def = Pids.byPid[pid] ?: return
            val value = v[pid] ?: return
            put(def.label, value, def.decimals, def.unit, warnAbove != null && value >= warnAbove)
        }
        val vehicle = _state.value.vehicle
        if (vehicle.isHybrid) {
            v[Pids.RPM]?.let { rpm ->
                out += Gauge("Moteur thermique", if (rpm < 100) "Arrêté" else "En marche", "")
            }
        }
        add(Pids.RPM)
        add(Pids.SPEED)

        val map = v[Pids.MAP]
        if (map != null) {
            if (vehicle.hasTurbo) {
                val baro = v[Pids.BARO] ?: 101.3
                put("Pression turbo", (map - baro) / 100, 2, "bar")
            } else {
                add(Pids.MAP)
            }
        }

        // Consommation instantanée estimée depuis le débit d'air (essence : AFR 14,7, 745 g/L)
        v[Pids.MAF]?.let { maf ->
            val litresPerHour = maf * 3600 / (14.7 * 745)
            val speed = v[Pids.SPEED] ?: 0.0
            if (speed > 3) put("Conso. instantanée", litresPerHour * 100 / speed, 1, "L/100")
            else put("Conso. à l'arrêt", litresPerHour, 2, "L/h")
        }

        add(Pids.LOAD)
        add(Pids.THROTTLE)
        add(Pids.COOLANT, warnAbove = COOLANT_ALERT)
        add(Pids.OIL_TEMP, warnAbove = OIL_ALERT)
        listOf(Pids.IAT, Pids.AMBIENT, Pids.TIMING, Pids.MAF, Pids.STFT, Pids.LTFT, Pids.FUEL_LEVEL, Pids.ECU_VOLTAGE)
            .forEach { add(it) }
        voltage?.let { put("Batterie", it, 1, "V", it < BATTERY_ALERT) }
        return out to raw
    }

    // ---- Alertes ------------------------------------------------------------

    private fun raise(key: String, title: String, text: String) {
        if (alerts.notify(key, title, text)) {
            log("ALERTE : $title – $text")
            _state.update { it.copy(alert = "$title : $text") }
        }
    }

    private fun checkAlerts(v: Map<Int, Double>, voltage: Double?) {
        v[Pids.COOLANT]?.let {
            if (it >= COOLANT_ALERT) raise("coolant", "Surchauffe moteur", "Liquide de refroidissement à ${it.toInt()} °C")
        }
        v[Pids.OIL_TEMP]?.let {
            if (it >= OIL_ALERT) raise("oil", "Huile très chaude", "Température d'huile à ${it.toInt()} °C")
        }
        voltage?.let {
            if (it < BATTERY_ALERT) raise("battery", "Batterie faible", "Tension à ${fmt(it, 1)} V")
            if (it >= OVERVOLTAGE_ALERT) raise("overvoltage", "Surtension", "Tension à ${fmt(it, 1)} V : régulateur d'alternateur ?")
        }
    }

    private fun checkNewDtc(e: Elm327) {
        val count = runCatching { e.readMilStatus()?.second }.getOrNull() ?: return
        val before = lastMilCount
        lastMilCount = count
        if (before != null && count > before) {
            val codes = runCatching { e.readDtcs(DtcKind.STORED).joinToString { it.code } }.getOrDefault("")
            raise("dtc", "Nouveau code défaut", codes.ifEmpty { "$count code(s) mémorisé(s)" } + " – voir l'onglet Codes")
        }
    }

    // ---- Enregistrement de trajet ----------------------------------------

    fun toggleRecording() {
        if (recorder.isRecording) stopRecording() else {
            recorder.start(_state.value.vehicle.label)
            tripStats = TripStats()
            log("Enregistrement démarré : ${recorder.file?.name}")
            _state.update { it.copy(recording = true, recordedRows = 0) }
        }
    }

    private fun stopRecording() {
        val f = recorder.stop() ?: return
        log("Enregistrement terminé : ${f.name} (${recorder.rows} lignes)")
        val st = tripStats
        tripStats = null
        val summary = st?.let {
            TripSummary(
                f, it.distanceKm, it.durationSeconds, it.avgSpeed, it.maxSpeed, it.avgConsumption, it.fuelLitres,
                it.maxRpm, it.maxCoolant, it.harshAccel, it.harshBrake, it.ecoScore,
            )
        }
        _state.update { it.copy(recording = false, tripSummary = summary) }
        summary?.let { saveTripSummary(it) }
        refreshHistory()
    }

    fun consumeSharedFile() = _state.update { it.copy(sharedFile = null) }

    private fun saveTripSummary(t: TripSummary) {
        val fmt = { v: Double, d: Int -> "%.${d}f".format(Locale.FRANCE, v) }
        val notes = listOfNotNull(
            "${fmt(t.distanceKm, 1)} km en ${t.durationS / 60} min ${t.durationS % 60} s · moyenne ${fmt(t.avgSpeed, 0)} km/h · max ${fmt(t.maxSpeed, 0)} km/h",
            t.avgConsumption?.let { "Consommation estimée : ${fmt(it, 1)} L/100 km (${fmt(t.fuelLitres, 2)} L)" },
            "Régime max ${fmt(t.maxRpm, 0)} tr/min" + (t.maxCoolant?.let { " · liquide max ${fmt(it, 0)} °C" } ?: ""),
            "Éco-conduite : ${t.ecoScore}/100 · ${t.harshAccel} accélération(s) et ${t.harshBrake} freinage(s) brusques",
            "Fichier : ${t.file.name}",
        )
        historyStore.save(HistEntry(System.currentTimeMillis(), vehicleLabel(), currentVin(), "Trajet", null, emptyList(), notes))
    }

    // ---- Batterie : démarrage et Stop & Start ------------------------------

    private fun onCrank(ev: BatteryMonitor.CrankEvent) {
        val f = { v: Double? -> v?.let { "%.1f V".format(Locale.FRANCE, it) } ?: "?" }
        val line = "${ev.kind.label} : creux ${f(ev.minV)} · repos ${f(ev.restingV)}" +
            (ev.lowestRestV?.let { " (mini ${f(it)})" } ?: "") + " · charge ${f(ev.chargeV)}" +
            (if (ev.kind == BatteryMonitor.Kind.STOP_START) " · arrêt ${ev.stopSeconds} s" else "") +
            " → batterie ${ev.health.label.lowercase()}"
        log("Batterie – $line")
        _state.update { it.copy(lastCrank = ev) }
        historyStore.save(HistEntry(ev.time, vehicleLabel(), currentVin(), "Test batterie", null, emptyList(), listOf(line)))
        refreshHistory()
        if (ev.health == BatteryMonitor.Health.WEAK) {
            raise("battery_crank", "Batterie fatiguée", "${ev.kind.label} : tension tombée à ${f(ev.minV)}. Faire tester la batterie.")
        }
    }

    // ---- Chrono ---------------------------------------------------------------

    private var bestTimes = mutableMapOf<Chrono.Mode, Double>()

    fun startChrono(mode: Chrono.Mode) {
        if (elm == null) return
        val c = Chrono(mode)
        chrono = c
        val best = prefs.getFloat("best_${mode.name}", -1f).takeIf { it > 0 }?.toDouble()
        best?.let { bestTimes[mode] = it }
        _state.update { it.copy(chrono = ChronoUi(mode, c.state, c.message, 0.0, null, best)) }
    }

    fun closeChrono() {
        chrono = null
        _state.update { it.copy(chrono = null) }
    }

    private fun publishChrono(c: Chrono, speed: Double) {
        var best = bestTimes[c.mode]
        if (c.state == Chrono.State.DONE) {
            val r = c.resultSeconds
            if (r != null && (best == null || r < best)) {
                best = r
                bestTimes[c.mode] = r
                prefs.edit().putFloat("best_${c.mode.name}", r.toFloat()).apply()
            }
            r?.let { log("Chrono ${c.mode.label} : ${"%.2f".format(Locale.FRANCE, it)} s") }
            chrono = null // fin : la lecture normale reprend
        }
        _state.update {
            it.copy(chrono = ChronoUi(c.mode, c.state, c.message, c.elapsed(System.currentTimeMillis()), speed, best))
        }
    }


    // ---- Codes défaut moteur ----------------------------------------------

    fun readCodes() {
        val e = elm ?: return
        _state.update { it.copy(dtcBusy = true, dtcMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val report = withPollingPaused {
                    val mil = runCatching { e.readMilStatus() }.getOrNull()
                    val codes = DtcKind.entries.flatMap { kind -> runCatching { e.readDtcs(kind) }.getOrDefault(emptyList()) }
                    val monitors = runCatching { e.readMonitors() }.getOrNull()
                    val freeze = runCatching { e.readFreezeFrame(supported) }.getOrNull()
                    lastMilCount = mil?.second
                    DtcReport(
                        mil?.first, mil?.second, codes,
                        SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date()), monitors, freeze,
                    )
                }
                _state.update { it.copy(dtcBusy = false, dtcReport = report) }
                saveEngineReport(report)
            } catch (ex: Exception) {
                _state.update { it.copy(dtcBusy = false, dtcMessage = "Lecture impossible : ${ex.message}") }
            }
        }
    }

    /**
     * Sécurité : null si la voiture est à l'arrêt, sinon un message de refus.
     * (Désactivé en simulation, où la vitesse simulée n'est jamais nulle.)
     */
    private fun movingRefusal(e: Elm327): String? {
        if (isSimulation) return null
        val speed = runCatching { e.queryPid(Pids.SPEED)?.getOrNull(0) }.getOrNull() ?: return null
        return if (speed > 2) "Bloqué par sécurité : la voiture roule ($speed km/h). Arrête-toi, moteur coupé, contact mis." else null
    }

    fun clearCodes() {
        val e = elm ?: return
        _state.update { it.copy(dtcBusy = true, dtcMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            movingRefusal(e)?.let { msg ->
                _state.update { it.copy(dtcBusy = false, dtcMessage = msg) }
                return@launch
            }
            val ok = withPollingPaused { runCatching { e.clearDtcs() }.getOrDefault(false) }
            _state.update {
                it.copy(
                    dtcMessage = if (ok) "Codes effacés. Relecture…"
                    else "La voiture a refusé l'effacement (moteur tournant ?)."
                )
            }
            delay(1000)
            readCodes()
        }
    }

    // ---- Calculateurs constructeur ---------------------------------------

    fun scanEcus() {
        val e = elm ?: return
        if (ecuJob?.isActive == true) return
        val list = Ecus.forVehicle(_state.value.vehicle)
        _state.update { it.copy(ecuScanning = true, ecuResults = emptyList(), ecuMessage = null) }
        ecuJob = viewModelScope.launch(Dispatchers.IO) {
            val results = mutableListOf<EcuResult>()
            withPollingPaused {
                try {
                    list.forEachIndexed { i, ecu ->
                        _state.update { it.copy(ecuProgress = "${ecu.name} (${i + 1}/${list.size})…") }
                        val r = runCatching { e.scanEcu(ecu) }.getOrElse { EcuResult(ecu, false, note = it.message) }
                        results += r
                        _state.update { it.copy(ecuResults = results.toList()) }
                    }
                } finally {
                    runCatching { e.resetToBroadcast() }
                }
            }
            saveEcuScan(results)
            val present = results.count { it.present }
            val codes = results.sumOf { it.dtcs.size }
            _state.update {
                it.copy(
                    ecuScanning = false, ecuProgress = null,
                    ecuMessage = "$present calculateur(s) trouvé(s), $codes code(s) défaut.",
                )
            }
        }
    }

    /**
     * Scan complet : « Tester Present » sur toutes les adresses 700–7F7, puis lecture
     * détaillée des calculateurs qui ont répondu (y compris ceux absents de la liste connue).
     */
    fun fullScan() {
        val e = elm ?: return
        if (ecuJob?.isActive == true) return
        val vehicle = _state.value.vehicle
        val known = Ecus.forVehicle(vehicle).map { it.requestId }.toSet()
        _state.update { it.copy(ecuScanning = true, ecuResults = emptyList(), ecuMessage = null) }
        ecuJob = viewModelScope.launch(Dispatchers.IO) {
            movingRefusal(e)?.let { msg ->
                _state.update { it.copy(ecuScanning = false, ecuMessage = msg) }
                return@launch
            }
            val scope = this
            val results = mutableListOf<EcuResult>()
            withPollingPaused {
                val found = mutableListOf<EcuDef>()
                val range = Ecus.fullRange
                try {
                    e.beginProbe()
                    for ((i, addr) in range.withIndex()) {
                        if (!scope.isActive) break
                        _state.update {
                            it.copy(ecuProgress = "Adresse %03X (%d/%d) · %d trouvé(s)".format(addr, i + 1, range.size, found.size))
                        }
                        val resp = runCatching { e.probe(addr) }.getOrNull() ?: continue
                        found += EcuDef(addr, Ecus.nameFor(vehicle, addr), resp)
                        log("Scan complet : calculateur en %03X (répond en %03X)".format(addr, resp))
                    }
                } finally {
                    runCatching { e.endProbe() }
                }
                try {
                    for ((i, ecu) in found.withIndex()) {
                        if (!scope.isActive) break
                        _state.update { it.copy(ecuProgress = "Lecture ${ecu.name} (${i + 1}/${found.size})…") }
                        results += runCatching { e.scanEcu(ecu) }.getOrElse { EcuResult(ecu, true, note = it.message) }
                        _state.update { it.copy(ecuResults = results.toList()) }
                    }
                } finally {
                    runCatching { e.resetToBroadcast() }
                }
            }
            saveEcuScan(results)
            val unknown = results.count { it.ecu.requestId !in known }
            val codes = results.sumOf { it.dtcs.size }
            _state.update {
                it.copy(
                    ecuScanning = false, ecuProgress = null,
                    ecuMessage = "Scan complet : ${results.size} calculateur(s), dont $unknown non répertorié(s) · $codes code(s) défaut.",
                )
            }
        }
    }

    fun stopEcuScan() {
        ecuJob?.cancel()
        _state.update { it.copy(ecuScanning = false, ecuProgress = null, ecuMessage = "Scan arrêté.") }
    }

    fun clearEcu(result: EcuResult) {
        val e = elm ?: return
        val protocol = result.protocol ?: return
        _state.update { it.copy(ecuScanning = true, ecuProgress = "Effacement ${result.ecu.name}…") }
        viewModelScope.launch(Dispatchers.IO) {
            movingRefusal(e)?.let { msg ->
                _state.update { it.copy(ecuScanning = false, ecuProgress = null, ecuMessage = msg) }
                return@launch
            }
            val (error, fresh) = withPollingPaused {
                val err = runCatching { e.clearEcu(result.ecu, protocol) }.getOrElse { it.message }
                delay(800)
                val f = runCatching { e.scanEcu(result.ecu) }.getOrNull()
                runCatching { e.resetToBroadcast() }
                err to f
            }
            _state.update { s ->
                s.copy(
                    ecuScanning = false, ecuProgress = null,
                    ecuResults = if (fresh == null) s.ecuResults
                    else s.ecuResults.map { if (it.ecu == result.ecu) fresh else it },
                    ecuMessage = error?.let { "${result.ecu.name} : $it" } ?: "${result.ecu.name} : codes effacés.",
                )
            }
        }
    }

    fun dismissDtcMessage() = _state.update { it.copy(dtcMessage = null) }

    // ---- Historique, trajets, rapport PDF -----------------------------------

    fun refreshHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            val list = historyStore.list()
            val first = historyStore.firstSeen()
            val trips = recorder.list()
            _state.update { it.copy(history = list, firstSeen = first, trips = trips) }
        }
    }

    private fun vehicleLabel() = _state.value.vehicle.label + if (isSimulation) " (simulation)" else ""
    private fun currentVin() = (_state.value.connection as? ConnState.Connected)?.vin

    private fun saveEngineReport(r: DtcReport) {
        val notes = mutableListOf<String>()
        r.monitors?.filter { !it.complete }?.takeIf { it.isNotEmpty() }?.let { m ->
            notes += "Tests antipollution non terminés : " + m.joinToString { it.name }
        }
        r.freeze?.dtc?.let { notes += "Freeze frame enregistré pour $it" }
        historyStore.save(
            HistEntry(
                System.currentTimeMillis(), vehicleLabel(), currentVin(), "Codes moteur", r.milOn,
                r.codes.map { HistCode("Moteur (OBD)", it.code, it.kind.label, it.description) }, notes,
            )
        )
        refreshHistory()
    }

    private fun saveEcuScan(results: List<EcuResult>) {
        val present = results.filter { it.present }
        if (present.isEmpty()) return
        historyStore.save(
            HistEntry(
                System.currentTimeMillis(), vehicleLabel(), currentVin(), "Scan calculateurs", null,
                present.flatMap { r -> r.dtcs.map { HistCode(r.ecu.name, it.code, it.statusLabel, it.description) } },
                listOf("${present.size} calculateur(s) : " + present.joinToString { it.ecu.name }),
            )
        )
        refreshHistory()
    }

    fun deleteHistory(e: HistEntry) {
        historyStore.delete(e)
        refreshHistory()
    }

    fun shareFile(f: File) = _state.update { it.copy(sharedFile = f) }

    fun deleteTrip(f: File) {
        f.delete()
        refreshHistory()
    }

    /** Rapport PDF : dernier relevé des codes moteur + dernier scan des calculateurs. */
    fun generateReport() {
        val s = _state.value
        viewModelScope.launch(Dispatchers.IO) {
            val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)
            val sections = mutableListOf<PdfReport.Section>()
            s.dtcReport?.let { r ->
                val lines = mutableListOf<Pair<String, Boolean>>()
                lines += when (r.milOn) {
                    true -> "Voyant moteur : ALLUMÉ" to true
                    false -> "Voyant moteur : éteint" to false
                    null -> "Voyant moteur : inconnu" to false
                }
                r.codes.forEach { lines += "${it.code} (${it.kind.label}) – ${it.description}" to true }
                if (r.codes.isEmpty()) lines += "Aucun code défaut moteur." to false
                sections += PdfReport.Section("Calculateur moteur (OBD-II) – relevé de ${r.readAt}", lines)
                r.freeze?.let { ff ->
                    sections += PdfReport.Section(
                        "Freeze frame" + (ff.dtc?.let { " ($it)" } ?: ""),
                        ff.values.map { (def, v) -> "${def.label} : ${"%.${def.decimals}f".format(Locale.FRANCE, v)} ${def.unit}" to false },
                    )
                }
                r.monitors?.let { m ->
                    sections += PdfReport.Section(
                        "Tests antipollution",
                        m.map { "${it.name} : ${if (it.complete) "terminé" else "NON terminé"}" to !it.complete },
                    )
                }
            }
            val present = s.ecuResults.filter { it.present }
            if (present.isNotEmpty()) {
                sections += PdfReport.Section(
                    "Calculateurs (${present.size})",
                    present.flatMap { r ->
                        val head = "${r.ecu.name} [${r.ecu.address}] : " +
                            (if (r.dtcs.isEmpty()) (r.note ?: "aucun code") else "${r.dtcs.size} code(s)")
                        listOf(head to r.dtcs.isNotEmpty()) +
                            r.dtcs.map { "    ${it.code} (${it.statusLabel}) – ${it.description}" to it.active }
                    },
                )
            }
            if (sections.isEmpty()) {
                _state.update { it.copy(dtcMessage = "Lis d'abord les codes (ou scanne les calculateurs) avant de faire le rapport.") }
                return@launch
            }
            val subtitle = listOfNotNull(
                "Véhicule : ${vehicleLabel()} – ${s.vehicle.detail}",
                currentVin()?.let { "VIN : $it" },
                s.batteryVoltage?.let { "Tension batterie : $it" },
                "Date : ${fmt.format(Date())}",
            )
            val f = runCatching { PdfReport(getApplication()).build("Rapport de diagnostic", subtitle, sections) }
                .getOrElse { ex ->
                    _state.update { it.copy(dtcMessage = "Rapport impossible : ${ex.message}") }
                    return@launch
                }
            _state.update { it.copy(sharedFile = f) }
        }
    }

    // ---- Explorateur de données constructeur ------------------------------

    private var exploreJob: Job? = null

    fun openExplorer(ecu: EcuDef) {
        val e = elm ?: return
        _state.update { it.copy(explorer = ExplorerState(ecu, running = true, progress = "Identification…")) }
        exploreJob = viewModelScope.launch(Dispatchers.IO) {
            val ident = withPollingPaused { runCatching { e.identifyEcu(ecu) }.getOrDefault(emptyList()) }
            _state.update { s -> s.copy(explorer = s.explorer?.copy(ident = ident, running = false, progress = null)) }
        }
    }

    fun closeExplorer() {
        exploreJob?.cancel()
        _state.update { it.copy(explorer = null) }
    }

    /**
     * Balaye une plage d'identifiants : UDS 22 (DID sur 4 chiffres hexa) ou KWP 21 (2 chiffres).
     * Seuls les identifiants qui répondent sont listés.
     */
    fun explore(startHex: String, endHex: String, kwp: Boolean) {
        val e = elm ?: return
        val ex = _state.value.explorer ?: return
        val start = startHex.trim().toIntOrNull(16)
        val end = endHex.trim().ifEmpty { startHex.trim() }.toIntOrNull(16)
        val max = if (kwp) 0xFF else 0xFFFF
        if (start == null || end == null || start > end || end > max) {
            val ex1 = if (kwp) "01 à 30" else "0100 à 01FF"
            _state.update { s -> s.copy(explorer = s.explorer?.copy(progress = "Plage invalide (hexadécimal, ex. $ex1)")) }
            return
        }
        if (end - start > 0x3FF) {
            _state.update { s -> s.copy(explorer = s.explorer?.copy(progress = "Plage trop grande : 1024 identifiants maximum par passage.")) }
            return
        }
        exploreJob?.cancel()
        exploreJob = viewModelScope.launch(Dispatchers.IO) {
            movingRefusal(e)?.let { msg ->
                _state.update { s -> s.copy(explorer = s.explorer?.copy(progress = msg)) }
                return@launch
            }
            _state.update { s -> s.copy(explorer = s.explorer?.copy(running = true)) }
            val found = mutableListOf<String>()
            val job = this
            withPollingPaused {
                e.withEcu(ex.ecu) {
                    for (id in start..end) {
                        if (!job.isActive) break
                        val label = if (kwp) "21%02X".format(id) else "22%04X".format(id)
                        val progress = "$label (${id - start + 1}/${end - start + 1}) · ${found.size} trouvé(s)"
                        _state.update { s -> s.copy(explorer = s.explorer?.copy(progress = progress)) }
                        val d = runCatching { if (kwp) e.readLocalId(id) else e.readDid(id) }.getOrNull() ?: continue
                        val text = ObdParser.ascii(d)
                        val line = "$label : ${ObdParser.hex(d)}" + if (text.length >= 4) "  « $text »" else ""
                        found += line
                        _state.update { s -> s.copy(explorer = s.explorer?.let { x -> x.copy(results = x.results + line) }) }
                    }
                }
            }
            _state.update { s ->
                s.copy(explorer = s.explorer?.copy(running = false, progress = "Terminé : ${found.size} identifiant(s) répondent."))
            }
        }
    }

    fun stopExplore() {
        exploreJob?.cancel()
        _state.update { s -> s.copy(explorer = s.explorer?.copy(running = false, progress = "Arrêté.")) }
    }

    fun clearExplorerResults() = _state.update { s -> s.copy(explorer = s.explorer?.copy(results = emptyList(), progress = null)) }

    /** Exporte l'identification et les résultats en texte (pour les garder ou me les envoyer). */
    fun shareExplorer() {
        val ex = _state.value.explorer ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.FRANCE).format(Date())
            val f = File(dir, "explorateur_${ex.ecu.address}_$stamp.txt")
            f.writeText(
                buildString {
                    appendLine("Diag Auto – explorateur – ${vehicleLabel()} – calculateur ${ex.ecu.name} (${ex.ecu.address})")
                    ex.ident.forEach { (k, v) -> appendLine("$k : $v") }
                    appendLine()
                    ex.results.forEach { appendLine(it) }
                },
                Charsets.UTF_8,
            )
            _state.update { it.copy(sharedFile = f) }
        }
    }


    override fun onCleared() {
        pollJob?.cancel()
        recorder.stop()
        runCatching { transport?.close() }
    }

    companion object {
        const val COOLANT_ALERT = 110.0
        const val OIL_ALERT = 135.0
        const val BATTERY_ALERT = 11.8
        const val OVERVOLTAGE_ALERT = 15.3
    }
}
