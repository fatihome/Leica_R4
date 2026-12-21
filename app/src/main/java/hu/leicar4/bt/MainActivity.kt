package hu.leicar4.bt

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var ble: BleManager
    private val devices = mutableListOf<BleDeviceItem>()
    private lateinit var deviceAdapter: ArrayAdapter<String>
    private val gattChars = mutableListOf<GattCharItem>()
    private lateinit var charAdapter: ArrayAdapter<String>

    private val rxLineBuf = StringBuilder()
    private val telemetry = linkedMapOf<String, String>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private var rxTotalBytes = 0L
    private var txTotalBytes = 0L
    private var pingSentMs = 0L
    private var pendingDirectMac: String? = null

    private lateinit var tvConnStatus: TextView
    private lateinit var tvShutterBig: TextView
    private lateinit var tvTelemetry: TextView
    private lateinit var tvPingResult: TextView
    private lateinit var tvCalRaw: TextView
    private lateinit var tvByteCounters: TextView
    private lateinit var tvTerminal: TextView
    private lateinit var svTerm: ScrollView
    private lateinit var cbHex: CheckBox
    private lateinit var cbWriteNoRsp: CheckBox
    private lateinit var spEol: Spinner
    private lateinit var etDirectMac: EditText

    private val prefs by lazy { getSharedPreferences("leica_r4_bt", Context.MODE_PRIVATE) }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val denied = res.filterValues { !it }.keys
        if (denied.isNotEmpty()) {
            appendTerm("SYS", "Hiányzó engedély(ek): ${denied.joinToString()}")
        }
        val mac = pendingDirectMac
        pendingDirectMac = null
        if (mac != null) {
            if (hasConnectPermission()) {
                ble.connectByMac(mac)
            }
        } else if (hasScanPermission()) {
            startScanWithGpsHint()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvConnStatus = findViewById(R.id.tvConnStatus)
        tvShutterBig = findViewById(R.id.tvShutterBig)
        tvTelemetry = findViewById(R.id.tvTelemetry)
        tvPingResult = findViewById(R.id.tvPingResult)
        tvCalRaw = findViewById(R.id.tvCalRaw)
        tvByteCounters = findViewById(R.id.tvByteCounters)
        tvTerminal = findViewById(R.id.tvTerminal)
        svTerm = findViewById(R.id.svTerm)
        cbHex = findViewById(R.id.cbHex)
        cbWriteNoRsp = findViewById(R.id.cbWriteNoRsp)
        spEol = findViewById(R.id.spEol)
        etDirectMac = findViewById(R.id.etDirectMac)

        val savedMac = prefs.getString("last_mac", "CB:3B:AA:E0:86:1D") ?: "CB:3B:AA:E0:86:1D"
        etDirectMac.setText(savedMac)

        spEol.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("CRLF", "LF", "CR", "Nincs"))

        deviceAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        findViewById<ListView>(R.id.lvDevices).apply {
            adapter = deviceAdapter
            setOnItemClickListener { _, _, pos, _ ->
                if (pos in devices.indices) {
                    val item = devices[pos]
                    saveMac(item.address)
                    ble.connectBle(item.device)
                }
            }
        }

        charAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        findViewById<ListView>(R.id.lvChars).apply {
            adapter = charAdapter
            setOnItemClickListener { _, _, pos, _ ->
                if (pos in gattChars.indices) {
                    ble.selectTxChar(gattChars[pos])
                    cbWriteNoRsp.isChecked = ble.useWriteNoResponse
                }
            }
            setOnItemLongClickListener { _, _, pos, _ ->
                if (pos in gattChars.indices) {
                    ble.selectRxChar(gattChars[pos])
                }
                true
            }
        }

        ble = BleManager(
            context = this,
            onState = { text, _ -> tvConnStatus.text = text },
            onScanDevice = { incoming ->
                val idx = devices.indexOfFirst { it.address == incoming.address }
                if (idx >= 0) {
                    val prev = devices[idx]
                    val mergedName = if (incoming.name.startsWith("(") && !prev.name.startsWith("(")) prev.name else incoming.name
                    devices[idx] = incoming.copy(name = mergedName)
                } else {
                    devices.add(incoming)
                }
                val targetMac = etDirectMac.text.toString().trim()
                devices.sortWith(
                    compareByDescending<BleDeviceItem> {
                        it.address.equals(targetMac, ignoreCase = true) ||
                            it.name.contains("Feasy", true) ||
                            it.name.contains("FSC", true) ||
                            it.name.contains("Leica", true)
                    }.thenByDescending { it.rssi }
                )
                deviceAdapter.clear()
                deviceAdapter.addAll(devices.map { d ->
                    "${d.name}  (${d.rssi} dBm)\n${d.address}"
                })
            },
            onGattChars = { list, rx, tx ->
                gattChars.clear()
                gattChars.addAll(list)
                charAdapter.clear()
                charAdapter.addAll(list.map {
                    val mark = buildString {
                        if (it.charUuid == rx?.charUuid) append(" [RX]")
                        if (it.charUuid == tx?.charUuid) append(" [TX]")
                    }
                    "${it.shortLabel()}$mark\n${it.charUuid}"
                })
                cbWriteNoRsp.isChecked = ble.useWriteNoResponse
            },
            onRxBytes = { bytes -> handleRx(bytes) },
            onSysLog = { msg -> appendTerm("SYS", msg) }
        )

        setupTabs()
        setupControls()
    }

    private fun saveMac(mac: String) {
        val clean = mac.trim().uppercase(Locale.US)
        etDirectMac.setText(clean)
        prefs.edit().putString("last_mac", clean).apply()
    }

    private fun setupTabs() {
        val panels = listOf(
            findViewById<View>(R.id.panelMeter),
            findViewById<View>(R.id.panelCal),
            findViewById<View>(R.id.panelGatt),
            findViewById<View>(R.id.panelTerm)
        )
        fun show(idx: Int) = panels.forEachIndexed { i, v -> v.visibility = if (i == idx) View.VISIBLE else View.GONE }

        findViewById<Button>(R.id.tabMeter).setOnClickListener { show(0) }
        findViewById<Button>(R.id.tabCal).setOnClickListener { show(1) }
        findViewById<Button>(R.id.tabGatt).setOnClickListener { show(2) }
        findViewById<Button>(R.id.tabTerm).setOnClickListener { show(3) }
    }

    private fun setupControls() {
        findViewById<Button>(R.id.btnScan).setOnClickListener {
            devices.clear()
            deviceAdapter.clear()
            findViewById<Button>(R.id.tabGatt).performClick()
            pendingDirectMac = null
            ensurePermsAndRun()
        }
        findViewById<Button>(R.id.btnDirectConnect).setOnClickListener {
            val mac = etDirectMac.text.toString().trim().uppercase(Locale.US)
            saveMac(mac)
            if (hasConnectPermission()) {
                ble.connectByMac(mac)
            } else {
                pendingDirectMac = mac
                ensurePermsAndRun()
            }
        }
        findViewById<Button>(R.id.btnDisconnect).setOnClickListener { ble.disconnect() }
        cbWriteNoRsp.setOnCheckedChangeListener { _, checked -> ble.useWriteNoResponse = checked }

        findViewById<Button>(R.id.btnPing).setOnClickListener {
            pingSentMs = System.currentTimeMillis()
            tvPingResult.text = "PING küldve, várakozás PONG-ra..."
            sendCmd("PING")
        }
        findViewById<Button>(R.id.btnStat).setOnClickListener { sendCmd("STAT") }
        findViewById<Button>(R.id.btnShot).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Távkioldás (SHOT)")
                .setMessage("Biztosan kioldod a Leica R4 zárat az aktuális módban?")
                .setPositiveButton("Kioldás") { _, _ -> sendCmd("SHOT") }
                .setNegativeButton("Mégse", null)
                .show()
        }

        findViewById<Button>(R.id.btnMode0).setOnClickListener { sendCmd("M=0") }
        findViewById<Button>(R.id.btnMode1).setOnClickListener { sendCmd("M=1") }
        findViewById<Button>(R.id.btnMode2).setOnClickListener { sendCmd("M=2") }
        findViewById<Button>(R.id.btnCalRead).setOnClickListener { sendCmd("CAL?") }
        findViewById<Button>(R.id.btnCalSave).setOnClickListener { sendCmd("SAVE") }
        findViewById<Button>(R.id.btnCalDef).setOnClickListener { sendCmd("DEF") }
        findViewById<Button>(R.id.btnLogOn).setOnClickListener { sendCmd("L=1") }
        findViewById<Button>(R.id.btnLogOff).setOnClickListener { sendCmd("L=0") }

        findViewById<Button>(R.id.btnCalApply).setOnClickListener {
            val pairs = listOf(
                "C" to findViewById<EditText>(R.id.etCapCal).text.toString(),
                "T" to findViewById<EditText>(R.id.etCapMs).text.toString(),
                "O" to findViewById<EditText>(R.id.etEvOff).text.toString(),
                "I" to findViewById<EditText>(R.id.etIsoCal).text.toString(),
                "R" to findViewById<EditText>(R.id.etRekCal).text.toString(),
                "F" to findViewById<EditText>(R.id.etFenyCal).text.toString()
            )
            pairs.forEachIndexed { i, (k, v) ->
                if (v.isNotBlank()) {
                    tvTerminal.postDelayed({ sendCmd("$k=$v") }, i * 80L)
                }
            }
        }

        val etCmd = findViewById<EditText>(R.id.etCmd)
        findViewById<Button>(R.id.btnSend).setOnClickListener {
            val txt = etCmd.text.toString()
            if (txt.isNotEmpty()) {
                sendCmd(txt)
                etCmd.text.clear()
            }
        }
        findViewById<Button>(R.id.btnTermClear).setOnClickListener { tvTerminal.text = "" }
    }

    private fun hasScanPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasConnectPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

    private fun ensurePermsAndRun() {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            val mac = pendingDirectMac
            pendingDirectMac = null
            if (mac != null) ble.connectByMac(mac) else startScanWithGpsHint()
        } else {
            permLauncher.launch(missing.toTypedArray())
        }
    }

    private fun startScanWithGpsHint() {
        if (!ble.isLocationEnabled()) {
            Toast.makeText(this, "Kapcsold be a Helymeghatározást (GPS) a BLE kereséshez!", Toast.LENGTH_LONG).show()
        }
        ble.startScan()
    }

    private fun sendCmd(cmd: String) {
        val eol = when (spEol.selectedItemPosition) {
            0 -> "\r\n"
            1 -> "\n"
            2 -> "\r"
            else -> ""
        }
        val payload = (cmd + eol).toByteArray(Charsets.US_ASCII)
        if (ble.send(payload)) {
            txTotalBytes += payload.size
            updateCounters()
            appendTerm("TX", if (cbHex.isChecked) toHex(payload) else cmd)
        }
    }

    private fun handleRx(bytes: ByteArray) {
        rxTotalBytes += bytes.size
        updateCounters()
        if (cbHex.isChecked) appendTerm("RX", toHex(bytes))

        val chunk = String(bytes, Charsets.US_ASCII)
        for (ch in chunk) {
            if (ch == '\r' || ch == '\n') {
                if (rxLineBuf.isNotEmpty()) {
                    val line = rxLineBuf.toString().trim()
                    rxLineBuf.clear()
                    if (!cbHex.isChecked) appendTerm("RX", line)
                    parseLine(line)
                }
            } else {
                rxLineBuf.append(ch)
            }
        }
    }

    private fun parseLine(line: String) {
        if (line == "PONG" && pingSentMs > 0L) {
            val rtt = System.currentTimeMillis() - pingSentMs
            tvPingResult.text = "PING OK: $rtt ms (kétirányú BT működik!)"
            return
        }
        if (line.startsWith("CAL:")) {
            tvCalRaw.text = line
            line.removePrefix("CAL:").split(",").forEach { kv ->
                val p = kv.split("=")
                if (p.size == 2) {
                    val v = p[1].trimStart('0').ifEmpty { "0" }
                    when (p[0]) {
                        "I" -> findViewById<EditText>(R.id.etIsoCal).setText(v)
                        "R" -> findViewById<EditText>(R.id.etRekCal).setText(v)
                        "F" -> findViewById<EditText>(R.id.etFenyCal).setText(v)
                        "O" -> findViewById<EditText>(R.id.etEvOff).setText(v)
                        "T" -> findViewById<EditText>(R.id.etCapMs).setText(v)
                        "C" -> findViewById<EditText>(R.id.etCapCal).setText(v)
                    }
                }
            }
            return
        }
        val sep = line.indexOf(':')
        if (sep > 0) {
            val key = line.substring(0, sep).trim()
            val value = line.substring(sep + 1).trim()
            telemetry[key] = value
            refreshTelemetryUi()
        }
    }

    private fun refreshTelemetryUi() {
        val ev = telemetry["Z.Seb_EV"]?.toIntOrNull()
        tvShutterBig.text = evToShutterLabel(ev)

        val capR = telemetry["CapR"]?.toIntOrNull()
        val capRangeTxt = when (capR) {
            0 -> "R0 (1 ms)"
            1 -> "R1 (4 ms)"
            2 -> "R2 (16 ms)"
            3 -> "R3 (64 ms)"
            4 -> "R4 (256 ms)"
            else -> "-"
        }
        val modeM = when (telemetry["ModeM"]?.toIntOrNull()) {
            0 -> "0 (AN6 direkt)"
            1 -> "1 (RF3/AN8 Kondi Fix)"
            2 -> "2 (RF3/AN8 Kondi Auto)"
            else -> telemetry["ModeM"] ?: "-"
        }
        val fenyAdc = telemetry["Feny"]?.split(".")?.let {
            if (it.size == 2) ((it[0].toIntOrNull() ?: 0) * 256 + (it[1].toIntOrNull() ?: 0)).toString()
            else telemetry["Feny"]
        } ?: "-"

        tvTelemetry.text = """
            Mód tárcsa : ${modeDialLabel(telemetry["Mod"]?.toIntOrNull())} (raw=${telemetry["Mod"] ?: "-"})
            Fénymérés  : $modeM
            Kondi sáv  : $capRangeTxt
            Fény ADC   : $fenyAdc  (${telemetry["Feny"] ?: "-"})   EV=${telemetry["Feny_EV"] ?: "-"}
            ISO        : ${telemetry["ISO"] ?: "-"}   EV=${telemetry["ISO_EV"] ?: "-"}
            Rekesz     : ${telemetry["Rek"] ?: "-"}   EV=${telemetry["Rek_EV"] ?: "-"}
            Idő tárcsa : ${telemetry["Ido"] ?: "-"}
            Z.Seb_EV   : ${telemetry["Z.Seb_EV"] ?: "-"}   M.Z.Seb=${telemetry["M.Z.Seb"] ?: "-"}
        """.trimIndent()
    }

    private fun evToShutterLabel(ev: Int?): String = when {
        ev == null -> "---"
        ev < 40 -> ">15s"
        ev < 60 -> "15s"
        ev < 80 -> "4s"
        ev < 95 -> "1s"
        ev < 105 -> "1/2"
        ev < 115 -> "1/4"
        ev < 125 -> "1/8"
        ev < 135 -> "1/15"
        ev < 145 -> "1/30"
        ev < 155 -> "1/60"
        ev < 165 -> "1/125"
        ev < 175 -> "1/250"
        ev < 185 -> "1/500"
        ev < 195 -> "1/1000"
        ev < 205 -> "1/2000"
        ev < 215 -> "1/4000"
        else -> "1/8000"
    }

    private fun modeDialLabel(raw: Int?): String = when {
        raw == null -> "-"
        raw < 1 -> "P (Program)"
        raw < 5 -> "KA"
        raw < 15 -> "A (Rekesz előv.)"
        raw < 20 -> "T (Idő előv.)"
        raw > 200 -> "M (Manuális)"
        else -> "Átmeneti ($raw)"
    }

    private fun updateCounters() {
        tvByteCounters.text = "RX: $rxTotalBytes B | TX: $txTotalBytes B | BLE MTU=${ble.mtuPayload}"
    }

    private fun appendTerm(tag: String, msg: String) {
        val ts = timeFmt.format(Date())
        tvTerminal.append("[$ts] $tag: $msg\n")
        if (tvTerminal.text.length > 12000) {
            tvTerminal.text = tvTerminal.text.takeLast(8000)
        }
        svTerm.post { svTerm.fullScroll(View.FOCUS_DOWN) }
    }

    private fun toHex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }

    override fun onDestroy() {
        ble.release()
        super.onDestroy()
    }
}
