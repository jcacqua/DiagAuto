package fr.juno2.kiadiag.ui

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.juno2.kiadiag.bt.BleTransport
import fr.juno2.kiadiag.bt.ClassicBtTransport
import fr.juno2.kiadiag.obd.Dtc
import fr.juno2.kiadiag.obd.DtcKind
import fr.juno2.kiadiag.obd.Elm327
import fr.juno2.kiadiag.obd.EcuResult
import fr.juno2.kiadiag.obd.Ecus
import fr.juno2.kiadiag.obd.ObdTransport
import fr.juno2.kiadiag.obd.Pids
import fr.juno2.kiadiag.obd.SimulatedTransport
import fr.juno2.kiadiag.obd.Vehicle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DeviceItem(val name: String, val address: String, val isBle: Boolean)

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

data class Gauge(val label: String, val value: String, val unit: String)

data class DtcReport(
    val milOn: Boolean?,
    val storedCount: Int?,
    val codes: List<Dtc>,
    val readAt: String,
)

data class UiState(
    val vehicle: Vehicle = Vehicle.KIA_XCEED,
    val connection: ConnState = ConnState.Disconnected,
    val devices: List<DeviceItem> = emptyList(),
    val scanning: Boolean = false,
    val btMessage: String? = null,
    val tab: Int = 0,
    val gauges: List<Gauge> = emptyList(),
    val batteryVoltage: String? = null,
    val dtcBusy: Boolean = false,
    val dtcReport: DtcReport? = null,
    val dtcMessage: String? = null,
    val log: List<String> = emptyList(),
    val ecuScanning: Boolean = false,
    val ecuProgress: String? = null,
    val ecuResults: List<EcuResult> = emptyList(),
    val ecuMessage: String? = null,
)

