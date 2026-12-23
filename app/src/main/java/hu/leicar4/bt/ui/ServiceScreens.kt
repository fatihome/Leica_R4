package hu.leicar4.bt.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import hu.leicar4.bt.ApWizPhase
import hu.leicar4.bt.BannerKind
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
                    ServiceSection.OTF_DIAG -> "OTF, Zár & Szenzor"
                    ServiceSection.TEST_MODE -> "Lépéses Teszt Varázsló"
                    ServiceSection.BLUETOOTH -> "Bluetooth & GATT"
                    ServiceSection.TERMINAL -> "Napló / Terminál"
                    ServiceSection.HUB -> "Szerviz"
                }
                Text(title, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            HorizontalDivider(color = p.borderSubtle)

            // Always-visible Hungarian Status / Error Banner (no need to open Terminal!)
            ServiceStatusBanner(ctrl = ctrl)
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

@Composable
private fun ServiceStatusBanner(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    val disconnected = !ctrl.isConnected
    val accent = when {
        disconnected -> p.ledRed
        ctrl.serviceBannerKind == BannerKind.OK -> p.emerald
        ctrl.serviceBannerKind == BannerKind.WARN -> p.brass
        ctrl.serviceBannerKind == BannerKind.ERR -> p.ledRed
        else -> p.sky
    }
    val text = if (disconnected) {
        "Nincs Bluetooth kapcsolat — csatlakozz előbb a kamerához!"
    } else {
        ctrl.serviceBannerText
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                color = p.textPrimary,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            if (disconnected && ctrl.serviceSection != ServiceSection.BLUETOOTH) {
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { ctrl.openBluetoothQuick() },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("Csatlakoz", color = p.brass, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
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
            text = "SZERVIZ & BEÁLLÍTÁSOK",
            color = p.brass,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ServiceTile(
                icon = Icons.Rounded.Tune,
                title = "Kalibráció",
                subtitle = "Fénymérő · ZERO · Alap",
                accent = p.brass,
                onClick = { ctrl.openServiceSection(ServiceSection.CAL) },
                modifier = Modifier.weight(1f)
            )
            ServiceTile(
                icon = Icons.Rounded.ShowChart,
                title = "Rekeszgörbe",
                subtitle = "Fehér papíros · AP0..AP7",
                accent = p.leicaRed,
                onClick = { ctrl.openServiceSection(ServiceSection.AP_CURVE) },
                modifier = Modifier.weight(1f)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ServiceTile(
                icon = Icons.Rounded.ShutterSpeed,
                title = "OTF & Zár",
                subtitle = "Filmsík · Záridő próba",
                accent = p.sky,
                onClick = { ctrl.openServiceSection(ServiceSection.OTF_DIAG) },
                modifier = Modifier.weight(1f)
            )
            ServiceTile(
                icon = Icons.Rounded.FactCheck,
                title = "Teszt varázsló",
                subtitle = "Tárcsák · Zár · Rekesz",
                accent = p.emerald,
                onClick = { ctrl.openServiceSection(ServiceSection.TEST_MODE) },
                modifier = Modifier.weight(1f)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ServiceTile(
                icon = if (ctrl.isConnected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                title = "Bluetooth",
                subtitle = if (ctrl.isConnected) ctrl.connText else "Keresés · MAC · PING",
                accent = if (ctrl.isConnected) p.emerald else p.sky,
                onClick = { ctrl.openServiceSection(ServiceSection.BLUETOOTH) },
                modifier = Modifier.weight(1f)
            )
            ServiceTile(
                icon = Icons.Rounded.Terminal,
                title = "Napló",
                subtitle = "Kommunikációs log",
                accent = p.textSecondary,
                onClick = { ctrl.openServiceSection(ServiceSection.TERMINAL) },
                modifier = Modifier.weight(1f)
            )
        }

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
                Text("PIC FW: ${ctrl.fwVersion}", color = p.textSecondary, fontSize = 12.sp)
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
// 1. KALIBRACIO & EEPROM (TELJES MAGYAR LEIRASOKKAL, AUTO KIOLVASASSAL)
// ============================================================================
@Composable
private fun ServiceCalScreen(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    var refEvInput by remember { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(false) }
    var confirmZero by remember { mutableStateOf(false) }
    var confirmDef by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Élő fényszenzor állapot
        ServiceCard(title = "ÉLŐ FÉNYSZENZOR ADAT") {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = ctrl.rawTelemetryText,
                    color = p.textPrimary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { ctrl.sendCmd("Q", pausePollMs = 600L) }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Frissít", tint = p.brass)
                }
            }
        }

        // 2. Fénymérő pontosság (emberi nyelven)
        ServiceCard(title = "FÉNYMÉRŐ FINOMHANGOLÁS") {
            Text(
                text = "Alap fényerő (C = ${ctrl.calC}, bemért alap: 83)",
                color = p.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Minden módra hat. Növelés (+FÉ) = világosabbnak méri a fényt / rövidebb záridőt ad. Minden lépés azonnal mentődik EEPROM-ba.",
                color = p.textSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(6.dp))
            EvStepperRow(label = "Alap", onStep = { ctrl.stepCalC(it) })

            Spacer(Modifier.height(12.dp))
            val spotEv = (ctrl.calS - 50) / 10.0
            Text(
                text = String.format(Locale.US, "Spot / Szelektív eltolás (S = %d, %+.1f FÉ · alap: 72)", ctrl.calS, spotEv),
                color = p.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Csak a karikás A-S és a gép M spot fénymérését tolja el az integráló méréshez képest.",
                color = p.textSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(6.dp))
            EvStepperRow(label = "Spot", onStep = { ctrl.stepCalS(it) })

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = p.borderSubtle)
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Igazítás külső fénymérőhöz",
                color = p.brass,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Írd be a külső fénymérő EV100 értékét (pl. 11.2), az app kiszámolja és elmenti az új C értéket.",
                color = p.textSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = refEvInput,
                    onValueChange = { refEvInput = it },
                    label = { Text("Referencia EV100", fontSize = 12.sp) },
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

        // 3. Sötétpadló & Gyári bemért alap
        ServiceCard(title = "SÖTÉTPADLÓ ÉS BEMÉRT GYÁRI ALAP") {
            ActionDescCard(
                title = "Sötétpadló bemérése (ZERO)",
                desc = "Objektív + kereső teljesen letakarva. Automatikusan kiméri a sötétáramot (D0=${ctrl.calZ}, D4=${ctrl.calD}) és elmenti.",
                accent = p.sky,
                onClick = { confirmZero = true }
            )
            Spacer(Modifier.height(8.dp))
            ActionDescCard(
                title = "Bemért gyári alap visszaállítása (DEF)",
                desc = "Visszaállítja a bemért alapértékeket: C=83, S=72, D0=3, D4=4, M=2, L=0 és AP0..AP7, majd elmenti EEPROM-ba.",
                accent = p.brass,
                onClick = { confirmDef = true }
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn("Kiolvasás (CAL?)", Modifier.weight(1f)) { ctrl.sendCmd("CAL?", pausePollMs = 1400L) }
                CompactSrvBtn("Mentés (SAVE)", Modifier.weight(1f), accent = p.emerald) { ctrl.sendCmd("SAVE", pausePollMs = 1400L) }
            }
        }

        // 4. Haladó EEPROM regiszterek (alapból összecsukva, minden mező magyarul magyarázva)
        ServiceCard(title = "HALADÓ EEPROM BEÁLLÍTÁSOK") {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { showAdvanced = !showAdvanced },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (ctrl.calSynced) "EEPROM szinkronizálva a PIC-cel" else "Nyomd meg a Kiolvasást a frissítéshez",
                    color = if (ctrl.calSynced) p.emerald else p.textSecondary,
                    fontSize = 12.sp
                )
                Text(
                    text = if (showAdvanced) "Elrejt ▲" else "Megnyit ▼",
                    color = p.brass,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (showAdvanced) {
                Spacer(Modifier.height(10.dp))
                Text("Fénymérési mód (ajánlott: M=2 Auto 6-sáv)", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactSrvBtn("M=0 AN6", Modifier.weight(1f), selected = ctrl.calM == 0) { ctrl.setMeasMode(0) }
                    CompactSrvBtn("M=1 Fix", Modifier.weight(1f), selected = ctrl.calM == 1) { ctrl.setMeasMode(1) }
                    CompactSrvBtn("M=2 Auto", Modifier.weight(1f), accent = p.leicaRed, selected = ctrl.calM == 2) { ctrl.setMeasMode(2) }
                }

                Spacer(Modifier.height(10.dp))
                Text("Soros / BLE telemetria mód (ajánlott: L=0 Csend)", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactSrvBtn("L=0 Csend", Modifier.weight(1f), accent = p.emerald, selected = ctrl.calL == 0) { ctrl.setLogMode(0) }
                    CompactSrvBtn("L=2 DISP", Modifier.weight(1f), selected = ctrl.calL == 2) { ctrl.setLogMode(2) }
                    CompactSrvBtn("L=1 Teljes", Modifier.weight(1f), selected = ctrl.calL == 1) { ctrl.setLogMode(1) }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = p.borderSubtle)
                Spacer(Modifier.height(8.dp))

                RegRow("C — Alap fényerő offset", "Alap: 83 (0.1 FÉ / lépés)", ctrl.calC) { ctrl.calC = it }
                RegRow("S — Spot / Szelektív eltolás", "Alap: 72 (+2.2 FÉ, 50 = 0.0)", ctrl.calS) { ctrl.calS = it }
                RegRow("Z — Sötétpadló 1 ms (D0)", "Alap: 3 (ZERO kalibrálja)", ctrl.calZ) { ctrl.calZ = it }
                RegRow("D — Szivárgás 256 ms (D4)", "Alap: 4 (ZERO kalibrálja)", ctrl.calD) { ctrl.calD = it }
                RegRow("O — Végső záridő offset", "Alap: 10 (0.1 FÉ)", ctrl.calO) { ctrl.calO = it }
                RegRow("I — ISO tárcsa eltolás", "Alap: 50 (0.1 FÉ)", ctrl.calI) { ctrl.calI = it }
                RegRow("R — Rekesz tárcsa eltolás", "Alap: 50 (0.1 FÉ)", ctrl.calR) { ctrl.calR = it }
                RegRow("F — Fény ADC offset", "Alap: 50 (0.1 FÉ)", ctrl.calF) { ctrl.calF = it }
                RegRow("T — Fix integráció (ms)", "Alap: 50 (csak M=1 módban)", ctrl.calT) { ctrl.calT = it }

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { ctrl.sendAllSetCal() },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.leicaRed, contentColor = Color.White)
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Összes mentése EEPROM-ba", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (confirmZero) {
        AlertDialog(
            onDismissRequest = { confirmZero = false },
            containerColor = p.bgSurface,
            title = { Text("Sötétpadló bemérése (ZERO)", color = p.textPrimary) },
            text = { Text("Takard le teljesen az objektívet ÉS a keresőt, majd indítsd a mérést (~1,5 mp). Az új D0 és D4 értékek azonnal EEPROM-ba kerülnek.", color = p.textSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmZero = false
                    ctrl.setBanner("Sötétpadló bemérése (ZERO) folyamatban...", BannerKind.INFO)
                    ctrl.sendCmd("ZERO", pausePollMs = 3500L)
                }) { Text("Indítás") }
            },
            dismissButton = { TextButton(onClick = { confirmZero = false }) { Text("Mégse") } }
        )
    }

    if (confirmDef) {
        AlertDialog(
            onDismissRequest = { confirmDef = false },
            containerColor = p.bgSurface,
            title = { Text("Bemért gyári alap visszaállítása?", color = p.textPrimary) },
            text = { Text("Visszaállítja a kimért alapértékeket (C=83, S=72, D0=3, D4=4, M=2, L=0, AP0..AP7) és elmenti a PIC EEPROM-ba.", color = p.textSecondary) },
            confirmButton = {
                TextButton(onClick = { confirmDef = false; ctrl.restoreFactoryDefaults() }) {
                    Text("Visszaállít", color = p.brass)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDef = false }) { Text("Mégse") } }
        )
    }
}

@Composable
private fun RegRow(title: String, desc: String, value: Int, onChange: (Int) -> Unit) {
    val p = LocalLeicaPalette.current
    var txt by remember(value) { mutableStateOf(value.toString()) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(desc, color = p.textMuted, fontSize = 10.sp)
        }
        OutlinedTextField(
            value = txt,
            onValueChange = { s ->
                txt = s
                s.trim().toIntOrNull()?.let { onChange(it.coerceIn(0, 255)) }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(82.dp),
            textStyle = TextStyle(fontSize = 13.sp, textAlign = TextAlign.Center, fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun ActionDescCard(title: String, desc: String, accent: Color, onClick: () -> Unit) {
    val p = LocalLeicaPalette.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = p.bgElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(desc, color = p.textSecondary, fontSize = 11.sp)
        }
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
// 2. REKESZ BEALLITAS — ADAPTIV KALIBRATOR + VALODI BLENDEK (pl. f/2.8 = 36)
// ============================================================================
@Composable
private fun ServiceApCurveScreen(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    var confirmDef by remember { mutableStateOf(false) }
    var editingApIdx by remember { mutableStateOf<Int?>(null) }
    val apCount = ctrl.picApCount.coerceIn(7, 8)
    val fAxisLabels = remember(ctrl.selectedLensIdx, apCount) {
        (0 until apCount).map { ctrl.apStopAxisLabel(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. ADAPTÍV FEHÉR PAPÍROS KALIBRÁTOR (Csak pár eltalált kulcspont -> többit kiszámolja!)
        ServiceCard(title = "ADAPTÍV FEHÉR PAPÍROS KALIBRÁTOR") {
            if (!ctrl.apWizActive) {
                Text(
                    text = "Nem fut végig felesleges lépéseken: leméri a nyitott/zárt átfogást, majd csak 3 kulcspontot keres meg célzottan (összesen ~5–7 felhúzás), és a többit kiszámolja!",
                    color = p.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { ctrl.startApWizard() },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.emerald, contentColor = Color.White)
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Adaptív kalibrátor indítása", fontWeight = FontWeight.Bold)
                }

                ctrl.apWizError?.let { errMsg ->
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(9.dp),
                        color = p.ledRed.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, p.ledRed)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(errMsg, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            if (ctrl.apWizSummary.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = ctrl.apWizSummary,
                                    color = p.textSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }

                if (ctrl.apWizDone && ctrl.apWizError == null) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(9.dp),
                        color = p.emerald.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, p.emerald)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "Görbe kiszámolva ${ctrl.apWizSampleCount} mért pontból (${ctrl.apWizShotsTaken} lövés)! Ellenőrizd lent és nyomd meg a Mentés EEPROM-ba gombot.",
                                color = p.emerald,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (ctrl.apWizSummary.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = ctrl.apWizSummary,
                                    color = p.textSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = ctrl.apWizCurrentTitle(),
                        color = p.brass,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${ctrl.apWizSampleCount} pont",
                        color = p.emerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Visual target status chips when seeking key stops
                if (ctrl.apWizPhase == ApWizPhase.SEEK_TARGETS && ctrl.apWizTargets.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ctrl.apWizTargets.forEachIndexed { idx, stop ->
                            val isHit = stop in ctrl.apWizHitTargets
                            val isCur = idx == ctrl.apWizCurrentTargetIdx && !isHit
                            val chipColor = when {
                                isHit -> p.emerald
                                isCur -> p.brass
                                else -> p.textMuted
                            }
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                color = chipColor.copy(alpha = if (isHit || isCur) 0.18f else 0.08f),
                                border = BorderStroke(1.dp, chipColor.copy(alpha = if (isHit || isCur) 0.8f else 0.3f))
                            ) {
                                Text(
                                    text = "${ctrl.apStopFLabel(stop)}${if (isHit) " ✓" else ""}",
                                    color = if (isHit || isCur) p.textPrimary else p.textMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = ctrl.apWizCurrentHint(),
                    color = p.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { ctrl.measureApWizardStep() },
                    enabled = !ctrl.apWizBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.emerald, contentColor = Color.White)
                ) {
                    Icon(Icons.Rounded.ShutterSpeed, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (ctrl.apWizBusy) "Mérés folyamatban..." else "Mérés (felhúzott zárral)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactSrvBtn("Kihagy", Modifier.weight(1f)) { ctrl.skipApWizardTarget() }
                    CompactSrvBtn("Kilép", Modifier.weight(1f), accent = p.ledRed) { ctrl.cancelApWizard() }
                }
                if (ctrl.apWizSampleCount >= 3) {
                    Spacer(Modifier.height(6.dp))
                    CompactSrvBtn(
                        label = "Többi kiszámítása (${ctrl.apWizSampleCount} pontból)",
                        modifier = Modifier.fillMaxWidth(),
                        accent = p.sky
                    ) { ctrl.finishApWizard() }
                }
                if (ctrl.apWizSummary.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = p.bgDial,
                        border = BorderStroke(1.dp, p.borderSubtle)
                    ) {
                        Text(
                            text = ctrl.apWizSummary,
                            color = p.textPrimary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        }

        // 2. GYORS SZENZOR- ÉS REKESZPRÓBA (Nyitva vs Zárva + 1-koppintásos javaslat)
        ServiceCard(title = "GYORS ELLENŐRZÉS (NYITVA / ZÁRVA)") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn(
                    label = if (ctrl.apRefReady) "Nyitva (0) ✓" else "Nyitva (0)",
                    modifier = Modifier.weight(1f),
                    accent = p.emerald
                ) { ctrl.testApertureOpenZero() }
                CompactSrvBtn("Zárva (OFF)", Modifier.weight(1f), accent = p.brass) { ctrl.testApertureClosedOff() }
            }
            Spacer(Modifier.height(8.dp))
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
            val sugIdx = ctrl.apSuggestedIdx
            val sugVal = ctrl.apSuggestedVal
            if (sugIdx != null && sugVal != null) {
                Spacer(Modifier.height(8.dp))
                CompactSrvBtn(
                    label = "Javaslat alkalmazása: ${ctrl.apStopFLabel(sugIdx)} → $sugVal",
                    modifier = Modifier.fillMaxWidth(),
                    accent = p.sky
                ) { ctrl.applySuggestedApValue() }
            }
        }

        // 3. GRAFIKON (Valódi blendék + számértékek 0..240)
        RetroApertureCurveChart(points = ctrl.apPoints.take(apCount), xLabels = fAxisLabels)

        // 4. TISZTA REKESZ BEÁLLÍTÁS (pl. f/2.8  [ - ]  36  [ + ]  [ Próbál ])
        ServiceCard(title = "REKESZ ÉRTÉKEK — ${ctrl.activeLens().name.uppercase(Locale.US)}") {
            Text(
                text = "Koppints a számra a közvetlen beíráshoz, vagy finomíts a − / + gombokkal. A Próbál gomb felhúzott zárral beméri a blendét és pontosabb számot is javasol.",
                color = p.textSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            for (i in 0 until apCount) {
                val valInt = ctrl.apPoints[i]
                val fLabel = ctrl.apStopFLabel(i)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = fLabel,
                        color = p.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(54.dp),
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    CompactSrvBtn("−", Modifier.width(42.dp)) { ctrl.updateApPoint(i, valInt - 1) }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { editingApIdx = i },
                        shape = RoundedCornerShape(9.dp),
                        color = p.bgDial,
                        border = BorderStroke(1.dp, p.borderBrass)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = valInt.toString(),
                                color = p.brass,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                    CompactSrvBtn("+", Modifier.width(42.dp)) { ctrl.updateApPoint(i, valInt + 1) }
                    CompactSrvBtn("Próbál", Modifier.width(74.dp), accent = p.sky) { ctrl.testApPoint(i) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { ctrl.saveApCurve() },
                enabled = !ctrl.apSaving,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.leicaRed, contentColor = Color.White)
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (ctrl.apSaving) "Mentés folyamatban..." else "Mentés EEPROM-ba",
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn("Kiolvasás (AP?)", Modifier.weight(1f)) { ctrl.sendCmd("AP?", pausePollMs = 1400L) }
                CompactSrvBtn("Gyári alap (DEF)", Modifier.weight(1f), accent = p.brass) { confirmDef = true }
            }
        }
    }

    editingApIdx?.let { idx ->
        var numTxt by remember(idx) { mutableStateOf(ctrl.apPoints[idx].toString()) }
        val fLbl = ctrl.apStopFLabel(idx)
        AlertDialog(
            onDismissRequest = { editingApIdx = null },
            containerColor = p.bgSurface,
            title = { Text("$fLbl érték beállítása", color = p.textPrimary) },
            text = {
                OutlinedTextField(
                    value = numTxt,
                    onValueChange = { numTxt = it },
                    label = { Text("Érték (0 .. 240)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    numTxt.trim().toIntOrNull()?.let { ctrl.updateApPoint(idx, it) }
                    editingApIdx = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { editingApIdx = null }) { Text("Mégse") } }
        )
    }

    if (confirmDef) {
        AlertDialog(
            onDismissRequest = { confirmDef = false },
            containerColor = p.bgSurface,
            title = { Text("Gyári alap visszaállítása?", color = p.textPrimary) },
            text = { Text("Visszaállítja a bemért alap rekeszgörbét (4, 36, 70, 128, 161, 196, 231, 240) és a fénymérő-kalibrációt (DEF).", color = p.textSecondary) },
            confirmButton = {
                TextButton(onClick = { confirmDef = false; ctrl.restoreFactoryDefaults() }) {
                    Text("Visszaállít", color = p.brass)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDef = false }) { Text("Mégse") } }
        )
    }
}

// ============================================================================
// 3. OTF / ZAR / DIAG (MAGYAR MAGYARAZATOKKAL ES GYORSGOMBOKKAL)
// ============================================================================
@Composable
private fun ServiceOtfDiagScreen(ctrl: CameraController) {
    val p = LocalLeicaPalette.current
    var svcVal by remember { mutableStateOf("1000") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ServiceCard(title = "FILMSÍK OTF ÉS 6-SÁVOS FÉNYSZENZOR DIAG") {
            Text(
                text = "OTF 0: nyitott rekeszes filmsík-mérés + tükör/zár idő. OTF: munkarekeszes filmsík. DIAG: 1..1024 ms nyers fényszenzor (zár nélkül).",
                color = p.textSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn("OTF 0 (nyitva)", Modifier.weight(1f)) {
                    ctrl.setBanner("OTF 0 mérés fut (nyitott rekesz)...", BannerKind.INFO)
                    ctrl.sendCmd("OTF 0", pausePollMs = 5000L)
                }
                CompactSrvBtn("OTF (gyűrű)", Modifier.weight(1f)) {
                    ctrl.setBanner("OTF mérés fut (munkarekesz)...", BannerKind.INFO)
                    ctrl.sendCmd("OTF", pausePollMs = 5000L)
                }
                CompactSrvBtn("DIAG", Modifier.weight(0.8f), accent = p.sky) {
                    ctrl.setBanner("6-sávos fényszenzor DIAG fut...", BannerKind.INFO)
                    ctrl.sendCmd("DIAG", pausePollMs = 3500L)
                }
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(9.dp),
                color = p.bgDial,
                border = BorderStroke(1.dp, p.borderSubtle)
            ) {
                Text(
                    text = "Előmérés (PRE): ${ctrl.otfPre}\nIdőzítés (TIM): ${ctrl.otfTim}\nFilmsík  (FLM): ${ctrl.otfFlm}\nSzenzor (DIAG): ${ctrl.diagLine}",
                    color = p.textPrimary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        ServiceCard(title = "GYORS ZÁRIDŐ PRÓBA (FELHÚZOTT ZÁRRAL)") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactSrvBtn("1/1000", Modifier.weight(1f)) { ctrl.sendCmd("SHU=850", pausePollMs = 2500L) }
                CompactSrvBtn("1/125", Modifier.weight(1f)) { ctrl.sendCmd("SHU=7850", pausePollMs = 2500L) }
                CompactSrvBtn("1/60", Modifier.weight(1f)) { ctrl.sendCmd("SHU=16520", pausePollMs = 2500L) }
                CompactSrvBtn("1/4", Modifier.weight(1f)) { ctrl.sendCmd("SHM=250", pausePollMs = 3000L) }
                CompactSrvBtn("1 s", Modifier.weight(1f)) { ctrl.sendCmd("SHM=1000", pausePollMs = 4000L) }
            }
        }

        ServiceCard(title = "EGYEDI IDŐZÍTÉS (SHU / SHM / APU)") {
            Text(
                text = "SHU = záridő mikroszekundumban (0..65000), SHM = záridő ezredmásodpercben (1..15000), APU = rekeszmágnes késleltetés µs vagy OFF.",
                color = p.textSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = svcVal,
                onValueChange = { svcVal = it },
                label = { Text("Érték (pl. 1000 / 125 / OFF)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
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
// 4. INTERAKTIV TEST VARAZSLO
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
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ServiceCard(title = "AKTÍV TESZTLÉPÉS") {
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
                    Text("OK (Mérés)", fontWeight = FontWeight.Bold)
                }
                CompactSrvBtn("Kihagy (SKIP)", Modifier.weight(1f)) { ctrl.sendCmd("SKIP") }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactSrvBtn("Előző (PREV)", Modifier.weight(1f)) { ctrl.sendCmd("PREV") }
                CompactSrvBtn("Kilépés (EXIT)", Modifier.weight(1f), accent = p.ledRed) {
                    ctrl.testActive = false
                    ctrl.sendCmd("EXIT")
                }
            }
        }

        ServiceCard(title = "TESZT BLOKK INDÍTÁSA") {
            Text(
                text = "A Rekesz OTF (14 lépés) végén lépj át a Rekeszgörbe menübe, és 1 gombbal kiszámolja az AP0..AP7 görbét.",
                color = p.textSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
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
            .padding(horizontal = 14.dp, vertical = 8.dp),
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
                CompactSrvBtn("Bont", Modifier.weight(0.8f)) { ctrl.disconnectManual() }
                CompactSrvBtn("PING", Modifier.weight(0.8f), accent = p.emerald) { ctrl.sendPing() }
            }

            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = ctrl.directMac,
                    onValueChange = { ctrl.directMac = it },
                    label = { Text("Mentett / Direkt MAC", fontSize = 11.sp) },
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
                Text("Automatikus újracsatlakozás (leszakadáskor is)", color = p.textSecondary, fontSize = 12.sp)
                Switch(checked = ctrl.autoReconnect, onCheckedChange = { ctrl.setAutoReconnectPref(it) })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("PING: ${ctrl.pingResult}", color = p.emerald, fontSize = 11.sp)
                Text(
                    "MTU=${ctrl.mtuPayload} B · Kész=${if (ctrl.isBleReady) "IGEN" else "NEM"}",
                    color = p.textMuted,
                    fontSize = 11.sp
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("TALÁLT ESZKÖZÖK (${ctrl.scanDevices.size})", color = p.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { showGatt = !showGatt }) {
                Text(if (showGatt) "Eszközlista" else "GATT csatornák (${ctrl.gattChars.size})", fontSize = 12.sp)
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
// 6. NAPLO / TERMINAL (OPCIONALIS HIBAKERESO)
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServiceTerminalScreen(ctrl: CameraController, onCopyText: (String) -> Unit) {
    val p = LocalLeicaPalette.current
    var cmdInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val quickCmds = remember { listOf("Q", "PING", "CAL?", "AP?", "APU=0", "AS", "OTF 0", "DIAG", "ESP?") }
    val eolLabels = remember { listOf("CRLF", "LF", "CR", "Nincs") }

    LaunchedEffect(ctrl.termLines.size) {
        if (ctrl.termLines.isNotEmpty()) {
            listState.animateScrollToItem(ctrl.termLines.lastIndex)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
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

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                placeholder = { Text("Parancs küldése (opcionális)", fontSize = 12.sp) },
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
    selected: Boolean = false,
    onClick: () -> Unit
) {
    val p = LocalLeicaPalette.current
    val fill = if (selected) (accent ?: p.leicaRed).copy(alpha = 0.25f) else p.bgElevated
    val stroke = if (selected) (accent ?: p.leicaRed) else (accent?.copy(alpha = 0.55f) ?: p.borderSubtle)
    val txtColor = if (selected) Color.White else (accent ?: p.textPrimary)
    Surface(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(9.dp),
        color = fill,
        border = BorderStroke(1.dp, stroke)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(label, color = txtColor, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
