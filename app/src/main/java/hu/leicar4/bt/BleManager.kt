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
import java.util.ArrayDeque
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
    private val onScanningChanged: (Boolean) -> Unit,
    private val onScanDevice: (BleDeviceItem) -> Unit,
    private val onGattChars: (List<GattCharItem>, GattCharItem?, GattCharItem?) -> Unit,
    private val onReady: () -> Unit,
    private val onRxBytes: (ByteArray) -> Unit,
    private val onSysLog: (String) -> Unit,
    private val onUnexpectedDisconnect: (Int) -> Unit = {}
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? get() = btManager.adapter

    private var gatt: BluetoothGatt? = null
    private var bleScanning = false
    private var servicesRequested = false
    private var userDisconnect = false
    private var pendingConnectRunnable: Runnable? = null

    // Non-blocking chunked TX queue (ZERO Thread.sleep on UI thread!)
    private val txQueue = ArrayDeque<ByteArray>()
    private var txBusy = false

    var isConnected: Boolean = false
        private set
    var isReady: Boolean = false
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
            onSysLog("MTU időtúllépés, szolgáltatások keresése alap MTU-val...")
            g.discoverServices()
        }
    }
    private val txPumpRunnable = Runnable {
        txBusy = false
        pumpTxQueue()
    }
    private val readyFallbackRunnable = Runnable {
        if (isConnected && txChar != null && !isReady) {
            isReady = true
            onSysLog("CCCD fallback -> BLE kapcsolat kész")
            onReady()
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
                onScanningChanged(false)
                onSysLog("BLE keresés hiba (code=$errorCode)")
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
            onSysLog("FIGYELEM: Helymeghatározás (GPS) kikapcsolva — BLE kereséshez kapcsold be!")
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
            onScanningChanged(true)
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, bleScanCb)
            onSysLog("BLE keresés indítva (10s)...")
            mainHandler.removeCallbacks(stopScanRunnable)
            mainHandler.postDelayed(stopScanRunnable, durationMs)
        } catch (e: Exception) {
            bleScanning = false
            onScanningChanged(false)
            onSysLog("BLE keresés hiba: ${e.message}")
        }
    }

    fun stopScan() {
        mainHandler.removeCallbacks(stopScanRunnable)
        if (!bleScanning) return
        bleScanning = false
        onScanningChanged(false)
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
            onSysLog("Érvénytelen MAC cím: $mac")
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
        pendingConnectRunnable?.let { mainHandler.removeCallbacks(it) }
        val hadPrev = (gatt != null)
        disconnect(byUser = false)
        userDisconnect = false
        servicesRequested = false
        val label = device.name ?: device.address
        onState("Csatlakozás: $label...", false)
        onSysLog("BLE csatlakozás: $label [${device.address}]")

        val r = Runnable {
            pendingConnectRunnable = null
            gatt = device.connectGatt(context, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        }
        pendingConnectRunnable = r
        // Short cool-down after close() prevents Android GATT status=133 errors
        mainHandler.postDelayed(r, if (hadPrev) 220L else 30L)
    }

    fun disconnect(byUser: Boolean = true) {
        userDisconnect = byUser
        pendingConnectRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingConnectRunnable = null
        mainHandler.removeCallbacks(mtuFallbackRunnable)
        mainHandler.removeCallbacks(txPumpRunnable)
        mainHandler.removeCallbacks(readyFallbackRunnable)
        txQueue.clear()
        txBusy = false
        servicesRequested = false
        isConnected = false
        isReady = false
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
        if (gatt == null || txChar == null) {
            onSysLog("HIBA: Nincs aktív BLE TX kapcsolat!")
            return false
        }
        if (txQueue.size > 40) {
            txQueue.clear()
        }
        var offset = 0
        while (offset < data.size) {
            val end = minOf(offset + mtuPayload, data.size)
            txQueue.addLast(data.copyOfRange(offset, end))
            offset = end
        }
        mainHandler.post { pumpTxQueue() }
        return true
    }

    private fun pumpTxQueue() {
        if (txBusy) return
        val chunk = txQueue.pollFirst() ?: return
        val g = gatt ?: run { txQueue.clear(); return }
        val c = txChar ?: run { txQueue.clear(); return }

        val writeType = if (useWriteNoResponse &&
            (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        ) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

        txBusy = true
        val ok = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(c, chunk, writeType) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                c.writeType = writeType
                @Suppress("DEPRECATION")
                c.value = chunk
                @Suppress("DEPRECATION")
                g.writeCharacteristic(c)
            }
        } catch (e: Exception) {
            onSysLog("TX kivétel: ${e.message}")
            false
        }

        if (!ok) {
            onSysLog("TX írás sikertelen (writeType=$writeType)")
            txBusy = false
            txQueue.clear()
            return
        }

        // Release busy flag smoothly; for WNR pace at 18 ms, for WITH_RESPONSE fallback at 80 ms
        val paceMs = if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) 18L else 80L
        mainHandler.removeCallbacks(txPumpRunnable)
        mainHandler.postDelayed(txPumpRunnable, paceMs)
    }

    private fun enableNotify(ch: BluetoothGattCharacteristic) {
        val g = gatt ?: return
        g.setCharacteristicNotification(ch, true)
        val desc = ch.getDescriptor(cccdUuid)
        if (desc == null) {
            onSysLog("FIGYELEM: CCCD (0x2902) nem található")
            isReady = (txChar != null)
            if (isReady) onReady()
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
        mainHandler.removeCallbacks(readyFallbackRunnable)
        mainHandler.postDelayed(readyFallbackRunnable, 1200L)
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            mainHandler.post {
                if (g !== gatt) return@post
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    isConnected = true
                    isReady = false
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
                    mainHandler.removeCallbacks(txPumpRunnable)
                    mainHandler.removeCallbacks(readyFallbackRunnable)
                    txQueue.clear()
                    txBusy = false
                    servicesRequested = false
                    isConnected = false
                    isReady = false
                    rxChar = null
                    txChar = null
                    // Release Android GATT client slot cleanly to avoid status=133 leaks!
                    try { g.close() } catch (_: Exception) {}
                    gatt = null
                    onState("Bontva ($status)", false)
                    onSysLog("BLE kapcsolat bontva (status=$status)")
                    if (!userDisconnect) {
                        onUnexpectedDisconnect(status)
                    }
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            mainHandler.removeCallbacks(mtuFallbackRunnable)
            mtuPayload = (mtu - 3).coerceIn(20, 244)
            mainHandler.post {
                if (g !== gatt) return@post
                onSysLog("MTU=$mtu (payload=$mtuPayload B), szolgáltatások...")
                if (!servicesRequested) {
                    servicesRequested = true
                    g.discoverServices()
                }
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

            // Priority: FSC-BT630/ESP32 (FFF0->FFF1/FFF2) > HM10/AC6328 (FFE1) > NUS (6E40) > any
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
                if (g !== gatt) return@post
                onSysLog("GATT csatornák: ${found.size}")
                if (autoTx != null) selectTxChar(autoTx)
                if (autoRx != null) selectRxChar(autoRx)
                onGattChars(found, autoRx, autoTx)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            mainHandler.post {
                if (g !== gatt) return@post
                mainHandler.removeCallbacks(readyFallbackRunnable)
                val ok = (status == BluetoothGatt.GATT_SUCCESS)
                onSysLog("CCCD Notify: ${if (ok) "OK (kész)" else "HIBA ($status)"}")
                if (txChar != null && !isReady) {
                    try { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED) } catch (_: Exception) {}
                    isReady = true
                    onReady()
                }
            }
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            mainHandler.post {
                if (g !== gatt) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    onSysLog("BLE TX hiba (status=$status)")
                }
                mainHandler.removeCallbacks(txPumpRunnable)
                txBusy = false
                pumpTxQueue()
            }
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            mainHandler.post { if (g === gatt) onRxBytes(value) }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val data = characteristic.value ?: return
            mainHandler.post { if (g === gatt) onRxBytes(data) }
        }
    }
}
