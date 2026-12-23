package hu.leicar4.bt

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

private data class ShutterStop(val label: String, val zev: Int, val sec: Double)
private data class ApertureStop(val label: String, val sdTenths: Int?, val fNum: Double?)
private data class PendingManShot(val fLabel: String, val tLabel: String, val ev: String, val iso: String)

class MainActivity : AppCompatActivity() {

    private lateinit var ble: BleManager
    private lateinit var store: FilmRollStore
    private val uiHandler = Handler(Looper.getMainLooper())

    // Navigation & chrome
    private lateinit var rootContainer: LinearLayout
    private lateinit var viewLeicaDot: View
    private lateinit var viewConnDot: View
    private lateinit var tvConnStatus: TextView
    private lateinit var tvFwVer: TextView
    private lateinit var btnNightToggle: MaterialButton
    private lateinit var btnTopBt: MaterialButton
    private lateinit var btnServiceToggle: MaterialButton
    private lateinit var serviceTopBar: LinearLayout
    private lateinit var bottomDivider: View
    private lateinit var bottomNavBar: LinearLayout

    // Daily 1: Viewfinder (Camera + Phone Manual)
    private lateinit var btnModeCamera: MaterialButton
    private lateinit var btnModePhoneManual: MaterialButton
    private lateinit var boxCameraMeter: LinearLayout
    private lateinit var boxPhoneManual: LinearLayout

    // Camera viewfinder widgets
    private lateinit var tvModeBadge: TextView
    private lateinit var tvSafetyBadge: TextView
    private lateinit var tvEvBadge: TextView
    private lateinit var tvShutterBig: TextView
    private lateinit var shutterScaleView: ShutterScaleView
    private lateinit var tvReciprocity: TextView
    private lateinit var tvApertureVal: TextView
    private lateinit var tvIsoVal: TextView
    private lateinit var tvAuxLbl: TextView
    private lateinit var tvAuxVal: TextView
    private lateinit var tvActiveGear: TextView

    // Phone Manual widgets
    private lateinit var cardManMeter: LinearLayout
    private lateinit var tvManSceneInfo: TextView
    private lateinit var evBalanceView: EvBalanceView
    private lateinit var tvManDiff: TextView
    private lateinit var tvManReciprocity: TextView
    private lateinit var tvManShutter: TextView
    private lateinit var tvManAperture: TextView
    private lateinit var tvManApHint: TextView

    // Shared shutter release
    private lateinit var tvTimerStatus: TextView
    private lateinit var btnDelay0: MaterialButton
    private lateinit var btnDelay2: MaterialButton
    private lateinit var btnDelay10: MaterialButton
    private lateinit var btnInterval: MaterialButton
    private lateinit var btnShot: MaterialButton
    private lateinit var cbAutoPoll: CheckBox

    // Daily 2: Roll
    private lateinit var tvRollHeader: TextView
    private lateinit var spFilmStock: Spinner
    private lateinit var spLens: Spinner
    private lateinit var cbAutoLog: CheckBox
    private lateinit var lvFrames: ListView

    // Daily 3: Color / AS7341
    private lateinit var tvAsStatus: TextView
    private lateinit var tvAsKelvin: TextView
    private lateinit var tvAsNir: TextView
    private lateinit var tvFilterHint: TextView
    private lateinit var spectrumView: SpectrumBarView
    private lateinit var tvAsMetrics: TextView
    private lateinit var spAsGain: Spinner

    // Service 1: Cal & Raw Sensor
    private lateinit var tvSrvRawTelemetry: TextView
    private lateinit var tvCalVisualInfo: TextView
    private lateinit var etRefEv: EditText
    private lateinit var tvCalRaw: TextView

    // Service 2: AP Curve
    private lateinit var apertureCurveView: ApertureCurveView
    private lateinit var tvApMsSummary: TextView
    private lateinit var tvApFitInfo: TextView
    private lateinit var etApFields: List<EditText>

    // Service 3: OTF / TEST
    private lateinit var tvOtfDiag: TextView
    private lateinit var etServiceVal: EditText
    private lateinit var spTestBlock: Spinner
    private lateinit var tvTestPrompt: TextView

    // Service 4: BT
    private lateinit var etDirectMac: EditText
    private lateinit var cbAutoReconnect: CheckBox
    private lateinit var tvPingResult: TextView
    private lateinit var cbWriteNoRsp: CheckBox
    private lateinit var tvByteCounters: TextView

    // Service 5: Terminal
    private lateinit var tvTerminal: TextView
    private lateinit var svTerm: ScrollView
    private lateinit var cbHex: CheckBox
    private lateinit var spEol: Spinner

    // Navigation state
    private var inServiceMode = false
    private var dailyTabIdx = 0
    private var serviceTabIdx = 0
    private var phoneManualMode = false
    private var isResumed = false

    // Q polling state
    private var awaitingQ = false
    private var lastQSentMs = 0L
    private var pausePollUntilMs = 0L

    // Timer / intervalometer state
    private var selfTimerSec = 0
    private var timerRunning = false
    private var countdownLeft = 0
    private var intervalSec = 0
    private var intervalRemaining = 0

    // Phone Manual dials
    private val shutterStops = listOf(
        ShutterStop("15s", 50, 15.0),
        ShutterStop("8s", 60, 8.0),
        ShutterStop("4s", 70, 4.0),
        ShutterStop("2s", 80, 2.0),
        ShutterStop("1s", 90, 1.0),
        ShutterStop("1/2s", 100, 0.5),
        ShutterStop("1/4s", 110, 0.25),
        ShutterStop("1/8s", 120, 0.125),
        ShutterStop("1/15s", 130, 1.0 / 15.0),
        ShutterStop("1/30s", 140, 1.0 / 30.0),
        ShutterStop("1/60s", 150, 1.0 / 60.0),
        ShutterStop("1/125s", 160, 1.0 / 125.0),
        ShutterStop("1/250s", 170, 1.0 / 250.0),
        ShutterStop("1/500s", 180, 1.0 / 500.0),
        ShutterStop("1/1000", 190, 1.0 / 1000.0),
        ShutterStop("1/2000", 200, 1.0 / 2000.0),
        ShutterStop("1/4000", 210, 1.0 / 4000.0)
    )
    private var manShutterIdx = 11 // default 1/125s
    private var apertureStops = mutableListOf<ApertureStop>()
    private var manApertureIdx = 0 // default Gyűrű (OFF)
    private var pendingManShot: PendingManShot? = null

    // Latest meter state
    private var lastMode = "-"
    private var lastEvStr = "--.-"
    private var lastEvVal: Double? = null
    private var lastIsoStr = "---"
    private var lastIsoVal: Int? = null
    private var lastFStr = "--"
    private var lastFVal: Double? = null
    private var lastTStr = "---"
    private var lastSetStr: String? = null
    private var lastZev: Int? = null
    private var lastCalC = 83
    private var lastCalS = 72

    // AP auto-fit buffer
    private val apTestSamples = LinkedHashMap<Int, Double>()

    // Lists & adapters
    private val devices = mutableListOf<BleDeviceItem>()
    private lateinit var deviceAdapter: ArrayAdapter<String>
    private val gattChars = mutableListOf<GattCharItem>()
    private lateinit var charAdapter: ArrayAdapter<String>
    private var lenses = mutableListOf<LensItem>()
    private lateinit var lensAdapter: ArrayAdapter<String>
    private var frames = mutableListOf<FilmFrame>()
    private lateinit var frameAdapter: ArrayAdapter<String>

    private var otfPreLine = "-"
    private var otfTimLine = "-"
    private var otfFlmLine = "-"
    private var diagLine = "-"

    private val rxLineBuf = StringBuilder()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val frameTsFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    private var rxTotalBytes = 0L
    private var txTotalBytes = 0L
    private var pingSentMs = 0L
    private var pendingAction: (() -> Unit)? = null

    private val testBlockCmds = arrayOf(
        "TEST", "TEST ISO", "TEST REK", "TEST MOD", "TEST IDO",
        "TEST LIGHT", "TEST IO", "TEST SHUTTER", "TEST APERTURE"
    )

