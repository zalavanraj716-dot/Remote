package com.zalavanraj.remote

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RemoteAppRoot() }
    }
}

private fun <T> List<T>.swapped(i: Int, j: Int): List<T> {
    if (i !in indices || j !in indices || i == j) return this
    val copy = toMutableList()
    val tmp = copy[i]
    copy[i] = copy[j]
    copy[j] = tmp
    return copy
}

@Composable
fun RemoteAppRoot() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val controller = remember { RemoteController(context) }
    val soundEngine = remember { SoundEngine(context) }
    val layoutStore = remember { LayoutStore(context) }
    val uiState by controller.state.collectAsState()
    val scope = rememberCoroutineScope()

    var isNightMode by remember { mutableStateOf(true) }
    var soundEnabled by remember { mutableStateOf(soundEngine.enabled) }
    var showMenuDialog by remember { mutableStateOf(false) }
    var showConnectDialog by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf("") }
    var downloadProgress by remember { mutableStateOf(-1f) }

    var sections by remember { mutableStateOf(layoutStore.load("sec", layoutStore.defaultSections)) }
    var topOrder by remember { mutableStateOf(layoutStore.load("top", layoutStore.defaultTop)) }
    var navOrder by remember { mutableStateOf(layoutStore.load("nav", layoutStore.defaultNav)) }
    var mediaOrder by remember { mutableStateOf(layoutStore.load("med", layoutStore.defaultMedia)) }
    var ottOrder by remember { mutableStateOf(layoutStore.load("ott", layoutStore.defaultOtt)) }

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
        onDispose {
            controller.release()
            soundEngine.release()
        }
    }

    fun moveSection(secId: String, dir: Int) {
        val idx = sections.indexOf(secId)
        val target = idx + dir
        if (idx != -1 && target in sections.indices) {
            sections = sections.swapped(idx, target)
            layoutStore.save("sec", sections)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val p = if (isNightMode) NightPalette else WhitePalette

    MaterialTheme(colorScheme = if (isNightMode) darkColorScheme() else lightColorScheme()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(p.bgTop, p.bgBottom)))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Complete Full-Screen Remote Layout (No scrolling, No extra controls)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 20.dp, end = 20.dp, top = 46.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                sections.forEach { secId ->
                    key(secId) {
                        when (secId) {
                            "TOP" -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    topOrder.forEachIndexed { idx, item ->
                                        key(item) {
                                            DraggableItemBox(
                                                itemKey = item,
                                                onMoveHorizontal = { dir ->
                                                    val cur = topOrder.indexOf(item)
                                                    val next = cur + dir
                                                    if (cur != -1 && next in topOrder.indices) {
                                                        topOrder = topOrder.swapped(cur, next)
                                                        layoutStore.save("top", topOrder)
                                                    }
                                                },
                                                onMoveVertical = { dir -> moveSection("TOP", dir) }
                                            ) {
                                                when (item) {
                                                    "POWER" -> Button3D(
                                                        palette = p, shape = CircleShape, soundEngine = soundEngine,
                                                        soundType = KeySoundType.SPECIAL, size = 56.dp,
                                                        customBrush = Brush.verticalGradient(listOf(p.powerRedTop, p.powerRedBottom)),
                                                        glowColor = Color(0xFFFF8080),
                                                        onClick = { controller.sendKey(RemoteKey.POWER) }
                                                    ) {
                                                        Icon(Icons.Rounded.PowerSettingsNew, "Power", tint = Color.White, modifier = Modifier.size(27.dp))
                                                    }
                                                    "SOURCE" -> Button3D(
                                                        palette = p, shape = RoundedCornerShape(22.dp), soundEngine = soundEngine,
                                                        soundType = KeySoundType.STANDARD, modifier = Modifier.height(48.dp).width(114.dp),
                                                        onClick = { controller.sendKey(RemoteKey.INPUT) }
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(Icons.Rounded.Input, "Source", tint = p.textPrimary, modifier = Modifier.size(19.dp))
                                                            Spacer(Modifier.width(6.dp))
                                                            Text("SOURCE", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                    else -> Button3D(
                                                        palette = p, shape = CircleShape, soundEngine = soundEngine,
                                                        soundType = KeySoundType.STANDARD, size = 56.dp,
                                                        onClick = { controller.sendKey(RemoteKey.MUTE) }
                                                    ) {
                                                        Icon(Icons.Rounded.VolumeOff, "Mute", tint = p.textPrimary, modifier = Modifier.size(25.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            "DPAD" -> {
                                DraggableSectionBox(
                                    sectionKey = "DPAD",
                                    onMoveVertical = { dir -> moveSection("DPAD", dir) }
                                ) { dragging ->
                                    DpadUnit3D(
                                        palette = p,
                                        soundEngine = soundEngine,
                                        isDragging = dragging,
                                        onKey = { controller.sendKey(it) }
                                    )
                                }
                            }

                            "NAV" -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    navOrder.forEach { item ->
                                        key(item) {
                                            DraggableItemBox(
                                                itemKey = item,
                                                onMoveHorizontal = { dir ->
                                                    val cur = navOrder.indexOf(item)
                                                    val next = cur + dir
                                                    if (cur != -1 && next in navOrder.indices) {
                                                        navOrder = navOrder.swapped(cur, next)
                                                        layoutStore.save("nav", navOrder)
                                                    }
                                                },
                                                onMoveVertical = { dir -> moveSection("NAV", dir) }
                                            ) {
                                                when (item) {
                                                    "BACK" -> NavButton3D(Icons.Rounded.ArrowBack, "BACK", p, soundEngine) { controller.sendKey(RemoteKey.BACK) }
                                                    "HOME" -> NavButton3D(Icons.Rounded.Home, "HOME", p, soundEngine) { controller.sendKey(RemoteKey.HOME) }
                                                    else -> NavButton3D(Icons.Rounded.Menu, "MENU", p, soundEngine) { controller.sendKey(RemoteKey.MENU) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            "MEDIA" -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    mediaOrder.forEach { item ->
                                        key(item) {
                                            DraggableItemBox(
                                                itemKey = item,
                                                onMoveHorizontal = { dir ->
                                                    val cur = mediaOrder.indexOf(item)
                                                    val next = cur + dir
                                                    if (cur != -1 && next in mediaOrder.indices) {
                                                        mediaOrder = mediaOrder.swapped(cur, next)
                                                        layoutStore.save("med", mediaOrder)
                                                    }
                                                },
                                                onMoveVertical = { dir -> moveSection("MEDIA", dir) }
                                            ) {
                                                when (item) {
                                                    "VOL" -> Rocker3D("VOL", p, soundEngine,
                                                        onUp = { controller.sendKey(RemoteKey.VOL_UP) },
                                                        onDown = { controller.sendKey(RemoteKey.VOL_DOWN) }
                                                    )
                                                    "CH" -> Rocker3D("CH", p, soundEngine,
                                                        onUp = { controller.sendKey(RemoteKey.CH_UP) },
                                                        onDown = { controller.sendKey(RemoteKey.CH_DOWN) }
                                                    )
                                                    else -> Column(
                                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally
                                                    ) {
                                                        Button3D(palette = p, shape = CircleShape, soundEngine = soundEngine,
                                                            soundType = KeySoundType.OK_ENTER, size = 52.dp,
                                                            onClick = { controller.sendKey(RemoteKey.PLAY_PAUSE) }
                                                        ) {
                                                            Icon(Icons.Rounded.PlayArrow, "Play/Pause", tint = p.accent, modifier = Modifier.size(28.dp))
                                                        }
                                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                            Button3D(palette = p, shape = CircleShape, soundEngine = soundEngine,
                                                                soundType = KeySoundType.ROCKER, size = 46.dp,
                                                                onClick = { controller.sendKey(RemoteKey.REWIND) }
                                                            ) {
                                                                Icon(Icons.Rounded.FastRewind, "Rewind", tint = p.textPrimary, modifier = Modifier.size(21.dp))
                                                            }
                                                            Button3D(palette = p, shape = CircleShape, soundEngine = soundEngine,
                                                                soundType = KeySoundType.ROCKER, size = 46.dp,
                                                                onClick = { controller.sendKey(RemoteKey.FORWARD) }
                                                            ) {
                                                                Icon(Icons.Rounded.FastForward, "Forward", tint = p.textPrimary, modifier = Modifier.size(21.dp))
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            "OTT" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf(0 to 1, 2 to 3).forEach { (leftIdx, rightIdx) ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            listOf(leftIdx, rightIdx).forEach { slot ->
                                                val ottId = ottOrder[slot]
                                                key(ottId) {
                                                    DraggableOttCell(
                                                        ottId = ottId,
                                                        modifier = Modifier.weight(1f),
                                                        onSwapHorizontal = {
                                                            val cur = ottOrder.indexOf(ottId)
                                                            val partner = if (cur % 2 == 0) cur + 1 else cur - 1
                                                            if (cur != -1 && partner in ottOrder.indices) {
                                                                ottOrder = ottOrder.swapped(cur, partner)
                                                                layoutStore.save("ott", ottOrder)
                                                            }
                                                        },
                                                        onSwapVertical = { dir ->
                                                            val cur = ottOrder.indexOf(ottId)
                                                            val target = cur + dir * 2
                                                            if (target in ottOrder.indices) {
                                                                ottOrder = ottOrder.swapped(cur, target)
                                                                layoutStore.save("ott", ottOrder)
                                                            } else {
                                                                moveSection("OTT", dir)
                                                            }
                                                        }
                                                    ) { dragging ->
                                                        when (ottId) {
                                                            "YOUTUBE" -> OttButton3D("YouTube", Color(0xFFFF1E1E), Color(0xFFB30000), soundEngine, Modifier.fillMaxWidth(), dragging) { controller.sendKey(RemoteKey.YOUTUBE) }
                                                            "JIOCINEMA" -> OttButton3D("JioCinema", Color(0xFFEC4899), Color(0xFF9D174D), soundEngine, Modifier.fillMaxWidth(), dragging) { controller.sendKey(RemoteKey.JIOCINEMA) }
                                                            "NETFLIX" -> OttButton3D("NETFLIX", Color(0xFFE50914), Color(0xFF7A040A), soundEngine, Modifier.fillMaxWidth(), dragging) { controller.sendKey(RemoteKey.NETFLIX) }
                                                            else -> OttButton3D("Prime Video", Color(0xFF00A8E1), Color(0xFF005B82), soundEngine, Modifier.fillMaxWidth(), dragging) { controller.sendKey(RemoteKey.PRIME) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ONLY ONE compact button in top-right corner for BT/Wi-Fi/Hotspot/Theme/Sound/Update
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 14.dp)
            ) {
                Button3D(
                    palette = p,
                    shape = CircleShape,
                    soundEngine = soundEngine,
                    soundType = KeySoundType.NAV_BACK,
                    size = 38.dp,
                    onClick = { showMenuDialog = true }
                ) {
                    Icon(Icons.Rounded.Tune, "Controls", tint = p.accent, modifier = Modifier.size(20.dp))
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (uiState.isConnected) Color(0xFF22C55E) else Color(0xFFF59E0B))
                        .border(1.5.dp, p.bgTop, CircleShape)
                )
            }
        }

        if (showMenuDialog) {
            QuickControlDialog(
                state = uiState,
                isNightMode = isNightMode,
                soundEnabled = soundEnabled,
                hasUpdate = updateInfo?.isNewer == true,
                onDismiss = { showMenuDialog = false },
                onSelectMode = { mode ->
                    controller.selectMode(mode)
                    showMenuDialog = false
                    showConnectDialog = true
                },
                onToggleTheme = { isNightMode = !isNightMode },
                onToggleSound = {
                    soundEnabled = !soundEnabled
                    soundEngine.enabled = soundEnabled
                },
                onResetLayout = {
                    layoutStore.resetAll()
                    sections = layoutStore.defaultSections
                    topOrder = layoutStore.defaultTop
                    navOrder = layoutStore.defaultNav
                    mediaOrder = layoutStore.defaultMedia
                    ottOrder = layoutStore.defaultOtt
                    showMenuDialog = false
                },
                onCheckUpdate = {
                    showMenuDialog = false
                    showUpdateDialog = true
                    updateStatus = "અપડેટ ચેક થઈ રહ્યું છે..."
                    scope.launch {
                        val info = AppUpdater.checkForUpdate(context)
                        updateInfo = info
                        updateStatus = when {
                            info == null -> "અપડેટ ચેક ન થઈ શક્યું"
                            info.isNewer -> "નવું અપડેટ ઉપલબ્ધ છે!"
                            else -> "તમારી એપ અપ-ટુ-ડેટ છે (v${info.currentVersion})"
                        }
                    }
                }
            )
        }

        if (showConnectDialog) {
            ConnectTvDialog(
                state = uiState,
                onDismiss = { showConnectDialog = false },
                onScan = { controller.scanForCurrentMode() },
                onSelectDevice = { controller.connectDevice(it); showConnectDialog = false },
                onManualConnect = { ip -> controller.connectManualIp(ip); showConnectDialog = false },
                onToggleAuto = { controller.toggleAutoConnect(it) }
            )
        }

        if (showUpdateDialog) {
            UpdateAppDialog(
                currentVersion = AppUpdater.getCurrentVersion(context),
                info = updateInfo,
                statusText = updateStatus,
                progress = downloadProgress,
                onDismiss = { if (downloadProgress < 0f || downloadProgress >= 1f) showUpdateDialog = false },
                onUpdateNow = { url ->
                    downloadProgress = -2f
                    updateStatus = "નવું APK ડાઉનલોડ થઈ રહ્યું છે..."
                    scope.launch {
                        val msg = AppUpdater.downloadAndInstall(context, url) { pVal -> downloadProgress = pVal }
                        updateStatus = msg
                        downloadProgress = -1f
                    }
                }
            )
        }
    }
}

@Composable
fun DraggableSectionBox(
    sectionKey: String,
    onMoveVertical: (Int) -> Unit,
    content: @Composable (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val moveV by rememberUpdatedState(onMoveVertical)
    var dragX by remember { mutableStateOf(0f) }
    var dragY by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .zIndex(if (dragging) 20f else 0f)
            .graphicsLayer {
                translationX = dragX * 0.25f
                translationY = dragY
                scaleX = if (dragging) 1.05f else 1f
                scaleY = if (dragging) 1.05f else 1f
            }
            .pointerInput(sectionKey) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dragging = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragX += amount.x
                        dragY += amount.y
                        if (dragY > 145f) {
                            moveV(1)
                            dragY -= 145f
                        } else if (dragY < -145f) {
                            moveV(-1)
                            dragY += 145f
                        }
                    },
                    onDragEnd = { dragX = 0f; dragY = 0f; dragging = false },
                    onDragCancel = { dragX = 0f; dragY = 0f; dragging = false }
                )
            }
    ) {
        content(dragging)
    }
}

@Composable
fun DraggableItemBox(
    itemKey: String,
    onMoveHorizontal: (Int) -> Unit,
    onMoveVertical: (Int) -> Unit,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val moveH by rememberUpdatedState(onMoveHorizontal)
    val moveV by rememberUpdatedState(onMoveVertical)
    var dragX by remember { mutableStateOf(0f) }
    var dragY by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .zIndex(if (dragging) 20f else 0f)
            .graphicsLayer {
                translationX = dragX
                translationY = dragY
                scaleX = if (dragging) 1.08f else 1f
                scaleY = if (dragging) 1.08f else 1f
            }
            .pointerInput(itemKey) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dragging = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragX += amount.x
                        dragY += amount.y
                        if (dragX > 120f) {
                            moveH(1); dragX -= 120f
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else if (dragX < -120f) {
                            moveH(-1); dragX += 120f
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else if (dragY > 140f) {
                            moveV(1); dragY -= 140f
                        } else if (dragY < -140f) {
                            moveV(-1); dragY += 140f
                        }
                    },
                    onDragEnd = { dragX = 0f; dragY = 0f; dragging = false },
                    onDragCancel = { dragX = 0f; dragY = 0f; dragging = false }
                )
            }
    ) {
        content()
    }
}

@Composable
fun DraggableOttCell(
    ottId: String,
    modifier: Modifier,
    onSwapHorizontal: () -> Unit,
    onSwapVertical: (Int) -> Unit,
    content: @Composable (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val swapH by rememberUpdatedState(onSwapHorizontal)
    val swapV by rememberUpdatedState(onSwapVertical)
    var dragX by remember { mutableStateOf(0f) }
    var dragY by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .zIndex(if (dragging) 20f else 0f)
            .graphicsLayer {
                translationX = dragX
                translationY = dragY
            }
            .pointerInput(ottId) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dragging = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragX += amount.x
                        dragY += amount.y
                        if (dragX > 130f || dragX < -130f) {
                            swapH()
                            dragX = 0f
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else if (dragY > 95f) {
                            swapV(1)
                            dragY -= 95f
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else if (dragY < -95f) {
                            swapV(-1)
                            dragY += 95f
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onDragEnd = { dragX = 0f; dragY = 0f; dragging = false },
                    onDragCancel = { dragX = 0f; dragY = 0f; dragging = false }
                )
            }
    ) {
        content(dragging)
    }
}

@Composable
fun QuickControlDialog(
    state: RemoteUiState,
    isNightMode: Boolean,
    soundEnabled: Boolean,
    hasUpdate: Boolean,
    onDismiss: () -> Unit,
    onSelectMode: (ConnectionMode) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleSound: () -> Unit,
    onResetLayout: () -> Unit,
    onCheckUpdate: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remote કંટ્રોલ મેનુ", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("સ્ટેટસ: ${state.statusText}", fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(onClick = { onSelectMode(ConnectionMode.BLUETOOTH) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) {
                        Text("BT", fontSize = 12.sp)
                    }
                    FilledTonalButton(onClick = { onSelectMode(ConnectionMode.WIFI) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) {
                        Text("Wi-Fi", fontSize = 12.sp)
                    }
                    FilledTonalButton(onClick = { onSelectMode(ConnectionMode.HOTSPOT) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) {
                        Text("Hotspot", fontSize = 12.sp)
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isNightMode) "Night Mode" else "White Mode", fontSize = 14.sp)
                    Switch(checked = isNightMode, onCheckedChange = { onToggleTheme() })
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Keyboard Sound", fontSize = 14.sp)
                    Switch(checked = soundEnabled, onCheckedChange = { onToggleSound() })
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onResetLayout, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                        Text("Reset Layout", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onCheckUpdate, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                        Text(if (hasUpdate) "Update ★" else "Update", fontSize = 12.sp)
                    }
                }
                Text("ટિપ: કોઈપણ બટન કે D-Pad દબાવી રાખીને (Long-Press) આઘા-પાછા કરી શકાશે.", fontSize = 11.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("બંધ કરો") }
        }
    )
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
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Auto-Connect (TV ચાલુ થતાં જ)", fontSize = 13.sp)
                    Switch(checked = state.autoConnect, onCheckedChange = onToggleAuto)
                }
                if (state.isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (state.discoveredDevices.isEmpty()) {
                    Text(
                        if (state.mode == ConnectionMode.BLUETOOTH) "ફોન Bluetooth માં TV Pair કરી Rescan દબાવો."
                        else "TV શોધી રહ્યું છે... અથવા નીચે IP નાખો.", fontSize = 12.sp
                    )
                } else {
                    state.discoveredDevices.forEach { dev ->
                        OutlinedButton(onClick = { onSelectDevice(dev) }, modifier = Modifier.fillMaxWidth()) {
                            Text("${dev.name} (${dev.address})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (state.mode != ConnectionMode.BLUETOOTH) {
                    OutlinedTextField(value = ipInput, onValueChange = { ipInput = it }, label = { Text("TV IP Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            if (state.mode != ConnectionMode.BLUETOOTH) {
                TextButton(onClick = { if (ipInput.isNotBlank()) onManualConnect(ipInput.trim()) }) { Text("Connect IP") }
            } else {
                TextButton(onClick = onDismiss) { Text("OK") }
            }
        },
        dismissButton = { TextButton(onClick = onScan) { Text("Rescan") } }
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
                if (newUpdate != null) Text(newUpdate.notes, fontSize = 12.sp)
                if (statusText.isNotBlank()) Text(statusText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                if (progress == -2f) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                else if (progress >= 0f) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("${(progress * 100).toInt()}%", fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            if (newUpdate != null && progress < 0f) Button(onClick = { onUpdateNow(newUpdate.apkUrl) }) { Text("Update Now") }
            else TextButton(onClick = onDismiss) { Text("OK") }
        },
        dismissButton = {
            if (newUpdate != null && progress < 0f) TextButton(onClick = onDismiss) { Text("પછીથી") }
        }
    )
}
