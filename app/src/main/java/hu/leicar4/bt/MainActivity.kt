package hu.leicar4.bt

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import hu.leicar4.bt.ui.*

class MainActivity : ComponentActivity() {

    private lateinit var ctrl: CameraController
    private var pendingPermAction: (() -> Unit)? = null

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val denied = res.filterValues { !it }.keys
        if (denied.isEmpty()) {
            pendingPermAction?.invoke()
        } else {
            ctrl.appendTerm("SYS", "Hiányzó engedélyek: ${denied.joinToString()}")
            Toast.makeText(this, "Engedélyezd a Bluetooth/Hely hozzáférést!", Toast.LENGTH_LONG).show()
        }
        pendingPermAction = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ctrl = CameraController(
            context = this,
            onToast = { msg -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() },
            onRequestPerms = { action -> ensurePermsAndRun(action) }
        )

        setContent {
            // Keep screen awake while BLE is connected or in Night Red Mode (prevents Android Doze BLE drops)
            LaunchedEffect(ctrl.nightMode, ctrl.isConnected) {
                if (ctrl.nightMode || ctrl.isConnected) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LeicaR4Theme(nightMode = ctrl.nightMode) {
                LeicaR4RootShell(
                    ctrl = ctrl,
                    onCopyText = { txt -> copyToClipboard(txt) },
                    onShareCsv = { csv -> shareCsv(csv) }
                )
            }
        }

        ctrl.tryAutoReconnectIfAllowed(hasConnectPermission())
    }

    override fun onResume() {
        super.onResume()
        ctrl.onResume()
        ctrl.tryAutoReconnectIfAllowed(hasConnectPermission())
    }

    override fun onPause() {
        ctrl.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        ctrl.release()
        super.onDestroy()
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
            pendingPermAction = action
            permLauncher.launch(missing.toTypedArray())
        }
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("LeicaR4", text))
        Toast.makeText(this, "Vágólapra másolva", Toast.LENGTH_SHORT).show()
    }

    private fun shareCsv(csv: String) {
        copyToClipboard(csv)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Leica R4 Tekercsnapló - ${ctrl.rollName}")
            putExtra(Intent.EXTRA_TEXT, csv)
        }
        startActivity(Intent.createChooser(share, "Tekercsnapló CSV megosztása"))
    }
}

@Composable
private fun LeicaR4RootShell(
    ctrl: CameraController,
    onCopyText: (String) -> Unit,
    onShareCsv: (String) -> Unit
) {
    val p = LocalLeicaPalette.current

    Scaffold(
        containerColor = p.bgRoot,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(p.bgSurface).statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Iconic Leica red dot
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(p.leicaRed)
                            .border(1.dp, p.textPrimary.copy(alpha = 0.7f), CircleShape)
                    )
                    Spacer(Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "LEICA R4",
                                color = p.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.6.sp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = ctrl.fwVersion,
                                color = p.brass,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (ctrl.isConnected) p.emerald else p.textMuted)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = ctrl.connText,
                                color = p.textSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 3 clean icon buttons: Night Mode, Bluetooth, Service Gear
                    IconButton(onClick = { ctrl.toggleNightMode() }) {
                        Icon(
                            imageVector = Icons.Rounded.NightsStay,
                            contentDescription = "Éjszakai mód",
                            tint = if (ctrl.nightMode) p.ledRed else p.textSecondary
                        )
                    }
                    IconButton(onClick = { ctrl.openBluetoothQuick() }) {
                        Icon(
                            imageVector = if (ctrl.isConnected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                            contentDescription = "Bluetooth",
                            tint = if (ctrl.isConnected) p.emerald else p.textSecondary
                        )
                    }
                    IconButton(onClick = {
                        if (ctrl.inServiceMode) {
                            ctrl.inServiceMode = false
                        } else {
                            ctrl.inServiceMode = true
                            ctrl.serviceSection = ServiceSection.HUB
                        }
                    }) {
                        Icon(
                            imageVector = if (ctrl.inServiceMode) Icons.Rounded.Close else Icons.Rounded.Settings,
                            contentDescription = "Szerviz",
                            tint = if (ctrl.inServiceMode) p.brass else p.textPrimary
                        )
                    }
                }
                HorizontalDivider(color = p.borderSubtle, thickness = 1.dp)
            }
        },
        bottomBar = {
            if (!ctrl.inServiceMode) {
                Column(modifier = Modifier.fillMaxWidth().background(p.bgSurface).navigationBarsPadding()) {
                    HorizontalDivider(color = p.borderSubtle, thickness = 1.dp)
                    NavigationBar(
                        containerColor = p.bgSurface,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets(0, 0, 0, 0)
                    ) {
                        val navColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = p.textPrimary,
                            indicatorColor = p.leicaRed,
                            unselectedIconColor = p.textSecondary,
                            unselectedTextColor = p.textSecondary
                        )
                        NavigationBarItem(
                            selected = ctrl.dailyTab == DailyTab.VIEWFINDER,
                            onClick = { ctrl.dailyTab = DailyTab.VIEWFINDER },
                            icon = { Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Kereső") },
                            label = { Text("Kereső", fontSize = 11.sp, maxLines = 1) },
                            colors = navColors
                        )
                        NavigationBarItem(
                            selected = ctrl.dailyTab == DailyTab.ROLL,
                            onClick = { ctrl.dailyTab = DailyTab.ROLL },
                            icon = { Icon(Icons.Rounded.CameraRoll, contentDescription = "Tekercs") },
                            label = { Text("Tekercs", fontSize = 11.sp, maxLines = 1) },
                            colors = navColors
                        )
                        NavigationBarItem(
                            selected = ctrl.dailyTab == DailyTab.COLOR,
                            onClick = { ctrl.dailyTab = DailyTab.COLOR },
                            icon = { Icon(Icons.Rounded.Palette, contentDescription = "Fény") },
                            label = { Text("Fény", fontSize = 11.sp, maxLines = 1) },
                            colors = navColors
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (ctrl.inServiceMode) {
                ServiceHostScreen(ctrl = ctrl, onCopyText = onCopyText)
            } else {
                when (ctrl.dailyTab) {
                    DailyTab.VIEWFINDER -> ViewfinderScreen(ctrl = ctrl)
                    DailyTab.ROLL -> RollScreen(ctrl = ctrl, onShareCsv = onShareCsv)
                    DailyTab.COLOR -> ColorMeterScreen(ctrl = ctrl)
                }
            }
        }
    }
}
