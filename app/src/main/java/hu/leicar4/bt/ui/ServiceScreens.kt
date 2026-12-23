package hu.leicar4.bt.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.leicar4.bt.CameraController
import hu.leicar4.bt.ServiceSection
import java.util.Locale

@Composable
fun ServiceHostScreen(
    ctrl: CameraController,
    onCopyText: (String) -> Unit
) {
    val p = LocalLeicaPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (ctrl.serviceSection != ServiceSection.HUB) {
            // Sub-screen back bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bgSurface)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { ctrl.serviceSection = ServiceSection.HUB }) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = p.brass)
                    Text("Szerviz", color = p.brass, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(4.dp))
                val title = when (ctrl.serviceSection) {
                    ServiceSection.CAL -> "Kalibráció & EEPROM"
                    ServiceSection.AP_CURVE -> "Rekeszgörbe (AP0..AP7)"
                    ServiceSection.OTF_DIAG -> "OTF, Zár & DIAG"
                    ServiceSection.TEST_MODE -> "Interaktív TEST"
                    ServiceSection.BLUETOOTH -> "Bluetooth & GATT"
                    ServiceSection.TERMINAL -> "Terminál"
                    ServiceSection.HUB -> "Szerviz"
                }
                Text(title, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            HorizontalDivider(color = p.borderSubtle)
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (ctrl.serviceSection) {
                ServiceSection.HUB -> ServiceHubGrid(ctrl)
                ServiceSection.CAL -> ServiceCalScreen(ctrl)
                ServiceSection.AP_CURVE -> ServiceApCurveScreen(ctrl)
                ServiceSection.OTF_DIAG -> ServiceOtfDiagScreen(ctrl)
                ServiceSection.TEST_MODE -> ServiceTestScreen(ctrl)
                ServiceSection.BLUETOOTH -> ServiceBluetoothScreen(ctrl)
                ServiceSection.TERMINAL -> ServiceTerminalScreen(ctrl, onCopyText)
            }
        }
    }
}

