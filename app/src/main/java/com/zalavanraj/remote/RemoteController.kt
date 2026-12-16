package com.zalavanraj.remote

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Socket
import java.util.concurrent.Executors

enum class ConnectionMode { BLUETOOTH, WIFI, HOTSPOT }

enum class RemoteKey(val adbKey: Int, val kbCode: Int = 0, val consumerCode: Int = 0, val appPkg: String? = null) {
    POWER(26, consumerCode = 0x0030),
    MUTE(164, consumerCode = 0x00E2),
    INPUT(178, consumerCode = 0x0000),
    UP(19, kbCode = 0x52),
    DOWN(20, kbCode = 0x51),
    LEFT(21, kbCode = 0x50),
    RIGHT(22, kbCode = 0x4F),
    OK(23, kbCode = 0x28),
    BACK(4, consumerCode = 0x0224),
    HOME(3, consumerCode = 0x0223),
    MENU(82, consumerCode = 0x0040),
    VOL_UP(24, consumerCode = 0x00E9),
    VOL_DOWN(25, consumerCode = 0x00EA),
    CH_UP(166, consumerCode = 0x009C),
    CH_DOWN(167, consumerCode = 0x009D),
    REWIND(89, consumerCode = 0x00B4),
    PLAY_PAUSE(85, consumerCode = 0x00CD),
    FORWARD(90, consumerCode = 0x00B3),
    YOUTUBE(0, appPkg = "com.google.android.youtube.tv"),
    JIOCINEMA(0, appPkg = "com.jio.media.ondemand"),
    NETFLIX(0, appPkg = "com.netflix.ninja"),
    PRIME(0, appPkg = "com.amazon.amazonvideo.livingroom")
}

data class TvDevice(
    val name: String,
    val address: String,
    val mode: ConnectionMode,
    val port: Int = 5555,
    val tag: String = ""
)

data class RemoteUiState(
    val mode: ConnectionMode = ConnectionMode.WIFI,
    val isConnected: Boolean = false,
    val isScanning: Boolean = false,
    val autoConnect: Boolean = true,
    val connectedDevice: TvDevice? = null,
    val statusText: String = "TV શોધી રહ્યું છે...",
    val discoveredDevices: List<TvDevice> = emptyList()
)

