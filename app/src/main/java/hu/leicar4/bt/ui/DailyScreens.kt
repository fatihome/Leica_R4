package hu.leicar4.bt.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.leicar4.bt.CameraController
import hu.leicar4.bt.FilmFrame
import java.util.Locale
import kotlin.math.abs

// ============================================================================
// 1. KERESO (VIEWFINDER: KAMERA + TELEFONOS MANUAL) — 0 NYERS SZENZORADAT!
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ViewfinderScreen(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    var showLensSheet by remember { mutableStateOf(false) }
    var showIntervalDialog by remember { mutableStateOf(false) }
    var showAddLensDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top segmented switch: KAMERA | MANUÁL
        Surface(
            modifier = Modifier.fillMaxWidth().height(42.dp),
            shape = RoundedCornerShape(12.dp),
            color = p.bgDial,
            border = BorderStroke(1.dp, p.borderSubtle)
        ) {
            Row(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                SegmentPill(
                    label = "KAMERA",
                    selected = !ctrl.phoneManualMode,
                    onClick = { ctrl.phoneManualMode = false },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(4.dp))
                SegmentPill(
                    label = "MANUÁL",
                    selected = ctrl.phoneManualMode,
                    onClick = { ctrl.phoneManualMode = true },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Main center instrument area
        if (!ctrl.phoneManualMode) {
            CameraMeterCard(ctrl = ctrl, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
        } else {
            PhoneManualCard(ctrl = ctrl, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
        }

        // Bottom tactile camera control dock: [Timer]  (● SHUTTER)  [Lens]
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            // Left: Self-timer (tap = cycle 0/2/10s, long-press = intervalometer)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .combinedClickable(
                            onClick = { ctrl.cycleSelfTimer() },
                            onLongClick = { showIntervalDialog = true }
                        ),
                    shape = CircleShape,
                    color = if (ctrl.selfTimerSec > 0 || ctrl.timerRunning) p.leicaRed.copy(alpha = 0.22f) else p.bgSurface,
                    border = BorderStroke(1.dp, if (ctrl.selfTimerSec > 0 || ctrl.timerRunning) p.leicaRed else p.borderSubtle)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (ctrl.intervalRemaining > 1) Icons.Rounded.Timelapse else Icons.Rounded.Timer,
                            contentDescription = "Önkioldó",
                            tint = if (ctrl.selfTimerSec > 0 || ctrl.timerRunning) p.brass else p.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        ctrl.timerRunning && ctrl.intervalRemaining > 1 -> "${ctrl.intervalRemaining} db"
                        ctrl.selfTimerSec > 0 -> "${ctrl.selfTimerSec} mp"
                        else -> "Időzítő"
                    },
                    color = p.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }

            // Center: Iconic Leica Shutter Button
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RetroShutterButton(
                    isRunning = ctrl.timerRunning,
                    countdownText = if (ctrl.timerRunning) "${ctrl.countdownLeft}" else null,
                    enabled = true,
                    onClick = { ctrl.onShutterButtonPressed() }
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (ctrl.timerRunning) "STOP" else if (ctrl.phoneManualMode) "MAN EXPÓ" else "EXPONÁL",
                    color = if (ctrl.timerRunning) p.brass else p.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                )
            }

            // Right: Active Lens Picker
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .clickable { showLensSheet = true },
                    shape = CircleShape,
                    color = p.bgSurface,
                    border = BorderStroke(1.dp, p.borderSubtle)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Camera,
                            contentDescription = "Objektív",
                            tint = p.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${ctrl.activeLens().focalMm}mm",
                    color = p.brass,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }

    // Bottom sheet for quick lens switch
    if (showLensSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLensSheet = false },
            containerColor = p.bgSurface,
            contentColor = p.textPrimary
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Objektív választás", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                    TextButton(onClick = { showLensSheet = false; showAddLensDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Új optika")
                    }
                }
                Spacer(Modifier.height(6.dp))
                ctrl.lenses.forEachIndexed { idx, lens ->
                    val selected = (idx == ctrl.selectedLensIdx)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clickable {
                                ctrl.selectLens(idx)
                                showLensSheet = false
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) p.leicaRed.copy(alpha = 0.20f) else p.bgElevated,
                        border = BorderStroke(1.dp, if (selected) p.leicaRed else p.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(lens.name, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("${lens.focalMm}mm  f/${lens.maxAperture}", color = p.brass, fontSize = 13.sp)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showIntervalDialog) {
        IntervalDialog(
            initialSec = ctrl.intervalSec,
            onDismiss = { showIntervalDialog = false },
            onStart = { s, c ->
                showIntervalDialog = false
                ctrl.startInterval(s, c)
            }
        )
    }

    if (showAddLensDialog) {
        AddLensDialog(
            onDismiss = { showAddLensDialog = false },
            onAdd = { n, mm, f ->
                ctrl.addLens(n, mm, f)
                showAddLensDialog = false
            }
        )
    }
}

@Composable
private fun SegmentPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalLeicaPalette.current
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) p.leicaRed else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else p.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.0.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun CameraMeterCard(ctrl: CameraController, modifier: Modifier = Modifier) {
    val p = LocalLeicaPalette.current
    val recHint = ctrl.store.reciprocityHint(ctrl.camTStr)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(p.bgSurface, p.bgDial)))
            .border(1.2.dp, p.borderBrass, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar inside viewfinder: Mode badge + Safety shift + Manual Q refresh icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = p.leicaRed.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, p.leicaRed)
                ) {
                    Text(
                        text = ctrl.camMode,
                        color = p.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }

                if (ctrl.camSafetyShift) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = p.brass.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, p.brass)
                    ) {
                        Text(
                            text = "SHIFT *",
                            color = p.brass,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                Text(
                    text = "EV ${ctrl.camEvStr}",
                    color = p.brass,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )

                Spacer(Modifier.width(6.dp))

                IconButton(
                    onClick = { ctrl.sendCmd("Q", pausePollMs = 600L) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Mérés frissítése",
                        tint = p.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Hero Shutter Speed + Leica LED scale
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = ctrl.camTStr,
                    color = p.ledRed,
                    fontSize = 54.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )

                if (ctrl.camMode == "M" && ctrl.camSetStr != null) {
                    Text(
                        text = "Tárcsa: ${ctrl.camSetStr}",
                        color = p.brass,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else if (ctrl.camM3Str != null) {
                    Text(
                        text = "M3 rekesz: ${ctrl.camM3Str}",
                        color = p.textSecondary,
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(12.dp))
                RetroShutterScale(meteredZev = ctrl.camZev, manualSetZev = ctrl.camSetZev)

                if (recHint != null) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = p.brass.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, p.brass.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = recHint,
                            color = p.brass,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Clean 3-column readout + active roll footer
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = p.borderSubtle, thickness = 1.dp)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    CleanMetric(label = "BLENDE", value = "f/${ctrl.camFStr}")
                    CleanMetric(label = "ISO", value = ctrl.camIsoStr)
                    CleanMetric(
                        label = "MÉRÉS",
                        value = if (ctrl.camMode == "A-S" || ctrl.camMode == "M") "Spot" else "Integráló",
                        valueColor = p.brass
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "${ctrl.activeLens().name}  •  ${ctrl.rollName} (${ctrl.frames.size}/${ctrl.rollCapacity})",
                    color = p.textMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun CleanMetric(label: String, value: String, valueColor: Color? = null) {
    val p = LocalLeicaPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = p.textMuted, fontSize = 10.sp, letterSpacing = 1.0.sp)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = valueColor ?: p.textPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun PhoneManualCard(ctrl: CameraController, modifier: Modifier = Modifier) {
    val p = LocalLeicaPalette.current
    val diffEv = ctrl.manualDiffEv()
    val st = ctrl.shutterStops[ctrl.manShutterIdx.coerceIn(0, ctrl.shutterStops.lastIndex)]
    val ap = ctrl.apertureStops.getOrNull(ctrl.manApertureIdx)
    val recHint = ctrl.store.reciprocityHint(st.label)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // EV Balance Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = p.bgSurface,
            border = BorderStroke(1.2.dp, p.borderBrass)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "EV ${ctrl.camEvStr}  •  ISO ${ctrl.camIsoStr}",
                        color = p.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    FilledTonalButton(
                        onClick = { ctrl.matchManualShutterToLight() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = p.emerald.copy(alpha = 0.22f),
                            contentColor = p.emerald
                        )
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Fényhez", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(Modifier.height(8.dp))
                RetroEvBalance(diffEv = diffEv)
                Spacer(Modifier.height(6.dp))

                val diffText = when {
                    diffEv == null -> "Élő fénymérésre vár..."
                    abs(diffEv) <= 0.25 -> String.format(Locale.US, "%+.1f FÉ  •  HELYES EXPO", diffEv)
                    diffEv > 0.25 -> String.format(Locale.US, "%+.1f FÉ  •  TÚLEXPONÁLT", diffEv)
                    else -> String.format(Locale.US, "%+.1f FÉ  •  ALULEXPONÁLT", diffEv)
                }
                val diffColor = when {
                    diffEv == null -> p.textMuted
                    abs(diffEv) <= 0.25 -> p.emerald
                    abs(diffEv) <= 0.8 -> p.brass
                    else -> p.ledRed
                }
                Text(
                    text = diffText,
                    color = diffColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                    style = TextStyle(fontFeatureSettings = "tnum")
                )

                if (recHint != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = recHint,
                        color = p.brass,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Tactile Shutter Dial
        RetroDialStrip(
            title = "ZÁRIDŐ TÁRCSA  (húzd vagy koppints)",
            items = ctrl.shutterStops.map { it.label },
            selectedIndex = ctrl.manShutterIdx,
            onSelect = { ctrl.manShutterIdx = it },
            accentColor = p.ledRed
        )

        // Tactile Aperture Dial
        RetroDialStrip(
            title = "REKESZ TÁRCSA  (MAGNES_3)",
            items = ctrl.apertureStops.map { it.label },
            selectedIndex = ctrl.manApertureIdx,
            onSelect = { ctrl.manApertureIdx = it },
            accentColor = p.brass
        )

        Text(
            text = if (ap?.sdTenths == null)
                "Gyűrű mód: a mechanikus rekeszgyűrű határol."
            else
                "Elektronikus rekesz (-${ap.sdTenths / 10.0} FÉ): tekerd az objektívet f/16–22-re!",
            color = p.textMuted,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// ============================================================================
// 2. TEKERCSNAPLO (FILM-STRIP CONTACT SHEET)
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RollScreen(ctrl: CameraController, onShareCsv: (String) -> Unit) {
    val p = LocalLeicaPalette.current
    var showNewRoll by remember { mutableStateOf(false) }
    var showFilmSheet by remember { mutableStateOf(false) }
    var showLensSheet by remember { mutableStateOf(false) }
    var showAddLens by remember { mutableStateOf(false) }
    var editingFrame by remember { mutableStateOf<FilmFrame?>(null) }
    var deletingFrame by remember { mutableStateOf<FilmFrame?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // Roll Summary Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = p.bgSurface,
            border = BorderStroke(1.dp, p.borderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ctrl.rollName, color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${ctrl.frames.size} / ${ctrl.rollCapacity} kocka",
                            color = p.brass,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                    IconButton(onClick = { showNewRoll = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Új tekercs", tint = p.brass)
                    }
                    IconButton(onClick = { ctrl.logCurrentManualOrMeterFrame() }) {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = "Kocka mentése", tint = p.leicaRed)
                    }
                    IconButton(onClick = { onShareCsv(ctrl.exportCsvText()) }) {
                        Icon(Icons.Rounded.Share, contentDescription = "CSV Export", tint = p.emerald)
                    }
                }

                // Film progress bar
                val prog = (ctrl.frames.size.toFloat() / ctrl.rollCapacity.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { prog },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(5.dp).clip(RoundedCornerShape(3.dp)),
                    color = p.leicaRed,
                    trackColor = p.bgElevated
                )

                // Film & Lens selectable chips
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        modifier = Modifier.weight(1f).clickable { showFilmSheet = true },
                        shape = RoundedCornerShape(9.dp),
                        color = p.bgElevated,
                        border = BorderStroke(1.dp, p.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.CameraRoll, contentDescription = null, tint = p.textSecondary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(ctrl.activeFilm().name, color = p.textPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f).clickable { showLensSheet = true },
                        shape = RoundedCornerShape(9.dp),
                        color = p.bgElevated,
                        border = BorderStroke(1.dp, p.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Camera, contentDescription = null, tint = p.brass, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(ctrl.activeLens().name, color = p.textPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Automatikus kockamentés exponáláskor", color = p.textSecondary, fontSize = 12.sp)
                    Switch(checked = ctrl.autoLogShots, onCheckedChange = { ctrl.setAutoLogPref(it) })
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (ctrl.frames.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.CameraRoll, contentDescription = null, tint = p.textMuted, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Még nincs rögzített kocka ezen a tekercsen.", color = p.textMuted, fontSize = 13.sp)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ctrl.frames.reversed(), key = { it.frameNo }) { fr ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClick = { editingFrame = fr },
                                onLongClick = { deletingFrame = fr }
                            ),
                        shape = RoundedCornerShape(12.dp),
                        color = p.bgSurface,
                        border = BorderStroke(1.dp, p.borderSubtle)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            // Retro film perforation frame number tab
                            Box(
                                modifier = Modifier
                                    .width(46.dp)
                                    .height(64.dp)
                                    .background(p.bgDial),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "#%02d".format(fr.frameNo),
                                    color = p.brass,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "f/${fr.aperture}   ${fr.shutter}   EV ${fr.ev}",
                                        color = p.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Text(fr.mode, color = p.leicaRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "${fr.lens}  •  ISO ${fr.iso}  •  ${fr.timestamp}",
                                    color = p.textSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (fr.note.isNotEmpty()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(fr.note, color = p.emerald, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilmSheet) {
        ModalBottomSheet(onDismissRequest = { showFilmSheet = false }, containerColor = p.bgSurface) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Film típus (Schwarzschild)", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                Spacer(Modifier.height(8.dp))
                ctrl.store.filmStocks.forEachIndexed { idx, stock ->
                    val sel = (idx == ctrl.selectedFilmIdx)
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                            ctrl.selectFilm(idx); showFilmSheet = false
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) p.leicaRed.copy(alpha = 0.2f) else p.bgElevated,
                        border = BorderStroke(1.dp, if (sel) p.leicaRed else p.borderSubtle)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(stock.name, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(stock.note, color = p.textSecondary, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showLensSheet) {
        ModalBottomSheet(onDismissRequest = { showLensSheet = false }, containerColor = p.bgSurface) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Objektív", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                    TextButton(onClick = { showLensSheet = false; showAddLens = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Új optika")
                    }
                }
                ctrl.lenses.forEachIndexed { idx, lens ->
                    val sel = (idx == ctrl.selectedLensIdx)
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                            ctrl.selectLens(idx); showLensSheet = false
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) p.leicaRed.copy(alpha = 0.2f) else p.bgElevated,
                        border = BorderStroke(1.dp, if (sel) p.leicaRed else p.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(lens.name, color = p.textPrimary, fontSize = 14.sp)
                            Text("${lens.focalMm}mm f/${lens.maxAperture}", color = p.brass, fontSize = 13.sp)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showAddLens) {
        AddLensDialog(onDismiss = { showAddLens = false }, onAdd = { n, mm, f -> ctrl.addLens(n, mm, f); showAddLens = false })
    }

    if (showNewRoll) {
        var rName by remember { mutableStateOf("Tekercs #02") }
        var rCap by remember { mutableStateOf("36") }
        AlertDialog(
            onDismissRequest = { showNewRoll = false },
            containerColor = p.bgSurface,
            title = { Text("Új filmtekercs", color = p.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Az aktuális tekercs kockái törlődnek (előtte exportálhatod CSV-be).", color = p.textSecondary, fontSize = 12.sp)
                    OutlinedTextField(value = rName, onValueChange = { rName = it }, label = { Text("Tekercs neve") }, singleLine = true)
                    OutlinedTextField(
                        value = rCap, onValueChange = { rCap = it },
                        label = { Text("Kockaszám (24 / 36)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { ctrl.startNewRoll(rName, rCap.toIntOrNull() ?: 36); showNewRoll = false }) { Text("Indít") }
            },
            dismissButton = { TextButton(onClick = { showNewRoll = false }) { Text("Mégse") } }
        )
    }

    editingFrame?.let { fr ->
        var note by remember(fr) { mutableStateOf(fr.note) }
        AlertDialog(
            onDismissRequest = { editingFrame = null },
            containerColor = p.bgSurface,
            title = { Text("Kocka #${fr.frameNo} jegyzet", color = p.textPrimary) },
            text = {
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text("Megjegyzés (pl. napsütés, sárga szűrő)") }, singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = { ctrl.updateFrameNote(fr.frameNo, note); editingFrame = null }) { Text("Mentés") }
            },
            dismissButton = { TextButton(onClick = { editingFrame = null }) { Text("Mégse") } }
        )
    }

    deletingFrame?.let { fr ->
        AlertDialog(
            onDismissRequest = { deletingFrame = null },
            containerColor = p.bgSurface,
            title = { Text("Kocka #${fr.frameNo} törlése?", color = p.textPrimary) },
            text = { Text("Biztosan törlöd ezt a kockát a tekercsnaplóból?", color = p.textSecondary) },
            confirmButton = {
                TextButton(onClick = { ctrl.deleteFrame(fr.frameNo); deletingFrame = null }) { Text("Törlés", color = p.ledRed) }
            },
            dismissButton = { TextButton(onClick = { deletingFrame = null }) { Text("Mégse") } }
        )
    }
}

// ============================================================================
// 3. FENY / SZIN (AS7341 KELVIN + SPEKTRUM)
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorMeterScreen(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    val gainLabels = remember { listOf("0.5x", "1x", "2x", "4x", "8x", "16x", "32x", "64x", "128x", "256x", "512x") }
    var showGainSheet by remember { mutableStateOf(false) }

    val cctColor = when (val k = ctrl.asKelvinVal) {
        null -> p.textMuted
        in 0..3600 -> Color(0xFFFFA726)
        in 3601..4800 -> Color(0xFFFFD54F)
        in 4801..6200 -> Color(0xFFF5F5F5)
        else -> Color(0xFF64B5F6)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // CCT & NIR Hero
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = p.bgSurface,
            border = BorderStroke(1.2.dp, p.borderBrass)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("AS7341 SZÍNMÉRŐ", color = p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
                    Text(ctrl.asStatus, color = p.textSecondary, fontSize = 11.sp)
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(cctColor))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("SZÍNHŐMÉRSÉKLET", color = p.textMuted, fontSize = 10.sp)
                            Text(
                                text = ctrl.asKelvin,
                                color = p.brass,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("NIR / CLR", color = p.textMuted, fontSize = 10.sp)
                        Text(
                            text = ctrl.asNirStr,
                            color = p.sky,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(9.dp),
                    color = p.bgDial,
                    border = BorderStroke(1.dp, p.borderSubtle)
                ) {
                    Text(
                        text = ctrl.asFilterHint,
                        color = p.emerald,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // 10-band Spectrum
        RetroSpectrumChart(channels = ctrl.asChannels, hasData = ctrl.asHasData)

        // Gain selector + Measure action
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { showGainSheet = true },
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, p.borderBrass)
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp), tint = p.brass)
                Spacer(Modifier.width(6.dp))
                Text("Gain: ${gainLabels[ctrl.asGainIdx]}", color = p.textPrimary, fontSize = 13.sp, maxLines = 1)
            }
            Button(
                onClick = { ctrl.measureAs7341(ctrl.asGainIdx) },
                modifier = Modifier.weight(1.25f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.leicaRed, contentColor = Color.White)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("AS Mérés", fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }

    if (showGainSheet) {
        ModalBottomSheet(onDismissRequest = { showGainSheet = false }, containerColor = p.bgSurface) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("AS7341 erősítés (Gain)", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                Spacer(Modifier.height(8.dp))
                gainLabels.chunked(3).forEachIndexed { rowIdx, row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEachIndexed { colIdx, lbl ->
                            val gIdx = rowIdx * 3 + colIdx
                            val sel = (gIdx == ctrl.asGainIdx)
                            Surface(
                                modifier = Modifier.weight(1f).height(44.dp).clickable {
                                    showGainSheet = false
                                    ctrl.measureAs7341(gIdx)
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (sel) p.leicaRed else p.bgElevated,
                                border = BorderStroke(1.dp, if (sel) p.leicaRed else p.borderSubtle)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("G=$gIdx · $lbl", color = if (sel) Color.White else p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

// ============================================================================
// SHARED DIALOGS
// ============================================================================
@Composable
private fun IntervalDialog(
    initialSec: Int,
    onDismiss: () -> Unit,
    onStart: (Int, Int) -> Unit
) {
    val p = LocalLeicaPalette.current
    var secStr by remember { mutableStateOf(initialSec.toString()) }
    var cntStr by remember { mutableStateOf("10") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bgSurface,
        title = { Text("Intervallum-kioldó", color = p.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = secStr, onValueChange = { secStr = it },
                    label = { Text("Időköz (másodperc)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = cntStr, onValueChange = { cntStr = it },
                    label = { Text("Kockaszám (1..36)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onStart(secStr.toIntOrNull() ?: 5, cntStr.toIntOrNull() ?: 5) }) { Text("Indít") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Mégse") } }
    )
}

@Composable
private fun AddLensDialog(
    onDismiss: () -> Unit,
    onAdd: (String, Int, Double) -> Unit
) {
    val p = LocalLeicaPalette.current
    var name by remember { mutableStateOf("") }
    var mm by remember { mutableStateOf("50") }
    var fNum by remember { mutableStateOf("2.0") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bgSurface,
        title = { Text("Új objektív", color = p.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Név (pl. Summicron-R 50)") }, singleLine = true)
                OutlinedTextField(
                    value = mm, onValueChange = { mm = it },
                    label = { Text("Gyújtótávolság (mm)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = fNum, onValueChange = { fNum = it },
                    label = { Text("Max fényerő (pl. 1.4 / 2.8)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onAdd(name, mm.toIntOrNull() ?: 50, fNum.replace(",", ".").toDoubleOrNull() ?: 2.8)
            }) { Text("Mentés") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Mégse") } }
    )
}
