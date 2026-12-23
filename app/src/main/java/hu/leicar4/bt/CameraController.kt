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
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

enum class DailyTab { VIEWFINDER, ROLL, COLOR }
enum class ServiceSection { HUB, CAL, AP_CURVE, OTF_DIAG, TEST_MODE, BLUETOOTH, TERMINAL }

data class ShutterStop(val label: String, val zev: Int, val sec: Double)
data class ApertureStop(val label: String, val sdTenths: Int?, val fNum: Double?)
data class PendingManShot(val fLabel: String, val tLabel: String, val ev: String, val iso: String)
data class TermLine(val id: Long, val ts: String, val tag: String, val text: String)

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

    // Connection & BLE state
    var connText by mutableStateOf("Nincs csatlakozva")
    var isConnected by mutableStateOf(false)
    var isBleReady by mutableStateOf(false)
    var isScanning by mutableStateOf(false)
    var fwVersion by mutableStateOf("v5.1")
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

    // Service: Calibration
    var calRawLine by mutableStateOf("CAL: (nyomd meg a CAL? gombot)")
    var calC by mutableIntStateOf(83)
    var calS by mutableIntStateOf(72)
    var calO by mutableIntStateOf(10)
    var calZ by mutableIntStateOf(3)
    var calD by mutableIntStateOf(4)
    var calT by mutableIntStateOf(50)
    var calI by mutableIntStateOf(50)
    var calR by mutableIntStateOf(50)
    var calF by mutableIntStateOf(50)

    // Service: AP Curve (8 points: AP0..AP7 = 0..-7 EV in 250 us steps)
    val apPoints = mutableStateListOf(4, 36, 70, 128, 161, 196, 231, 240)
    var apFitInfo by mutableStateOf("Nyomd meg a Teszt gombot egy pontnál, vagy futtasd a TEST APERTURE-t!")
    var apLastTestLine by mutableStateOf("Utolsó APU mérés: -")
    private val apTestSamples = LinkedHashMap<Int, Double>()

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

    // Internal polling & RX state
    private var isResumed = false
    private var awaitingQ = false
    private var lastQSentMs = 0L
    private var lastQReplyMs = 0L
    private var pausePollUntilMs = 0L
    private var pendingUserCmd: Pair<String, Long>? = null
    private var pingSentMs = 0L
    private val rxLineBuf = StringBuilder()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val frameTsFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    lateinit var ble: BleManager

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
            if (isResumed && (onViewfinder || onCalRaw) && autoPoll &&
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
                // Only send first Q after CCCD Notify write succeeded!
                handler.postDelayed({
                    if (ble.isReady) sendCmdSilent("Q")
                }, 150L)
            },
            onRxBytes = { bytes -> handleRx(bytes) },
            onSysLog = { msg -> appendTerm("SYS", msg) }
        )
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
        ble.connectBle(item.device)
    }

    fun connectDirectMac() {
        val mac = directMac.trim()
        onRequestPerms {
            if (ble.connectByMac(mac)) saveMac(mac)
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
        if (!ble.isConnected || !ble.isReady) {
            onToast("Nincs aktív BLE kapcsolat a kamerával!")
            return
        }
        if (!phoneManualMode) {
            sendCmd("SHOT", pausePollMs = 3500L)
            return
        }
        val st = shutterStops[manShutterIdx.coerceIn(0, shutterStops.lastIndex)]
        val ap = apertureStops.getOrNull(manApertureIdx) ?: ApertureStop("Gyűrű", null, null)
        val sdArg = ap.sdTenths?.toString() ?: "OFF"
        val fLog = ap.fNum?.let { formatFNumber(it) } ?: camFStr
        pendingManShot = PendingManShot(fLog, st.label, camEvStr, camIsoStr)
        // Pause Q polling for the entire exposure duration + 3.5s safety margin!
        val waitMs = (st.sec * 1000.0).toLong().coerceAtLeast(1500L) + 3500L
        sendCmd("MAN=${st.zev},$sdArg", pausePollMs = waitMs)
    }

    // --- Service Actions ---
    fun sendPing() {
        pingSentMs = System.currentTimeMillis()
        pingResult = "PING..."
        sendCmd("PING", pausePollMs = 1000L)
    }

    fun measureAs7341(gain: Int) {
        asGainIdx = gain.coerceIn(0, 10)
        asStatus = "Mérés (G=$asGainIdx)..."
        sendCmd("AS $asGainIdx", pausePollMs = 1500L)
    }

    fun stepCalC(delta: Int) {
        calC = (calC + delta).coerceIn(0, 255)
        sendCmd("SET:C=$calC", pausePollMs = 1000L)
    }

    fun stepCalS(delta: Int) {
        calS = (calS + delta).coerceIn(0, 100)
        sendCmd("SET:S=$calS", pausePollMs = 1000L)
    }

    fun matchExternalEv(refStr: String) {
        val ref = refStr.trim().replace(",", ".").toDoubleOrNull()
        val cur = camEvVal
        if (ref == null || cur == null) {
            onToast("Adj meg EV100 értéket és mérj előbb Q-val!")
            return
        }
        val diffTenths = ((ref - cur) * 10.0).roundToInt()
        calC = (calC + diffTenths).coerceIn(0, 255)
        sendCmd("SET:C=$calC", pausePollMs = 1000L)
        onToast("Korrekció: ${if (diffTenths >= 0) "+" else ""}${diffTenths / 10.0} FÉ → C=$calC")
    }

    fun sendAllSetCal() {
        val cmd = "SET:C=$calC,S=$calS,Z=$calZ,D=$calD,I=$calI,R=$calR,F=$calF,O=$calO,T=$calT"
        sendCmd(cmd, pausePollMs = 1500L)
    }

    fun updateApPoint(idx: Int, value: Int) {
        if (idx in apPoints.indices) {
            apPoints[idx] = value.coerceIn(0, 240)
        }
    }

    fun testApPoint(idx: Int) {
        if (idx !in apPoints.indices) return
        val us = apPoints[idx] * 250
        apLastTestLine = "AP$idx teszt ($us µs) fut..."
        sendCmd("APU=$us", pausePollMs = 4500L)
    }

    fun saveApCurve() {
        val cmds = (0..7).map { "AP$it=${apPoints[it]}" } + "SAVE"
        pausePollUntilMs = System.currentTimeMillis() + 3000L
        cmds.forEachIndexed { i, c ->
            handler.postDelayed({ sendCmdNow(c, pausePollMs = 1500L) }, i * 150L)
        }
    }

    fun computeApFromTestSamples() {
        if (apTestSamples.size < 3) {
            onToast("Futtasd előbb a TEST APERTURE tesztet (min. 3 pont)!")
            return
        }
        val sorted = apTestSamples.entries.sortedBy { it.key }
        for (stop in 0..7) {
            val targetEv = stop.toDouble()
            val hiIdx = sorted.indexOfFirst { it.value >= targetEv }
            val delayUs = when {
                stop == 0 -> 1000.0
                hiIdx < 0 -> sorted.last().key.toDouble()
                hiIdx == 0 -> sorted.first().key.toDouble()
                else -> {
                    val p0 = sorted[hiIdx - 1]
                    val p1 = sorted[hiIdx]
                    val span = (p1.value - p0.value).coerceAtLeast(0.05)
                    val frac = ((targetEv - p0.value) / span).coerceIn(0.0, 1.0)
                    p0.key + frac * (p1.key - p0.key)
                }
            }
            apPoints[stop] = (delayUs / 250.0).roundToInt().coerceIn(0, 240)
        }
        apFitInfo = "Görbe kiszámolva ${sorted.size} pontból — nyomd meg a Mentés gombot!"
    }

    fun startTestBlock(cmd: String) {
        if (cmd == "TEST APERTURE") apTestSamples.clear()
        testActive = true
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
        if (cmd != "Q" && awaitingQ && (System.currentTimeMillis() - lastQSentMs) < 1350L) {
            // Wait for in-flight Q reply so PIC never drops the user command!
            pendingUserCmd = cmd to pausePollMs
            pausePollUntilMs = System.currentTimeMillis() + pausePollMs
            return
        }
        sendCmdNow(cmd, pausePollMs)
    }

    private fun sendCmdNow(cmd: String, pausePollMs: Long) {
        pausePollUntilMs = System.currentTimeMillis() + pausePollMs
        val payload = buildPayload(cmd)
        if (ble.send(payload)) {
            txTotalBytes += payload.size
            appendTerm("TX", if (termHex) toHex(payload) else cmd)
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
            return
        }
        if (line == "PONG" && pingSentMs > 0L) {
            val rtt = System.currentTimeMillis() - pingSentMs
            pingResult = "OK ($rtt ms)"
            return
        }
        if (line == "OK:MAN") {
            pausePollUntilMs = System.currentTimeMillis() + 300L
            val shot = pendingManShot
            pendingManShot = null
            shotFlashPulse++
            if (shot != null && autoLogShots) {
                addFrame("MAN", shot.fLabel, shot.tLabel, shot.ev, shot.iso, "Mobil")
            } else {
                onToast("Manuális expozíció kész!")
            }
            return
        }
        if (line == "ERR:SYNC" || line == "EVT:SYNC_ERR") {
            pausePollUntilMs = System.currentTimeMillis() + 300L
            pendingManShot = null
            onToast("A zár nincs felhúzva! (SYNC)")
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
        if (line.startsWith("OK:APU=")) {
            apLastTestLine = line.removePrefix("OK:")
            pausePollUntilMs = System.currentTimeMillis() + 300L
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
        if (line.startsWith("AP:")) { parseApLine(line.removePrefix("AP:")); return }
        if (line.startsWith("AS:")) { parseAsLine(line.removePrefix("AS:")); return }
        if (line.startsWith("OTF_PRE:")) { otfPre = line.removePrefix("OTF_PRE:"); return }
        if (line.startsWith("OTF_TIM:")) { otfTim = line.removePrefix("OTF_TIM:"); return }
        if (line.startsWith("OTF_FLM:")) {
            otfFlm = line.removePrefix("OTF_FLM:")
            pausePollUntilMs = System.currentTimeMillis() + 300L
            return
        }
        if (line.startsWith("DIAG:")) {
            diagLine = line.removePrefix("DIAG:")
            pausePollUntilMs = System.currentTimeMillis() + 300L
            return
        }
        if (line.startsWith("ASK:") || line.startsWith("T:") || line.startsWith("=== TEST_")) {
            testPrompt = line
            if (line.contains("TEST_START")) testActive = true
            if (line.contains("TEST_END") || line.contains("TEST_ABORT")) testActive = false
            captureApertureTestSample(line)
            return
        }
        if (line.startsWith("OK:ZERO")) {
            calRawLine = line
            pausePollUntilMs = System.currentTimeMillis() + 300L
            onToast("Sötétpadló (ZERO) mentve!")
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
            rawTelemetryText = "Sáv: $rTxt  |  RAW=${raw ?: "-"}  NET=${net ?: "-"}\nZEV=${zev ?: "-"}  |  SD=${sd ?: "-"}  |  M3=${m3 ?: "-"}"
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
                }
            }
        }
    }

    private fun parseApLine(body: String) {
        body.split(",").forEach { kv ->
            val p = kv.split("=")
            if (p.size == 2) {
                val idx = p[0].toIntOrNull()
                val v = p[1].trimStart('0').ifEmpty { "0" }.toIntOrNull()
                if (idx != null && v != null && idx in apPoints.indices) {
                    apPoints[idx] = v.coerceIn(0, 240)
                }
            }
        }
    }

    private fun captureApertureTestSample(line: String) {
        if (!line.startsWith("T:APU=")) return
        val apuStr = line.substringAfter("T:APU=").substringBefore(",")
        val dlyUs = apuStr.toIntOrNull() ?: return
        val devTenths = line.substringAfter("DEV=", "").trim().toIntOrNull() ?: return
        apTestSamples[dlyUs] = abs(devTenths) / 10.0
        apFitInfo = "TEST APERTURE pontok gyűjtve: ${apTestSamples.size} db"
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
        handler.removeCallbacks(pollRunnable)
        ble.release()
    }
}