@SuppressLint("MissingPermission")
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("diag", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(UiState(vehicle = Vehicle.fromName(prefs.getString("vehicle", null))))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val btAdapter = app.getSystemService(BluetoothManager::class.java)?.adapter
    private var transport: ObdTransport? = null
    private var elm: Elm327? = null
    private var supported: Set<Int> = emptySet()
    private var pollJob: Job? = null
    private var connectJob: Job? = null

    private val logLines = ArrayDeque<String>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.FRANCE)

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

    // ---- Véhicule ----------------------------------------------------------

    fun selectVehicle(v: Vehicle) {
        prefs.edit().putString("vehicle", v.name).apply()
        _state.update { it.copy(vehicle = v) }
    }

    // ---- Appareils Bluetooth ---------------------------------------------

    fun isBluetoothEnabled() = btAdapter?.isEnabled == true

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
        _state.update { it.copy(devices = found.values.toList(), scanning = true, btMessage = null) }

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

    /** [device] = null pour le simulateur. */
    fun connect(device: DeviceItem?) {
        if (_state.value.connection is ConnState.Connecting) return
        val vehicle = _state.value.vehicle
        val label = device?.name ?: "Simulateur"
        _state.update {
            it.copy(connection = ConnState.Connecting(label), dtcReport = null, gauges = emptyList(), ecuResults = emptyList(), ecuMessage = null)
        }
        connectJob = viewModelScope.launch(Dispatchers.IO) {
            var t: ObdTransport? = null
            try {
                log("Connexion à $label…")
                t = when {
                    device == null -> SimulatedTransport(vehicle)
                    device.isBle -> BleTransport(getApplication(), btAdapter!!.getRemoteDevice(device.address))
                    else -> ClassicBtTransport(btAdapter!!.getRemoteDevice(device.address))
                }
                runCatching { btAdapter?.cancelDiscovery() }
                t.open()
                log("Lien établi, initialisation de l'ELM327…")
                val e = Elm327(t, ::log)
                e.brand = vehicle.brand
                e.initialize(vehicle.protocol)
                supported = e.supportedPids()
                log("PIDs supportés : " + supported.sorted().joinToString(" ") { "%02X".format(it) })
                val vin = runCatching { e.readVin() }.getOrNull()
                transport = t
                elm = e
                _state.update {
                    it.copy(
                        connection = ConnState.Connected(label, e.version, e.protocol, vin, supported.size)
                    )
                }
                if (_state.value.tab == 0) startPolling()
            } catch (ex: Exception) {
                log("Échec : ${ex.message}")
                runCatching { t?.close() }
                _state.update { it.copy(connection = ConnState.Failed(ex.message ?: ex.javaClass.simpleName)) }
            }
        }
    }

    fun disconnect(message: String? = null) {
        pollJob?.cancel()
        connectJob?.cancel()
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

    fun selectTab(tab: Int) {
        _state.update { it.copy(tab = tab) }
        if (tab == 0 && elm != null && ecuJob?.isActive != true) startPolling() else pollJob?.cancel()
    }

    // ---- Tableau de bord --------------------------------------------------

    private fun startPolling() {
        if (pollJob?.isActive == true) return
        val e = elm ?: return
        val fast = Pids.all.filter { it.fast && it.pid in supported }
        val slow = Pids.all.filter { !it.fast && it.pid in supported }
        val values = mutableMapOf<Int, Double>()
        pollJob = viewModelScope.launch(Dispatchers.IO) {
            var cycle = 0
            try {
                while (isActive) {
                    val batch = if (cycle % 5 == 0) fast + slow else fast
                    for (def in batch) {
                        if (!isActive) break
                        e.queryPid(def.pid)?.let { values[def.pid] = def.decode(it) }
                    }
                    if (cycle % 5 == 0) {
                        e.readVoltage()?.let { v ->
                            _state.update { it.copy(batteryVoltage = "%.1f V".format(Locale.FRANCE, v)) }
                        }
                    }
                    _state.update { it.copy(gauges = buildGauges(values)) }
                    cycle++
                }
            } catch (ex: Exception) {
                if (isActive) disconnect("Connexion perdue : ${ex.message}")
            }
        }
    }

    private fun fmt(v: Double, decimals: Int) = "%.${decimals}f".format(Locale.FRANCE, v)

    private fun buildGauges(v: Map<Int, Double>): List<Gauge> {
        val out = mutableListOf<Gauge>()
        fun add(pid: Int) {
            val def = Pids.byPid[pid] ?: return
            val value = v[pid] ?: return
            out += Gauge(def.label, fmt(value, def.decimals), def.unit)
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
                // Pression turbo relative = pression d'admission – pression atmosphérique
                val baro = v[Pids.BARO] ?: 101.3
                out += Gauge("Pression turbo", fmt((map - baro) / 100, 2), "bar")
            } else {
                add(Pids.MAP)
            }
        }

        // Consommation instantanée estimée depuis le débit d'air (essence : AFR 14,7, 745 g/L)
        val maf = v[Pids.MAF]
        if (maf != null) {
            val litresPerHour = maf * 3600 / (14.7 * 745)
            val speed = v[Pids.SPEED] ?: 0.0
            out += if (speed > 3) Gauge("Conso. instantanée", fmt(litresPerHour * 100 / speed, 1), "L/100")
            else Gauge("Conso. à l'arrêt", fmt(litresPerHour, 2), "L/h")
        }

        listOf(
            Pids.LOAD, Pids.THROTTLE, Pids.COOLANT, Pids.OIL_TEMP, Pids.IAT, Pids.AMBIENT,
            Pids.TIMING, Pids.MAF, Pids.STFT, Pids.LTFT, Pids.FUEL_LEVEL, Pids.ECU_VOLTAGE,
        ).forEach(::add)
        return out
    }

    // ---- Codes défaut -----------------------------------------------------

    fun readCodes() {
        val e = elm ?: return
        _state.update { it.copy(dtcBusy = true, dtcMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val mil = runCatching { e.readMilStatus() }.getOrNull()
                val codes = DtcKind.entries.flatMap { kind -> runCatching { e.readDtcs(kind) }.getOrDefault(emptyList()) }
                val report = DtcReport(mil?.first, mil?.second, codes, SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date()))
                _state.update { it.copy(dtcBusy = false, dtcReport = report) }
            } catch (ex: Exception) {
                _state.update { it.copy(dtcBusy = false, dtcMessage = "Lecture impossible : ${ex.message}") }
            }
        }
    }

    fun clearCodes() {
        val e = elm ?: return
        _state.update { it.copy(dtcBusy = true, dtcMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching { e.clearDtcs() }.getOrDefault(false)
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

    private var ecuJob: Job? = null

    fun scanEcus() {
        val e = elm ?: return
        if (ecuJob?.isActive == true) return
        val list = Ecus.forVehicle(_state.value.vehicle)
        _state.update { it.copy(ecuScanning = true, ecuResults = emptyList(), ecuMessage = null) }
        ecuJob = viewModelScope.launch(Dispatchers.IO) {
            pollJob?.cancelAndJoin()
            val results = mutableListOf<EcuResult>()
            try {
                list.forEachIndexed { i, ecu ->
                    _state.update { it.copy(ecuProgress = "${ecu.name} (${i + 1}/${list.size})…") }
                    val r = runCatching { e.scanEcu(ecu) }.getOrElse { EcuResult(ecu, false, note = it.message) }
                    results += r
                    _state.update { it.copy(ecuResults = results.toList()) }
                }
            } finally {
                runCatching { e.resetToBroadcast() }
                val present = results.count { it.present }
                val codes = results.sumOf { it.dtcs.size }
                _state.update {
                    it.copy(
                        ecuScanning = false, ecuProgress = null,
                        ecuMessage = "$present calculateur(s) trouvé(s), $codes code(s) défaut.",
                    )
                }
                if (_state.value.tab == 0) startPolling()
            }
        }
    }

    fun clearEcu(result: EcuResult) {
        val e = elm ?: return
        val protocol = result.protocol ?: return
        _state.update { it.copy(ecuScanning = true, ecuProgress = "Effacement ${result.ecu.name}…") }
        viewModelScope.launch(Dispatchers.IO) {
            pollJob?.cancelAndJoin()
            val error = runCatching { e.clearEcu(result.ecu, protocol) }.getOrElse { it.message }
            delay(800)
            val fresh = runCatching { e.scanEcu(result.ecu) }.getOrNull()
            runCatching { e.resetToBroadcast() }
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

    override fun onCleared() {
        pollJob?.cancel()
        runCatching { transport?.close() }
    }
}
