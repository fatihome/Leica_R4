package hu.leicar4.bt

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID

data class BleDeviceItem(val name: String, val address: String, val rssi: Int, val device: BluetoothDevice)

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
        return "${charUuid.toString().substring(4, 8).uppercase()} [$flags]"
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
    private var scanning = false

    var rxChar: BluetoothGattCharacteristic? = null
    var txChar: BluetoothGattCharacteristic? = null
    var useWriteNoResponse = true
    var mtuPayload = 20
        private set

    private val cccdUuid = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device ?: return
            val name = dev.name ?: result.scanRecord?.deviceName ?: "(Névtelen)"
            mainHandler.post { onScanDevice(BleDeviceItem(name, dev.address, result.rssi, dev)) }
        }
    }

    fun startScan(durationMs: Long = 8000L) {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null || adapter?.isEnabled != true) {
            onSysLog("Bluetooth kikapcsolva vagy nem elérhető")
            return
        }
        stopScan()
        scanning = true
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, scanCb)
        onSysLog("BLE keresés indítva...")
        mainHandler.postDelayed({ stopScan() }, durationMs)
    }

    fun stopScan() {
        if (!scanning) return
        scanning = false
        try { adapter?.bluetoothLeScanner?.stopScan(scanCb) } catch (_: Exception) {}
        onSysLog("BLE keresés leállítva")
    }

    fun connect(device: BluetoothDevice) {
        stopScan()
        disconnect()
        onState("Csatlakozás: ${device.name ?: device.address}...", false)
        gatt = device.connectGatt(context, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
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

    fun selectRxChar(item: GattCharItem) {
        rxChar = item.characteristic
        enableNotify(item.characteristic)
    }

    fun selectTxChar(item: GattCharItem) {
        txChar = item.characteristic
        useWriteNoResponse = item.canWriteNoRsp && !item.canWrite
        onSysLog("TX csatorna: ${item.shortLabel()} (WNR=$useWriteNoResponse)")
    }

    fun send(data: ByteArray): Boolean {
        val g = gatt ?: return false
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
        onSysLog("RX Notify engedélyezése: ${ch.uuid.toString().substring(4, 8).uppercase()}")
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            mainHandler.post {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    onState("Csatlakozva (${g.device.name ?: g.device.address})", true)
                    onSysLog("GATT csatlakozva (status=$status), MTU kérés...")
                    g.requestMtu(185)
                } else {
                    onState("Kapcsolat bontva (status=$status)", false)
                    onSysLog("Kapcsolat bontva (status=$status)")
                    rxChar = null
                    txChar = null
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            mtuPayload = (mtu - 3).coerceIn(20, 244)
            mainHandler.post {
                onSysLog("MTU=$mtu (payload=$mtuPayload B), szolgáltatások keresése...")
            }
            g.discoverServices()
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
            val autoRx = found.firstOrNull { it.charUuid.toString().contains("fff1", true) && it.canNotify }
                ?: found.firstOrNull { it.charUuid.toString().contains("ffe1", true) && it.canNotify }
                ?: found.firstOrNull { it.canNotify || it.canIndicate }

            val autoTx = found.firstOrNull { it.charUuid.toString().contains("fff2", true) && (it.canWrite || it.canWriteNoRsp) }
                ?: found.firstOrNull { it.charUuid.toString().contains("ffe1", true) && (it.canWrite || it.canWriteNoRsp) }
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