    private val pollRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            if (isResumed && !inServiceMode && dailyTabIdx == 0 &&
                cbAutoPoll.isChecked && ble.isConnected && ble.txChar != null
            ) {
                if (now >= pausePollUntilMs) {
                    if (!awaitingQ || (now - lastQSentMs) > 1200L) {
                        awaitingQ = true
                        lastQSentMs = now
                        sendCmdSilent("Q")
                    }
                }
            }
            uiHandler.postDelayed(this, 450L)
        }
    }

    private val countdownRunnable = object : Runnable {
        override fun run() {
            if (!timerRunning) return
            if (countdownLeft > 0) {
                tvTimerStatus.text = "Kioldás: ${countdownLeft}s..."
                countdownLeft--
                uiHandler.postDelayed(this, 1000L)
            } else {
                fireShutterNow()
                if (intervalRemaining > 1) {
                    intervalRemaining--
                    countdownLeft = intervalSec
                    tvTimerStatus.text = "Intervallum: $intervalRemaining (${countdownLeft}s)"
                    uiHandler.postDelayed(this, 1000L)
                } else {
                    stopTimerMode()
                }
            }
        }
    }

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

        store = FilmRollStore(this)
        bindViews()
        setupListsAndSpinners()
        initBle()
        setupNavigation()
        setupControls()
        rebuildManualApertureStops()
        applyNightMode(store.nightMode)
        updatePhoneManualModeUi()
        updateDelayButtons()
        updateApSummaryAndGraph()
        refreshRollUi()
        updateCalVisualInfo()

        val savedMac = etDirectMac.text.toString().trim()
        if (store.autoReconnect && savedMac.isNotEmpty() && hasConnectPermission()) {
            uiHandler.postDelayed({
                if (!ble.isConnected && isResumed) {
                    ble.connectByMac(savedMac)
                }
            }, 600L)
        }
    }

    override fun onResume() {
        super.onResume()
        isResumed = true
        uiHandler.removeCallbacks(pollRunnable)
        uiHandler.postDelayed(pollRunnable, 400L)
    }

    override fun onPause() {
        isResumed = false
        uiHandler.removeCallbacks(pollRunnable)
        super.onPause()
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        viewLeicaDot = findViewById(R.id.viewLeicaDot)
        viewConnDot = findViewById(R.id.viewConnDot)
        tvConnStatus = findViewById(R.id.tvConnStatus)
        tvFwVer = findViewById(R.id.tvFwVer)
        btnNightToggle = findViewById(R.id.btnNightToggle)
        btnTopBt = findViewById(R.id.btnTopBt)
        btnServiceToggle = findViewById(R.id.btnServiceToggle)
        serviceTopBar = findViewById(R.id.serviceTopBar)
        bottomDivider = findViewById(R.id.bottomDivider)
        bottomNavBar = findViewById(R.id.bottomNavBar)

        btnModeCamera = findViewById(R.id.btnModeCamera)
        btnModePhoneManual = findViewById(R.id.btnModePhoneManual)
        boxCameraMeter = findViewById(R.id.boxCameraMeter)
        boxPhoneManual = findViewById(R.id.boxPhoneManual)

        tvModeBadge = findViewById(R.id.tvModeBadge)
        tvSafetyBadge = findViewById(R.id.tvSafetyBadge)
        tvEvBadge = findViewById(R.id.tvEvBadge)
        tvShutterBig = findViewById(R.id.tvShutterBig)
        shutterScaleView = findViewById(R.id.shutterScaleView)
        tvReciprocity = findViewById(R.id.tvReciprocity)
        tvApertureVal = findViewById(R.id.tvApertureVal)
        tvIsoVal = findViewById(R.id.tvIsoVal)
        tvAuxLbl = findViewById(R.id.tvAuxLbl)
        tvAuxVal = findViewById(R.id.tvAuxVal)
        tvActiveGear = findViewById(R.id.tvActiveGear)

        cardManMeter = findViewById(R.id.cardManMeter)
        tvManSceneInfo = findViewById(R.id.tvManSceneInfo)
        evBalanceView = findViewById(R.id.evBalanceView)
        tvManDiff = findViewById(R.id.tvManDiff)
        tvManReciprocity = findViewById(R.id.tvManReciprocity)
        tvManShutter = findViewById(R.id.tvManShutter)
        tvManAperture = findViewById(R.id.tvManAperture)
        tvManApHint = findViewById(R.id.tvManApHint)

        tvTimerStatus = findViewById(R.id.tvTimerStatus)
        btnDelay0 = findViewById(R.id.btnDelay0)
        btnDelay2 = findViewById(R.id.btnDelay2)
        btnDelay10 = findViewById(R.id.btnDelay10)
        btnInterval = findViewById(R.id.btnInterval)
        btnShot = findViewById(R.id.btnShot)
        cbAutoPoll = findViewById(R.id.cbAutoPoll)

        tvRollHeader = findViewById(R.id.tvRollHeader)
        spFilmStock = findViewById(R.id.spFilmStock)
        spLens = findViewById(R.id.spLens)
        cbAutoLog = findViewById(R.id.cbAutoLog)
        lvFrames = findViewById(R.id.lvFrames)

        tvAsStatus = findViewById(R.id.tvAsStatus)
        tvAsKelvin = findViewById(R.id.tvAsKelvin)
        tvAsNir = findViewById(R.id.tvAsNir)
        tvFilterHint = findViewById(R.id.tvFilterHint)
        spectrumView = findViewById(R.id.spectrumView)
        tvAsMetrics = findViewById(R.id.tvAsMetrics)
        spAsGain = findViewById(R.id.spAsGain)

        tvSrvRawTelemetry = findViewById(R.id.tvSrvRawTelemetry)
        tvCalVisualInfo = findViewById(R.id.tvCalVisualInfo)
        etRefEv = findViewById(R.id.etRefEv)
        tvCalRaw = findViewById(R.id.tvCalRaw)

        apertureCurveView = findViewById(R.id.apertureCurveView)
        tvApMsSummary = findViewById(R.id.tvApMsSummary)
        tvApFitInfo = findViewById(R.id.tvApFitInfo)
        etApFields = listOf(
            findViewById(R.id.etAp0), findViewById(R.id.etAp1), findViewById(R.id.etAp2),
            findViewById(R.id.etAp3), findViewById(R.id.etAp4), findViewById(R.id.etAp5),
            findViewById(R.id.etAp6)
        )

        tvOtfDiag = findViewById(R.id.tvOtfDiag)
        etServiceVal = findViewById(R.id.etServiceVal)
        spTestBlock = findViewById(R.id.spTestBlock)
        tvTestPrompt = findViewById(R.id.tvTestPrompt)

        etDirectMac = findViewById(R.id.etDirectMac)
        cbAutoReconnect = findViewById(R.id.cbAutoReconnect)
        tvPingResult = findViewById(R.id.tvPingResult)
        cbWriteNoRsp = findViewById(R.id.cbWriteNoRsp)
        tvByteCounters = findViewById(R.id.tvByteCounters)

        tvTerminal = findViewById(R.id.tvTerminal)
        svTerm = findViewById(R.id.svTerm)
        cbHex = findViewById(R.id.cbHex)
        spEol = findViewById(R.id.spEol)
    }

    private fun setupListsAndSpinners() {
        val prefs = getSharedPreferences("leicar4_bt", MODE_PRIVATE)
        etDirectMac.setText(prefs.getString("last_mac", ""))
        cbAutoReconnect.isChecked = store.autoReconnect
        cbAutoLog.isChecked = store.autoLogShots

        spEol.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            listOf("CR+LF (\\r\\n)", "LF (\\n)", "CR (\\r)", "Nincs")
        )

        spAsGain.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            listOf(
                "0 : 0.5x", "1 : 1x", "2 : 2x", "3 : 4x", "4 : 8x",
                "5 : 16x", "6 : 32x", "7 : 64x (alap)", "8 : 128x", "9 : 256x", "10 : 512x"
            )
        )
        spAsGain.setSelection(7)

        spTestBlock.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            listOf(
                "Teljes teszt (51)", "ISO tárcsa (14)", "Rekesz tárcsa (9)",
                "Mód tárcsa (5)", "Idő tárcsa (14)", "Fényszenzor (6)",
                "Digitális I/O (3)", "Záridő Timer1 (13)", "Rekeszmágnes OTF (14)"
            )
        )

        spFilmStock.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            store.filmStocks.map { it.name }
        )
        spFilmStock.setSelection(store.selectedFilmIndex)
        spFilmStock.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                store.selectedFilmIndex = pos
                refreshGearAndReciprocity()
                refreshManualBalanceUi()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        lenses = store.loadLenses()
        lensAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, mutableListOf())
        spLens.adapter = lensAdapter
        refreshLensSpinner()
        spLens.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                store.selectedLensIndex = pos
                rebuildManualApertureStops()
                refreshGearAndReciprocity()
                refreshManualBalanceUi()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        frames = store.loadFrames()
        frameAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        lvFrames.adapter = frameAdapter
        lvFrames.setOnItemClickListener { _, _, pos, _ ->
            val realIdx = frames.lastIndex - pos
            if (realIdx in frames.indices) showEditFrameNoteDialog(realIdx)
        }
        lvFrames.setOnItemLongClickListener { _, _, pos, _ ->
            val realIdx = frames.lastIndex - pos
            if (realIdx in frames.indices) {
                AlertDialog.Builder(this)
                    .setTitle("Kocka törlése (#${frames[realIdx].frameNo})")
                    .setMessage("Biztosan törlöd ezt a bejegyzést a tekercsnaplóból?")
                    .setPositiveButton("Törlés") { _, _ ->
                        frames.removeAt(realIdx)
                        store.saveFrames(frames)
                        refreshRollUi()
                    }
                    .setNegativeButton("Mégse", null)
                    .show()
            }
            true
        }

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

        val apWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { updateApSummaryAndGraph() }
        }
        etApFields.forEach { it.addTextChangedListener(apWatcher) }
    }

    private fun refreshLensSpinner() {
        lensAdapter.clear()
        lensAdapter.addAll(lenses.map { it.label() })
        val idx = store.selectedLensIndex.coerceIn(0, lenses.lastIndex)
        spLens.setSelection(idx)
    }

    private fun rebuildManualApertureStops() {
        val f0 = store.activeLens().maxAperture.coerceIn(1.0, 8.0)
        apertureStops.clear()
        apertureStops.add(ApertureStop("Gyűrű", null, null))
        for (stop in 0..6) {
            val fVal = f0 * 2.0.pow(stop / 2.0)
            val lbl = formatFNumber(fVal)
            apertureStops.add(ApertureStop("f/$lbl", stop * 10, fVal))
        }
        if (manApertureIdx !in apertureStops.indices) manApertureIdx = 0
        refreshManualDialsUi()
    }

    private fun formatFNumber(f: Double): String {
        val standard = doubleArrayOf(1.0, 1.2, 1.4, 1.8, 2.0, 2.8, 3.5, 4.0, 4.5, 5.6, 8.0, 11.0, 16.0, 22.0, 32.0)
        val best = standard.minByOrNull { abs(it - f) } ?: f
        val v = if (abs(best - f) / f < 0.08) best else f
        return if (v >= 10.0) v.roundToInt().toString() else String.format(Locale.US, "%.1f", v)
    }

    private fun initBle() {
        ble = BleManager(
            context = this,
            onState = { text, connected ->
                tvConnStatus.text = text
                viewConnDot.setBackgroundResource(
                    if (connected) R.drawable.bg_status_dot_on else R.drawable.bg_status_dot_off
                )
                btnTopBt.text = if (connected) "BT ●" else "BT"
                if (!connected) awaitingQ = false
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
                            it.name.contains("ESP32", true) ||
                            it.name.contains("FSC", true) ||
                            it.name.contains("Feasy", true) ||
                            it.name.contains("VG6328", true) ||
                            it.name.contains("AC6328", true)
                    }.thenByDescending { it.rssi }
                )
                deviceAdapter.clear()
                deviceAdapter.addAll(devices.map { d -> "${d.name}  (${d.rssi} dBm)\n${d.address}" })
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
                if (tx != null) uiHandler.postDelayed({ sendCmdSilent("Q") }, 350L)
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

    private fun setupNavigation() {
        val dailyPanels = listOf<View>(
            findViewById(R.id.panelViewfinder),
            findViewById(R.id.panelRoll),
            findViewById(R.id.panelColor)
        )
        val dailyBtns = listOf<MaterialButton>(
            findViewById(R.id.navViewfinder),
            findViewById(R.id.navRoll),
            findViewById(R.id.navColor)
        )
        val srvPanels = listOf<View>(
            findViewById(R.id.panelSrvCal),
            findViewById(R.id.panelSrvAp),
            findViewById(R.id.panelSrvDiag),
            findViewById(R.id.panelSrvBt),
            findViewById(R.id.panelSrvTerm)
        )
        val srvBtns = listOf<MaterialButton>(
            findViewById(R.id.srvTabCal),
            findViewById(R.id.srvTabAp),
            findViewById(R.id.srvTabDiag),
            findViewById(R.id.srvTabBt),
            findViewById(R.id.srvTabTerm)
        )

        val redTint = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.leica_red))
        val amberTint = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.amber))
        val idleTint = ColorStateList.valueOf(Color.TRANSPARENT)
        val cardAltTint = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.bg_card_alt))
        val txtIdle = ContextCompat.getColor(this, R.color.text_secondary)
        val txtDark = Color.parseColor("#11100F")

        fun renderNav() {
            dailyPanels.forEachIndexed { i, v ->
                v.visibility = if (!inServiceMode && i == dailyTabIdx) View.VISIBLE else View.GONE
            }
            srvPanels.forEachIndexed { i, v ->
                v.visibility = if (inServiceMode && i == serviceTabIdx) View.VISIBLE else View.GONE
            }
            serviceTopBar.visibility = if (inServiceMode) View.VISIBLE else View.GONE
            bottomNavBar.visibility = if (inServiceMode) View.GONE else View.VISIBLE
            bottomDivider.visibility = if (inServiceMode) View.GONE else View.VISIBLE

            btnServiceToggle.text = if (inServiceMode) "← Fotó" else "Szerviz"
            btnServiceToggle.backgroundTintList = if (inServiceMode) amberTint else cardAltTint
            btnServiceToggle.setTextColor(if (inServiceMode) txtDark else ContextCompat.getColor(this, R.color.text_primary))

            dailyBtns.forEachIndexed { i, b ->
                val active = (i == dailyTabIdx)
                b.backgroundTintList = if (active) redTint else idleTint
                b.setTextColor(if (active) Color.WHITE else txtIdle)
            }
            srvBtns.forEachIndexed { i, b ->
                val active = (i == serviceTabIdx)
                b.backgroundTintList = if (active) redTint else cardAltTint
                b.setTextColor(if (active) Color.WHITE else txtIdle)
            }
        }

        dailyBtns.forEachIndexed { i, b ->
            b.setOnClickListener { dailyTabIdx = i; inServiceMode = false; renderNav() }
        }
        srvBtns.forEachIndexed { i, b ->
            b.setOnClickListener { serviceTabIdx = i; inServiceMode = true; renderNav() }
        }
        btnServiceToggle.setOnClickListener { inServiceMode = !inServiceMode; renderNav() }
        viewLeicaDot.setOnLongClickListener { inServiceMode = !inServiceMode; renderNav(); true }
        btnTopBt.setOnClickListener {
            inServiceMode = true
            serviceTabIdx = 3
            renderNav()
            if (!ble.isConnected) {
                devices.clear()
                deviceAdapter.clear()
                ensurePermsAndRun { startScanWithGpsHint() }
            }
        }

        renderNav()
    }

    private fun updatePhoneManualModeUi() {
        val redTint = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.leica_red))
        val idleTint = ColorStateList.valueOf(Color.TRANSPARENT)
        val txtIdle = ContextCompat.getColor(this, R.color.text_secondary)

        btnModeCamera.backgroundTintList = if (!phoneManualMode) redTint else idleTint
        btnModeCamera.setTextColor(if (!phoneManualMode) Color.WHITE else txtIdle)
        btnModePhoneManual.backgroundTintList = if (phoneManualMode) redTint else idleTint
        btnModePhoneManual.setTextColor(if (phoneManualMode) Color.WHITE else txtIdle)

        boxCameraMeter.visibility = if (phoneManualMode) View.GONE else View.VISIBLE
        boxPhoneManual.visibility = if (phoneManualMode) View.VISIBLE else View.GONE

        refreshManualDialsUi()
        refreshManualBalanceUi()
        updateDelayButtons()
    }

    private fun refreshManualDialsUi() {
        val st = shutterStops[manShutterIdx.coerceIn(0, shutterStops.lastIndex)]
        tvManShutter.text = st.label

        val ap = apertureStops.getOrNull(manApertureIdx) ?: ApertureStop("Gyűrű", null, null)
        tvManAperture.text = ap.label
        tvManApHint.text = if (ap.sdTenths == null) {
            "Gyűrű mód: az objektív rekeszgyűrűje határol"
        } else {
            "MAGNES_3 (-${ap.sdTenths / 10.0} FÉ): az objektívet tekerd f/16–22-re!"
        }
    }

    private fun refreshManualBalanceUi() {
        val evStr = lastEvStr
        val isoStr = lastIsoStr
        tvManSceneInfo.text = "EV $evStr  •  ISO $isoStr"

        val st = shutterStops[manShutterIdx.coerceIn(0, shutterStops.lastIndex)]
        val ap = apertureStops.getOrNull(manApertureIdx)
        val activeF = ap?.fNum ?: lastFVal
        val ev100 = lastEvVal
        val iso = lastIsoVal

        // Reciprocity hint for manual shutter >= 1s
        val recHint = store.reciprocityHint(st.label)
        if (recHint != null) {
            tvManReciprocity.text = recHint
            tvManReciprocity.visibility = View.VISIBLE
        } else {
            tvManReciprocity.visibility = View.GONE
        }

        if (ev100 == null || iso == null || activeF == null || activeF <= 0.0) {
            evBalanceView.setDiffEv(null)
            tvManDiff.text = "Fénymérésre vár..."
            tvManDiff.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            return
        }

        // t_ideal = N^2 / (2^EV100 * (ISO/100))
        val tIdeal = (activeF * activeF) / (2.0.pow(ev100) * (iso / 100.0))
        val diffEv = ln(st.sec / tIdeal) / ln(2.0) // + = overexposed, - = underexposed
        evBalanceView.setDiffEv(diffEv)

        val fTag = if (ap?.fNum != null) ap.label else "f/$lastFStr (gyűrű)"
        when {
            abs(diffEv) <= 0.25 -> {
                tvManDiff.text = String.format(Locale.US, "%+.1f FÉ  •  HELYES (%s)", diffEv, fTag)
                tvManDiff.setTextColor(ContextCompat.getColor(this, R.color.emerald))
            }
            diffEv > 0.25 -> {
                tvManDiff.text = String.format(Locale.US, "%+.1f FÉ  •  TÚLEXPÓ (%s)", diffEv, fTag)
                tvManDiff.setTextColor(ContextCompat.getColor(this, if (diffEv > 0.8) R.color.led_red else R.color.amber))
            }
            else -> {
                tvManDiff.text = String.format(Locale.US, "%+.1f FÉ  •  ALULEXPÓ (%s)", diffEv, fTag)
                tvManDiff.setTextColor(ContextCompat.getColor(this, if (diffEv < -0.8) R.color.led_red else R.color.amber))
            }
        }
    }

    private fun matchManualShutterToLight() {
        val ev100 = lastEvVal
        val iso = lastIsoVal
        val ap = apertureStops.getOrNull(manApertureIdx)
        val activeF = ap?.fNum ?: lastFVal
        if (ev100 == null || iso == null || activeF == null || activeF <= 0.0) {
            Toast.makeText(this, "Nincs élő fénymérés (Q)!", Toast.LENGTH_SHORT).show()
            return
        }
        val tIdeal = (activeF * activeF) / (2.0.pow(ev100) * (iso / 100.0))
        val bestIdx = shutterStops.indices.minByOrNull { idx ->
            abs(ln(shutterStops[idx].sec / tIdeal))
        } ?: manShutterIdx
        manShutterIdx = bestIdx
        refreshManualDialsUi()
        refreshManualBalanceUi()
    }

    private fun fireShutterNow() {
        if (!phoneManualMode) {
            sendCmd("SHOT")
            return
        }
        val st = shutterStops[manShutterIdx.coerceIn(0, shutterStops.lastIndex)]
        val ap = apertureStops.getOrNull(manApertureIdx) ?: ApertureStop("Gyűrű", null, null)
        val sdArg = ap.sdTenths?.toString() ?: "OFF"
        val fLog = ap.fNum?.let { formatFNumber(it) } ?: lastFStr
        pendingManShot = PendingManShot(fLog, st.label, lastEvStr, lastIsoStr)
        sendCmd("MAN=${st.zev},$sdArg")
    }

    private fun setupControls() {
        btnNightToggle.setOnClickListener {
            val next = !store.nightMode
            store.nightMode = next
            applyNightMode(next)
            Toast.makeText(
                this,
                if (next) "Éjszakai vörös mód BE (képernyő ébren)" else "Normál mód",
                Toast.LENGTH_SHORT
            ).show()
        }

        // Camera vs Phone Manual segmented switch
        btnModeCamera.setOnClickListener { phoneManualMode = false; updatePhoneManualModeUi() }
        btnModePhoneManual.setOnClickListener { phoneManualMode = true; updatePhoneManualModeUi() }

        // Phone Manual dials
        findViewById<Button>(R.id.btnManTPrev).setOnClickListener {
            if (manShutterIdx > 0) {
                manShutterIdx--
                refreshManualDialsUi()
                refreshManualBalanceUi()
            }
        }
        findViewById<Button>(R.id.btnManTNext).setOnClickListener {
            if (manShutterIdx < shutterStops.lastIndex) {
                manShutterIdx++
                refreshManualDialsUi()
                refreshManualBalanceUi()
            }
        }
        findViewById<Button>(R.id.btnManFPrev).setOnClickListener {
            if (manApertureIdx > 0) {
                manApertureIdx--
                refreshManualDialsUi()
                refreshManualBalanceUi()
            }
        }
        findViewById<Button>(R.id.btnManFNext).setOnClickListener {
            if (manApertureIdx < apertureStops.lastIndex) {
                manApertureIdx++
                refreshManualDialsUi()
                refreshManualBalanceUi()
            }
        }
        findViewById<Button>(R.id.btnManMatchLight).setOnClickListener { matchManualShutterToLight() }

        // Shared shutter release
        btnDelay0.setOnClickListener { stopTimerMode(); selfTimerSec = 0; updateDelayButtons() }
        btnDelay2.setOnClickListener { stopTimerMode(); selfTimerSec = 2; updateDelayButtons() }
        btnDelay10.setOnClickListener { stopTimerMode(); selfTimerSec = 10; updateDelayButtons() }
        btnInterval.setOnClickListener {
            if (timerRunning) stopTimerMode() else showIntervalDialog()
        }
        btnShot.setOnClickListener {
            if (timerRunning) {
                stopTimerMode()
                return@setOnClickListener
            }
            if (selfTimerSec == 0) {
                fireShutterNow()
            } else {
                intervalSec = 0
                intervalRemaining = 1
                countdownLeft = selfTimerSec
                timerRunning = true
                btnShot.text = "■ MÉGSE"
                uiHandler.post(countdownRunnable)
            }
        }
        findViewById<Button>(R.id.btnPollNow).setOnClickListener {
            awaitingQ = true
            lastQSentMs = System.currentTimeMillis()
            sendCmd("Q")
        }

        // Daily 2: Roll
        cbAutoLog.setOnCheckedChangeListener { _, chk -> store.autoLogShots = chk }
        findViewById<Button>(R.id.btnAddLens).setOnClickListener { showAddLensDialog() }
        findViewById<Button>(R.id.btnNewRoll).setOnClickListener { showNewRollDialog() }
        findViewById<Button>(R.id.btnLogManualFrame).setOnClickListener {
            if (phoneManualMode) {
                val st = shutterStops[manShutterIdx]
                val ap = apertureStops.getOrNull(manApertureIdx)
                val fLog = ap?.fNum?.let { formatFNumber(it) } ?: lastFStr
                addFrameToRoll("MAN", fLog, st.label, lastEvStr, lastIsoStr, "Kézi")
            } else {
                val actualT = if (lastMode == "M" && !lastSetStr.isNullOrEmpty()) lastSetStr!! else lastTStr
                addFrameToRoll(lastMode, lastFStr, actualT, lastEvStr, lastIsoStr, "Kézi")
            }
        }
        findViewById<Button>(R.id.btnExportCsv).setOnClickListener { exportRollCsv() }

        // Daily 3: AS7341
        findViewById<Button>(R.id.btnAsMeasure).setOnClickListener {
            val g = spAsGain.selectedItemPosition
            tvAsStatus.text = "Mérés (G=$g)..."
            sendCmd("AS $g")
        }

        // Service 1: Cal & Raw Sensor
        findViewById<Button>(R.id.btnSrvQuery).setOnClickListener { sendCmd("Q") }
        fun stepCalC(delta: Int) {
            lastCalC = (lastCalC + delta).coerceIn(0, 255)
            findViewById<EditText>(R.id.etCapCal).setText(lastCalC.toString())
            updateCalVisualInfo()
            sendCmd("SET:C=$lastCalC")
        }
        fun stepCalS(delta: Int) {
            lastCalS = (lastCalS + delta).coerceIn(0, 100)
            findViewById<EditText>(R.id.etSelOff).setText(lastCalS.toString())
            updateCalVisualInfo()
            sendCmd("SET:S=$lastCalS")
        }
        findViewById<Button>(R.id.btnCm5).setOnClickListener { stepCalC(-5) }
        findViewById<Button>(R.id.btnCm1).setOnClickListener { stepCalC(-1) }
        findViewById<Button>(R.id.btnCp1).setOnClickListener { stepCalC(1) }
        findViewById<Button>(R.id.btnCp5).setOnClickListener { stepCalC(5) }
        findViewById<Button>(R.id.btnSm5).setOnClickListener { stepCalS(-5) }
        findViewById<Button>(R.id.btnSm1).setOnClickListener { stepCalS(-1) }
        findViewById<Button>(R.id.btnSp1).setOnClickListener { stepCalS(1) }
        findViewById<Button>(R.id.btnSp5).setOnClickListener { stepCalS(5) }

        findViewById<Button>(R.id.btnMatchRefEv).setOnClickListener {
            val ref = etRefEv.text.toString().trim().replace(",", ".").toDoubleOrNull()
            val cur = lastEvVal
            if (ref == null || cur == null) {
                Toast.makeText(this, "Adj meg referencia EV100-at és mérj előbb Q-val!", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val diffTenths = ((ref - cur) * 10.0).roundToInt()
            val newC = (lastCalC + diffTenths).coerceIn(0, 255)
            lastCalC = newC
            findViewById<EditText>(R.id.etCapCal).setText(newC.toString())
            updateCalVisualInfo()
            sendCmd("SET:C=$newC")
            Toast.makeText(this, "Korrekció: ${if (diffTenths >= 0) "+" else ""}${diffTenths / 10.0} FÉ → C=$newC", Toast.LENGTH_LONG).show()
        }

        findViewById<Button>(R.id.btnMode0).setOnClickListener { sendCmd("M=0") }
        findViewById<Button>(R.id.btnMode1).setOnClickListener { sendCmd("M=1") }
        findViewById<Button>(R.id.btnMode2).setOnClickListener { sendCmd("M=2") }
        findViewById<Button>(R.id.btnLogOff).setOnClickListener { sendCmd("L=0") }
        findViewById<Button>(R.id.btnLogOn).setOnClickListener { sendCmd("L=1") }
        findViewById<Button>(R.id.btnLogCompact).setOnClickListener { sendCmd("L=2") }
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
                .setMessage("Visszaállítod a bemért alapértékeket (C=83, S=72, D0=3, D4=4, L=0, AP0..AP6)?")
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
            if (parts.isNotEmpty()) sendCmd("SET:" + parts.joinToString(","))
        }

        // Service 2: AP Curve
        findViewById<Button>(R.id.btnApRead).setOnClickListener { sendCmd("AP?") }
        findViewById<Button>(R.id.btnApAutoFit).setOnClickListener { computeApFromTestSamples() }
        findViewById<Button>(R.id.btnApSave).setOnClickListener {
            val cmds = mutableListOf<String>()
            etApFields.forEachIndexed { idx, et ->
                val v = et.text.toString().trim().toIntOrNull()
                if (v != null && v in 0..240) cmds.add("AP$idx=$v")
            }
            if (cmds.isEmpty()) return@setOnClickListener
            cmds.add("SAVE")
            cmds.forEachIndexed { i, cmd -> uiHandler.postDelayed({ sendCmd(cmd) }, i * 120L) }
        }

        // Service 3: OTF / DIAG / SHU-SHM-APU / TEST
        findViewById<Button>(R.id.btnOtf0).setOnClickListener { sendCmd("OTF 0") }
        findViewById<Button>(R.id.btnOtf).setOnClickListener { sendCmd("OTF") }
        findViewById<Button>(R.id.btnDiag).setOnClickListener { sendCmd("DIAG") }
        findViewById<Button>(R.id.btnShu).setOnClickListener {
            etServiceVal.text.toString().trim().takeIf { it.isNotEmpty() }?.let { sendCmd("SHU=$it") }
        }
        findViewById<Button>(R.id.btnShm).setOnClickListener {
            etServiceVal.text.toString().trim().takeIf { it.isNotEmpty() }?.let { sendCmd("SHM=$it") }
        }
        findViewById<Button>(R.id.btnApu).setOnClickListener {
            etServiceVal.text.toString().trim().uppercase(Locale.US).takeIf { it.isNotEmpty() }?.let { sendCmd("APU=$it") }
        }
        findViewById<Button>(R.id.btnTestStart).setOnClickListener {
            val idx = spTestBlock.selectedItemPosition.coerceIn(0, testBlockCmds.lastIndex)
            if (testBlockCmds[idx] == "TEST APERTURE") apTestSamples.clear()
            sendCmd(testBlockCmds[idx])
        }
        findViewById<Button>(R.id.btnTestOk).setOnClickListener { sendCmd("OK") }
        findViewById<Button>(R.id.btnTestSkip).setOnClickListener { sendCmd("SKIP") }
        findViewById<Button>(R.id.btnTestPrev).setOnClickListener { sendCmd("PREV") }
        findViewById<Button>(R.id.btnTestExit).setOnClickListener { sendCmd("EXIT") }

        // Service 4: BT
        findViewById<Button>(R.id.btnScan).setOnClickListener {
            devices.clear()
            deviceAdapter.clear()
            ensurePermsAndRun { startScanWithGpsHint() }
        }
        findViewById<Button>(R.id.btnDisconnect).setOnClickListener { ble.disconnect() }
        findViewById<Button>(R.id.btnPing).setOnClickListener {
            pingSentMs = System.currentTimeMillis()
            tvPingResult.text = "PING..."
            sendCmd("PING")
        }
        findViewById<Button>(R.id.btnDirectConnect).setOnClickListener {
            val mac = etDirectMac.text.toString().trim()
            ensurePermsAndRun { if (ble.connectByMac(mac)) saveMac(mac) }
        }
        cbAutoReconnect.setOnCheckedChangeListener { _, chk -> store.autoReconnect = chk }
        cbWriteNoRsp.setOnCheckedChangeListener { _, chk -> ble.useWriteNoResponse = chk }

        // Service 5: Terminal
        findViewById<Button>(R.id.btnQQ).setOnClickListener { sendCmd("Q") }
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

    private fun applyNightMode(night: Boolean) {
        if (night) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            rootContainer.setBackgroundColor(Color.parseColor("#0A0203"))
            boxCameraMeter.setBackgroundResource(R.drawable.bg_night_overlay)
            cardManMeter.setBackgroundResource(R.drawable.bg_night_overlay)
            btnNightToggle.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.leica_red))
            btnNightToggle.setTextColor(Color.WHITE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            rootContainer.setBackgroundColor(ContextCompat.getColor(this, R.color.bg_root))
            boxCameraMeter.setBackgroundResource(R.drawable.bg_viewfinder)
            cardManMeter.setBackgroundResource(R.drawable.bg_viewfinder)
            btnNightToggle.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.bg_card_alt))
            btnNightToggle.setTextColor(ContextCompat.getColor(this, R.color.led_red))
        }
        shutterScaleView.setNightMode(night)
        evBalanceView.setNightMode(night)
    }

    private fun updateDelayButtons() {
        val active = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.leica_red))
        val idle = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.bg_card_alt))
        val txtIdle = ContextCompat.getColor(this, R.color.text_primary)
        listOf(btnDelay0 to 0, btnDelay2 to 2, btnDelay10 to 10).forEach { (b, sec) ->
            val on = (selfTimerSec == sec && !timerRunning)
            b.backgroundTintList = if (on) active else idle
            b.setTextColor(if (on) Color.WHITE else txtIdle)
        }
        if (!timerRunning) {
            val tag = if (phoneManualMode) "MAN" else "EXPONÁL"
            tvTimerStatus.text = if (selfTimerSec == 0) "Azonnali" else "Önkioldó: ${selfTimerSec}s"
            btnShot.text = if (selfTimerSec == 0) "● $tag" else "● $tag (${selfTimerSec}s)"
        }
    }

    private fun stopTimerMode() {
        timerRunning = false
        uiHandler.removeCallbacks(countdownRunnable)
        intervalRemaining = 0
        updateDelayButtons()
    }

    private fun showIntervalDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val etSec = EditText(this).apply { hint = "Időköz (mp, pl. 5)"; setText("5"); inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        val etCnt = EditText(this).apply { hint = "Kockaszám (pl. 10)"; setText("10"); inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        box.addView(etSec); box.addView(etCnt)

        AlertDialog.Builder(this)
            .setTitle("Intervallum-kioldó")
            .setView(box)
            .setPositiveButton("Indít") { _, _ ->
                val sec = etSec.text.toString().toIntOrNull()?.coerceIn(2, 3600) ?: 5
                val cnt = etCnt.text.toString().toIntOrNull()?.coerceIn(1, 36) ?: 5
                intervalSec = sec
                intervalRemaining = cnt
                countdownLeft = sec
                timerRunning = true
                btnShot.text = "■ STOP ($cnt db)"
                uiHandler.post(countdownRunnable)
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun showAddLensDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val etName = EditText(this).apply { hint = "Név (pl. Vario-Elmar-R 35-70)" }
        val etMm = EditText(this).apply { hint = "Gyújtótávolság mm (pl. 50)"; inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        val etF = EditText(this).apply { hint = "Fényerő (pl. 2.8)"; inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL }
        box.addView(etName); box.addView(etMm); box.addView(etF)

        AlertDialog.Builder(this)
            .setTitle("Új objektív hozzáadása")
            .setView(box)
            .setPositiveButton("Mentés") { _, _ ->
                val n = etName.text.toString().trim().ifEmpty { "Leica-R" }
                val mm = etMm.text.toString().toIntOrNull() ?: 50
                val f = etF.text.toString().replace(",", ".").toDoubleOrNull() ?: 2.8
                lenses.add(LensItem(n, mm, f))
                store.saveLenses(lenses)
                store.selectedLensIndex = lenses.lastIndex
                refreshLensSpinner()
                rebuildManualApertureStops()
                refreshGearAndReciprocity()
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun showNewRollDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val etName = EditText(this).apply { hint = "Tekercs neve"; setText("Tekercs #02") }
        val etCap = EditText(this).apply { hint = "Kockaszám (24 vagy 36)"; setText("36"); inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        box.addView(etName); box.addView(etCap)

        AlertDialog.Builder(this)
            .setTitle("Új filmtekercs indítása")
            .setMessage("Az aktuális tekercs kockái törlődnek (előtte exportálhatod CSV-be).")
            .setView(box)
            .setPositiveButton("Új tekercs") { _, _ ->
                store.rollName = etName.text.toString().trim().ifEmpty { "Tekercs" }
                store.rollCapacity = etCap.text.toString().toIntOrNull()?.coerceIn(1, 72) ?: 36
                frames.clear()
                store.saveFrames(frames)
                refreshRollUi()
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun showEditFrameNoteDialog(index: Int) {
        val fr = frames[index]
        val et = EditText(this).apply {
            setText(fr.note)
            hint = "Megjegyzés (pl. napsütés, sárga szűrő)"
        }
        AlertDialog.Builder(this)
            .setTitle("#${fr.frameNo} — f/${fr.aperture}  ${fr.shutter}  (${fr.lens})")
            .setView(et)
            .setPositiveButton("Mentés") { _, _ ->
                frames[index] = fr.copy(note = et.text.toString().trim())
                store.saveFrames(frames)
                refreshRollUi()
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun addFrameToRoll(mod: String, f: String, t: String, ev: String, iso: String, note: String) {
        val nextNo = (frames.maxOfOrNull { it.frameNo } ?: 0) + 1
        val fr = FilmFrame(
            frameNo = nextNo,
            timestamp = frameTsFmt.format(Date()),
            lens = store.activeLens().name,
            mode = mod,
            aperture = f,
            shutter = t,
            ev = ev,
            iso = iso,
            note = note
        )
        frames.add(fr)
        store.saveFrames(frames)
        refreshRollUi()
        Toast.makeText(this, "Rögzítve: #$nextNo  f/$f  $t  (${fr.lens})", Toast.LENGTH_SHORT).show()
    }

    private fun refreshRollUi() {
        tvRollHeader.text = "${store.rollName}  •  ${frames.size} / ${store.rollCapacity} kocka"
        frameAdapter.clear()
        frameAdapter.addAll(frames.reversed().map { fr ->
            val notePart = if (fr.note.isNotEmpty()) "  [${fr.note}]" else ""
            "#%02d  %s  f/%s  %s  EV%s  ISO%s\n%s  •  %s%s".format(
                fr.frameNo, fr.mode, fr.aperture, fr.shutter, fr.ev, fr.iso,
                fr.lens, fr.timestamp, notePart
            )
        })
        refreshGearAndReciprocity()
    }

    private fun refreshGearAndReciprocity() {
        tvActiveGear.text = "${store.activeLens().label()}  •  ${store.rollName} (${frames.size}/${store.rollCapacity})"
        val hint = store.reciprocityHint(lastTStr)
        if (hint != null) {
            tvReciprocity.text = hint
            tvReciprocity.visibility = View.VISIBLE
        } else {
            tvReciprocity.visibility = View.GONE
        }
    }

    private fun exportRollCsv() {
        val csv = store.exportCsv(frames)
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("LeicaR4 CSV", csv))
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Leica R4 Tekercsnapló - ${store.rollName}")
            putExtra(Intent.EXTRA_TEXT, csv)
        }
        startActivity(Intent.createChooser(share, "Tekercsnapló CSV megosztása"))
    }

    private fun hasScanPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasConnectPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else true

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
        val missing = needed.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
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

    private fun buildPayload(cmd: String): ByteArray {
        val eol = when (spEol.selectedItemPosition) {
            0 -> "\r\n"; 1 -> "\n"; 2 -> "\r"; else -> ""
        }
        return (cmd + eol).toByteArray(Charsets.US_ASCII)
    }

    private fun sendCmdSilent(cmd: String) {
        val payload = buildPayload(cmd)
        if (ble.send(payload)) {
            txTotalBytes += payload.size
            updateCounters()
        }
    }

    private fun sendCmd(cmd: String) {
        pausePollUntilMs = System.currentTimeMillis() + 900L
        val payload = buildPayload(cmd)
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
                    rxLineBuf.setLength(0)
                    val isQuietQ = line.startsWith("Q:") && !(inServiceMode && serviceTabIdx == 4)
                    if (!cbHex.isChecked && !isQuietQ) appendTerm("RX", line)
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
        if (line == "OK:MAN") {
            val shot = pendingManShot
            pendingManShot = null
            tvManShutter.setTextColor(Color.WHITE)
            uiHandler.postDelayed({
                tvManShutter.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            }, 220L)
            if (shot != null && store.autoLogShots) {
                addFrameToRoll("MAN", shot.fLabel, shot.tLabel, shot.ev, shot.iso, "Mobil")
            } else {
                Toast.makeText(this, "Manuális expozíció kész!", Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (line == "ERR:SYNC" || line == "EVT:SYNC_ERR") {
            pendingManShot = null
            Toast.makeText(this, "A zár nincs felhúzva! (SYNC)", Toast.LENGTH_LONG).show()
            return
        }
        if (line.startsWith("Q:")) {
            awaitingQ = false
            parseQueryOrDisp(line.removePrefix("Q:"), isShotEvent = false)
            return
        }
        if (line.startsWith("EVT:SHOT ")) {
            parseQueryOrDisp(line.removePrefix("EVT:SHOT "), isShotEvent = true)
            return
        }
        if (line.startsWith("DISP:")) {
            parseQueryOrDisp(line.removePrefix("DISP:"), isShotEvent = false)
            return
        }
        if (line.startsWith("CSV:")) {
            parseCsvFallback(line.removePrefix("CSV:"))
            return
        }
        if (line.startsWith("CAL:")) { parseCalLine(line); return }
        if (line.startsWith("AP:")) { parseApLine(line.removePrefix("AP:")); return }
        if (line.startsWith("AS:")) { parseAsLine(line.removePrefix("AS:")); return }
        if (line.startsWith("OTF_PRE:")) { otfPreLine = line.removePrefix("OTF_PRE:"); refreshOtfDiagUi(); return }
        if (line.startsWith("OTF_TIM:")) { otfTimLine = line.removePrefix("OTF_TIM:"); refreshOtfDiagUi(); return }
        if (line.startsWith("OTF_FLM:")) { otfFlmLine = line.removePrefix("OTF_FLM:"); refreshOtfDiagUi(); return }
        if (line.startsWith("DIAG:")) { diagLine = line.removePrefix("DIAG:"); refreshOtfDiagUi(); return }
        if (line.startsWith("ASK:") || line.startsWith("T:") || line.startsWith("=== TEST_")) {
            tvTestPrompt.text = line
            captureApertureTestSample(line)
            return
        }
        if (line.startsWith("OK:ZERO")) { tvCalRaw.text = line; return }
    }

    private fun parseQueryOrDisp(body: String, isShotEvent: Boolean) {
        val m = LinkedHashMap<String, String>()
        body.trim().split(Regex("\\s+")).forEach { tok ->
            val eq = tok.indexOf('=')
            if (eq > 0) m[tok.substring(0, eq)] = tok.substring(eq + 1)
        }
        val mod = m["MOD"] ?: return
        val ev = m["EV"] ?: "--.-"
        val iso = m["ISO"] ?: "---"
        val fRaw = m["F"] ?: "--"
        val tRaw = m["T"] ?: "---"
        val m3 = m["M3"]
        val setT = m["SET"]
        val zev = m["ZEV"]?.toIntOrNull()
        val rBand = m["R"]?.toIntOrNull()
        val raw = m["RAW"]
        val net = m["NET"]
        val sd = m["SD"]

        val safety = tRaw.endsWith("*")
        val tClean = tRaw.removeSuffix("*")

        lastMode = mod
        lastEvStr = ev
        lastEvVal = ev.toDoubleOrNull()
        lastIsoStr = iso
        lastIsoVal = iso.toIntOrNull()
        lastFStr = fRaw
        lastFVal = fRaw.substringBefore("(").toDoubleOrNull()
        lastTStr = tClean
        lastSetStr = setT
        lastZev = zev ?: shutterStrToApproxZev(tClean)

        tvModeBadge.text = "MOD: $mod"
        tvSafetyBadge.visibility = if (safety) View.VISIBLE else View.GONE
        tvEvBadge.text = "EV $ev"
        tvShutterBig.text = tClean
        tvApertureVal.text = "f/$fRaw"
        tvIsoVal.text = iso

        when {
            m3 != null -> { tvAuxLbl.text = "M3 REKESZ"; tvAuxVal.text = m3 }
            setT != null -> { tvAuxLbl.text = "TÁRCSA SET"; tvAuxVal.text = setT }
            else -> {
                tvAuxLbl.text = "MÉRÉS"
                tvAuxVal.text = if (mod == "A-S" || mod == "M") "Spot" else "Integráló"
            }
        }

        val setZev = setT?.let { shutterStrToApproxZev(it) }
        shutterScaleView.setState(lastZev, setZev)
        refreshGearAndReciprocity()
        refreshManualBalanceUi()

        if (rBand != null || raw != null) {
            val rTxt = when (rBand) {
                0 -> "R0 (1ms)"; 1 -> "R1 (4ms)"; 2 -> "R2 (16ms)"
                3 -> "R3 (64ms)"; 4 -> "R4 (256ms)"; 5 -> "R5 (1024ms)"
                else -> "-"
            }
            tvSrvRawTelemetry.text = "Sáv: $rTxt  |  RAW=${raw ?: "-"}  NET=${net ?: "-"}\nZEV=${zev ?: "-"}  |  SD=${sd ?: "-"}  |  M3=${m3 ?: "-"}"
        }

        if (isShotEvent) {
            tvShutterBig.setTextColor(Color.WHITE)
            uiHandler.postDelayed({
                tvShutterBig.setTextColor(ContextCompat.getColor(this, R.color.led_red))
            }, 220L)
            if (store.autoLogShots) {
                val actualT = if (mod == "M" && !setT.isNullOrEmpty()) setT else tClean
                addFrameToRoll(mod, fRaw, actualT, ev, iso, "")
            }
        }
    }

    private fun parseCsvFallback(body: String) {
        val c = LinkedHashMap<String, String>()
        body.split(",").forEach { tok ->
            val eq = tok.indexOf('=')
            if (eq > 0) c[tok.substring(0, eq)] = tok.substring(eq + 1)
            else if (tok.startsWith("R") && tok.length == 2) c["R"] = tok.substring(1)
        }
        val rTxt = c["R"]?.toIntOrNull()?.let { "R$it" } ?: "-"
        tvSrvRawTelemetry.text = "CSV $rTxt  |  RAW=${c["RAW"] ?: "-"}  NET=${c["NET"] ?: "-"}\nZEV=${c["ZEV"] ?: "-"}  |  D0=${c["D0"] ?: "-"}  D4=${c["D4"] ?: "-"}  C=${c["C"] ?: "-"}"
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
                    "C" -> { findViewById<EditText>(R.id.etCapCal).setText(v); v.toIntOrNull()?.let { lastCalC = it } }
                    "Z" -> findViewById<EditText>(R.id.etDark0).setText(v)
                    "D" -> findViewById<EditText>(R.id.etDark4).setText(v)
                    "S" -> { findViewById<EditText>(R.id.etSelOff).setText(v); v.toIntOrNull()?.let { lastCalS = it } }
                }
            }
        }
        updateCalVisualInfo()
    }

    private fun updateCalVisualInfo() {
        val spotEv = (lastCalS - 50) / 10.0
        tvCalVisualInfo.text = String.format(Locale.US, "Alap C=%d  |  Spot S=%d (%+.1f FÉ)", lastCalC, lastCalS, spotEv)
    }

    private fun parseApLine(body: String) {
        body.split(",").forEach { kv ->
            val p = kv.split("=")
            if (p.size == 2) {
                val idx = p[0].toIntOrNull()
                val v = p[1].trimStart('0').ifEmpty { "0" }
                if (idx != null && idx in etApFields.indices) etApFields[idx].setText(v)
            }
        }
        updateApSummaryAndGraph()
    }

    private fun updateApSummaryAndGraph() {
        val pts = IntArray(7) { i -> etApFields[i].text.toString().trim().toIntOrNull() ?: 0 }
        apertureCurveView.setPoints(pts)
        val parts = pts.mapIndexed { idx, steps ->
            val ms = String.format(Locale.US, "%.2fms", steps * 0.25)
            val evLbl = if (idx == 0) "0" else "-$idx"
            "$evLbl:$ms"
        }
        tvApMsSummary.text = parts.take(4).joinToString("  ") + "\n" + parts.drop(4).joinToString("  ")
    }

    private fun captureApertureTestSample(line: String) {
        if (!line.startsWith("T:APU=")) return
        val apuStr = line.substringAfter("T:APU=").substringBefore(",")
        val dlyUs = apuStr.toIntOrNull() ?: return
        val devStr = line.substringAfter("DEV=", "").trim()
        val devTenths = devStr.toIntOrNull() ?: return
        apTestSamples[dlyUs] = abs(devTenths) / 10.0
        tvApFitInfo.text = "TEST APERTURE pontok gyűjtve: ${apTestSamples.size} db"
    }

    private fun computeApFromTestSamples() {
        if (apTestSamples.size < 3) {
            Toast.makeText(this, "Futtasd előbb a TEST APERTURE tesztet (min. 3 pont)!", Toast.LENGTH_LONG).show()
            return
        }
        val sorted = apTestSamples.entries.sortedBy { it.key }
        for (stop in 0..6) {
            val targetEv = stop.toDouble()
            val hiIdx = sorted.indexOfFirst { it.value >= targetEv }
            val delayUs = when {
                stop == 0 -> 1000.0
                hiIdx <= 0 -> sorted.first().key.toDouble()
                else -> {
                    val p0 = sorted[hiIdx - 1]
                    val p1 = sorted[hiIdx]
                    val span = (p1.value - p0.value).coerceAtLeast(0.05)
                    val frac = ((targetEv - p0.value) / span).coerceIn(0.0, 1.0)
                    p0.key + frac * (p1.key - p0.key)
                }
            }
            val steps = (delayUs / 250.0).roundToInt().coerceIn(0, 240)
            etApFields[stop].setText(steps.toString())
        }
        updateApSummaryAndGraph()
        tvApFitInfo.text = "Görbe kiszámolva ${sorted.size} pontból — mentsd az AP0..AP6 + SAVE gombbal!"
    }

    private fun parseAsLine(body: String) {
        if (body.startsWith("NO_BUS")) {
            tvAsStatus.text = "NO_BUS"
            tvAsKelvin.text = "---- K"
            tvAsNir.text = "--.-%"
            tvFilterHint.text = "I2C vonal alacsony (pull-up hiba)"
            tvAsMetrics.text = "AS:NO_BUS"
            spectrumView.clearData()
            return
        }
        if (body.startsWith("NONE") || body.startsWith("ERR")) {
            tvAsStatus.text = body
            tvAsKelvin.text = "---- K"
            tvAsNir.text = "--.-%"
            tvFilterHint.text = "AS7341 nem érzékelhető ($body)"
            tvAsMetrics.text = "AS:$body"
            spectrumView.clearData()
            return
        }
        val map = LinkedHashMap<String, Int>()
        body.split(",").forEach { kv ->
            val p = kv.split("=")
            if (p.size == 2) p[1].toIntOrNull()?.let { map[p[0]] = it }
        }
        val keys = arrayOf("F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "CLR", "NIR")
        val arr = IntArray(10) { idx -> map[keys[idx]] ?: 0 }
        spectrumView.setChannels(arr)

        val id = map["ID"] ?: 0
        val g = map["G"] ?: 0
        val clr = arr[8]
        val nir = arr[9]
        val sat = if ((arr.maxOrNull() ?: 0) >= 29500) " [TELÍTÉS!]" else ""
        tvAsStatus.text = "ID=$id G=$g$sat"

        val nirPct = if (clr > 0) (nir * 100.0 / clr) else 0.0
        tvAsNir.text = String.format(Locale.US, "%.1f%%", nirPct)

        val xVal = 0.05 * arr[0] + 0.30 * arr[1] + 0.15 * arr[2] + 0.10 * arr[3] + 0.45 * arr[4] + 0.95 * arr[5] + 0.85 * arr[6] + 0.35 * arr[7]
        val yVal = 0.01 * arr[0] + 0.05 * arr[1] + 0.18 * arr[2] + 0.65 * arr[3] + 0.98 * arr[4] + 0.72 * arr[5] + 0.32 * arr[6] + 0.08 * arr[7]
        val zVal = 0.45 * arr[0] + 1.55 * arr[1] + 0.95 * arr[2] + 0.15 * arr[3] + 0.02 * arr[4]
        val sumXyz = xVal + yVal + zVal
        if (sumXyz > 10.0) {
            val xc = xVal / sumXyz
            val yc = yVal / sumXyz
            val n = (xc - 0.3320) / (0.1858 - yc)
            val cct = (449.0 * n.pow(3) + 3525.0 * n.pow(2) + 6823.3 * n + 5520.33).roundToInt().coerceIn(1800, 12000)
            tvAsKelvin.text = "$cct K"
            tvFilterHint.text = when {
                cct < 3500 -> "Meleg / izzófény → Daylight filmhez: 80A kék szűrő"
                cct < 4400 -> "Meleg belső fény → Daylight filmhez: 80B / 82C"
                cct < 6200 -> "Semleges nappali fény → Szűrő nem szükséges"
                else -> "Hűvös árnyék / borult → Színes filmhez: 81A / 81B"
            }
        } else {
            tvAsKelvin.text = "---- K"
            tvFilterHint.text = "Kevés fény — növeld a Gain-t (pl. G=10)"
        }

        tvAsMetrics.text = "F1=${arr[0]}  F2=${arr[1]}  F3=${arr[2]}  F4=${arr[3]}  F5=${arr[4]}\n" +
            "F6=${arr[5]}  F7=${arr[6]}  F8=${arr[7]}  CLR=$clr  NIR=$nir"
    }

    private fun refreshOtfDiagUi() {
        tvOtfDiag.text = "PRE : $otfPreLine\nTIM : $otfTimLine\nFLM : $otfFlmLine\nDIAG: $diagLine"
    }

    private fun shutterStrToApproxZev(s: String): Int? {
        val c = s.trim().removeSuffix("*").removeSuffix("s")
        val sec = if (c.startsWith("1/")) {
            val denom = c.removePrefix("1/").toDoubleOrNull() ?: return null
            if (denom <= 0.0) return null else 1.0 / denom
        } else {
            c.toDoubleOrNull() ?: return null
        }
        if (sec <= 0.0) return null
        val z = 90.0 - 10.0 * (ln(sec) / ln(2.0))
        return z.roundToInt().coerceIn(40, 220)
    }

    private fun updateCounters() {
        tvByteCounters.text = "RX: $rxTotalBytes B | TX: $txTotalBytes B | MTU=${ble.mtuPayload}"
    }

    private fun appendTerm(tag: String, msg: String) {
        val ts = timeFmt.format(Date())
        val line = "[$ts] $tag: $msg\n"
        val color = when (tag) {
            "TX" -> Color.parseColor("#60A5FA")
            "SYS" -> Color.parseColor("#E0A82E")
            else -> if (msg.startsWith("ERR") || msg.startsWith("EVT:SYNC_ERR")) Color.parseColor("#FF3B2F")
            else if (msg.startsWith("OK:") || msg == "PONG" || msg.startsWith("EVT:SHOT")) Color.parseColor("#22A06B")
            else Color.parseColor("#F0ECE1")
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
        stopTimerMode()
        uiHandler.removeCallbacks(pollRunnable)
        ble.release()
        super.onDestroy()
    }
}
