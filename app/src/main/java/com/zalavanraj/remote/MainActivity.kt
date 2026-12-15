package com.zalavanraj.remote

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class PremiumPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val surfaceTop: Color,
    val surfaceBottom: Color,
    val borderLight: Color,
    val borderDark: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentGlow: Color,
    val powerRedTop: Color,
    val powerRedBottom: Color
)

private val NightPalette = PremiumPalette(
    bgTop = Color(0xFF0E131D),
    bgBottom = Color(0xFF06090F),
    surfaceTop = Color(0xFF252E3F),
    surfaceBottom = Color(0xFF141A24),
    borderLight = Color(0xFF3E4C66),
    borderDark = Color(0xFF0A0E15),
    textPrimary = Color(0xFFF8FAFC),
    textMuted = Color(0xFF94A3B8),
    accent = Color(0xFF38BDF8),
    accentGlow = Color(0xFF0284C7),
    powerRedTop = Color(0xFFEF4444),
    powerRedBottom = Color(0xFF991B1B)
)

private val WhitePalette = PremiumPalette(
    bgTop = Color(0xFFF3F6FB),
    bgBottom = Color(0xFFE1E8F2),
    surfaceTop = Color(0xFFFFFFFF),
    surfaceBottom = Color(0xFFD8E1EE),
    borderLight = Color(0xFFFFFFFF),
    borderDark = Color(0xFFB8C5D9),
    textPrimary = Color(0xFF0F172A),
    textMuted = Color(0xFF475569),
    accent = Color(0xFF0284C7),
    accentGlow = Color(0xFF0369A1),
    powerRedTop = Color(0xFFF87171),
    powerRedBottom = Color(0xFFDC2626)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RemoteAppRoot()
        }
    }
}

