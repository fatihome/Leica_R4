package hu.leicar4.bt

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.Locale
import java.util.UUID

data class BleDeviceItem(
    val name: String,
    val address: String,
    val rssi: Int,
    val device: BluetoothDevice
)

data class GattCharItem(
    val serviceUuid: UUID,
    val charUuid: UUID,
    val properties: Int,
    val characteristic: BluetoothGattCharacteristic
) {
    val canNotify get() = (properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
    val canIndicate get() = (properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
    val canWrite get() = (properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
    val canWriteNoRsp get() = (properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0

    fun shortLabel(): String {
        val flags = buildList {
            if (canNotify) add("NTF")
            if (canIndicate) add("IND")
            if (canWrite) add("WR")
            if (canWriteNoRsp) add("WNR")
        }.joinToString("/")
        val svcShort = serviceUuid.toString().substring(4, 8).uppercase(Locale.US)
        val chrShort = charUuid.toString().substring(4, 8).uppercase(Locale.US)
        return "$svcShort/$chrShort [$flags]"
    }
}

@SuppressLint("MissingPermission")
class BleManager(
    private val context: Context,
    private val onState: (String, Boolean) -> Unit,
    private val onScanDevice: (BleDeviceItem) -> Unit,
    private val onGattChars: (List<GattCharItem>, GattCharItem?, GattCharItem?) -> Unit,
    private val onRxBytes: (ByteArray) -> Unit,
    private val onSysLog: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? get() = btManager.adapter

    private var gatt: BluetoothGatt? = null
    private var bleScanning = false
    private var servicesRequested = false

    var isConnected: Boolean = false
        private set
    var rxChar: BluetoothGattCharacteristic? = null
    var txChar: BluetoothGattCharacteristic? = null
    var useWriteNoResponse = true
    var mtuPayload = 20
        private set

    private val cccdUuid = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private val stopScanRunnable = Runnable { stopScan() }
    private val mtuFallbackRunnable = Runnable {
        val g = gatt
        if (g != null && !servicesRequested) {
            servicesRequested = true
            onSysLog("MTU időtúllépés, szolgáltatások keresése alapértelmezett MTU-val...")
            g.discoverServices()
        }
    }

    private val bleScanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (r in results) handleScanResult(r)
        }

        override fun onScanFailed(errorCode: Int) {
            mainHandler.post {
                bleScanning = false
                onSysLog("BLE keresés hiba (errorCode=$errorCode)")
            }
        }
    }

    private fun handleScanResult(result: ScanResult) {
        val dev = result.device ?: return
        val name = dev.name ?: result.scanRecord?.deviceName ?: "(Névtelen)"
        mainHandler.post {
            onScanDevice(BleDeviceItem(name, dev.address, result.rssi, dev))
        }
    }

    fun isLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    fun startScan(durationMs: Long = 10000L) {
        val adp = adapter
        if (adp == null || !adp.isEnabled) {
            onSysLog("Bluetooth kikapcsolva vagy nem elérhető")
            return
        }
        if (!isLocationEnabled()) {
            onSysLog("FIGYELEM: Helymeghatározás (GPS) ki van kapcsolva — BLE kereséshez kapcsold be!")
        }

        stopScan()
        try {
            if (adp.isDiscovering) adp.cancelDiscovery()
        } catch (_: Exception) {}

        val scanner = adp.bluetoothLeScanner
        if (scanner == null) {
            onSysLog("BLE szkenner nem elérhető")
            return
        }

        try {
            bleScanning = true
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, bleScanCb)
            onSysLog("BLE keresés indítva (10s)...")
            mainHandler.removeCallbacks(stopScanRunnable)
            mainHandler.postDelayed(stopScanRunnable, durationMs)
        } catch (e: Exception) {
            bleScanning = false
            onSysLog("BLE keresés indítási hiba: ${e.message}")
        }
    }

    fun stopScan() {
        mainHandler.removeCallbacks(stopScanRunnable)
        if (!bleScanning) return
        bleScanning = false
        try {
            adapter?.bluetoothLeScanner?.stopScan(bleScanCb)
        } catch (_: Exception) {}
        onSysLog("BLE keresés leállítva")
    }

    fun connectByMac(rawMac: String): Boolean {
        val adp = adapter
        if (adp == null || !adp.isEnabled) {
            onSysLog("Bluetooth kikapcsolva vagy nem elérhető")
            return false
        }
        val mac = rawMac.trim().uppercase(Locale.US)
        if (!BluetoothAdapter.checkBluetoothAddress(mac)) {
            onSysLog("Érvénytelen MAC cím: $mac (pl. CB:3B:AA:E0:86:1D)")
            return false
        }
        return try {
            val dev = adp.getRemoteDevice(mac)
            connectBle(dev)
            true
        } catch (e: Exception) {
            onSysLog("Direkt MAC hiba: ${e.message}")
            false
        }
    }

    fun connectBle(device: BluetoothDevice) {
        stopScan()
        disconnect()
        servicesRequested = false
        val label = device.name ?: device.address
        onState("Csatlakozás: $label...", false)
        onSysLog("BLE GATT csatlakozás: $label [${device.address}]")
        gatt = device.connectGatt(context, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        mainHandler.removeCallbacks(mtuFallbackRunnable)
        servicesRequested = false
        isConnected = false
        rxChar = null
        txChar = null
        mtuPayload = 20
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {}
        gatt = null
        onState("Nincs csatlakozva", false)
    }

    fun release() {
        stopScan()
        disconnect()
    }

    fun selectRxChar(item: GattCharItem) {
        rxChar = item.characteristic
        enableNotify(item.characteristic)
    }

    fun selectTxChar(item: GattCharItem) {
        txChar = item.characteristic
        useWriteNoResponse = item.canWriteNoRsp
        onSysLog("TX csatorna: ${item.shortLabel()} (WNR=$useWriteNoResponse)")
    }

    fun send(data: ByteArray): Boolean {
        val g = gatt ?: run {
            onSysLog("HIBA: Nincs aktív BLE kapcsolat!")
            return false
        }
        val c = txChar ?: run {
            onSysLog("HIBA: Nincs kiválasztott TX (Write) karakterisztika!")
            return false
        }
        val writeType = if (useWriteNoResponse &&
            (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        ) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

        var offset = 0
        while (offset < data.size) {
            val end = minOf(offset + mtuPayload, data.size)
            val chunk = data.copyOfRange(offset, end)
            val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(c, chunk, writeType) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                c.writeType = writeType
                @Suppress("DEPRECATION")
                c.value = chunk
                @Suppress("DEPRECATION")
                g.writeCharacteristic(c)
            }
            if (!ok) {
                onSysLog("TX írás sikertelen (offset=$offset, writeType=$writeType)")
                return false
            }
            offset = end
            if (offset < data.size) Thread.sleep(15)
        }
        return true
    }

    private fun enableNotify(ch: BluetoothGattCharacteristic) {
        val g = gatt ?: return
        g.setCharacteristicNotification(ch, true)
        val desc = ch.getDescriptor(cccdUuid)
        if (desc == null) {
            onSysLog("FIGYELEM: CCCD (0x2902) nem található ezen a jellemzőn")
            return
        }
        val value = if ((ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0)
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(desc, value)
        } else {
            @Suppress("DEPRECATION")
            desc.value = value
            @Suppress("DEPRECATION")
            g.writeDescriptor(desc)
        }
        onSysLog("RX Notify engedélyezése: ${ch.uuid.toString().substring(4, 8).uppercase(Locale.US)}")
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            mainHandler.post {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    isConnected = true
                    val label = g.device.name ?: g.device.address
                    onState(label, true)
                    onSysLog("GATT csatlakozva (status=$status), MTU kérés...")
                    servicesRequested = false
                    mainHandler.removeCallbacks(mtuFallbackRunnable)
                    mainHandler.postDelayed(mtuFallbackRunnable, 1500L)
                    if (!g.requestMtu(185)) {
                        mainHandler.removeCallbacks(mtuFallbackRunnable)
                        servicesRequested = true
                        g.discoverServices()
                    }
                } else {
                    mainHandler.removeCallbacks(mtuFallbackRunnable)
                    servicesRequested = false
                    isConnected = false
                    onState("Kapcsolat bontva ($status)", false)
                    onSysLog("BLE kapcsolat bontva (status=$status)")
                    rxChar = null
                    txChar = null
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            mainHandler.removeCallbacks(mtuFallbackRunnable)
            mtuPayload = (mtu - 3).coerceIn(20, 244)
            mainHandler.post {
                onSysLog("MTU=$mtu (payload=$mtuPayload B, status=$status), szolgáltatások keresése...")
            }
            if (!servicesRequested) {
                servicesRequested = true
                g.discoverServices()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val found = mutableListOf<GattCharItem>()
            for (svc in g.services) {
                for (ch in svc.characteristics) {
                    val item = GattCharItem(svc.uuid, ch.uuid, ch.properties, ch)
                    if (item.canNotify || item.canIndicate || item.canWrite || item.canWriteNoRsp) {
                        found.add(item)
                    }
                }
            }

            // Prioritas: FSC-BT630/ESP32 (FFF0->FFF1/FFF2) > HM10/AC6328 (FFE1) > NUS (6E40) > barmelyik
            val autoRx = found.firstOrNull {
                it.serviceUuid.toString().contains("fff0", true) &&
                    it.charUuid.toString().contains("fff1", true) && it.canNotify
            } ?: found.firstOrNull { it.charUuid.toString().contains("fff1", true) && it.canNotify }
                ?: found.firstOrNull { it.charUuid.toString().contains("ffe1", true) && it.canNotify }
                ?: found.firstOrNull { it.charUuid.toString().contains("6e400003", true) && it.canNotify }
                ?: found.firstOrNull { it.canNotify || it.canIndicate }

            val autoTx = found.firstOrNull {
                it.serviceUuid.toString().contains("fff0", true) &&
                    it.charUuid.toString().contains("fff2", true) && (it.canWriteNoRsp || it.canWrite)
            } ?: found.firstOrNull { it.charUuid.toString().contains("fff2", true) && (it.canWriteNoRsp || it.canWrite) }
                ?: found.firstOrNull { it.charUuid.toString().contains("ffe1", true) && (it.canWriteNoRsp || it.canWrite) }
                ?: found.firstOrNull { it.charUuid.toString().contains("6e400002", true) && (it.canWriteNoRsp || it.canWrite) }
                ?: found.firstOrNull { it.canWriteNoRsp || it.canWrite }

            mainHandler.post {
                onSysLog("Talált GATT csatornák: ${found.size}")
                if (autoRx != null) selectRxChar(autoRx)
                if (autoTx != null) selectTxChar(autoTx)
                onGattChars(found, autoRx, autoTx)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            mainHandler.post {
                onSysLog("CCCD Notify írás: ${if (status == BluetoothGatt.GATT_SUCCESS) "OK" else "HIBA ($status)"}")
            }
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                mainHandler.post {
                    onSysLog("BLE TX válasz hiba (status=$status)")
                }
            }
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            mainHandler.post { onRxBytes(value) }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val data = characteristic.value ?: return
            mainHandler.post { onRxBytes(data) }
        }
    }
}
