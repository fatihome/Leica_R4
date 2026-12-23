package hu.leicar4.bt

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var ble: BleManager

    // Top bar
    private lateinit var viewConnDot: View
    private lateinit var tvConnStatus: TextView
    private lateinit var tvFwVer: TextView

    // Tab 1: Meter
    private lateinit var tvModeBadge: TextView
    private lateinit var tvSafetyBadge: TextView
    private lateinit var tvEvBadge: TextView
    private lateinit var tvShutterBig: TextView
    private lateinit var tvSubShutter: TextView
    private lateinit var tvApertureVal: TextView
    private lateinit var tvIsoVal: TextView
    private lateinit var tvAuxLbl: TextView
    private lateinit var tvAuxVal: TextView
    private lateinit var tvTelemetry: TextView
    private lateinit var tvPingResult: TextView

    // Tab 2: Cal & AP
    private lateinit var tvCalRaw: TextView
    private lateinit var tvApMsSummary: TextView
    private lateinit var etApFields: List<EditText>

    // Tab 3: Spectrum / OTF / Test
    private lateinit var spectrumView: SpectrumBarView
    private lateinit var tvAsStatus: TextView
    private lateinit var tvAsMetrics: TextView
    private lateinit var spAsGain: Spinner
    private lateinit var tvOtfDiag: TextView
    private lateinit var etServiceVal: EditText
    private lateinit var spTestBlock: Spinner
    private lateinit var tvTestPrompt: TextView

    // Tab 4: BT / GATT
    private lateinit var etDirectMac: EditText
    private lateinit var cbWriteNoRsp: CheckBox
    private lateinit var tvByteCounters: TextView

    // Tab 5: Terminal
    private lateinit var tvTerminal: TextView
    private lateinit var svTerm: ScrollView
    private lateinit var cbHex: CheckBox
    private lateinit var spEol: Spinner

    // Data state
    private val devices = mutableListOf<BleDeviceItem>()
    private lateinit var deviceAdapter: ArrayAdapter<String>
    private val gattChars = mutableListOf<GattCharItem>()
    private lateinit var charAdapter: ArrayAdapter<String>

    private val telemetry = LinkedHashMap<String, String>()
    private val csvData = LinkedHashMap<String, String>()
    private val dispData = LinkedHashMap<String, String>()

    private var otfPreLine = "-"
    private var otfTimLine = "-"
    private var otfFlmLine = "-"
    private var diagLine = "-"

    private val rxLineBuf = StringBuilder()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private var rxTotalBytes = 0L
    private var txTotalBytes = 0L
    private var pingSentMs = 0L
    private var pendingAction: (() -> Unit)? = null

    private val testBlockCmds = arrayOf(
        "TEST",
        "TEST ISO",
        "TEST REK",
        "TEST MOD",
        "TEST IDO",
        "TEST LIGHT",
        "TEST IO",
        "TEST SHUTTER",
        "TEST APERTURE"
    )

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val denied = res.filterValues { !it }.keys
        if (denied.isEmpty()) {
            pendingAction?.invoke()
        } else {
            appendTerm("SYS", "Hiányzó engedélyek: ${denied.joinToString()}")
            Toast.makeText(this, "Engedélyezd a Bluetooth/Hely hozzáférést!", Toast.LENGTH_LONG).show()
        }
        pendingAction = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        setupListsAndSpinners()
        initBle()
        setupTabs()
        setupControls()
        updateApSummary()
    }

    private fun bindViews() {
        viewConnDot = findViewById(R.id.viewConnDot)
        tvConnStatus = findViewById(R.id.tvConnStatus)
        tvFwVer = findViewById(R.id.tvFwVer)

        tvModeBadge = findViewById(R.id.tvModeBadge)
        tvSafetyBadge = findViewById(R.id.tvSafetyBadge)
        tvEvBadge = findViewById(R.id.tvEvBadge)
        tvShutterBig = findViewById(R.id.tvShutterBig)
        tvSubShutter = findViewById(R.id.tvSubShutter)
        tvApertureVal = findViewById(R.id.tvApertureVal)
        tvIsoVal = findViewById(R.id.tvIsoVal)
        tvAuxLbl = findViewById(R.id.tvAuxLbl)
        tvAuxVal = findViewById(R.id.tvAuxVal)
        tvTelemetry = findViewById(R.id.tvTelemetry)
        tvPingResult = findViewById(R.id.tvPingResult)

        tvCalRaw = findViewById(R.id.tvCalRaw)
        tvApMsSummary = findViewById(R.id.tvApMsSummary)
        etApFields = listOf(
            findViewById(R.id.etAp0),
            findViewById(R.id.etAp1),
            findViewById(R.id.etAp2),
            findViewById(R.id.etAp3),
            findViewById(R.id.etAp4),
            findViewById(R.id.etAp5),
            findViewById(R.id.etAp6)
        )

        spectrumView = findViewById(R.id.spectrumView)
        tvAsStatus = findViewById(R.id.tvAsStatus)
        tvAsMetrics = findViewById(R.id.tvAsMetrics)
        spAsGain = findViewById(R.id.spAsGain)
        tvOtfDiag = findViewById(R.id.tvOtfDiag)
        etServiceVal = findViewById(R.id.etServiceVal)
        spTestBlock = findViewById(R.id.spTestBlock)
        tvTestPrompt = findViewById(R.id.tvTestPrompt)

        etDirectMac = findViewById(R.id.etDirectMac)
        cbWriteNoRsp = findViewById(R.id.cbWriteNoRsp)
        tvByteCounters = findViewById(R.id.tvByteCounters)

        tvTerminal = findViewById(R.id.tvTerminal)
        svTerm = findViewById(R.id.svTerm)
        cbHex = findViewById(R.id.cbHex)
        spEol = findViewById(R.id.spEol)
    }

    private fun setupListsAndSpinners() {
        val prefs = getSharedPreferences("leicar4_bt", MODE_PRIVATE)
        etDirectMac.setText(prefs.getString("last_mac", "CB:3B:AA:E0:86:1D"))

        spEol.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("CR+LF (\\r\\n)", "LF (\\n)", "CR (\\r)", "Nincs")
        )

        val gainLabels = listOf(
            "0 : 0.5x", "1 : 1x", "2 : 2x", "3 : 4x", "4 : 8x",
            "5 : 16x", "6 : 32x", "7 : 64x (alap)", "8 : 128x", "9 : 256x", "10 : 512x"
        )
        spAsGain.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            gainLabels
        )
        spAsGain.setSelection(7)

        val testLabels = listOf(
            "Teljes teszt (51 lépés)",
            "ISO tárcsa (14 lépés)",
            "Rekesz tárcsa (9 lépés)",
            "Mód tárcsa (5 lépés)",
            "Idő tárcsa (14 lépés)",
            "Fényszenzor (6 lépés)",
            "Digitális I/O (3 lépés)",
            "Záridő Timer1 (13 lépés)",
            "Rekeszmágnes OTF (14 lépés)"
        )
        spTestBlock.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            testLabels
        )

        deviceAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        findViewById<ListView>(R.id.lvDevices).apply {
            adapter = deviceAdapter
            setOnItemClickListener { _, _, pos, _ ->
                devices.getOrNull(pos)?.let { item ->
                    saveMac(item.address)
                    ble.connectBle(item.device)
                }
            }
        }

        charAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        findViewById<ListView>(R.id.lvChars).apply {
            adapter = charAdapter
            setOnItemClickListener { _, _, pos, _ ->
                gattChars.getOrNull(pos)?.let { ch ->
                    if (ch.canWrite || ch.canWriteNoRsp) {
                        ble.selectTxChar(ch)
                        cbWriteNoRsp.isChecked = ble.useWriteNoResponse
                        Toast.makeText(this@MainActivity, "TX: ${ch.shortLabel()}", Toast.LENGTH_SHORT).show()
                    } else if (ch.canNotify || ch.canIndicate) {
                        ble.selectRxChar(ch)
                        Toast.makeText(this@MainActivity, "RX: ${ch.shortLabel()}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            setOnItemLongClickListener { _, _, pos, _ ->
                gattChars.getOrNull(pos)?.let { ch ->
                    if (ch.canNotify || ch.canIndicate) {
                        ble.selectRxChar(ch)
                        Toast.makeText(this@MainActivity, "RX Notify: ${ch.shortLabel()}", Toast.LENGTH_SHORT).show()
                    }
                }
                true
            }
        }

        cbWriteNoRsp.setOnCheckedChangeListener { _, isChecked ->
            ble.useWriteNoResponse = isChecked
        }

        val apWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { updateApSummary() }
        }
        etApFields.forEach { it.addTextChangedListener(apWatcher) }
    }

    private fun initBle() {
        ble = BleManager(
            context = this,
            onState = { text, connected ->
                tvConnStatus.text = text
                viewConnDot.setBackgroundResource(
                    if (connected) R.drawable.bg_status_dot_on else R.drawable.bg_status_dot_off
                )
            },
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
                            it.name.contains("Leica", true) ||
                            it.name.contains("FSC", true) ||
                            it.name.contains("Feasy", true) ||
                            it.name.contains("ESP32", true) ||
                            it.name.contains("VG6328", true) ||
                            it.name.contains("AC6328", true)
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
                updateCounters()
            },
            onRxBytes = { bytes -> handleRx(bytes) },
            onSysLog = { msg -> appendTerm("SYS", msg) }
        )
    }

    private fun saveMac(mac: String) {
        val clean = mac.trim().uppercase(Locale.US)
        etDirectMac.setText(clean)
        getSharedPreferences("leicar4_bt", MODE_PRIVATE).edit().putString("last_mac", clean).apply()
    }

    private fun setupTabs() {
        val panels = listOf<View>(
            findViewById(R.id.panelMeter),
            findViewById(R.id.panelCal),
            findViewById(R.id.panelSpec),
            findViewById(R.id.panelGatt),
            findViewById(R.id.panelTerm)
        )
        val buttons = listOf<MaterialButton>(
            findViewById(R.id.tabMeter),
            findViewById(R.id.tabCal),
            findViewById(R.id.tabSpec),
            findViewById(R.id.tabGatt),
            findViewById(R.id.tabTerm)
        )

        val activeBg = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.leica_red))
        val idleBg = ColorStateList.valueOf(Color.TRANSPARENT)
        val activeTxt = Color.WHITE
        val idleTxt = ContextCompat.getColor(this, R.color.text_secondary)

        fun show(idx: Int) {
            panels.forEachIndexed { i, v -> v.visibility = if (i == idx) View.VISIBLE else View.GONE }
            buttons.forEachIndexed { i, b ->
                b.backgroundTintList = if (i == idx) activeBg else idleBg
                b.setTextColor(if (i == idx) activeTxt else idleTxt)
            }
        }

        buttons.forEachIndexed { idx, btn ->
            btn.setOnClickListener { show(idx) }
        }
        show(0)
    }

    private fun setupControls() {
        // Top bar
        findViewById<Button>(R.id.btnScan).setOnClickListener {
            devices.clear()
            deviceAdapter.clear()
            findViewById<Button>(R.id.tabGatt).performClick()
            ensurePermsAndRun { startScanWithGpsHint() }
        }
        findViewById<Button>(R.id.btnDisconnect).setOnClickListener { ble.disconnect() }

        // Tab 1: Meter
        findViewById<Button>(R.id.btnPing).setOnClickListener {
            pingSentMs = System.currentTimeMillis()
            tvPingResult.text = "PING..."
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
        findViewById<Button>(R.id.btnLogOff).setOnClickListener { sendCmd("L=0") }
        findViewById<Button>(R.id.btnLogOn).setOnClickListener { sendCmd("L=1") }
        findViewById<Button>(R.id.btnLogCompact).setOnClickListener { sendCmd("L=2") }

        // Tab 2: Cal & AP
        findViewById<Button>(R.id.btnMode0).setOnClickListener { sendCmd("M=0") }
        findViewById<Button>(R.id.btnMode1).setOnClickListener { sendCmd("M=1") }
        findViewById<Button>(R.id.btnMode2).setOnClickListener { sendCmd("M=2") }
        findViewById<Button>(R.id.btnAsOn).setOnClickListener { sendCmd("A=1") }
        findViewById<Button>(R.id.btnAsOff).setOnClickListener { sendCmd("A=0") }

        findViewById<Button>(R.id.btnCalRead).setOnClickListener { sendCmd("CAL?") }
        findViewById<Button>(R.id.btnZero).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Sötétpadló kalibráció (ZERO)")
                .setMessage("Takard le teljesen az objektívet és a keresőt, majd indítsd a ZERO mérést!")
                .setPositiveButton("Mérés") { _, _ -> sendCmd("ZERO") }
                .setNegativeButton("Mégse", null)
                .show()
        }
        findViewById<Button>(R.id.btnCalSave).setOnClickListener { sendCmd("SAVE") }
        findViewById<Button>(R.id.btnCalDef).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Alapértelmezés (DEF)")
                .setMessage("Visszaállítod a gyári/bemért alapértékeket (C=83, S=72, D0=3, D4=4, AP0..AP6)?")
                .setPositiveButton("Visszaállít") { _, _ -> sendCmd("DEF") }
                .setNegativeButton("Mégse", null)
                .show()
        }

        findViewById<Button>(R.id.btnCalApply).setOnClickListener {
            val fields = listOf(
                "C" to findViewById<EditText>(R.id.etCapCal).text.toString(),
                "S" to findViewById<EditText>(R.id.etSelOff).text.toString(),
                "Z" to findViewById<EditText>(R.id.etDark0).text.toString(),
                "D" to findViewById<EditText>(R.id.etDark4).text.toString(),
                "I" to findViewById<EditText>(R.id.etIsoCal).text.toString(),
                "R" to findViewById<EditText>(R.id.etRekCal).text.toString(),
                "F" to findViewById<EditText>(R.id.etFenyCal).text.toString(),
                "O" to findViewById<EditText>(R.id.etEvOff).text.toString(),
                "T" to findViewById<EditText>(R.id.etCapMs).text.toString()
            )
            val parts = fields.mapNotNull { (k, raw) ->
                val v = raw.trim().toIntOrNull()
                if (v != null) "$k=$v" else null
            }
            if (parts.isNotEmpty()) {
                // Egysoros atomi SET: parancs + automatikus EEPROM mentes (max 78 char)
                sendCmd("SET:" + parts.joinToString(","))
            }
        }

        findViewById<Button>(R.id.btnApRead).setOnClickListener { sendCmd("AP?") }
        findViewById<Button>(R.id.btnApSave).setOnClickListener {
            val cmds = mutableListOf<String>()
            etApFields.forEachIndexed { idx, et ->
                val v = et.text.toString().trim().toIntOrNull()
                if (v != null && v in 0..240) {
                    cmds.add("AP$idx=$v")
                }
            }
            if (cmds.isEmpty()) {
                Toast.makeText(this, "Adj meg 0..240 közötti értékeket!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            cmds.add("SAVE")
            cmds.forEachIndexed { i, cmd ->
                tvTerminal.postDelayed({ sendCmd(cmd) }, i * 110L)
            }
        }

        // Tab 3: Spectrum / OTF / Service / Test
        findViewById<Button>(R.id.btnAsMeasure).setOnClickListener {
            val g = spAsGain.selectedItemPosition
            tvAsStatus.text = "Mérés (G=$g)..."
            sendCmd("AS $g")
        }
        findViewById<Button>(R.id.btnOtf0).setOnClickListener { sendCmd("OTF 0") }
        findViewById<Button>(R.id.btnOtf).setOnClickListener { sendCmd("OTF") }
        findViewById<Button>(R.id.btnDiag).setOnClickListener { sendCmd("DIAG") }

        findViewById<Button>(R.id.btnShu).setOnClickListener {
            val v = etServiceVal.text.toString().trim()
            if (v.isNotEmpty()) sendCmd("SHU=$v")
        }
        findViewById<Button>(R.id.btnShm).setOnClickListener {
            val v = etServiceVal.text.toString().trim()
            if (v.isNotEmpty()) sendCmd("SHM=$v")
        }
        findViewById<Button>(R.id.btnApu).setOnClickListener {
            val v = etServiceVal.text.toString().trim().uppercase(Locale.US)
            if (v.isNotEmpty()) sendCmd("APU=$v")
        }

        findViewById<Button>(R.id.btnTestStart).setOnClickListener {
            val idx = spTestBlock.selectedItemPosition.coerceIn(0, testBlockCmds.lastIndex)
            sendCmd(testBlockCmds[idx])
        }
        findViewById<Button>(R.id.btnTestOk).setOnClickListener { sendCmd("OK") }
        findViewById<Button>(R.id.btnTestSkip).setOnClickListener { sendCmd("SKIP") }
        findViewById<Button>(R.id.btnTestPrev).setOnClickListener { sendCmd("PREV") }
        findViewById<Button>(R.id.btnTestExit).setOnClickListener { sendCmd("EXIT") }

        // Tab 4: BT / GATT
        findViewById<Button>(R.id.btnDirectConnect).setOnClickListener {
            val mac = etDirectMac.text.toString().trim()
            ensurePermsAndRun {
                if (ble.connectByMac(mac)) saveMac(mac)
            }
        }

        // Tab 5: Terminal
        findViewById<Button>(R.id.btnQPing).setOnClickListener { sendCmd("PING") }
        findViewById<Button>(R.id.btnQStat).setOnClickListener { sendCmd("STAT") }
        findViewById<Button>(R.id.btnQCal).setOnClickListener { sendCmd("CAL?") }
        findViewById<Button>(R.id.btnQAs).setOnClickListener { sendCmd("AS") }
        findViewById<Button>(R.id.btnQOtf).setOnClickListener { sendCmd("OTF 0") }
        findViewById<Button>(R.id.btnQDiag).setOnClickListener { sendCmd("DIAG") }
        findViewById<Button>(R.id.btnQAp).setOnClickListener { sendCmd("AP?") }

        val etCmd = findViewById<EditText>(R.id.etCmd)
        findViewById<Button>(R.id.btnSend).setOnClickListener {
            val txt = etCmd.text.toString().trim()
            if (txt.isNotEmpty()) {
                sendCmd(txt)
                etCmd.setText("")
            }
        }
        findViewById<Button>(R.id.btnTermCopy).setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("LeicaR4 Log", tvTerminal.text.toString()))
            Toast.makeText(this, "Terminál napló vágólapra másolva", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnTermClear).setOnClickListener { tvTerminal.text = "" }
    }

    private fun hasScanPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasConnectPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

    private fun ensurePermsAndRun(action: () -> Unit) {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            needed += Manifest.permission.BLUETOOTH_SCAN
            needed += Manifest.permission.BLUETOOTH_CONNECT
            needed += Manifest.permission.ACCESS_FINE_LOCATION
        } else {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
            needed += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty() || (hasScanPermission() && hasConnectPermission())) {
            action()
        } else {
            pendingAction = action
            permLauncher.launch(missing.toTypedArray())
        }
    }

    private fun startScanWithGpsHint() {
        if (!ble.isLocationEnabled()) {
            Toast.makeText(this, "Kapcsold be a Helymeghatározást (GPS) a BLE kereséshez!", Toast.LENGTH_LONG).show()
        }
        ble.startScan(10000L)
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
        if (cbHex.isChecked) {
            appendTerm("RX", toHex(bytes))
        }
        val chunk = String(bytes, Charsets.US_ASCII)
        for (ch in chunk) {
            if (ch == '\r' || ch == '\n') {
                if (rxLineBuf.isNotEmpty()) {
                    val line = rxLineBuf.toString().trim()
                    rxLineBuf.setLength(0)
                    if (!cbHex.isChecked) appendTerm("RX", line)
                    parseLine(line)
                }
            } else {
                rxLineBuf.append(ch)
            }
        }
    }

    private fun parseLine(line: String) {
        if (line.startsWith("LEICA_R4_")) {
            tvFwVer.text = line.removePrefix("LEICA_R4_")
            return
        }
        if (line == "PONG" && pingSentMs > 0L) {
            val rtt = System.currentTimeMillis() - pingSentMs
            tvPingResult.text = "PING OK: $rtt ms"
            return
        }
        if (line.startsWith("DISP:")) {
            parseDispLine(line.removePrefix("DISP:"))
            return
        }
        if (line.startsWith("CSV:")) {
            parseCsvLine(line.removePrefix("CSV:"))
            return
        }
        if (line.startsWith("CAL:")) {
            parseCalLine(line)
            return
        }
        if (line.startsWith("AP:")) {
            parseApLine(line.removePrefix("AP:"))
            return
        }
        if (line.startsWith("AS:")) {
            parseAsLine(line.removePrefix("AS:"))
            return
        }
        if (line.startsWith("OTF_PRE:")) {
            otfPreLine = line.removePrefix("OTF_PRE:")
            refreshOtfDiagUi()
            return
        }
        if (line.startsWith("OTF_TIM:")) {
            otfTimLine = line.removePrefix("OTF_TIM:")
            refreshOtfDiagUi()
            return
        }
        if (line.startsWith("OTF_FLM:")) {
            otfFlmLine = line.removePrefix("OTF_FLM:")
            refreshOtfDiagUi()
            return
        }
        if (line.startsWith("DIAG:")) {
            diagLine = line.removePrefix("DIAG:")
            refreshOtfDiagUi()
            return
        }
        if (line.startsWith("ASK:") || line.startsWith("T:") || line.startsWith("=== TEST_")) {
            tvTestPrompt.text = line
            return
        }
        if (line.startsWith("OK:ZERO")) {
            tvCalRaw.text = line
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

    private fun parseDispLine(body: String) {
        dispData.clear()
        body.trim().split(Regex("\\s+")).forEach { tok ->
            val eq = tok.indexOf('=')
            if (eq > 0) {
                dispData[tok.substring(0, eq)] = tok.substring(eq + 1)
            }
        }
        val mod = dispData["MOD"] ?: "-"
        val ev = dispData["EV"] ?: "--.-"
        val iso = dispData["ISO"] ?: "---"
        val fRaw = dispData["F"] ?: "--"
        val tRaw = dispData["T"] ?: "---"
        val m3 = dispData["M3"]
        val setT = dispData["SET"]

        val safety = tRaw.endsWith("*")
        val tClean = tRaw.removeSuffix("*")

        tvModeBadge.text = "MOD: $mod"
        tvSafetyBadge.visibility = if (safety) View.VISIBLE else View.GONE
        tvEvBadge.text = "EV $ev"
        tvShutterBig.text = tClean
        tvApertureVal.text = "f/$fRaw"
        tvIsoVal.text = iso

        when {
            m3 != null -> {
                tvAuxLbl.text = "M3 REKESZ"
                tvAuxVal.text = m3
            }
            setT != null -> {
                tvAuxLbl.text = "TÁRCSA SET"
                tvAuxVal.text = setT
            }
            else -> {
                tvAuxLbl.text = "MÉRÉS"
                tvAuxVal.text = if (mod == "A-S" || mod == "M") "Spot" else "Integráló"
            }
        }

        val subInfo = buildString {
            append("DISP: $mod | EV100=$ev | ISO $iso | f/$fRaw")
            if (safety) append(" | Safety Shift")
        }
        tvSubShutter.text = subInfo
    }

    private fun parseCsvLine(body: String) {
        csvData.clear()
        body.split(",").forEach { tok ->
            val eq = tok.indexOf('=')
            if (eq > 0) {
                csvData[tok.substring(0, eq)] = tok.substring(eq + 1)
            } else if (tok.startsWith("M") && tok.length == 2) {
                csvData["M"] = tok.substring(1)
            } else if (tok.startsWith("R") && tok.length == 2) {
                csvData["R"] = tok.substring(1)
            }
        }
        refreshTelemetryUi()
    }

    private fun parseCalLine(line: String) {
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
                    "Z" -> findViewById<EditText>(R.id.etDark0).setText(v)
                    "D" -> findViewById<EditText>(R.id.etDark4).setText(v)
                    "S" -> findViewById<EditText>(R.id.etSelOff).setText(v)
                }
            }
        }
    }

    private fun parseApLine(body: String) {
        body.split(",").forEach { kv ->
            val p = kv.split("=")
            if (p.size == 2) {
                val idx = p[0].toIntOrNull()
                val v = p[1].trimStart('0').ifEmpty { "0" }
                if (idx != null && idx in etApFields.indices) {
                    etApFields[idx].setText(v)
                }
            }
        }
        updateApSummary()
    }

    private fun updateApSummary() {
        val parts = etApFields.mapIndexed { idx, et ->
            val steps = et.text.toString().trim().toIntOrNull()
            val ms = if (steps != null) String.format(Locale.US, "%.2fms", steps * 0.25) else "--"
            val evLbl = if (idx == 0) "0" else "-$idx"
            "$evLbl:$ms"
        }
        tvApMsSummary.text = parts.take(4).joinToString("  ") + "\n" + parts.drop(4).joinToString("  ")
    }

    private fun parseAsLine(body: String) {
        if (body.startsWith("NO_BUS")) {
            tvAsStatus.text = "NO_BUS (nincs pull-up)"
            tvAsMetrics.text = "AS7341: I2C vonal alacsony (ellenőrizd az R171/R173 3.3V átkötést és a bekötést)."
            spectrumView.clearData()
            return
        }
        if (body.startsWith("NONE") || body.startsWith("ERR")) {
            tvAsStatus.text = body
            tvAsMetrics.text = "AS7341 nem válaszol ($body). A kamera fagyás nélkül tovább működik."
            spectrumView.clearData()
            return
        }

        val map = LinkedHashMap<String, Int>()
        body.split(",").forEach { kv ->
            val p = kv.split("=")
            if (p.size == 2) {
                p[1].toIntOrNull()?.let { map[p[0]] = it }
            }
        }
        val keys = arrayOf("F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "CLR", "NIR")
        val arr = IntArray(10) { idx -> map[keys[idx]] ?: 0 }
        spectrumView.setChannels(arr)

        val id = map["ID"] ?: 0
        val g = map["G"] ?: 0
        val clr = arr[8]
        val nir = arr[9]
        val maxCh = arr.maxOrNull() ?: 0
        val nirPct = if (clr > 0) String.format(Locale.US, "%.1f%%", nir * 100.0 / clr) else "-"
        val sat = if (maxCh >= 29500) "  [TELÍTÉS!]" else ""

        tvAsStatus.text = "ID=$id  G=$g$sat"
        tvAsMetrics.text = "F1=${arr[0]}  F2=${arr[1]}  F3=${arr[2]}  F4=${arr[3]}  F5=${arr[4]}\n" +
            "F6=${arr[5]}  F7=${arr[6]}  F8=${arr[7]}  CLR=$clr  NIR=$nir (NIR/CLR=$nirPct)"
    }

    private fun refreshOtfDiagUi() {
        tvOtfDiag.text = "PRE : $otfPreLine\nTIM : $otfTimLine\nFLM : $otfFlmLine\nDIAG: $diagLine"
    }

    private fun refreshTelemetryUi() {
        val capR = (csvData["R"] ?: telemetry["CapR"])?.toIntOrNull()
        val capRangeTxt = when (capR) {
            0 -> "R0 (1 ms)"
            1 -> "R1 (4 ms)"
            2 -> "R2 (16 ms)"
            3 -> "R3 (64 ms)"
            4 -> "R4 (256 ms)"
            5 -> "R5 (1024 ms)"
            else -> "-"
        }
        val modeM = when ((csvData["M"] ?: telemetry["ModeM"])?.toIntOrNull()) {
            0 -> "M0 (AN6 direkt)"
            1 -> "M1 (Kondi Fix)"
            2 -> "M2 (Kondi 6-sáv Auto)"
            else -> csvData["M"] ?: telemetry["ModeM"] ?: "-"
        }
        val raw = csvData["RAW"] ?: telemetry["Feny"] ?: "-"
        val net = csvData["NET"] ?: "-"
        val ev = csvData["EV"] ?: telemetry["Feny_EV"] ?: "-"
        val zev = csvData["ZEV"] ?: telemetry["Z.Seb_EV"] ?: "-"
        val isoEv = csvData["ISO"] ?: telemetry["ISO_EV"] ?: "-"
        val rekEv = csvData["REK"] ?: telemetry["Rek_EV"] ?: "-"
        val d0 = csvData["D0"] ?: "-"
        val d4 = csvData["D4"] ?: "-"
        val c = csvData["C"] ?: "-"
        val s = csvData["S"] ?: "-"
        val sd = csvData["SD"] ?: "-"

        // Ha csak L=1 alap sorok jonnek DISP nelkul, akkor is frissuljon a nagy kijelzo
        if (dispData.isEmpty()) {
            zev.toIntOrNull()?.let { tvShutterBig.text = evToShutterLabel(it) }
        }

        tvTelemetry.text = """
            Mód / Sáv : $modeM | $capRangeTxt
            RAW / NET : $raw / $net
            EV / ZEV  : Fény_EV=$ev | ZEV=$zev
            ISO / REK : ISO_EV=$isoEv | REK_EV=$rekEv
            D0 / D4   : $d0 / $d4   (Mod_raw=${telemetry["Mod"] ?: "-"}, Ido=${telemetry["Ido"] ?: "-"})
            C / S / SD: C=$c | S=$s | SD=$sd
        """.trimIndent()
    }

    private fun evToShutterLabel(ev: Int): String = when {
        ev < 40 -> ">15s"
        ev < 60 -> "15s"
        ev < 80 -> "4s"
        ev < 95 -> "1s"
        ev < 105 -> "1/2s"
        ev < 115 -> "1/4s"
        ev < 125 -> "1/8s"
        ev < 135 -> "1/15s"
        ev < 145 -> "1/30s"
        ev < 155 -> "1/60s"
        ev < 165 -> "1/125s"
        ev < 175 -> "1/250s"
        ev < 185 -> "1/500s"
        ev < 195 -> "1/1000"
        ev < 205 -> "1/2000"
        else -> "1/4000"
    }

    private fun updateCounters() {
        tvByteCounters.text = "RX: $rxTotalBytes B | TX: $txTotalBytes B | MTU=${ble.mtuPayload}"
    }

    private fun appendTerm(tag: String, msg: String) {
        val ts = timeFmt.format(Date())
        val line = "[$ts] $tag: $msg\n"
        val color = when (tag) {
            "TX" -> Color.parseColor("#38BDF8")
            "SYS" -> Color.parseColor("#F59E0B")
            else -> if (msg.startsWith("ERR")) Color.parseColor("#FF3B30")
            else if (msg.startsWith("OK:") || msg == "PONG") Color.parseColor("#10B981")
            else Color.parseColor("#D1D5DB")
        }
        val sb = SpannableStringBuilder(line)
        sb.setSpan(ForegroundColorSpan(color), 0, line.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        tvTerminal.append(sb)
        if (tvTerminal.text.length > 14000) {
            tvTerminal.text = tvTerminal.text.subSequence(tvTerminal.text.length - 9000, tvTerminal.text.length)
        }
        svTerm.post { svTerm.fullScroll(View.FOCUS_DOWN) }
    }

    private fun toHex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }

    override fun onDestroy() {
        ble.release()
        super.onDestroy()
    }
}