class RemoteController(private val context: Context) {
    private val prefs = context.getSharedPreferences("remote_prefs", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val adbClient = AdbClient(context)
    private val _state = MutableStateFlow(RemoteUiState())
    val state: StateFlow<RemoteUiState> = _state

    private var hidDevice: BluetoothHidDevice? = null
    private var btConnectedHost: BluetoothDevice? = null
    private var btAdapter: BluetoothAdapter? = null
    private var nsdManager: NsdManager? = null
    private val nsdListeners = mutableListOf<NsdManager.DiscoveryListener>()
    private var btReceiverRegistered = false
    private var scanJob: Job? = null
    private var autoLoopJob: Job? = null

    private val hidDescriptor = intArrayOf(
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x01,
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
        0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
        0xC0,
        0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, 0x02,
        0x19, 0x00, 0x2A, 0x3C, 0x02, 0x15, 0x00, 0x26, 0x3C, 0x02, 0x95, 0x01, 0x75, 0x10, 0x81, 0x00,
        0xC0
    ).map { it.toByte() }.toByteArray()

    private val btReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        @Suppress("DEPRECATION")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val dev = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                    val name = dev.name ?: return
                    addDiscoveredDevice(TvDevice(name, dev.address, ConnectionMode.BLUETOOTH, 0, "Nearby"))
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    if (_state.value.mode == ConnectionMode.BLUETOOTH) {
                        _state.value = _state.value.copy(isScanning = false)
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val dev = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                    val bond = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    if (bond == BluetoothDevice.BOND_BONDED) {
                        connectBluetoothByMac(dev.address)
                    }
                }
            }
        }
    }

    init {
        val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        btAdapter = btMgr?.adapter
        nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        val savedMode = prefs.getString("mode", ConnectionMode.WIFI.name) ?: ConnectionMode.WIFI.name
        _state.value = _state.value.copy(mode = runCatching { ConnectionMode.valueOf(savedMode) }.getOrDefault(ConnectionMode.WIFI))
        registerBtReceiver()
        setupBluetoothHid()
        startAutoConnectLoop()
    }

    fun isBluetoothEnabled(): Boolean = btAdapter?.isEnabled == true

    fun isWifiEnabled(): Boolean {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        return wm?.isWifiEnabled == true
    }

    fun isHotspotEnabled(): Boolean {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val byReflect = runCatching {
            val m = wm?.javaClass?.getDeclaredMethod("isWifiApEnabled")
            m?.isAccessible = true
            m?.invoke(wm) as? Boolean == true
        }.getOrDefault(false)
        if (byReflect) return true
        return getActiveSubnets(onlyHotspot = true).isNotEmpty()
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerBtReceiver() {
        if (btReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(btReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(btReceiver, filter)
            }
            btReceiverRegistered = true
        }
    }

    fun selectMode(mode: ConnectionMode) {
        prefs.edit().putString("mode", mode.name).apply()
        _state.value = _state.value.copy(
            mode = mode, isConnected = false, connectedDevice = null, discoveredDevices = emptyList(),
            statusText = when (mode) {
                ConnectionMode.BLUETOOTH -> "Bluetooth TV શોધી રહ્યું છે..."
                ConnectionMode.WIFI -> "Wi-Fi પર TV શોધી રહ્યું છે..."
                ConnectionMode.HOTSPOT -> "Hotspot પર કનેક્ટેડ TV શોધી રહ્યું છે..."
            }
        )
        scanForCurrentMode()
    }

    fun toggleAutoConnect(enabled: Boolean) {
        _state.value = _state.value.copy(autoConnect = enabled)
    }

    fun scanForCurrentMode() {
        when (_state.value.mode) {
            ConnectionMode.BLUETOOTH -> scanBluetoothDevices()
            ConnectionMode.WIFI -> { startNsdDiscovery(); scanNetwork(ConnectionMode.WIFI) }
            ConnectionMode.HOTSPOT -> { startNsdDiscovery(); scanNetwork(ConnectionMode.HOTSPOT) }
        }
    }

    private fun startAutoConnectLoop() {
        autoLoopJob?.cancel()
        autoLoopJob = scope.launch {
            while (isActive) {
                if (_state.value.autoConnect && !_state.value.isConnected) {
                    val mode = _state.value.mode
                    if (mode == ConnectionMode.BLUETOOTH && isBluetoothEnabled()) {
                        prefs.getString("last_bt_mac", null)?.let { connectBluetoothByMac(it, silent = true) }
                    } else if (mode != ConnectionMode.BLUETOOTH) {
                        val lastIp = prefs.getString("last_tv_ip", null)
                        if (lastIp != null && checkPortOpen(lastIp, 8765, 350)) {
                            _state.value = _state.value.copy(
                                isConnected = true,
                                connectedDevice = TvDevice("Android TV", lastIp, mode, 8765, "TV Receiver"),
                                statusText = "Auto-Connected ($lastIp)"
                            )
                        } else if (lastIp != null && checkPortOpen(lastIp, 5555, 350)) {
                            if (adbClient.connect(lastIp, 5555)) {
                                _state.value = _state.value.copy(
                                    isConnected = true,
                                    connectedDevice = TvDevice("Android TV", lastIp, mode, 5555, "ADB Ready"),
                                    statusText = "Auto-Connected ($lastIp)"
                                )
                            }
                        }
                    }
                }
                delay(4500)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun setupBluetoothHid() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val adapter = btAdapter ?: return
        runCatching {
            adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    if (profile == BluetoothProfile.HID_DEVICE) {
                        hidDevice = proxy as BluetoothHidDevice
                        val sdp = BluetoothHidDeviceAppSdpSettings(
                            "TV Remote", "Bluetooth TV Remote", "Zalavanraj",
                            BluetoothHidDevice.SUBCLASS1_COMBO, hidDescriptor
                        )
                        hidDevice?.registerApp(sdp, null, null, Executors.newSingleThreadExecutor(), object : BluetoothHidDevice.Callback() {
                            override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
                                if (state == BluetoothProfile.STATE_CONNECTED) {
                                    btConnectedHost = device
                                    prefs.edit().putString("last_bt_mac", device.address).apply()
                                    _state.value = _state.value.copy(
                                        mode = ConnectionMode.BLUETOOTH, isConnected = true,
                                        connectedDevice = TvDevice(device.name ?: "Bluetooth TV", device.address, ConnectionMode.BLUETOOTH, 0, "Connected"),
                                        statusText = "BT Connected: ${device.name ?: device.address}"
                                    )
                                } else if (state == BluetoothProfile.STATE_DISCONNECTED && _state.value.mode == ConnectionMode.BLUETOOTH) {
                                    btConnectedHost = null
                                    _state.value = _state.value.copy(isConnected = false, statusText = "BT Disconnected")
                                }
                            }
                        })
                    }
                }
                override fun onServiceDisconnected(profile: Int) { hidDevice = null }
            }, BluetoothProfile.HID_DEVICE)
        }
    }

    @SuppressLint("MissingPermission")
    fun scanBluetoothDevices() {
        if (!isBluetoothEnabled()) {
            _state.value = _state.value.copy(isScanning = false, statusText = "પહેલા ફોનનું Bluetooth ચાલુ કરો")
            return
        }
        if (hidDevice == null) setupBluetoothHid()
        runCatching {
            val paired = btAdapter?.bondedDevices?.map {
                TvDevice(it.name ?: "Bluetooth Device", it.address, ConnectionMode.BLUETOOTH, 0, "Paired")
            } ?: emptyList()
            _state.value = _state.value.copy(
                isScanning = true,
                discoveredDevices = paired,
                statusText = if (paired.isEmpty()) "Nearby TV સ્કેન થાય છે... અથવા નીચે 'TV Pair (Visible)' દબાવો" else "${paired.size} Paired + Nearby સ્કેન ચાલુ છે"
            )
            if (btAdapter?.isDiscovering == true) btAdapter?.cancelDiscovery()
            btAdapter?.startDiscovery()
        }.onFailure {
            _state.value = _state.value.copy(isScanning = false, statusText = "Bluetooth & Location પરમિશન આપો")
        }
    }

    @SuppressLint("MissingPermission")
    fun connectBluetoothByMac(mac: String, silent: Boolean = false) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !isBluetoothEnabled()) return
        runCatching {
            if (btAdapter?.isDiscovering == true) btAdapter?.cancelDiscovery()
            val dev = btAdapter?.getRemoteDevice(mac) ?: return
            prefs.edit().putString("last_bt_mac", mac).apply()
            if (dev.bondState != BluetoothDevice.BOND_BONDED) {
                if (!silent) {
                    _state.value = _state.value.copy(statusText = "Pair રિક્વેસ્ટ મોકલી — TV પર OK દબાવો")
                    dev.createBond()
                }
                return
            }
            if (hidDevice == null) setupBluetoothHid()
            val ok = hidDevice?.connect(dev) == true
            if (!silent) {
                _state.value = _state.value.copy(
                    statusText = if (ok) "Bluetooth Remote કનેક્ટ થાય છે..." else "TV પર 'Pair Remote' ખોલી નીચે 'TV Pair (Visible)' દબાવો"
                )
            }
        }
    }

    fun connectManualIp(ip: String, port: Int = 8765) {
        scope.launch {
            _state.value = _state.value.copy(statusText = "$ip સાથે કનેક્ટ થાય છે...")
            if (checkPortOpen(ip, 8765, 900)) {
                prefs.edit().putString("last_tv_ip", ip).putInt("last_tv_port", 8765).apply()
                _state.value = _state.value.copy(
                    isConnected = true,
                    connectedDevice = TvDevice("Daiwa Android TV", ip, _state.value.mode, 8765, "TV Receiver"),
                    statusText = "Connected: $ip (TV Receiver)"
                )
                return@launch
            }
            val portOpen = checkPortOpen(ip, 5555, 800)
            if (!portOpen) {
                val alive = checkPortOpen(ip, 6466, 500) || checkPortOpen(ip, 8008, 500) || isHostAlive(ip, 450)
                _state.value = _state.value.copy(
                    isConnected = false,
                    statusText = if (alive) "$ip પર TV મળ્યું, પણ TV માં USB/Network Debugging ચાલુ નથી" else "$ip પર કોઈ TV મળ્યું નથી"
                )
                return@launch
            }
            val authed = adbClient.connect(ip, port) {
                _state.value = _state.value.copy(statusText = "TV સ્ક્રીન પર 'Allow USB debugging' માં OK દબાવો!")
            }
            if (authed) {
                prefs.edit().putString("last_tv_ip", ip).apply()
                _state.value = _state.value.copy(
                    isConnected = true,
                    connectedDevice = TvDevice("Android TV", ip, _state.value.mode, port, "ADB Ready"),
                    statusText = "Connected: $ip"
                )
            } else {
                _state.value = _state.value.copy(statusText = "TV પર Allow દબાવ્યું નથી — ફરી Connect દબાવો")
            }
        }
    }

    fun connectDevice(device: TvDevice) {
        if (device.mode == ConnectionMode.BLUETOOTH) connectBluetoothByMac(device.address)
        else connectManualIp(device.address, device.port)
    }

    @Suppress("DEPRECATION")
    private fun startNsdDiscovery() {
        nsdListeners.forEach { runCatching { nsdManager?.stopServiceDiscovery(it) } }
        nsdListeners.clear()
        listOf("_androidtvremote2._tcp.", "_googlecast._tcp.", "_adb._tcp.").forEach { serviceType ->
            runCatching {
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(regType: String) {}
                    override fun onServiceFound(service: NsdServiceInfo) {
                        nsdManager?.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(si: NsdServiceInfo, code: Int) {}
                            override fun onServiceResolved(si: NsdServiceInfo) {
                                val ip = si.host?.hostAddress ?: return
                                val tag = if (serviceType.contains("adb")) "ADB Ready" else "TV મળ્યું"
                                addDiscoveredDevice(TvDevice(si.serviceName, ip, _state.value.mode, 5555, tag))
                            }
                        })
                    }
                    override fun onServiceLost(service: NsdServiceInfo) {}
                    override fun onDiscoveryStopped(st: String) {}
                    override fun onStartDiscoveryFailed(st: String, code: Int) {}
                    override fun onStopDiscoveryFailed(st: String, code: Int) {}
                }
                nsdListeners.add(listener)
                nsdManager?.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            }
        }
    }

    private fun scanNetwork(mode: ConnectionMode) {
        scanJob?.cancel()
        scanJob = scope.launch {
            _state.value = _state.value.copy(isScanning = true)
            val subnets = getActiveSubnets(onlyHotspot = (mode == ConnectionMode.HOTSPOT)).ifEmpty {
                getActiveSubnets(onlyHotspot = false)
            }
            if (subnets.isEmpty()) {
                _state.value = _state.value.copy(
                    isScanning = false,
                    statusText = if (mode == ConnectionMode.HOTSPOT) "પહેલા ફોનનું Hotspot ચાલુ કરી TV જોડો" else "પહેલા ફોનનું Wi-Fi ચાલુ કરો"
                )
                return@launch
            }

            // 0. Fast UDP broadcast for Remote TV Receiver (port 8766)
            launch { discoverTvReceiverUdp(mode) }

            // 1. Fast ARP table check (works on many phones)
            readArpIps().forEach { ip ->
                launch { probeIp(ip, mode, deepPing = true) }
            }

            // 2. Full subnet scan (skip phone's own IP)
            subnets.forEach { (prefix, myLast) ->
                (1..254).filter { it != myLast }.chunked(28).forEach { chunk ->
                    chunk.map { last ->
                        async { probeIp("$prefix.$last", mode, deepPing = (mode == ConnectionMode.HOTSPOT)) }
                    }.awaitAll()
                }
            }

            _state.value = _state.value.copy(
                isScanning = false,
                statusText = if (_state.value.discoveredDevices.isEmpty())
                    "કોઈ TV મળ્યું નથી — TV તમારા ${if (mode == ConnectionMode.HOTSPOT) "Hotspot" else "Wi-Fi"} સાથે જોડાયેલું છે?"
                else "${_state.value.discoveredDevices.size} ડિવાઇસ મળ્યા — નામ પર ટચ કરી કનેક્ટ કરો"
            )
        }
    }

    private fun probeIp(ip: String, mode: ConnectionMode, deepPing: Boolean) {
        val rxOpen = checkPortOpen(ip, 8765, 240)
        val adbOpen = if (!rxOpen) checkPortOpen(ip, 5555, 220) else false
        val tvPort = if (!rxOpen && !adbOpen) checkPortOpen(ip, 6466, 200) || checkPortOpen(ip, 8008, 200) else false
        val reachable = if (!rxOpen && !adbOpen && !tvPort && deepPing) isHostAlive(ip, 240) else false
        if (rxOpen || adbOpen || tvPort || reachable) {
            val host = runCatching {
                val h = InetAddress.getByName(ip).canonicalHostName
                if (h.isNullOrBlank() || h == ip) "Android TV" else h.removeSuffix(".local")
            }.getOrDefault("Android TV")
            val port = if (rxOpen) 8765 else 5555
            val tag = when {
                rxOpen -> "TV Receiver Ready"
                adbOpen -> "ADB Ready"
                tvPort -> "TV (Receiver નાખો)"
                else -> "Connected Device"
            }
            addDiscoveredDevice(TvDevice(host, ip, mode, port, tag))
        }
    }

    private fun readArpIps(): List<String> = runCatching {
        File("/proc/net/arp").readLines().drop(1).mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size >= 4 && parts[2] != "0x0" && parts[3] != "00:00:00:00:00:00") parts[0] else null
        }
    }.getOrDefault(emptyList())

    private fun getActiveSubnets(onlyHotspot: Boolean): List<Pair<String, Int>> {
        val out = linkedSetOf<Pair<String, Int>>()
        runCatching {
            val ifs = NetworkInterface.getNetworkInterfaces()
            while (ifs.hasMoreElements()) {
                val nif = ifs.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val n = nif.name.lowercase()
                if (n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("pdp") || n.startsWith("tun")) continue
                val isAp = n.contains("ap") || n.startsWith("swlan") || n == "wlan1" || n.contains("tether")
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        val ip = a.hostAddress ?: continue
                        val parts = ip.split(".")
                        if (parts.size == 4) {
                            val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
                            val last = parts[3].toIntOrNull() ?: 1
                            if (!onlyHotspot || isAp || prefix == "192.168.43") {
                                out.add(prefix to last)
                            }
                        }
                    }
                }
            }
        }
        return out.toList()
    }

    private fun addDiscoveredDevice(device: TvDevice) {
        val current = _state.value.discoveredDevices.toMutableList()
        val idx = current.indexOfFirst { it.address == device.address }
        if (idx == -1) {
            current.add(device)
        } else if (device.tag == "ADB Ready" || (current[idx].name == "Android TV" && device.name != "Android TV")) {
            current[idx] = device
        }
        _state.value = _state.value.copy(discoveredDevices = current)
    }

    private fun checkPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(ip, port), timeoutMs); true }
    } catch (_: Exception) { false }

    private fun isHostAlive(ip: String, timeoutMs: Int): Boolean = try {
        InetAddress.getByName(ip).isReachable(timeoutMs)
    } catch (_: Exception) { false }

    @SuppressLint("MissingPermission")
    fun sendKey(key: RemoteKey) {
        scope.launch {
            val st = _state.value
            if (st.mode == ConnectionMode.BLUETOOTH && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val host = btConnectedHost
                val hid = hidDevice
                if (host != null && hid != null) {
                    if (key.kbCode != 0) {
                        hid.sendReport(host, 1, byteArrayOf(0, 0, key.kbCode.toByte(), 0, 0, 0, 0, 0))
                        delay(40)
                        hid.sendReport(host, 1, ByteArray(8))
                    } else if (key.consumerCode != 0) {
                        val lo = (key.consumerCode and 0xFF).toByte()
                        val hi = ((key.consumerCode shr 8) and 0xFF).toByte()
                        hid.sendReport(host, 2, byteArrayOf(lo, hi))
                        delay(40)
                        hid.sendReport(host, 2, byteArrayOf(0, 0))
                    } else if (key.appPkg != null) {
                        _state.value = st.copy(statusText = "એપ ખોલવા Wi-Fi/Hotspot વાપરો")
                    }
                    return@launch
                }
            }
            val ip = st.connectedDevice?.address ?: prefs.getString("last_tv_ip", null)
            val port = st.connectedDevice?.port ?: prefs.getInt("last_tv_port", 8765)
            if (ip != null && port == 8765) {
                val payload = if (key.appPkg != null) "APP:${key.appPkg}\n" else "KEY:${key.name}\n"
                val ok = sendTvReceiverCommand(ip, payload)
                if (!ok) _state.value = _state.value.copy(isConnected = false, statusText = "TV Receiver બંધ છે — TV માં ચેક કરો")
                return@launch
            }
            if (ip != null) {
                val cmd = if (key.appPkg != null) {
                    "monkey -p ${key.appPkg} -c android.intent.category.LEANBACK_LAUNCHER 1 || monkey -p ${key.appPkg} 1"
                } else {
                    "input keyevent ${key.adbKey}"
                }
                val ok = adbClient.execShell(ip, 5555, cmd) {
                    _state.value = _state.value.copy(statusText = "TV સ્ક્રીન પર 'Allow USB debugging' માં OK દબાવો!")
                }
                if (!ok) {
                    _state.value = _state.value.copy(isConnected = false, statusText = "કનેક્શન તૂટી ગયું — ફરી કનેક્ટ કરો")
                }
            } else {
                _state.value = st.copy(statusText = "ઉપર ખૂણાના મેનુમાંથી TV કનેક્ટ કરો")
            }
        }
    }

    private fun discoverTvReceiverUdp(mode: ConnectionMode) {
        runCatching {
            DatagramSocket().use { sock ->
                sock.broadcast = true
                sock.soTimeout = 1200
                val data = "REMOTE_TV_DISCOVER".toByteArray()
                sock.send(DatagramPacket(data, data.size, InetAddress.getByName("255.255.255.255"), 8766))
                val buf = ByteArray(256)
                val end = System.currentTimeMillis() + 1400
                while (System.currentTimeMillis() < end) {
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val msg = String(pkt.data, 0, pkt.length).trim()
                    if (msg.startsWith("REMOTE_TV_HERE|")) {
                        val parts = msg.split("|")
                        val name = parts.getOrElse(1) { "Android TV" }
                        val ip = pkt.address.hostAddress ?: continue
                        val tv = TvDevice(name, ip, mode, 8765, "TV Receiver Ready")
                        addDiscoveredDevice(tv)
                        if (_state.value.autoConnect && !_state.value.isConnected) {
                            prefs.edit().putString("last_tv_ip", ip).putInt("last_tv_port", 8765).apply()
                            _state.value = _state.value.copy(
                                isConnected = true, connectedDevice = tv, statusText = "Auto-Connected: $name"
                            )
                        }
                    }
                }
            }
        }
    }

    private fun sendTvReceiverCommand(ip: String, payload: String): Boolean = try {
        Socket().use { s ->
            s.connect(InetSocketAddress(ip, 8765), 700)
            s.getOutputStream().write(payload.toByteArray())
            s.getOutputStream().flush()
            true
        }
    } catch (_: Exception) { false }

    fun release() {
        scanJob?.cancel()
        autoLoopJob?.cancel()
        adbClient.close()
        scope.cancel()
        nsdListeners.forEach { runCatching { nsdManager?.stopServiceDiscovery(it) } }
        if (btReceiverRegistered) {
            runCatching { context.unregisterReceiver(btReceiver) }
            btReceiverRegistered = false
        }
    }
}
