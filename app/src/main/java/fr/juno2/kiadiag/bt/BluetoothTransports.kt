package fr.juno2.kiadiag.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import fr.juno2.kiadiag.obd.ObdTransport
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

/** Services BLE connus des adaptateurs OBD (Vgate iCar Pro BLE, clones, OBDLink CX...). */
private val KNOWN_SERVICES = listOf("fff0", "ffe0", "18f0", "e7810a71").map { it.lowercase() }

/** Adaptateur Bluetooth « classique » (profil série SPP), ex. ELM327 standard, OBDLink MX+. */
@SuppressLint("MissingPermission")
class ClassicBtTransport(private val device: BluetoothDevice) : ObdTransport {
    override val label: String = device.name ?: device.address

    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    override fun open() {
        val s = try {
            device.createRfcommSocketToServiceRecord(SPP_UUID).also { it.connect() }
        } catch (e: IOException) {
            // Certains clones n'acceptent que la connexion « non sécurisée ».
            device.createInsecureRfcommSocketToServiceRecord(SPP_UUID).also { it.connect() }
        }
        socket = s
        input = s.inputStream
        output = s.outputStream
    }

    override fun write(data: ByteArray) {
        val out = output ?: throw IOException("Non connecté")
        out.write(data)
        out.flush()
    }

    override fun read(timeoutMs: Long): ByteArray {
        val inp = input ?: throw IOException("Non connecté")
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val n = inp.available()
            if (n > 0) {
                val buf = ByteArray(n)
                val read = inp.read(buf)
                return if (read > 0) buf.copyOf(read) else ByteArray(0)
            }
            Thread.sleep(10)
        }
        return ByteArray(0)
    }

    override fun close() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        socket = null
    }
}

/** Adaptateur Bluetooth Low Energy, ex. Vgate iCar Pro BLE 4.0. */
@SuppressLint("MissingPermission")
class BleTransport(
    private val context: Context,
    private val device: BluetoothDevice,
) : ObdTransport {
    override val label: String = device.name ?: device.address

    private val incoming = LinkedBlockingQueue<ByteArray>()
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private val ready = CountDownLatch(1)
    @Volatile private var error: String? = null
    @Volatile private var writeDone = CountDownLatch(0)

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                error = "Connexion BLE perdue (code $status)"
                ready.countDown()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val pair = findCharacteristics(g)
            if (pair == null) {
                error = "Aucun service OBD trouvé sur cet appareil"
                ready.countDown()
                return
            }
            val (notify, write) = pair
            writeChar = write
            g.setCharacteristicNotification(notify, true)
            val cccd = notify.getDescriptor(CCCD_UUID)
            if (cccd == null) {
                ready.countDown()
                return
            }
            val value = if (notify.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(cccd, value)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = value
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            ready.countDown()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            writeDone.countDown()
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            incoming.put(value.copyOf())
        }

        @Deprecated("API < 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) {
                @Suppress("DEPRECATION")
                c.value?.let { incoming.put(it.copyOf()) }
            }
        }
    }

    private fun findCharacteristics(g: BluetoothGatt): Pair<BluetoothGattCharacteristic, BluetoothGattCharacteristic>? {
        val canNotify = BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE
        val canWrite = BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
        // Services connus d'abord, puis tous les autres (hors services standard 0x18xx génériques).
        val services = g.services.sortedBy { s ->
            val id = s.uuid.toString().lowercase()
            if (KNOWN_SERVICES.any { id.startsWith("0000$it") || id.startsWith(it) }) 0 else 1
        }
        for (s in services) {
            val id = s.uuid.toString().lowercase()
            if (id.startsWith("00001800") || id.startsWith("00001801") || id.startsWith("0000180a")) continue
            val notify = s.characteristics.firstOrNull { it.properties and canNotify != 0 } ?: continue
            val write = s.characteristics.firstOrNull { it.properties and canWrite != 0 } ?: continue
            return notify to write
        }
        return null
    }

    override fun open() {
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        if (!ready.await(15, TimeUnit.SECONDS)) {
            close()
            throw IOException("Délai de connexion BLE dépassé")
        }
        error?.let { close(); throw IOException(it) }
    }

    override fun write(data: ByteArray) {
        val g = gatt ?: throw IOException("Non connecté")
        val c = writeChar ?: throw IOException("Non connecté")
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        // Paquets de 20 octets max (MTU BLE par défaut).
        for (chunk in data.toList().chunked(20)) {
            val bytes = chunk.toByteArray()
            writeDone = CountDownLatch(1)
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, bytes, type)
            } else {
                c.writeType = type
                @Suppress("DEPRECATION")
                c.value = bytes
                @Suppress("DEPRECATION")
                g.writeCharacteristic(c)
            }
            writeDone.await(1, TimeUnit.SECONDS)
        }
        error?.let { throw IOException(it) }
    }

    override fun read(timeoutMs: Long): ByteArray {
        error?.let { throw IOException(it) }
        return incoming.poll(timeoutMs, TimeUnit.MILLISECONDS) ?: ByteArray(0)
    }

    override fun close() {
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
    }
}
