package hu.leicar4.bt

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

enum class DailyTab { VIEWFINDER, ROLL, COLOR }
enum class ServiceSection { HUB, CAL, AP_CURVE, OTF_DIAG, TEST_MODE, BLUETOOTH, TERMINAL }
enum class BannerKind { INFO, OK, WARN, ERR }

data class ShutterStop(val label: String, val zev: Int, val sec: Double)
data class ApertureStop(val label: String, val sdTenths: Int?, val fNum: Double?)
data class PendingManShot(val fLabel: String, val tLabel: String, val ev: String, val iso: String)
data class TermLine(val id: Long, val ts: String, val tag: String, val text: String)
data class ApSample(
    val delayUs: Int?,
    val ev: Int?,
    val devTenths: Int?,
    val range: String,
    val raw: String,
    val net: String
)

class CameraController(
    context: Context,
    private val onToast: (String) -> Unit,
    private val onRequestPerms: (() -> Unit) -> Unit
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("leicar4_bt", Context.MODE_PRIVATE)
    val store = FilmRollStore(appContext)
    private val handler = Handler(Looper.getMainLooper())

    // Navigation
    var dailyTab by mutableStateOf(DailyTab.VIEWFINDER)
    var inServiceMode by mutableStateOf(false)
    var serviceSection by mutableStateOf(ServiceSection.HUB)
    var phoneManualMode by mutableStateOf(false)
    var nightMode by mutableStateOf(store.nightMode)
        private set

    // Live Service Status Banner (shown clearly on every Service screen!)
    var serviceBannerText by mutableStateOf("Készen áll — válassz műveletet.")
    var serviceBannerKind by mutableStateOf(BannerKind.INFO)

    // Connection & BLE state
    var connText by mutableStateOf("Nincs csatlakozva")
    var isConnected by mutableStateOf(false)
    var isBleReady by mutableStateOf(false)
    var isScanning by mutableStateOf(false)
    var fwVersion by mutableStateOf("v5.4")
    var directMac by mutableStateOf(prefs.getString("last_mac", "") ?: "")
    var autoReconnect by mutableStateOf(store.autoReconnect)
    var useWriteNoRsp by mutableStateOf(true)
    var mtuPayload by mutableIntStateOf(20)
    var rxTotalBytes by mutableLongStateOf(0L)
    var txTotalBytes by mutableLongStateOf(0L)
    var pingResult by mutableStateOf("-")
    val scanDevices = mutableStateListOf<BleDeviceItem>()
    val gattChars = mutableStateListOf<GattCharItem>()
    var selectedRxUuid by mutableStateOf<String?>(null)
    var selectedTxUuid by mutableStateOf<String?>(null)

    // Live camera meter state
    var autoPoll by mutableStateOf(true)
    var camMode by mutableStateOf("---")
    var camEvStr by mutableStateOf("--.-")
    var camEvVal by mutableStateOf<Double?>(null)
    var camIsoStr by mutableStateOf("---")
    var camIsoVal by mutableStateOf<Int?>(null)
    var camFStr by mutableStateOf("--")
    var camFVal by mutableStateOf<Double?>(null)
    var camTStr by mutableStateOf("---")
    var camSetStr by mutableStateOf<String?>(null)
    var camM3Str by mutableStateOf<String?>(null)
    var camSafetyShift by mutableStateOf(false)
    var camZev by mutableStateOf<Int?>(null)
    var camSetZev by mutableStateOf<Int?>(null)
    var rawTelemetryText by mutableStateOf("Sáv: - | RAW=- NET=-\nZEV=- | SD=- | M3=-")
    var shotFlashPulse by mutableIntStateOf(0)

    // Phone manual mode state: 49 stops in 1/3 EV increments (ZEV 50..210)
    val shutterStops = listOf(
        "15s", "13s", "10s", "8s", "6s", "5s", "4s", "3.2s", "2.5s", "2s", "1.6s", "1.3s",
        "1s", "0.8s", "0.6s", "1/2", "1/2.5", "1/3", "1/4", "1/5", "1/6", "1/8", "1/10", "1/13",
        "1/15", "1/20", "1/25", "1/30", "1/40", "1/50", "1/60", "1/80", "1/100", "1/125",
        "1/160", "1/200", "1/250", "1/320", "1/400", "1/500", "1/640", "1/800", "1/1000",
        "1/1250", "1/1600", "1/2000", "1/2500", "1/3200", "1/4000"
    ).mapIndexed { i, lbl ->
        val zev = (50.0 + i * (10.0 / 3.0)).roundToInt().coerceIn(50, 210)
        val sec = 2.0.pow((90.0 - zev) / 10.0)
        ShutterStop(lbl, zev, sec)
    }
    var manShutterIdx by mutableIntStateOf(33) // 1/125
    val apertureStops = mutableStateListOf<ApertureStop>()
    var manApertureIdx by mutableIntStateOf(0) // Gyűrű (OFF)
    private var pendingManShot: PendingManShot? = null

    // Self-timer & intervalometer
    var selfTimerSec by mutableIntStateOf(0)
    var timerRunning by mutableStateOf(false)
    var countdownLeft by mutableIntStateOf(0)
    var intervalSec by mutableIntStateOf(5)
    var intervalRemaining by mutableIntStateOf(0)

    // Film roll & lenses
    var rollName by mutableStateOf(store.rollName)
    var rollCapacity by mutableIntStateOf(store.rollCapacity)
    var selectedFilmIdx by mutableIntStateOf(store.selectedFilmIndex)
    var selectedLensIdx by mutableIntStateOf(store.selectedLensIndex)
    var autoLogShots by mutableStateOf(store.autoLogShots)
    val lenses = mutableStateListOf<LensItem>()
    val frames = mutableStateListOf<FilmFrame>()

    // AS7341 Color / Spectrum
    var asGainIdx by mutableIntStateOf(7)
    var asStatus by mutableStateOf("Nincs mérve")
    var asKelvin by mutableStateOf("---- K")
    var asKelvinVal by mutableStateOf<Int?>(null)
    var asNirStr by mutableStateOf("--.-%")
    var asFilterHint by mutableStateOf("Indíts AS mérést a spektrumhoz")
    var asChannels by mutableStateOf(IntArray(10))
    var asHasData by mutableStateOf(false)

    // Service: Calibration (EEPROM)
    var calSynced by mutableStateOf(false)
    var calRawLine by mutableStateOf("Még nincs kiolvasva a PIC-ből")
    var calC by mutableIntStateOf(83)
    var calS by mutableIntStateOf(72)
    var calO by mutableIntStateOf(10)
    var calZ by mutableIntStateOf(3)
    var calD by mutableIntStateOf(4)
    var calT by mutableIntStateOf(50)
    var calI by mutableIntStateOf(50)
    var calR by mutableIntStateOf(50)
    var calF by mutableIntStateOf(50)
    var calM by mutableIntStateOf(2)
    var calL by mutableIntStateOf(0)

    // Service: AP Curve (8 points: AP0..AP7 = 0..-7 EV in 250 us steps) + Integrated White-Paper Wizard
    val apWizDelaysUs = listOf(
        0, 5000, 10000, 15000, 20000, 25000, 30000,
        35000, 40000, 45000, 50000, 55000, 60000, -1
    )
    var apSynced by mutableStateOf(false)
    var picApCount by mutableIntStateOf(8) // auto-detected on AP? (7 on v2.16, 8 on v2.17+)
    var apRefReady by mutableStateOf(false)
    val apPoints = mutableStateListOf(4, 36, 70, 128, 161, 196, 231, 240)
    var apFitInfo by mutableStateOf("Indítsd el fent a Fehér papíros automata kalibrátort a teljes 0..60 ms beméréshez!")
    var apLastTestLine by mutableStateOf("Még nem futott rekeszteszt.")
    var apSaving by mutableStateOf(false)
    var apWizActive by mutableStateOf(false)
    var apWizStep by mutableIntStateOf(0)
    var apWizBusy by mutableStateOf(false)
    var apWizDone by mutableStateOf(false)
    var apWizSampleCount by mutableIntStateOf(0)
    var apWizSummary by mutableStateOf("")
    var apWizError by mutableStateOf<String?>(null)
    var apWizRefEv by mutableStateOf<Int?>(null)
    var apWizClosedEv by mutableStateOf<Int?>(null)
    var apWizMaxClosedEv by mutableStateOf<Double?>(null)
    private var lastTestedApLabel: String? = null
    private val apTestSamples = LinkedHashMap<Int, Double>()
    private val apRawSamples = LinkedHashMap<Int, ApSample>()

    // Service: OTF / DIAG / TEST
    var otfPre by mutableStateOf("-")
    var otfTim by mutableStateOf("-")
    var otfFlm by mutableStateOf("-")
    var diagLine by mutableStateOf("-")
    var testPrompt by mutableStateOf("Teszt mód inaktív.")
    var testActive by mutableStateOf(false)

    // Service: Terminal
    var termHex by mutableStateOf(false)
    var eolIdx by mutableIntStateOf(0) // 0=CRLF, 1=LF, 2=CR, 3=None
    val termLines = mutableStateListOf<TermLine>()
    private var termSeq = 0L

    // Internal polling, command sequencing & RX state
    private var isResumed = false
    private var awaitingQ = false
    private var lastQSentMs = 0L
    private var lastQReplyMs = 0L
    private var pausePollUntilMs = 0L
    private var pendingUserCmd: Pair<String, Long>? = null
    private var lastSentUserCmd = ""
    private val batchQueue = ArrayDeque<String>()
    private var batchWaitingAck = false
    private var pingSentMs = 0L
    private val rxLineBuf = StringBuilder()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val frameTsFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    lateinit var ble: BleManager

    private val batchFallbackRunnable = Runnable {
        if (batchWaitingAck) {
            batchWaitingAck = false
            pumpBatchQueue()
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            // Flush queued user command if awaitingQ timed out (>1400 ms)
            val queued = pendingUserCmd
            if (queued != null && (!awaitingQ || (now - lastQSentMs) > 1400L)) {
                pendingUserCmd = null
                awaitingQ = false
                sendCmdNow(queued.first, queued.second)
                handler.postDelayed(this, 300L)
                return
            }

            val onViewfinder = !inServiceMode && dailyTab == DailyTab.VIEWFINDER
            val onCalRaw = inServiceMode && serviceSection == ServiceSection.CAL
            if (isResumed && (onViewfinder || onCalRaw) && autoPoll && !apSaving && !apWizActive && batchQueue.isEmpty() &&
                ::ble.isInitialized && ble.isConnected && ble.isReady && !testActive && !timerRunning
            ) {
                if (now >= pausePollUntilMs) {
                    val readyForNext = (!awaitingQ && (now - lastQReplyMs) >= 400L) ||
                        (awaitingQ && (now - lastQSentMs) > 2600L)
                    if (readyForNext) {
                        awaitingQ = true
                        lastQSentMs = now
                        sendCmdSilent("Q")
                    }
                }
            }
            handler.postDelayed(this, 250L)
        }
    }

    private val countdownRunnable = object : Runnable {
        override fun run() {
            if (!timerRunning) return
            if (countdownLeft > 0) {
                countdownLeft--
                handler.postDelayed(this, 1000L)
            } else {
                fireShutterNow()
                if (intervalRemaining > 1) {
                    intervalRemaining--
                    countdownLeft = intervalSec
                    handler.postDelayed(this, 1000L)
                } else {
                    stopTimer()
                }
            }
        }
    }

    init {
        lenses.addAll(store.loadLenses())
        if (selectedLensIdx !in lenses.indices) selectedLensIdx = 0
        frames.addAll(store.loadFrames())
        rebuildManualApertureStops()

        ble = BleManager(
            context = appContext,
            onState = { text, connected ->
                connText = text
                isConnected = connected
                if (!connected) {
                    isBleReady = false
                    awaitingQ = false
                    calSynced = false
                    apSynced = false
                    cancelBatch()
                }
            },
            onScanningChanged = { scanning -> isScanning = scanning },
            onScanDevice = { incoming ->
                val idx = scanDevices.indexOfFirst { it.address == incoming.address }
                if (idx >= 0) {
                    val prev = scanDevices[idx]
                    val mergedName = if (incoming.name.startsWith("(") && !prev.name.startsWith("(")) prev.name else incoming.name
                    scanDevices[idx] = incoming.copy(name = mergedName)
                } else {
                    scanDevices.add(incoming)
                }
                val targetMac = directMac.trim()
                val sorted = scanDevices.sortedWith(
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
                scanDevices.clear()
                scanDevices.addAll(sorted)
            },
            onGattChars = { list, rx, tx ->
                gattChars.clear()
                gattChars.addAll(list)
                selectedRxUuid = rx?.charUuid?.toString()
                selectedTxUuid = tx?.charUuid?.toString()
                useWriteNoRsp = ble.useWriteNoResponse
                mtuPayload = ble.mtuPayload
            },
            onReady = {
                isBleReady = true
                mtuPayload = ble.mtuPayload
                setBanner("Bluetooth kapcsolat aktív és kész.", BannerKind.OK)
                handler.postDelayed({
                    if (ble.isReady) {
                        when {
                            inServiceMode && serviceSection == ServiceSection.CAL -> sendCmd("CAL?", pausePollMs = 1200L)
                            inServiceMode && serviceSection == ServiceSection.AP_CURVE -> sendCmd("AP?", pausePollMs = 1200L)
                            else -> sendCmdSilent("Q")
                        }
                    }
                }, 180L)
            },
            onRxBytes = { bytes -> handleRx(bytes) },
            onSysLog = { msg -> appendTerm("SYS", msg) }
        )
    }

    fun setBanner(msg: String, kind: BannerKind) {
        serviceBannerText = msg
        serviceBannerKind = kind
    }

    fun openServiceSection(sec: ServiceSection) {
        inServiceMode = true
        serviceSection = sec
        if (!isConnected || !isBleReady) {
            setBanner("Nincs aktív Bluetooth kapcsolat — csatlakozz előbb a kamerához!", BannerKind.WARN)
            return
        }
        when (sec) {
            ServiceSection.CAL -> {
                setBanner("EEPROM kalibráció kiolvasása (CAL?)...", BannerKind.INFO)
                sendCmd("CAL?", pausePollMs = 1400L)
            }
            ServiceSection.AP_CURVE -> {
                setBanner("Rekeszgörbe kiolvasása (AP?)...", BannerKind.INFO)
                sendCmd("AP?", pausePollMs = 1400L)
            }
            ServiceSection.OTF_DIAG -> setBanner("OTF, zár- és fényszenzor teszt készen áll.", BannerKind.INFO)
            ServiceSection.TEST_MODE -> setBanner("Válassz tesztblokkot az indításhoz.", BannerKind.INFO)
            ServiceSection.BLUETOOTH -> setBanner("Bluetooth csatlakozás aktív ($connText).", BannerKind.OK)
            ServiceSection.TERMINAL -> setBanner("Nyers soros/BLE napló.", BannerKind.INFO)
            ServiceSection.HUB -> {}
        }
    }

    fun onResume() {
        isResumed = true
        handler.removeCallbacks(pollRunnable)
        handler.postDelayed(pollRunnable, 400L)
    }

    fun onPause() {
        isResumed = false
        handler.removeCallbacks(pollRunnable)
    }

    fun tryAutoReconnectIfAllowed(hasConnectPerm: Boolean) {
        val mac = directMac.trim()
        if (autoReconnect && mac.isNotEmpty() && hasConnectPerm && !ble.isConnected) {
            handler.postDelayed({
                if (!ble.isConnected && isResumed) {
                    ble.connectByMac(mac)
                }
            }, 500L)
        }
    }

    fun toggleNightMode() {
        nightMode = !nightMode
        store.nightMode = nightMode
        onToast(if (nightMode) "Éjszakai vörös mód BE" else "Normál mód")
    }

    fun openBluetoothQuick() {
        inServiceMode = true
        serviceSection = ServiceSection.BLUETOOTH
        if (!ble.isConnected) {
            startScan()
        }
    }

    fun startScan() {
        onRequestPerms {
            scanDevices.clear()
            if (!ble.isLocationEnabled()) {
                onToast("Kapcsold be a Helymeghatározást (GPS) a BLE kereséshez!")
            }
            ble.startScan(10000L)
        }
    }

    fun connectDevice(item: BleDeviceItem) {
        saveMac(item.address)
        setBanner("Csatlakozás: ${item.name}...", BannerKind.INFO)
        ble.connectBle(item.device)
    }

    fun connectDirectMac() {
        val mac = directMac.trim()
        onRequestPerms {
            if (ble.connectByMac(mac)) {
                saveMac(mac)
                setBanner("Direkt csatlakozás: $mac...", BannerKind.INFO)
            } else {
                setBanner("Érvénytelen MAC cím vagy Bluetooth kikapcsolva.", BannerKind.ERR)
            }
        }
    }

    private fun saveMac(mac: String) {
        val clean = mac.trim().uppercase(Locale.US)
        directMac = clean
        prefs.edit().putString("last_mac", clean).apply()
    }

    fun setAutoReconnectPref(enabled: Boolean) {
        autoReconnect = enabled
        store.autoReconnect = enabled
    }

    fun setWriteNoRspPref(enabled: Boolean) {
        useWriteNoRsp = enabled
        ble.useWriteNoResponse = enabled
    }

    fun selectTxChar(item: GattCharItem) {
        ble.selectTxChar(item)
        selectedTxUuid = item.charUuid.toString()
        useWriteNoRsp = ble.useWriteNoResponse
        onToast("TX: ${item.shortLabel()}")
    }

    fun selectRxChar(item: GattCharItem) {
        ble.selectRxChar(item)
        selectedRxUuid = item.charUuid.toString()
        onToast("RX Notify: ${item.shortLabel()}")
    }

    // --- Lenses & Film Roll ---
    fun activeLens(): LensItem = lenses.getOrElse(selectedLensIdx) { LensItem("Summilux-R 50", 50, 1.4) }
    fun activeFilm(): FilmStock = store.filmStocks.getOrElse(selectedFilmIdx) { store.filmStocks.first() }

    fun selectFilm(idx: Int) {
        selectedFilmIdx = idx.coerceIn(0, store.filmStocks.lastIndex)
        store.selectedFilmIndex = selectedFilmIdx
    }

    fun selectLens(idx: Int) {
        selectedLensIdx = idx.coerceIn(0, lenses.lastIndex.coerceAtLeast(0))
        store.selectedLensIndex = selectedLensIdx
        rebuildManualApertureStops()
    }

    fun addLens(name: String, focalMm: Int, maxF: Double) {
        val clean = name.trim().ifEmpty { "Leica-R" }
        lenses.add(LensItem(clean, focalMm.coerceIn(15, 800), maxF.coerceIn(1.0, 16.0)))
        store.saveLenses(lenses)
        selectLens(lenses.lastIndex)
    }

    fun setAutoLogPref(enabled: Boolean) {
        autoLogShots = enabled
        store.autoLogShots = enabled
    }

    fun startNewRoll(name: String, capacity: Int) {
        rollName = name.trim().ifEmpty { "Tekercs" }
        rollCapacity = capacity.coerceIn(1, 72)
        store.rollName = rollName
        store.rollCapacity = rollCapacity
        frames.clear()
        store.saveFrames(frames)
    }

    fun addFrame(mod: String, f: String, t: String, ev: String, iso: String, note: String) {
        val nextNo = (frames.maxOfOrNull { it.frameNo } ?: 0) + 1
        val fr = FilmFrame(
            frameNo = nextNo,
            timestamp = frameTsFmt.format(Date()),
            lens = activeLens().name,
            mode = mod,
            aperture = f,
            shutter = t,
            ev = ev,
            iso = iso,
            note = note
        )
        frames.add(fr)
        store.saveFrames(frames)
        onToast("Kocka #$nextNo mentve (f/$f · $t)")
    }

    fun logCurrentManualOrMeterFrame() {
        if (phoneManualMode) {
            val st = shutterStops[manShutterIdx]
            val ap = apertureStops.getOrNull(manApertureIdx)
            val fLog = ap?.fNum?.let { formatFNumber(it) } ?: camFStr
            addFrame("MAN", fLog, st.label, camEvStr, camIsoStr, "Kézi")
        } else {
            val actualT = if (camMode == "M" && !camSetStr.isNullOrEmpty()) camSetStr!! else camTStr
            addFrame(camMode, camFStr, actualT, camEvStr, camIsoStr, "Kézi")
        }
    }

    fun updateFrameNote(frameNo: Int, newNote: String) {
        val idx = frames.indexOfFirst { it.frameNo == frameNo }
        if (idx >= 0) {
            frames[idx] = frames[idx].copy(note = newNote.trim())
            store.saveFrames(frames)
        }
    }

    fun deleteFrame(frameNo: Int) {
        val idx = frames.indexOfFirst { it.frameNo == frameNo }
        if (idx >= 0) {
            frames.removeAt(idx)
            store.saveFrames(frames)
        }
    }

    fun exportCsvText(): String = store.exportCsv(frames)

    // --- Manual Mode Calculations ---
    private fun rebuildManualApertureStops() {
        val f0 = activeLens().maxAperture.coerceIn(1.0, 8.0)
        val stdStops = doubleArrayOf(1.4, 2.0, 2.8, 4.0, 5.6, 8.0, 11.0, 16.0, 22.0)
        apertureStops.clear()
        apertureStops.add(ApertureStop("Gyűrű", null, null))
        apertureStops.add(ApertureStop("f/${formatFNumber(f0)}", 0, f0))
        for (f in stdStops) {
            if (f > f0 * 1.07) {
                val sd = (10.0 * 2.0 * (ln(f / f0) / ln(2.0))).roundToInt().coerceIn(0, 80)
                apertureStops.add(ApertureStop("f/${formatFNumber(f)}", sd, f))
            }
        }
        if (manApertureIdx !in apertureStops.indices) manApertureIdx = 0
    }

    fun formatFNumber(f: Double): String {
        val std = doubleArrayOf(1.0, 1.2, 1.4, 1.8, 2.0, 2.8, 3.5, 4.0, 4.5, 5.6, 8.0, 11.0, 16.0, 22.0, 32.0)
        val best = std.minByOrNull { abs(it - f) } ?: f
        val v = if (abs(best - f) / f < 0.08) best else f
        return if (v >= 10.0) v.roundToInt().toString() else String.format(Locale.US, "%.1f", v)
    }

    fun apStopAxisLabel(stopIdx: Int): String {
        val f0 = activeLens().maxAperture.coerceIn(1.0, 8.0)
        val fVal = f0 * 2.0.pow(stopIdx / 2.0)
        return formatFNumber(fVal)
    }

    fun apStopFLabel(stopIdx: Int): String = "f/${apStopAxisLabel(stopIdx)}"

    fun manualDiffEv(): Double? {
        val ev100 = camEvVal ?: return null
        val iso = camIsoVal ?: return null
        val ap = apertureStops.getOrNull(manApertureIdx)
        val activeF = ap?.fNum ?: camFVal ?: return null
        if (activeF <= 0.0) return null
        val st = shutterStops[manShutterIdx.coerceIn(0, shutterStops.lastIndex)]
        val tIdeal = (activeF * activeF) / (2.0.pow(ev100) * (iso / 100.0))
        return ln(st.sec / tIdeal) / ln(2.0)
    }

    fun matchManualShutterToLight() {
        val ev100 = camEvVal
        val iso = camIsoVal
        val ap = apertureStops.getOrNull(manApertureIdx)
        val activeF = ap?.fNum ?: camFVal
        if (ev100 == null || iso == null || activeF == null || activeF <= 0.0) {
            onToast("Nincs élő fénymérés (Q)!")
            return
        }
        val tIdeal = (activeF * activeF) / (2.0.pow(ev100) * (iso / 100.0))
        manShutterIdx = shutterStops.indices.minByOrNull { idx ->
            abs(ln(shutterStops[idx].sec / tIdeal))
        } ?: manShutterIdx
    }

    // --- Shutter Release, Self-Timer & Intervalometer ---
    fun cycleSelfTimer() {
        if (timerRunning) stopTimer()
        selfTimerSec = when (selfTimerSec) {
            0 -> 2
            2 -> 10
            else -> 0
        }
    }

    fun onShutterButtonPressed() {
        if (timerRunning) {
            stopTimer()
            return
        }
        if (selfTimerSec == 0) {
            fireShutterNow()
        } else {
            intervalRemaining = 1
            countdownLeft = selfTimerSec
            timerRunning = true
            handler.post(countdownRunnable)
        }
    }

    fun startInterval(sec: Int, count: Int) {
        stopTimer()
        intervalSec = sec.coerceIn(2, 3600)
        intervalRemaining = count.coerceIn(1, 36)
        countdownLeft = intervalSec
        timerRunning = true
        handler.post(countdownRunnable)
    }

    fun stopTimer() {
        timerRunning = false
        handler.removeCallbacks(countdownRunnable)
        intervalRemaining = 0
        countdownLeft = 0
    }

    fun fireShutterNow() {
        if (!ble.isConnected) {
            onToast("Nincs Bluetooth kapcsolat — csatlakozz előbb!")
            return
        }
        if (!phoneManualMode) {
            sendCmd("SHOT", pausePollMs = 3500L)
            return
        }
        val st = shutterStops[manShutterIdx.coerceIn(0, shutterStops.lastIndex)]
        val ap = apertureStops.getOrNull(manApertureIdx) ?: ApertureStop("Gyűrű", null, null)
        // Backward-safe SD clamp (if older v2.16 only supports <=70, >70 maps to OFF = lens ring!)
        val sdArg = when {
            ap.sdTenths == null -> "OFF"
            ap.sdTenths > 70 && picApCount < 8 -> "OFF"
            else -> ap.sdTenths.toString()
        }
        val fLog = ap.fNum?.let { formatFNumber(it) } ?: camFStr
        pendingManShot = PendingManShot(fLog, st.label, camEvStr, camIsoStr)
        val waitMs = (st.sec * 1000.0).toLong().coerceAtLeast(1500L) + 3500L
        sendCmd("MAN=${st.zev},$sdArg", pausePollMs = waitMs)
    }

    // --- Guided Service Actions (Zero CLI required!) ---
    fun sendPing() {
        pingSentMs = System.currentTimeMillis()
        pingResult = "PING..."
        setBanner("PING küldése...", BannerKind.INFO)
        sendCmd("PING", pausePollMs = 1000L)
    }

    fun measureAs7341(gain: Int) {
        asGainIdx = gain.coerceIn(0, 10)
        asStatus = "Mérés (G=$asGainIdx)..."
        sendCmd("AS $asGainIdx", pausePollMs = 1500L)
    }

    fun stepCalC(delta: Int) {
        calC = (calC + delta).coerceIn(0, 255)
        setBanner("Alap fényerő C=$calC mentése EEPROM-ba...", BannerKind.INFO)
        sendCmd("SET:C=$calC", pausePollMs = 1200L)
    }

    fun stepCalS(delta: Int) {
        calS = (calS + delta).coerceIn(0, 100)
        setBanner("Spot kompenzáció S=$calS mentése EEPROM-ba...", BannerKind.INFO)
        sendCmd("SET:S=$calS", pausePollMs = 1200L)
    }

    fun setMeasMode(m: Int) {
        calM = m.coerceIn(0, 2)
        setBanner("Fénymérési mód M=$calM mentése...", BannerKind.INFO)
        sendCmd("SET:M=$calM", pausePollMs = 1200L)
    }

    fun setLogMode(l: Int) {
        calL = l.coerceIn(0, 2)
        setBanner("Telemetria mód L=$calL mentése...", BannerKind.INFO)
        sendCmd("SET:L=$calL", pausePollMs = 1200L)
    }

    fun matchExternalEv(refStr: String) {
        val ref = refStr.trim().replace(",", ".").toDoubleOrNull()
        val cur = camEvVal
        if (ref == null || cur == null) {
            setBanner("Írj be érvényes EV100 értéket és mérj előbb Q-val!", BannerKind.WARN)
            onToast("Adj meg EV100 értéket és mérj előbb!")
            return
        }
        val diffTenths = ((ref - cur) * 10.0).roundToInt()
        calC = (calC + diffTenths).coerceIn(0, 255)
        val sign = if (diffTenths >= 0) "+" else ""
        setBanner("Igazítás ($sign${diffTenths / 10.0} FÉ → C=$calC) mentése...", BannerKind.INFO)
        sendCmd("SET:C=$calC", pausePollMs = 1200L)
    }

    fun sendAllSetCal() {
        val cmd = "SET:C=$calC,S=$calS,Z=$calZ,D=$calD,I=$calI,R=$calR,F=$calF,O=$calO,T=$calT"
        setBanner("Összes kalibrációs regiszter mentése EEPROM-ba...", BannerKind.INFO)
        sendCmd(cmd, pausePollMs = 1800L)
    }

    fun restoreFactoryDefaults() {
        setBanner("Bemért gyári alap visszaállítása (DEF)...", BannerKind.INFO)
        sendCmd("DEF", pausePollMs = 2200L)
        handler.postDelayed({
            if (ble.isConnected) sendCmd("AP?", pausePollMs = 1200L)
        }, 700L)
    }

    fun updateApPoint(idx: Int, value: Int) {
        if (idx in apPoints.indices) {
            apPoints[idx] = value.coerceIn(0, 240)
        }
    }

    // 1-tap guided Aperture diagnostics (replaces manual Terminal commands!)
    fun testApertureOpenZero() {
        lastTestedApLabel = "Nyitva (0)"
        apLastTestLine = "Nyitva (0) mérés fut..."
        setBanner("Nyitott rekesz próba (APU=0) — nézd a lamellákat és az EV/NET értéket!", BannerKind.INFO)
        sendCmd("APU=0", pausePollMs = 4500L)
    }

    fun testApertureClosedOff() {
        lastTestedApLabel = "Zárva (OFF)"
        apLastTestLine = "Zárva (OFF) mérés fut..."
        setBanner("Teljes zárás próba (APU=OFF)...", BannerKind.INFO)
        sendCmd("APU=OFF", pausePollMs = 4500L)
    }

    fun testApPoint(idx: Int) {
        if (idx !in apPoints.indices) return
        val valInt = apPoints[idx]
        val us = valInt * 250
        val fLbl = apStopFLabel(idx)
        lastTestedApLabel = "$fLbl ($valInt)"
        apLastTestLine = "$fLbl (érték: $valInt) próba fut..."
        setBanner("$fLbl (érték: $valInt) próba fut — felhúzott zár kell!", BannerKind.INFO)
        sendCmd("APU=$us", pausePollMs = 4500L)
    }

    fun saveApCurve() {
        if (!ble.isConnected) {
            setBanner("Nincs Bluetooth kapcsolat — nem lehet menteni!", BannerKind.ERR)
            onToast("Nincs Bluetooth kapcsolat!")
            return
        }
        cancelBatch()
        apSaving = true
        val count = picApCount.coerceIn(7, 8)
        for (i in 0 until count) {
            batchQueue.addLast("AP$i=${apPoints[i]}")
        }
        batchQueue.addLast("SAVE")
        batchQueue.addLast("AP?")
        setBanner("Rekeszgörbe mentése EEPROM-ba (AP0..AP${count - 1} + SAVE)...", BannerKind.INFO)
        pumpBatchQueue()
    }

    private fun cancelBatch() {
        handler.removeCallbacks(batchFallbackRunnable)
        batchQueue.clear()
        batchWaitingAck = false
        apSaving = false
    }

    private fun pumpBatchQueue() {
        if (batchWaitingAck) return
        val next = batchQueue.pollFirst()
        if (next == null) {
            apSaving = false
            return
        }
        batchWaitingAck = true
        sendCmdNow(next, pausePollMs = 2000L)
        handler.removeCallbacks(batchFallbackRunnable)
        handler.postDelayed(batchFallbackRunnable, 450L)
    }

    private fun onBatchAckReceived() {
        if (!batchWaitingAck) return
        handler.removeCallbacks(batchFallbackRunnable)
        batchWaitingAck = false
        handler.postDelayed({ pumpBatchQueue() }, 60L)
    }

    // --- Integrated White-Paper Automatic Aperture Calibration Wizard ---
    fun startApWizard() {
        if (!ble.isConnected) {
            setBanner("Nincs aktív Bluetooth kapcsolat — csatlakozz előbb a kamerához!", BannerKind.ERR)
            onToast("Nincs Bluetooth kapcsolat!")
            return
        }
        apTestSamples.clear()
        apRawSamples.clear()
        apWizSampleCount = 0
        apWizSummary = ""
        apWizError = null
        apWizRefEv = null
        apWizClosedEv = null
        apWizMaxClosedEv = null
        apWizStep = 0
        apWizBusy = false
        apWizDone = false
        apWizActive = true
        setBanner("Kalibrátor elindítva — 1/${apWizDelaysUs.size}: húzd fel a zárat és nyomd meg a Mérés gombot!", BannerKind.INFO)
    }

    fun apWizStepTitle(step: Int = apWizStep): String {
        val dly = apWizDelaysUs.getOrElse(step) { -1 }
        return when {
            dly == 0 -> "0 (Nyitott referencia)"
            dly < 0 -> "OFF (Teljes zárás)"
            else -> "Lépés ${dly / 250} (érték)"
        }
    }

    fun measureApWizardStep() {
        if (!apWizActive || apWizBusy) return
        if (!ble.isConnected) {
            setBanner("Nincs Bluetooth kapcsolat!", BannerKind.ERR)
            return
        }
        val dly = apWizDelaysUs.getOrElse(apWizStep) { -1 }
        apWizBusy = true
        val cmd = if (dly < 0) "APU=OFF" else "APU=$dly"
        val lbl = apWizStepTitle(apWizStep)
        lastTestedApLabel = lbl
        apLastTestLine = "Mérés fut: $lbl..."
        setBanner("Mérés ${apWizStep + 1}/${apWizDelaysUs.size} ($lbl)...", BannerKind.INFO)
        sendCmd(cmd, pausePollMs = 5000L)
    }

    fun skipApWizardStep() {
        if (!apWizActive) return
        apWizBusy = false
        if (apWizStep + 1 < apWizDelaysUs.size) {
            apWizStep++
            setBanner("Kihagyva — következik: ${apWizStep + 1}/${apWizDelaysUs.size} (${apWizStepTitle()})", BannerKind.INFO)
        } else {
            finishApWizard()
        }
    }

    fun prevApWizardStep() {
        if (!apWizActive) return
        apWizBusy = false
        if (apWizStep > 0) {
            apWizStep--
            setBanner("Visszalépve: ${apWizStep + 1}/${apWizDelaysUs.size} (${apWizStepTitle()})", BannerKind.INFO)
        }
    }

    fun cancelApWizard() {
        apWizActive = false
        apWizBusy = false
        setBanner("Automata kalibrátor leállítva.", BannerKind.INFO)
    }

    fun finishApWizard() {
        apWizActive = false
        apWizBusy = false
        if (apTestSamples.size >= 3) {
            computeApFromTestSamples()
        } else {
            apWizError = "Túl kevés mért pont (${apTestSamples.size}/3) a görbeszámításhoz."
            setBanner(apWizError!!, BannerKind.WARN)
        }
    }

    private fun refreshApWizSummary() {
        apWizSampleCount = apTestSamples.size
        val lines = mutableListOf<String>()
        for ((key, smp) in apRawSamples.entries.sortedBy { it.key }) {
            val tag = if (key < 0) "OFF" else "${key / 250}"
            val devTxt = smp.devTenths?.let { String.format(Locale.US, "%+.1f FÉ", it / 10.0) } ?: "---"
            val evTxt = smp.ev?.toString() ?: "-"
            lines.add("$tag: EV=$evTxt (${smp.range} NET=${smp.net}) $devTxt")
        }
        apWizSummary = lines.joinToString("\n")
    }

    fun computeApFromTestSamples() {
        if (apTestSamples.size < 3) {
            apWizError = "Legalább 3 mért pont kell — indítsd el a Fehér papíros kalibrátort!"
            setBanner(apWizError!!, BannerKind.WARN)
            return
        }
        val sorted = apTestSamples.entries.sortedBy { it.key }
        // Build monotonic non-decreasing darkening envelope (ignoring positive light glitches!)
        val mono = mutableListOf<Pair<Int, Double>>()
        var runMax = 0.0
        for ((us, dropEv) in sorted) {
            if (dropEv > runMax) runMax = dropEv
            mono.add(us to runMax)
        }

        val refEv = apWizRefEv
        val closedDrop = apWizMaxClosedEv ?: runMax
        val maxSpan = maxOf(runMax, closedDrop)

        // STRICT SANITY CHECK: NEVER overwrite a working EEPROM curve with flat/dark garbage!
        if ((refEv != null && refEv < 75) || maxSpan < 2.5) {
            val refStr = refEv?.toString() ?: "?"
            val clsStr = apWizClosedEv?.toString() ?: "?"
            val msg = "Hibás mérés — a régi görbe MEGMARADT! " +
                "Nyitva EV=$refStr, Zárva EV=$clsStr (max sötétedés csak ${String.format(Locale.US, "%.1f", maxSpan)} FÉ). " +
                "Ellenőrizd: 1) az objektív gyűrűje f/16 vagy f/22-n áll-e? 2) nyitva van a hátlap és erős, állandó lámpa világít a fehér papírra?"
            apWizError = msg
            apWizDone = false
            apFitInfo = msg
            setBanner("Hibás mérés (csak ${String.format(Locale.US, "%.1f", maxSpan)} FÉ különbség) — régi görbe megmaradt!", BannerKind.ERR)
            return
        }

        apWizError = null
        var prevSteps = 0
        for (stop in 0..7) {
            val targetEv = stop.toDouble()
            val hiIdx = mono.indexOfFirst { it.second >= targetEv }
            val delayUs = when {
                stop == 0 -> 1000.0
                hiIdx < 0 -> 60000.0
                hiIdx == 0 -> mono.first().first.toDouble()
                else -> {
                    val (u0, e0) = mono[hiIdx - 1]
                    val (u1, e1) = mono[hiIdx]
                    val span = (e1 - e0).coerceAtLeast(0.05)
                    val frac = ((targetEv - e0) / span).coerceIn(0.0, 1.0)
                    u0 + frac * (u1 - u0)
                }
            }
            var steps = (delayUs / 250.0).roundToInt().coerceIn(0, 240)
            if (stop > 0 && steps < prevSteps) steps = prevSteps
            apPoints[stop] = steps
            prevSteps = steps
        }
        apWizDone = true
        val spanStr = String.format(Locale.US, "-%.1f FÉ", maxSpan)
        apFitInfo = "Görbe kiszámolva ${sorted.size} pontból (átfogás: $spanStr) — nyomd meg a Mentés EEPROM-ba gombot!"
        setBanner("Görbe kész ($spanStr átfogás) — nyomd meg a Mentés EEPROM-ba gombot!", BannerKind.OK)
    }

    fun startTestBlock(cmd: String) {
        if (cmd == "TEST APERTURE") apTestSamples.clear()
        testActive = true
        setBanner("Teszt blokk indítva: $cmd", BannerKind.INFO)
        sendCmd(cmd, pausePollMs = 2000L)
    }

    // --- Command TX & RX ---
    private fun buildPayload(cmd: String): ByteArray {
        val eol = when (eolIdx) {
            0 -> "\r\n"; 1 -> "\n"; 2 -> "\r"; else -> ""
        }
        return (cmd + eol).toByteArray(Charsets.US_ASCII)
    }

    fun sendCmdSilent(cmd: String) {
        val payload = buildPayload(cmd)
        if (ble.send(payload)) {
            txTotalBytes += payload.size
        }
    }

    fun sendCmd(cmd: String, pausePollMs: Long = 1500L) {
        if (!ble.isConnected) {
            setBanner("Nincs aktív Bluetooth kapcsolat! Nyisd meg a Bluetooth menüt.", BannerKind.ERR)
            onToast("Nincs Bluetooth kapcsolat!")
            return
        }
        if (cmd != "Q" && awaitingQ && (System.currentTimeMillis() - lastQSentMs) < 1350L) {
            pendingUserCmd = cmd to pausePollMs
            pausePollUntilMs = System.currentTimeMillis() + pausePollMs
            return
        }
        sendCmdNow(cmd, pausePollMs)
    }

    private fun sendCmdNow(cmd: String, pausePollMs: Long) {
        pausePollUntilMs = System.currentTimeMillis() + pausePollMs
        if (cmd != "Q") lastSentUserCmd = cmd
        val payload = buildPayload(cmd)
        if (ble.send(payload)) {
            txTotalBytes += payload.size
            appendTerm("TX", if (termHex) toHex(payload) else cmd)
        } else {
            setBanner("BLE küldési hiba — ellenőrizd a Bluetooth kapcsolatot!", BannerKind.ERR)
            onToast("BLE küldési hiba!")
        }
    }

    private fun handleRx(bytes: ByteArray) {
        rxTotalBytes += bytes.size
        if (termHex) appendTerm("RX", toHex(bytes))
        val chunk = String(bytes, Charsets.US_ASCII)
        for (ch in chunk) {
            if (ch == '\r' || ch == '\n') {
                if (rxLineBuf.isNotEmpty()) {
                    val line = rxLineBuf.toString().trim()
                    rxLineBuf.setLength(0)
                    val quietQ = line.startsWith("Q:") && !(inServiceMode && serviceSection == ServiceSection.TERMINAL)
                    if (!termHex && !quietQ) appendTerm("RX", line)
                    parseLine(line)
                }
            } else {
                rxLineBuf.append(ch)
            }
        }
    }

    private fun parseLine(line: String) {
        if (line.startsWith("LEICA_R4_")) {
            fwVersion = line.removePrefix("LEICA_R4_")
            setBanner("Kamera elindult: $fwVersion", BannerKind.OK)
            return
        }
        if (line == "PONG" && pingSentMs > 0L) {
            val rtt = System.currentTimeMillis() - pingSentMs
            pingResult = "OK ($rtt ms)"
            setBanner("PING sikeres: $rtt ms (kétirányú kapcsolat hibátlan).", BannerKind.OK)
            return
        }
        if (line == "ERR:CMD") {
            cancelBatch()
            apWizBusy = false
            val hint = if (lastSentUserCmd.startsWith("AP7") || lastSentUserCmd.startsWith("MAN=")) {
                "Parancs elutasítva ($lastSentUserCmd) — ellenőrizd, hogy a PIC-en V2.17 fut-e!"
            } else {
                "Parancs hiba (ERR:CMD) ennél: $lastSentUserCmd"
            }
            setBanner(hint, BannerKind.ERR)
            apLastTestLine = "Hiba: $hint"
            onToast(hint)
            return
        }
        if (line == "ERR:SYNC" || line == "EVT:SYNC_ERR") {
            pausePollUntilMs = System.currentTimeMillis() + 300L
            pendingManShot = null
            apWizBusy = false
            setBanner("A zár nincs felhúzva! Húzd fel a felhúzókart és próbáld újra.", BannerKind.ERR)
            apLastTestLine = "Hiba: a zár nincs felhúzva (ERR:SYNC)!"
            onToast("A zár nincs felhúzva! (SYNC)")
            return
        }
        if (line == "OK:MAN") {
            pausePollUntilMs = System.currentTimeMillis() + 300L
            val shot = pendingManShot
            pendingManShot = null
            shotFlashPulse++
            setBanner("Manuális expozíció sikeres ($lastSentUserCmd).", BannerKind.OK)
            if (lastSentUserCmd == "MAN=160,0") {
                apLastTestLine = "MAN 1/125s + 0 FÉ (nyitva): OK!"
            }
            if (shot != null && autoLogShots) {
                addFrame("MAN", shot.fLabel, shot.tLabel, shot.ev, shot.iso, "Mobil")
            } else {
                onToast("Manuális expozíció kész!")
            }
            return
        }
        if (line == "OK:SAVE") {
            setBanner("Beállítások elmentve a PIC EEPROM-ba!", BannerKind.OK)
            onBatchAckReceived()
            return
        }
        if (line == "OK:DEF") {
            setBanner("Bemért gyári alap visszaállítva és elmentve EEPROM-ba!", BannerKind.OK)
            return
        }
        if (line == "OK:SET") {
            setBanner("Kalibráció alkalmazva és mentve EEPROM-ba!", BannerKind.OK)
            return
        }
        if (line.startsWith("OK:AP") && !line.startsWith("OK:APU=")) {
            onBatchAckReceived()
            return
        }
        if (line.startsWith("OK:SHU=") || line.startsWith("OK:SHM=")) {
            setBanner("Záridő teszt sikeres: ${line.removePrefix("OK:")}", BannerKind.OK)
            pausePollUntilMs = System.currentTimeMillis() + 300L
            return
        }
        if (line.startsWith("OK:APU=")) {
            parseApuResult(line.removePrefix("OK:APU="))
            pausePollUntilMs = System.currentTimeMillis() + 300L
            return
        }
        if (line.startsWith("Q:")) {
            awaitingQ = false
            lastQReplyMs = System.currentTimeMillis()
            parseQueryOrDisp(line.removePrefix("Q:"), isShotEvent = false)
            pendingUserCmd?.let { (uCmd, uPause) ->
                pendingUserCmd = null
                handler.postDelayed({ sendCmdNow(uCmd, uPause) }, 30L)
            }
            return
        }
        if (line.startsWith("EVT:SHOT ")) {
            pausePollUntilMs = System.currentTimeMillis() + 300L
            parseQueryOrDisp(line.removePrefix("EVT:SHOT "), isShotEvent = true)
            return
        }
        if (line.startsWith("DISP:")) {
            parseQueryOrDisp(line.removePrefix("DISP:"), isShotEvent = false)
            return
        }
        if (line.startsWith("CSV:")) { parseCsvFallback(line.removePrefix("CSV:")); return }
        if (line.startsWith("CAL:")) { parseCalLine(line); return }
        if (line.startsWith("AP:")) {
            parseApLine(line.removePrefix("AP:"))
            onBatchAckReceived()
            return
        }
        if (line.startsWith("AS:")) { parseAsLine(line.removePrefix("AS:")); return }
        if (line.startsWith("OTF_PRE:")) { otfPre = line.removePrefix("OTF_PRE:"); return }
        if (line.startsWith("OTF_TIM:")) { otfTim = line.removePrefix("OTF_TIM:"); return }
        if (line.startsWith("OTF_FLM:")) {
            otfFlm = line.removePrefix("OTF_FLM:")
            setBanner("OTF mérés kész.", BannerKind.OK)
            pausePollUntilMs = System.currentTimeMillis() + 300L
            return
        }
        if (line.startsWith("DIAG:")) {
            diagLine = line.removePrefix("DIAG:")
            setBanner("6-sávos fényszenzor DIAG kész.", BannerKind.OK)
            pausePollUntilMs = System.currentTimeMillis() + 300L
            return
        }
        if (line.startsWith("ASK:") || line.startsWith("T:") || line.startsWith("=== TEST_")) {
            testPrompt = line
            if (line.contains("TEST_START")) testActive = true
            if (line.contains("TEST_END") || line.contains("TEST_ABORT")) {
                testActive = false
                setBanner("Teszt mód befejezve.", BannerKind.OK)
            }
            captureApertureTestSample(line)
            return
        }
        if (line.startsWith("OK:ZERO")) {
            calRawLine = line
            setBanner("Sötétpadló (ZERO) bemérve és mentve: ${line.removePrefix("OK:")}", BannerKind.OK)
            pausePollUntilMs = System.currentTimeMillis() + 300L
            onToast("Sötétpadló (ZERO) mentve!")
        }
    }

    private fun parseApuResult(body: String) {
        // Format: 00000,SYNC=65535,R3,RAW=0611,NET=0607,EV=145,DEV=+000  OR  OFF,SYNC=...
        apWizBusy = false
        val parts = body.split(",")
        val dlyRaw = parts.firstOrNull() ?: "-"
        val dlyUs = if (dlyRaw == "OFF") null else dlyRaw.toIntOrNull()
        val label = lastTestedApLabel ?: when {
            dlyRaw == "OFF" -> "Zárva (OFF)"
            dlyUs == 0 -> "Nyitva (0)"
            dlyUs != null -> "Érték ${dlyUs / 250}"
            else -> dlyRaw
        }
        lastTestedApLabel = null

        var rangeTxt = "-"
        val kv = LinkedHashMap<String, String>()
        parts.drop(1).forEach { tok ->
            val eq = tok.indexOf('=')
            if (eq > 0) kv[tok.substring(0, eq)] = tok.substring(eq + 1)
            else if (tok.startsWith("R") && tok.length == 2) rangeTxt = tok
        }
        val devRaw = kv["DEV"] ?: "---"
        val devTenths = devRaw.toIntOrNull()
        val evInt = kv["EV"]?.toIntOrNull()
        val rawStr = kv["RAW"] ?: "-"
        val netStr = kv["NET"] ?: "-"
        val devHuman = devTenths?.let { d10 ->
            String.format(Locale.US, "%+.1f FÉ", d10 / 10.0)
        } ?: "nincs Ref (nyomd meg a Nyitva (0) gombot!)"

        if (dlyUs == 0) {
            apRefReady = true
            apWizRefEv = evInt
        } else if (dlyRaw == "OFF") {
            apWizClosedEv = evInt
        }

        // SIGNED darkening only: DEV <= 0 means darker (aperture closed). Positive jump is ignored!
        val sampleKey = dlyUs ?: Int.MAX_VALUE
        apRawSamples[sampleKey] = ApSample(dlyUs, evInt, devTenths, rangeTxt, rawStr, netStr)
        if (devTenths != null) {
            val dropEv = (-devTenths / 10.0).coerceAtLeast(0.0)
            if (dlyUs != null) {
                apTestSamples[dlyUs] = dropEv
            } else if (dlyRaw == "OFF") {
                apWizMaxClosedEv = dropEv
            }
        }
        refreshApWizSummary()

        val evStr = evInt?.toString() ?: "-"
        apLastTestLine = "$label  •  Eltérés: $devHuman\nSzenzor: EV=$evStr · $rangeTxt · RAW=$rawStr · NET=$netStr"

        if (apWizActive) {
            if (dlyUs == 0 && evInt != null && evInt < 75) {
                setBanner(
                    "FIGYELEM: túl kevés fény a fehér papíron (EV=$evInt, NET=$netStr)! Tégy erősebb lámpát, majd nyomd meg az Előző gombot!",
                    BannerKind.WARN
                )
                return
            }
            if (apWizStep + 1 < apWizDelaysUs.size) {
                apWizStep++
                setBanner(
                    "OK ($label → $devHuman, EV=$evStr). Húzd fel a zárat a(z) ${apWizStep + 1}/${apWizDelaysUs.size}. méréshez!",
                    BannerKind.OK
                )
            } else {
                finishApWizard()
            }
        } else {
            setBanner("Próba kész — $label → $devHuman (EV=$evStr, $rangeTxt NET=$netStr)", BannerKind.OK)
        }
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

        camMode = mod
        camEvStr = ev
        camEvVal = ev.toDoubleOrNull()
        camIsoStr = iso
        camIsoVal = iso.toIntOrNull()
        camFStr = fRaw
        camFVal = fRaw.substringBefore("(").toDoubleOrNull()
        camTStr = tClean
        camSetStr = setT
        camM3Str = m3
        camSafetyShift = safety
        camZev = zev ?: shutterStrToApproxZev(tClean)
        camSetZev = setT?.let { shutterStrToApproxZev(it) }

        if (rBand != null || raw != null) {
            val rTxt = when (rBand) {
                0 -> "R0 (1ms)"; 1 -> "R1 (4ms)"; 2 -> "R2 (16ms)"
                3 -> "R3 (64ms)"; 4 -> "R4 (256ms)"; 5 -> "R5 (1024ms)"
                else -> "-"
            }
            rawTelemetryText = "Mód: $mod  |  EV100: $ev  |  Sáv: $rTxt\nRAW=${raw ?: "-"}  NET=${net ?: "-"}  |  ZEV=${zev ?: "-"}  SD=${sd ?: "-"}"
        }

        if (isShotEvent) {
            shotFlashPulse++
            if (autoLogShots) {
                val actualT = if (mod == "M" && !setT.isNullOrEmpty()) setT else tClean
                addFrame(mod, fRaw, actualT, ev, iso, "")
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
        rawTelemetryText = "CSV $rTxt | RAW=${c["RAW"] ?: "-"} NET=${c["NET"] ?: "-"}\nZEV=${c["ZEV"] ?: "-"} | D0=${c["D0"] ?: "-"} D4=${c["D4"] ?: "-"} C=${c["C"] ?: "-"}"
    }

    private fun parseCalLine(line: String) {
        calRawLine = line
        calSynced = true
        line.removePrefix("CAL:").split(",").forEach { kv ->
            val p = kv.split("=")
            if (p.size == 2) {
                val v = p[1].trimStart('0').ifEmpty { "0" }.toIntOrNull() ?: return@forEach
                when (p[0]) {
                    "I" -> calI = v
                    "R" -> calR = v
                    "F" -> calF = v
                    "O" -> calO = v
                    "T" -> calT = v
                    "C" -> calC = v
                    "Z" -> calZ = v
                    "D" -> calD = v
                    "S" -> calS = v
                    "M" -> calM = v
                    "L" -> calL = v
                }
            }
        }
        setBanner("EEPROM kiolvasva (C=$calC, S=$calS, D0=$calZ, D4=$calD, M=$calM, L=$calL).", BannerKind.OK)
    }

    private fun parseApLine(body: String) {
        var count = 0
        body.split(",").forEach { kv ->
            val p = kv.split("=")
            if (p.size == 2) {
                val idx = p[0].toIntOrNull()
                val v = p[1].trimStart('0').ifEmpty { "0" }.toIntOrNull()
                if (idx != null && v != null && idx in apPoints.indices) {
                    apPoints[idx] = v.coerceIn(0, 240)
                    count++
                }
            }
        }
        if (count in 7..8) picApCount = count
        apSynced = true
        val msg = if (count < 8) {
            "Rekeszgörbe kiolvasva ($count pont — régi PIC FW; frissítsd V2.17-re 8 ponthoz)."
        } else {
            "Rekeszgörbe kiolvasva a PIC EEPROM-ból (AP0..AP7)."
        }
        setBanner(msg, if (count < 8) BannerKind.WARN else BannerKind.OK)
    }

    private fun captureApertureTestSample(line: String) {
        if (!line.startsWith("T:APU=")) return
        val apuStr = line.substringAfter("T:APU=").substringBefore(",")
        val dlyUs = apuStr.toIntOrNull() ?: return
        val devTenths = line.substringAfter("DEV=", "").trim().toIntOrNull() ?: return
        apTestSamples[dlyUs] = (-devTenths / 10.0).coerceAtLeast(0.0)
        refreshApWizSummary()
        apFitInfo = "Rekesz OTF pontok gyűjtve: ${apTestSamples.size} db"
    }

    private fun parseAsLine(body: String) {
        if (body.startsWith("NO_BUS")) {
            asStatus = "NO_BUS"
            asKelvin = "---- K"; asKelvinVal = null; asNirStr = "--.-%"
            asFilterHint = "I2C vonal alacsony (ellenőrizd a pull-upot)"
            asHasData = false; asChannels = IntArray(10)
            return
        }
        if (body.startsWith("NONE") || body.startsWith("ERR")) {
            asStatus = body
            asKelvin = "---- K"; asKelvinVal = null; asNirStr = "--.-%"
            asFilterHint = "AS7341 nem érzékelhető ($body)"
            asHasData = false; asChannels = IntArray(10)
            return
        }
        val map = LinkedHashMap<String, Int>()
        body.split(",").forEach { kv ->
            val p = kv.split("=")
            if (p.size == 2) p[1].toIntOrNull()?.let { map[p[0]] = it }
        }
        val keys = arrayOf("F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "CLR", "NIR")
        val arr = IntArray(10) { idx -> map[keys[idx]] ?: 0 }
        asChannels = arr
        asHasData = true

        val id = map["ID"] ?: 0
        val g = map["G"] ?: 0
        val clr = arr[8]
        val nir = arr[9]
        val sat = if ((arr.maxOrNull() ?: 0) >= 29500) " TELÍTÉS!" else ""
        asStatus = "ID=$id · G=$g$sat"
        val nirPct = if (clr > 0) (nir * 100.0 / clr) else 0.0
        asNirStr = String.format(Locale.US, "%.1f%%", nirPct)

        val xVal = 0.05 * arr[0] + 0.30 * arr[1] + 0.15 * arr[2] + 0.10 * arr[3] + 0.45 * arr[4] + 0.95 * arr[5] + 0.85 * arr[6] + 0.35 * arr[7]
        val yVal = 0.01 * arr[0] + 0.05 * arr[1] + 0.18 * arr[2] + 0.65 * arr[3] + 0.98 * arr[4] + 0.72 * arr[5] + 0.32 * arr[6] + 0.08 * arr[7]
        val zVal = 0.45 * arr[0] + 1.55 * arr[1] + 0.95 * arr[2] + 0.15 * arr[3] + 0.02 * arr[4]
        val sumXyz = xVal + yVal + zVal
        if (sumXyz > 10.0) {
            val xc = xVal / sumXyz
            val yc = yVal / sumXyz
            val n = (xc - 0.3320) / (0.1858 - yc)
            val cct = (449.0 * n.pow(3) + 3525.0 * n.pow(2) + 6823.3 * n + 5520.33).roundToInt().coerceIn(1800, 12000)
            asKelvinVal = cct
            asKelvin = "$cct K"
            asFilterHint = when {
                cct < 3500 -> "Meleg izzófény · Daylight filmhez: 80A kék"
                cct < 4400 -> "Meleg belső fény · Daylight filmhez: 80B / 82C"
                cct < 6200 -> "Semleges nappali fény · Szűrő nem szükséges"
                else -> "Hűvös árnyék / borult · Színes filmhez: 81A / 81B"
            }
        } else {
            asKelvinVal = null
            asKelvin = "---- K"
            asFilterHint = "Kevés fény — növeld a Gain-t (pl. G=10)"
        }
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
        return (90.0 - 10.0 * (ln(sec) / ln(2.0))).roundToInt().coerceIn(40, 220)
    }

    fun appendTerm(tag: String, msg: String) {
        val ts = timeFmt.format(Date())
        termLines.add(TermLine(++termSeq, ts, tag, msg))
        if (termLines.size > 300) {
            termLines.removeRange(0, 80)
        }
    }

    fun clearTerm() = termLines.clear()
    fun fullTermText(): String = termLines.joinToString("\n") { "[${it.ts}] ${it.tag}: ${it.text}" }
    private fun toHex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }

    fun release() {
        stopTimer()
        cancelBatch()
        handler.removeCallbacks(pollRunnable)
        ble.release()
    }
}