@Composable
fun RemoteAppRoot() {
    val context = LocalContext.current
    val controller = remember { RemoteController(context) }
    val uiState by controller.state.collectAsState()
    var isNightMode by remember { mutableStateOf(true) }
    var showConnectDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf("") }
    var downloadProgress by remember { mutableStateOf(-1f) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { controller.scanForCurrentMode() }

    LaunchedEffect(Unit) {
        val info = AppUpdater.checkForUpdate(context)
        if (info != null) {
            updateInfo = info
            if (info.isNewer) showUpdateDialog = true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_ADVERTISE
                )
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose { controller.release() }
    }

    val p = if (isNightMode) NightPalette else WhitePalette

    MaterialTheme(colorScheme = if (isNightMode) darkColorScheme() else lightColorScheme()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(p.bgTop, p.bgBottom)))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header: Status + Theme Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(Brush.verticalGradient(listOf(p.surfaceTop, p.surfaceBottom)))
                            .border(1.dp, p.borderLight.copy(alpha = 0.5f), RoundedCornerShape(50))
                            .clickable { showConnectDialog = true }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (uiState.isConnected) Color(0xFF22C55E) else Color(0xFFF59E0B))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = uiState.statusText,
                            color = p.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Button3D(
                        palette = p,
                        shape = CircleShape,
                        size = 46.dp,
                        onClick = {
                            showUpdateDialog = true
                            updateStatus = "અપડેટ ચેક થઈ રહ્યું છે..."
                            scope.launch {
                                val info = AppUpdater.checkForUpdate(context)
                                updateInfo = info
                                updateStatus = when {
                                    info == null -> "અપડેટ ચેક ન થઈ શક્યું (ઇન્ટરનેટ/Public Repo તપાસો)"
                                    info.isNewer -> "નવું અપડેટ ઉપલબ્ધ છે!"
                                    else -> "તમારી એપ અપ-ટુ-ડેટ છે (v${info.currentVersion})"
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "Update",
                            tint = if (updateInfo?.isNewer == true) Color(0xFF22C55E) else p.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Button3D(
                        palette = p,
                        shape = CircleShape,
                        size = 46.dp,
                        onClick = { isNightMode = !isNightMode }
                    ) {
                        Icon(
                            imageVector = if (isNightMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Theme",
                            tint = p.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // 3 Dedicated Connection Mode Buttons: Bluetooth, Wi-Fi, Hotspot
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ModeButton3D(
                        label = "Bluetooth",
                        icon = Icons.Rounded.Bluetooth,
                        active = uiState.mode == ConnectionMode.BLUETOOTH,
                        palette = p,
                        modifier = Modifier.weight(1f)
                    ) {
                        controller.selectMode(ConnectionMode.BLUETOOTH)
                        showConnectDialog = true
                    }
                    ModeButton3D(
                        label = "Wi-Fi",
                        icon = Icons.Rounded.Wifi,
                        active = uiState.mode == ConnectionMode.WIFI,
                        palette = p,
                        modifier = Modifier.weight(1f)
                    ) {
                        controller.selectMode(ConnectionMode.WIFI)
                        showConnectDialog = true
                    }
                    ModeButton3D(
                        label = "Hotspot",
                        icon = Icons.Rounded.WifiTethering,
                        active = uiState.mode == ConnectionMode.HOTSPOT,
                        palette = p,
                        modifier = Modifier.weight(1f)
                    ) {
                        controller.selectMode(ConnectionMode.HOTSPOT)
                        showConnectDialog = true
                    }
                }

                Spacer(Modifier.height(20.dp))

                // Power, Source/Input, Mute
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button3D(
                        palette = p,
                        shape = CircleShape,
                        size = 58.dp,
                        customBrush = Brush.verticalGradient(listOf(p.powerRedTop, p.powerRedBottom)),
                        onClick = { controller.sendKey(RemoteKey.POWER) }
                    ) {
                        Icon(Icons.Rounded.PowerSettingsNew, "Power", tint = Color.White, modifier = Modifier.size(28.dp))
                    }

                    Button3D(
                        palette = p,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.height(50.dp).width(116.dp),
                        onClick = { controller.sendKey(RemoteKey.INPUT) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Input, "Source", tint = p.textPrimary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("SOURCE", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Button3D(
                        palette = p,
                        shape = CircleShape,
                        size = 58.dp,
                        onClick = { controller.sendKey(RemoteKey.MUTE) }
                    ) {
                        Icon(Icons.Rounded.VolumeOff, "Mute", tint = p.textPrimary, modifier = Modifier.size(26.dp))
                    }
                }

                Spacer(Modifier.height(22.dp))

                // 3D Premium Circular D-Pad
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(226.dp)
                        .shadow(16.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(p.surfaceTop, p.surfaceBottom)))
                        .border(2.dp, Brush.verticalGradient(listOf(p.borderLight, p.borderDark)), CircleShape)
                ) {
                    DpadArrow(Icons.Rounded.KeyboardArrowUp, Alignment.TopCenter, p) { controller.sendKey(RemoteKey.UP) }
                    DpadArrow(Icons.Rounded.KeyboardArrowDown, Alignment.BottomCenter, p) { controller.sendKey(RemoteKey.DOWN) }
                    DpadArrow(Icons.Rounded.KeyboardArrowLeft, Alignment.CenterStart, p) { controller.sendKey(RemoteKey.LEFT) }
                    DpadArrow(Icons.Rounded.KeyboardArrowRight, Alignment.CenterEnd, p) { controller.sendKey(RemoteKey.RIGHT) }

                    Button3D(
                        palette = p,
                        shape = CircleShape,
                        size = 86.dp,
                        customBrush = Brush.verticalGradient(listOf(p.accent, p.accentGlow)),
                        onClick = { controller.sendKey(RemoteKey.OK) }
                    ) {
                        Text("OK", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }

                Spacer(Modifier.height(20.dp))

                // Back, Home, Menu
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    NavButton3D(Icons.Rounded.ArrowBack, "BACK", p) { controller.sendKey(RemoteKey.BACK) }
                    NavButton3D(Icons.Rounded.Home, "HOME", p) { controller.sendKey(RemoteKey.HOME) }
                    NavButton3D(Icons.Rounded.Menu, "MENU", p) { controller.sendKey(RemoteKey.MENU) }
                }

                Spacer(Modifier.height(20.dp))

                // 3D Volume Rocker + Media Controls + 3D Channel Rocker
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Rocker3D(
                        title = "VOL",
                        palette = p,
                        onUp = { controller.sendKey(RemoteKey.VOL_UP) },
                        onDown = { controller.sendKey(RemoteKey.VOL_DOWN) }
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Button3D(palette = p, shape = CircleShape, size = 54.dp, onClick = { controller.sendKey(RemoteKey.PLAY_PAUSE) }) {
                            Icon(Icons.Rounded.PlayArrow, "Play/Pause", tint = p.accent, modifier = Modifier.size(30.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button3D(palette = p, shape = CircleShape, size = 48.dp, onClick = { controller.sendKey(RemoteKey.REWIND) }) {
                                Icon(Icons.Rounded.FastRewind, "Rewind", tint = p.textPrimary, modifier = Modifier.size(22.dp))
                            }
                            Button3D(palette = p, shape = CircleShape, size = 48.dp, onClick = { controller.sendKey(RemoteKey.FORWARD) }) {
                                Icon(Icons.Rounded.FastForward, "Forward", tint = p.textPrimary, modifier = Modifier.size(22.dp))
                            }
                        }
                    }

                    Rocker3D(
                        title = "CH",
                        palette = p,
                        onUp = { controller.sendKey(RemoteKey.CH_UP) },
                        onDown = { controller.sendKey(RemoteKey.CH_DOWN) }
                    )
                }

                Spacer(Modifier.height(22.dp))

                // Quick OTT App Launch Buttons (3D Glossy Brand Style)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OttButton3D("YouTube", Color(0xFFFF1E1E), Color(0xFFB30000), Modifier.weight(1f)) {
                        controller.sendKey(RemoteKey.YOUTUBE)
                    }
                    OttButton3D("JioCinema", Color(0xFFEC4899), Color(0xFF9D174D), Modifier.weight(1f)) {
                        controller.sendKey(RemoteKey.JIOCINEMA)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OttButton3D("NETFLIX", Color(0xFFE50914), Color(0xFF7A040A), Modifier.weight(1f)) {
                        controller.sendKey(RemoteKey.NETFLIX)
                    }
                    OttButton3D("Prime Video", Color(0xFF00A8E1), Color(0xFF005B82), Modifier.weight(1f)) {
                        controller.sendKey(RemoteKey.PRIME)
                    }
                }

                Spacer(Modifier.height(14.dp))
            }
        }

        if (showConnectDialog) {
            ConnectTvDialog(
                state = uiState,
                onDismiss = { showConnectDialog = false },
                onScan = { controller.scanForCurrentMode() },
                onSelectDevice = {
                    controller.connectDevice(it)
                    showConnectDialog = false
                },
                onManualConnect = { ip ->
                    controller.connectManualIp(ip)
                    showConnectDialog = false
                },
                onToggleAuto = { controller.toggleAutoConnect(it) }
            )
        }

        if (showUpdateDialog) {
            UpdateAppDialog(
                currentVersion = AppUpdater.getCurrentVersion(context),
                info = updateInfo,
                statusText = updateStatus,
                progress = downloadProgress,
                onDismiss = {
                    if (downloadProgress < 0f || downloadProgress >= 1f) showUpdateDialog = false
                },
                onUpdateNow = { url ->
                    downloadProgress = -2f
                    updateStatus = "નવું APK ડાઉનલોડ થઈ રહ્યું છે..."
                    scope.launch {
                        val msg = AppUpdater.downloadAndInstall(context, url) { pVal ->
                            downloadProgress = pVal
                        }
                        updateStatus = msg
                        downloadProgress = -1f
                    }
                }
            )
        }
    }
}

@Composable
fun Button3D(
    palette: PremiumPalette,
    shape: Shape,
    modifier: Modifier = Modifier,
    size: Dp? = null,
    customBrush: Brush? = null,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.93f else 1f, label = "btnScale")

    val baseMod = if (size != null) modifier.size(size) else modifier
    Box(
        contentAlignment = Alignment.Center,
        modifier = baseMod
            .scale(scale)
            .shadow(if (pressed) 2.dp else 10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(customBrush ?: Brush.verticalGradient(listOf(palette.surfaceTop, palette.surfaceBottom)))
            .border(1.5.dp, Brush.verticalGradient(listOf(palette.borderLight, palette.borderDark)), shape)
            .clickable(interactionSource = interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        content = content
    )
}

@Composable
fun ModeButton3D(
    label: String,
    icon: ImageVector,
    active: Boolean,
    palette: PremiumPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val brush = if (active) Brush.verticalGradient(listOf(palette.accent, palette.accentGlow)) else null
    Button3D(
        palette = palette,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.height(46.dp),
        customBrush = brush,
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, label, tint = if (active) Color.White else palette.textPrimary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = if (active) Color.White else palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun BoxScope.DpadArrow(icon: ImageVector, alignment: Alignment, p: PremiumPalette, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .align(alignment)
            .padding(10.dp)
            .size(54.dp)
            .clip(CircleShape)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Icon(icon, null, tint = p.textPrimary, modifier = Modifier.size(34.dp))
    }
}

@Composable
fun NavButton3D(icon: ImageVector, label: String, p: PremiumPalette, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Button3D(palette = p, shape = CircleShape, size = 56.dp, onClick = onClick) {
            Icon(icon, label, tint = p.textPrimary, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, color = p.textMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Rocker3D(title: String, palette: PremiumPalette, onUp: () -> Unit, onDown: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(32.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .width(66.dp)
            .height(142.dp)
            .shadow(12.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.surfaceTop, palette.surfaceBottom)))
            .border(1.5.dp, Brush.verticalGradient(listOf(palette.borderLight, palette.borderDark)), shape)
            .padding(vertical = 8.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onUp()
                }
        ) {
            Icon(Icons.Rounded.Add, "$title+", tint = palette.textPrimary, modifier = Modifier.size(26.dp))
        }
        Text(title, color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDown()
                }
        ) {
            Icon(Icons.Rounded.Remove, "$title-", tint = palette.textPrimary, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
fun OttButton3D(title: String, topColor: Color, bottomColor: Color, modifier: Modifier, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, label = "ottScale")
    val shape = RoundedCornerShape(18.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(54.dp)
            .scale(scale)
            .shadow(if (pressed) 2.dp else 10.dp, shape, ambientColor = topColor, spotColor = bottomColor)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .border(1.5.dp, Color.White.copy(alpha = 0.35f), shape)
            .clickable(interactionSource = interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
    }
}

@Composable
fun ConnectTvDialog(
    state: RemoteUiState,
    onDismiss: () -> Unit,
    onScan: () -> Unit,
    onSelectDevice: (TvDevice) -> Unit,
    onManualConnect: (String) -> Unit,
    onToggleAuto: (Boolean) -> Unit
) {
    var ipInput by remember { mutableStateOf(state.connectedDevice?.address ?: "192.168.43.") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${state.mode.name} કનેક્શન") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Auto-Connect (TV ચાલુ થતાં જ)", fontSize = 13.sp)
                    Switch(checked = state.autoConnect, onCheckedChange = onToggleAuto)
                }

                if (state.isScanning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (state.discoveredDevices.isEmpty()) {
                    Text(
                        text = if (state.mode == ConnectionMode.BLUETOOTH)
                            "ફોનના Bluetooth સેટિંગમાં TV Pair કરી અહીં Scan દબાવો."
                        else
                            "TV શોધી રહ્યું છે... અથવા નીચે TV નો IP નાખો.",
                        fontSize = 12.sp
                    )
                } else {
                    state.discoveredDevices.forEach { dev ->
                        OutlinedButton(
                            onClick = { onSelectDevice(dev) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${dev.name} (${dev.address})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (state.mode != ConnectionMode.BLUETOOTH) {
                    OutlinedTextField(
                        value = ipInput,
                        onValueChange = { ipInput = it },
                        label = { Text("TV IP Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            if (state.mode != ConnectionMode.BLUETOOTH) {
                TextButton(onClick = { if (ipInput.isNotBlank()) onManualConnect(ipInput.trim()) }) {
                    Text("Connect IP")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("OK") }
            }
        },
        dismissButton = {
            TextButton(onClick = onScan) { Text("Rescan") }
        }
    )
}


@Composable
fun UpdateAppDialog(
    currentVersion: String,
    info: UpdateInfo?,
    statusText: String,
    progress: Float,
    onDismiss: () -> Unit,
    onUpdateNow: (String) -> Unit
) {
    val newUpdate = info?.takeIf { it.isNewer }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (newUpdate != null) "નવું અપડેટ: v${newUpdate.latestVersion}" else "એપ અપડેટ") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("હાલનું વર્ઝન: v$currentVersion", fontSize = 13.sp)
                if (newUpdate != null) {
                    Text(newUpdate.notes, fontSize = 12.sp)
                }
                if (statusText.isNotBlank()) {
                    Text(statusText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                if (progress == -2f) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (progress >= 0f) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("${(progress * 100).toInt()}%", fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            if (newUpdate != null && progress < 0f) {
                Button(onClick = { onUpdateNow(newUpdate.apkUrl) }) {
                    Text("Update Now")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("OK") }
            }
        },
        dismissButton = {
            if (newUpdate != null && progress < 0f) {
                TextButton(onClick = onDismiss) { Text("પછીથી") }
            }
        }
    )
}