// ============================================================================
// SZERVIZ HUB — 2x3 NAGY IKONOS CSEMPES MUSZERASZTAL
// ============================================================================
@Composable
private fun ServiceHubGrid(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "SZERVIZ & MŰSZER MENÜ",
            color = p.brass,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ServiceTile(
                icon = Icons.Rounded.Tune,
                title = "Kalibráció",
                subtitle = "FÉ · ZERO · EEPROM",
                accent = p.brass,
                onClick = { ctrl.serviceSection = ServiceSection.CAL },
                modifier = Modifier.weight(1f)
            )
            ServiceTile(
                icon = Icons.Rounded.ShowChart,
                title = "Rekeszgörbe",
                subtitle = "AP0..AP7 · MAGNES_3",
                accent = p.leicaRed,
                onClick = { ctrl.serviceSection = ServiceSection.AP_CURVE },
                modifier = Modifier.weight(1f)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ServiceTile(
                icon = Icons.Rounded.ShutterSpeed,
                title = "OTF / Zár",
                subtitle = "OTF · DIAG · SHU/APU",
                accent = p.sky,
                onClick = { ctrl.serviceSection = ServiceSection.OTF_DIAG },
                modifier = Modifier.weight(1f)
            )
            ServiceTile(
                icon = Icons.Rounded.FactCheck,
                title = "Teszt mód",
                subtitle = "Tárcsák · Zár · Rekesz",
                accent = p.emerald,
                onClick = { ctrl.serviceSection = ServiceSection.TEST_MODE },
                modifier = Modifier.weight(1f)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ServiceTile(
                icon = if (ctrl.isConnected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                title = "Bluetooth",
                subtitle = if (ctrl.isConnected) ctrl.connText else "Keresés · MAC · GATT",
                accent = if (ctrl.isConnected) p.emerald else p.sky,
                onClick = { ctrl.serviceSection = ServiceSection.BLUETOOTH },
                modifier = Modifier.weight(1f)
            )
            ServiceTile(
                icon = Icons.Rounded.Terminal,
                title = "Terminál",
                subtitle = "Nyers UART · Parancsok",
                accent = p.textSecondary,
                onClick = { ctrl.serviceSection = ServiceSection.TERMINAL },
                modifier = Modifier.weight(1f)
            )
        }

        // Quick firmware & traffic summary footer
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = p.bgDial,
            border = BorderStroke(1.dp, p.borderSubtle)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("FW: ${ctrl.fwVersion}", color = p.textSecondary, fontSize = 12.sp)
                Text(
                    "RX ${ctrl.rxTotalBytes} B · TX ${ctrl.txTotalBytes} B · MTU ${ctrl.mtuPayload}",
                    color = p.textMuted,
                    fontSize = 11.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@Composable
private fun ServiceTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalLeicaPalette.current
    Surface(
        modifier = modifier
            .height(112.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = p.bgSurface,
        border = BorderStroke(1.dp, p.borderSubtle)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                modifier = Modifier.size(38.dp),
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(21.dp))
                }
            }
            Column {
                Text(title, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = p.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ============================================================================
// 1. KALIBRACIO & EEPROM
// ============================================================================
@Composable
private fun ServiceCalScreen(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    var refEvInput by remember { mutableStateOf("") }
    var showRawFields by remember { mutableStateOf(false) }
    var confirmZero by remember { mutableStateOf(false) }
    var confirmDef by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Nyers szenzoradat kartya
        ServiceCard(title = "NYERS SZENZORADAT (Q)") {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = ctrl.rawTelemetryText,
                    color = p.textPrimary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { ctrl.sendCmd("Q", pausePollMs = 600L) }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Mér", tint = p.brass)
                }
            }
        }

        // Vizualis FE lepegeto (Alap C es Spot S)
        ServiceCard(title = "FÉNYMÉRŐ FINOMHANGOLÁS (0.1 FÉ)") {
            val spotEv = (ctrl.calS - 50) / 10.0
            Text(
                text = String.format(Locale.US, "Alap C = %d   •   Spot S = %d (%+.1f FÉ)", ctrl.calC, ctrl.calS, spotEv),
                color = p.brass,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
            Spacer(Modifier.height(8.dp))
            EvStepperRow(label = "Alap", onStep = { ctrl.stepCalC(it) })
            Spacer(Modifier.height(6.dp))
            EvStepperRow(label = "Spot", onStep = { ctrl.stepCalS(it) })
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = refEvInput,
                    onValueChange = { refEvInput = it },
                    label = { Text("Külső EV100 (pl. 11.2)", fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { ctrl.matchExternalEv(refEvInput) },
                    modifier = Modifier.height(50.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.emerald, contentColor = Color.White)
                ) {
                    Text("Igazít", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Uzemmod, Stream es EEPROM gombok
        ServiceCard(title = "ÜZEMMÓD ÉS EEPROM") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn("CAL?", Modifier.weight(1f)) { ctrl.sendCmd("CAL?") }
                CompactSrvBtn("ZERO", Modifier.weight(1f), accent = p.sky) { confirmZero = true }
                CompactSrvBtn("SAVE", Modifier.weight(1f), accent = p.emerald) { ctrl.sendCmd("SAVE") }
                CompactSrvBtn("DEF", Modifier.weight(1f), accent = p.brass) { confirmDef = true }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn("M=0 AN6", Modifier.weight(1f)) { ctrl.sendCmd("M=0") }
                CompactSrvBtn("M=1 Fix", Modifier.weight(1f)) { ctrl.sendCmd("M=1") }
                CompactSrvBtn("M=2 Auto", Modifier.weight(1f), accent = p.leicaRed) { ctrl.sendCmd("M=2") }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn("L=0 Csend", Modifier.weight(1f), accent = p.emerald) { ctrl.sendCmd("L=0") }
                CompactSrvBtn("L=1 Teljes", Modifier.weight(1f)) { ctrl.sendCmd("L=1") }
                CompactSrvBtn("L=2 DISP", Modifier.weight(1f)) { ctrl.sendCmd("L=2") }
            }
            Spacer(Modifier.height(8.dp))
            Text(ctrl.calRawLine, color = p.sky, fontSize = 11.sp, fontFamily = FontFamily.Monospace)

            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { showRawFields = !showRawFields }) {
                Text(if (showRawFields) "Haladó SET: mezők elrejtése" else "Haladó SET: regiszterek szerkesztése...")
            }

            if (showRawFields) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumField("C=", ctrl.calC, { ctrl.calC = it }, Modifier.weight(1f))
                        NumField("S=", ctrl.calS, { ctrl.calS = it }, Modifier.weight(1f))
                        NumField("O=", ctrl.calO, { ctrl.calO = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumField("Z= D0", ctrl.calZ, { ctrl.calZ = it }, Modifier.weight(1f))
                        NumField("D= D4", ctrl.calD, { ctrl.calD = it }, Modifier.weight(1f))
                        NumField("T= ms", ctrl.calT, { ctrl.calT = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumField("I=", ctrl.calI, { ctrl.calI = it }, Modifier.weight(1f))
                        NumField("R=", ctrl.calR, { ctrl.calR = it }, Modifier.weight(1f))
                        NumField("F=", ctrl.calF, { ctrl.calF = it }, Modifier.weight(1f))
                    }
                    Button(
                        onClick = { ctrl.sendAllSetCal() },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.leicaRed, contentColor = Color.White)
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("SET: Küldés és EEPROM mentés", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (confirmZero) {
        AlertDialog(
            onDismissRequest = { confirmZero = false },
            containerColor = p.bgSurface,
            title = { Text("Sötétpadló kalibráció (ZERO)", color = p.textPrimary) },
            text = { Text("Takard le teljesen az objektívet és a keresőt, majd indítsd a ZERO mérést!", color = p.textSecondary) },
            confirmButton = {
                TextButton(onClick = { confirmZero = false; ctrl.sendCmd("ZERO", pausePollMs = 3500L) }) { Text("Mérés") }
            },
            dismissButton = { TextButton(onClick = { confirmZero = false }) { Text("Mégse") } }
        )
    }

    if (confirmDef) {
        AlertDialog(
            onDismissRequest = { confirmDef = false },
            containerColor = p.bgSurface,
            title = { Text("Alapértelmezés (DEF)", color = p.textPrimary) },
            text = { Text("Visszaállítod a bemért alapértékeket (C=83, S=72, D0=3, D4=4, L=0, AP0..AP6)?", color = p.textSecondary) },
            confirmButton = {
                TextButton(onClick = { confirmDef = false; ctrl.sendCmd("DEF", pausePollMs = 2000L) }) { Text("Visszaállít", color = p.brass) }
            },
            dismissButton = { TextButton(onClick = { confirmDef = false }) { Text("Mégse") } }
        )
    }
}

@Composable
private fun EvStepperRow(label: String, onStep: (Int) -> Unit) {
    val p = LocalLeicaPalette.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.width(38.dp))
        CompactSrvBtn("-0.5", Modifier.weight(1f)) { onStep(-5) }
        CompactSrvBtn("-0.1", Modifier.weight(1f)) { onStep(-1) }
        CompactSrvBtn("+0.1", Modifier.weight(1f)) { onStep(1) }
        CompactSrvBtn("+0.5", Modifier.weight(1f)) { onStep(5) }
    }
}

// ============================================================================
// 2. REKESZGORBE (AP0..AP6)
// ============================================================================
@Composable
private fun ServiceApCurveScreen(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RetroApertureCurveChart(points = ctrl.apPoints)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CompactSrvBtn("AP? Kiolvas", Modifier.weight(1f)) { ctrl.sendCmd("AP?") }
            CompactSrvBtn("Számít TEST-ből", Modifier.weight(1.2f), accent = p.sky) { ctrl.computeApFromTestSamples() }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(9.dp),
            color = p.bgDial,
            border = BorderStroke(1.dp, p.borderSubtle)
        ) {
            Text(
                text = ctrl.apLastTestLine,
                color = p.emerald,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(10.dp)
            )
        }

        ServiceCard(title = "AP0..AP7 KALIBRÁCIÓ (250 µs / lépés, 0..-7 FÉ)") {
            for (i in 0..7) {
                val steps = ctrl.apPoints[i]
                val msStr = String.format(Locale.US, "%.1fms", steps * 0.25)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (i == 0) "0 FÉ" else "-$i FÉ",
                        color = p.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(38.dp)
                    )
                    CompactSrvBtn("-5", Modifier.width(34.dp)) { ctrl.updateApPoint(i, steps - 5) }
                    CompactSrvBtn("-1", Modifier.width(34.dp)) { ctrl.updateApPoint(i, steps - 1) }
                    Text(
                        text = "$steps\n$msStr",
                        color = p.brass,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    CompactSrvBtn("+1", Modifier.width(34.dp)) { ctrl.updateApPoint(i, steps + 1) }
                    CompactSrvBtn("+5", Modifier.width(34.dp)) { ctrl.updateApPoint(i, steps + 5) }
                    CompactSrvBtn("Teszt", Modifier.width(52.dp), accent = p.sky) { ctrl.testApPoint(i) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { ctrl.saveApCurve() },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.leicaRed, contentColor = Color.White)
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("AP0..AP7 + SAVE mentés", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            Text(ctrl.apFitInfo, color = p.textMuted, fontSize = 11.sp)
        }
    }
}

// ============================================================================
// 3. OTF / DIAG / SHU-SHM-APU
// ============================================================================
@Composable
private fun ServiceOtfDiagScreen(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    var svcVal by remember { mutableStateOf("1000") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ServiceCard(title = "FILMSÍK OTF ÉS 6-SÁVOS DIAG") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn("OTF 0 (nyitva)", Modifier.weight(1f)) { ctrl.sendCmd("OTF 0", pausePollMs = 5000L) }
                CompactSrvBtn("OTF (gyűrű)", Modifier.weight(1f)) { ctrl.sendCmd("OTF", pausePollMs = 5000L) }
                CompactSrvBtn("DIAG", Modifier.weight(0.8f), accent = p.sky) { ctrl.sendCmd("DIAG", pausePollMs = 3500L) }
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(9.dp),
                color = p.bgDial,
                border = BorderStroke(1.dp, p.borderSubtle)
            ) {
                Text(
                    text = "PRE : ${ctrl.otfPre}\nTIM : ${ctrl.otfTim}\nFLM : ${ctrl.otfFlm}\nDIAG: ${ctrl.diagLine}",
                    color = p.textPrimary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        ServiceCard(title = "SZERVIZ EXPONÁLÁS (SHU / SHM / APU)") {
            OutlinedTextField(
                value = svcVal,
                onValueChange = { svcVal = it },
                label = { Text("Érték (pl. 1000 µs / 125 ms / OFF)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn("SHU (µs)", Modifier.weight(1f)) {
                    svcVal.trim().takeIf { it.isNotEmpty() }?.let { ctrl.sendCmd("SHU=$it", pausePollMs = 3500L) }
                }
                CompactSrvBtn("SHM (ms)", Modifier.weight(1f)) {
                    svcVal.trim().takeIf { it.isNotEmpty() }?.let {
                        val ms = it.toLongOrNull() ?: 1000L
                        ctrl.sendCmd("SHM=$it", pausePollMs = ms + 3500L)
                    }
                }
                CompactSrvBtn("APU (µs)", Modifier.weight(1f), accent = p.brass) {
                    svcVal.trim().uppercase(Locale.US).takeIf { it.isNotEmpty() }?.let { ctrl.sendCmd("APU=$it", pausePollMs = 4500L) }
                }
            }
        }
    }
}

// ============================================================================
// 4. INTERAKTIV TEST MOD
// ============================================================================
@Composable
private fun ServiceTestScreen(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    val blocks = remember {
        listOf(
            "Teljes (51)" to "TEST",
            "ISO tárcsa" to "TEST ISO",
            "Rekesz tárcsa" to "TEST REK",
            "Mód tárcsa" to "TEST MOD",
            "Idő tárcsa" to "TEST IDO",
            "Fényszenzor" to "TEST LIGHT",
            "Digitális I/O" to "TEST IO",
            "Zár Timer1" to "TEST SHUTTER",
            "Rekesz OTF" to "TEST APERTURE"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ServiceCard(title = "AKTÍV LÉPÉS") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(9.dp),
                color = p.bgDial,
                border = BorderStroke(1.dp, if (ctrl.testActive) p.emerald else p.borderSubtle)
            ) {
                Text(
                    text = ctrl.testPrompt,
                    color = if (ctrl.testActive) p.emerald else p.textSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { ctrl.sendCmd("OK", pausePollMs = 4000L) },
                    modifier = Modifier.weight(1.3f).height(46.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.emerald, contentColor = Color.White)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("OK (Mér)", fontWeight = FontWeight.Bold)
                }
                CompactSrvBtn("SKIP", Modifier.weight(1f)) { ctrl.sendCmd("SKIP") }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn("PREV (Előző)", Modifier.weight(1f)) { ctrl.sendCmd("PREV") }
                CompactSrvBtn("EXIT (Kilép)", Modifier.weight(1f), accent = p.ledRed) {
                    ctrl.testActive = false
                    ctrl.sendCmd("EXIT")
                }
            }
        }

        ServiceCard(title = "TESZT BLOKK INDÍTÁSA") {
            blocks.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { (label, cmd) ->
                        CompactSrvBtn(label, Modifier.weight(1f)) { ctrl.startTestBlock(cmd) }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// ============================================================================
// 5. BLUETOOTH & GATT
// ============================================================================
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServiceBluetoothScreen(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    var showGatt by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ServiceCard(title = "BLE KAPCSOLAT") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { ctrl.startScan() },
                    modifier = Modifier.weight(1.3f).height(42.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.leicaRed, contentColor = Color.White)
                ) {
                    Icon(
                        if (ctrl.isScanning) Icons.Rounded.BluetoothSearching else Icons.Rounded.Bluetooth,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (ctrl.isScanning) "Keres..." else "Keresés", fontWeight = FontWeight.Bold, maxLines = 1)
                }
                CompactSrvBtn("Bont", Modifier.weight(0.8f)) { ctrl.ble.disconnect() }
                CompactSrvBtn("PING", Modifier.weight(0.8f), accent = p.emerald) { ctrl.sendPing() }
            }

            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = ctrl.directMac,
                    onValueChange = { ctrl.directMac = it },
                    label = { Text("Direkt MAC", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                CompactSrvBtn("Csatlakoz", Modifier.width(96.dp), accent = p.brass) { ctrl.connectDirectMac() }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Auto újracsatlakozás", color = p.textSecondary, fontSize = 12.sp)
                Switch(checked = ctrl.autoReconnect, onCheckedChange = { ctrl.setAutoReconnectPref(it) })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("PING: ${ctrl.pingResult}", color = p.emerald, fontSize = 11.sp)
                Text(
                    "MTU=${ctrl.mtuPayload} B  •  Ready=${if (ctrl.isBleReady) "IGEN" else "NEM"}",
                    color = p.textMuted,
                    fontSize = 11.sp
                )
            }
        }

        // Device list
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("TALÁLT ESZKÖZÖK (${ctrl.scanDevices.size})", color = p.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { showGatt = !showGatt }) {
                Text(if (showGatt) "Eszközök" else "GATT (${ctrl.gattChars.size})", fontSize = 12.sp)
            }
        }

        if (!showGatt) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(ctrl.scanDevices, key = { it.address }) { dev ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { ctrl.connectDevice(dev) },
                        shape = RoundedCornerShape(10.dp),
                        color = p.bgSurface,
                        border = BorderStroke(1.dp, p.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Bluetooth, contentDescription = null, tint = p.sky, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(dev.address, color = p.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                            Text("${dev.rssi} dBm", color = p.brass, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                        }
                    }
                }
            }
        } else {
            Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Write No Response (WNR)", color = p.textSecondary, fontSize = 12.sp)
                    Switch(checked = ctrl.useWriteNoRsp, onCheckedChange = { ctrl.setWriteNoRspPref(it) })
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(ctrl.gattChars, key = { "${it.serviceUuid}_${it.charUuid}" }) { ch ->
                        val isRx = ch.charUuid.toString() == ctrl.selectedRxUuid
                        val isTx = ch.charUuid.toString() == ctrl.selectedTxUuid
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .combinedClickable(
                                    onClick = { if (ch.canWrite || ch.canWriteNoRsp) ctrl.selectTxChar(ch) else if (ch.canNotify || ch.canIndicate) ctrl.selectRxChar(ch) },
                                    onLongClick = { if (ch.canNotify || ch.canIndicate) ctrl.selectRxChar(ch) }
                                ),
                            shape = RoundedCornerShape(10.dp),
                            color = p.bgSurface,
                            border = BorderStroke(1.dp, if (isRx || isTx) p.emerald else p.borderSubtle)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                val badge = buildString {
                                    if (isRx) append(" [RX]")
                                    if (isTx) append(" [TX]")
                                }
                                Text("${ch.shortLabel()}$badge", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(ch.charUuid.toString(), color = p.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 6. TERMINAL
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServiceTerminalScreen(ctrl: CameraController, onCopyText: (String) -> Unit) {
    val p = LocalLeicaPalette.current
    var cmdInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val quickCmds = remember { listOf("Q", "PING", "STAT", "CAL?", "AS", "OTF 0", "DIAG", "AP?", "ESP?") }
    val eolLabels = remember { listOf("CRLF", "LF", "CR", "Nincs") }

    LaunchedEffect(ctrl.termLines.size) {
        if (ctrl.termLines.isNotEmpty()) {
            listState.animateScrollToItem(ctrl.termLines.lastIndex)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Quick command chips
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickCmds.forEach { cmd ->
                Surface(
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable { ctrl.sendCmd(cmd) },
                    shape = RoundedCornerShape(16.dp),
                    color = p.bgElevated,
                    border = BorderStroke(1.dp, p.borderSubtle)
                ) {
                    Text(
                        text = cmd,
                        color = p.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Controls: HEX, EOL, Copy, Clear
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = ctrl.termHex,
                    onClick = { ctrl.termHex = !ctrl.termHex },
                    label = { Text("HEX", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = false,
                    onClick = { ctrl.eolIdx = (ctrl.eolIdx + 1) % 4 },
                    label = { Text("EOL: ${eolLabels[ctrl.eolIdx]}", fontSize = 11.sp) }
                )
            }
            Row {
                IconButton(onClick = { onCopyText(ctrl.fullTermText()) }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Másolás", tint = p.emerald)
                }
                IconButton(onClick = { ctrl.clearTerm() }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Törlés", tint = p.textSecondary)
                }
            }
        }

        // Terminal output list
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = p.bgDial,
            border = BorderStroke(1.dp, p.borderSubtle)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(ctrl.termLines, key = { it.id }) { line ->
                    val c = when (line.tag) {
                        "TX" -> p.sky
                        "SYS" -> p.brass
                        else -> when {
                            line.text.startsWith("ERR") || line.text.contains("SYNC_ERR") -> p.ledRed
                            line.text.startsWith("OK:") || line.text == "PONG" || line.text.startsWith("EVT:SHOT") -> p.emerald
                            else -> p.textPrimary
                        }
                    }
                    Text(
                        text = "[${line.ts}] ${line.tag}: ${line.text}",
                        color = c,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // Input bar
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                placeholder = { Text("Parancs (pl. Q, MAN=160,20)", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = {
                    val t = cmdInput.trim()
                    if (t.isNotEmpty()) {
                        ctrl.sendCmd(t)
                        cmdInput = ""
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.leicaRed)
            ) {
                Icon(Icons.Rounded.Send, contentDescription = "Küldés", tint = Color.White)
            }
        }
    }
}

// ============================================================================
// SERVICE HELPERS
// ============================================================================
@Composable
private fun ServiceCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalLeicaPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = p.bgSurface,
        border = BorderStroke(1.dp, p.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, color = p.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun CompactSrvBtn(
    label: String,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    onClick: () -> Unit
) {
    val p = LocalLeicaPalette.current
    val txtColor = accent ?: p.textPrimary
    Surface(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(9.dp),
        color = p.bgElevated,
        border = BorderStroke(1.dp, accent?.copy(alpha = 0.55f) ?: p.borderSubtle)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(label, color = txtColor, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NumField(label: String, value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    var txt by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = txt,
        onValueChange = { s ->
            txt = s
            s.trim().toIntOrNull()?.let { onChange(it.coerceIn(0, 255)) }
        },
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
}
