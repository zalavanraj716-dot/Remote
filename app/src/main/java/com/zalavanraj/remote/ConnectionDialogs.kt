package com.zalavanraj.remote

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun openPhoneSettingForMode(
    context: Context,
    mode: ConnectionMode,
    launchIntent: (Intent) -> Unit
) {
    when (mode) {
        ConnectionMode.BLUETOOTH -> {
            runCatching { launchIntent(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                .onFailure { runCatching { launchIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }
        }
        ConnectionMode.WIFI -> {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_WIFI)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }
            runCatching { launchIntent(intent) }
                .onFailure { runCatching { launchIntent(Intent(Settings.ACTION_WIFI_SETTINGS)) } }
        }
        ConnectionMode.HOTSPOT -> {
            runCatching { launchIntent(Intent("android.settings.TETHER_SETTINGS")) }
                .onFailure { runCatching { launchIntent(Intent(Settings.ACTION_WIRELESS_SETTINGS)) } }
        }
    }
}

fun makePhoneVisibleForTvBluetooth(launchIntent: (Intent) -> Unit) {
    val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
        putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
    }
    runCatching { launchIntent(intent) }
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
                        Text("Bluetooth", fontSize = 11.sp)
                    }
                    FilledTonalButton(onClick = { onSelectMode(ConnectionMode.WIFI) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) {
                        Text("Wi-Fi", fontSize = 11.sp)
                    }
                    FilledTonalButton(onClick = { onSelectMode(ConnectionMode.HOTSPOT) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) {
                        Text("Hotspot", fontSize = 11.sp)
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
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("બંધ કરો") } }
    )
}

@Composable
fun ConnectTvDialog(
    state: RemoteUiState,
    isRadioOn: Boolean,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onMakeBtVisible: () -> Unit,
    onScan: () -> Unit,
    onSelectDevice: (TvDevice) -> Unit,
    onManualConnect: (String) -> Unit,
    onToggleAuto: (Boolean) -> Unit
) {
    var ipInput by remember { mutableStateOf(state.connectedDevice?.address ?: "192.168.43.") }
    val modeTitle = when (state.mode) {
        ConnectionMode.BLUETOOTH -> "Bluetooth"
        ConnectionMode.WIFI -> "Wi-Fi"
        ConnectionMode.HOTSPOT -> "Hotspot"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$modeTitle કનેક્શન (${if (isRadioOn) "ON" else "OFF"})") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onOpenSettings, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                        Text(if (isRadioOn) "$modeTitle Settings" else "$modeTitle ON કરો", fontSize = 12.sp)
                    }
                    if (state.mode == ConnectionMode.BLUETOOTH) {
                        Button(onClick = onMakeBtVisible, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                            Text("TV Pair (Visible)", fontSize = 11.sp)
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Auto-Connect", fontSize = 13.sp)
                    Switch(checked = state.autoConnect, onCheckedChange = onToggleAuto)
                }

                Text(state.statusText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                if (state.isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

                if (state.discoveredDevices.isNotEmpty()) {
                    state.discoveredDevices.forEach { dev ->
                        OutlinedButton(onClick = { onSelectDevice(dev) }, modifier = Modifier.fillMaxWidth()) {
                            val label = if (dev.tag.isNotBlank()) "${dev.name} [${dev.tag}] (${dev.address})" else "${dev.name} (${dev.address})"
                            Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (state.mode == ConnectionMode.BLUETOOTH) {
                    Text("રિમોટ-ઓન્લી TV માટે: ઉપર 'TV Pair (Visible)' દબાવી TV માં Pair Remote/Accessory ખોલો — ત્યાં ફોનનું નામ દેખાશે.", fontSize = 11.sp)
                } else {
                    Text("Wi-Fi/Hotspot ટિપ: TV માં Developer Options → USB/Network Debugging ON રાખો.", fontSize = 11.sp)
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
                TextButton(onClick = { if (ipInput.isNotBlank()) onManualConnect(ipInput.trim()) }) { Text("Connect IP") }
            } else {
                TextButton(onClick = onDismiss) { Text("OK") }
            }
        },
        dismissButton = { TextButton(onClick = onScan) { Text("Rescan") } }
    )
}
