package com.zalavanraj.remote

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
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

data class TvDevice(val name: String, val address: String, val mode: ConnectionMode, val port: Int = 5555)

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

    private val _state = MutableStateFlow(RemoteUiState())
    val state: StateFlow<RemoteUiState> = _state

    private var hidDevice: BluetoothHidDevice? = null
    private var btConnectedHost: BluetoothDevice? = null
    private var btAdapter: BluetoothAdapter? = null
    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.DiscoveryListener? = null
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

    init {
        val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        btAdapter = btMgr?.adapter
        nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        val savedMode = prefs.getString("mode", ConnectionMode.WIFI.name) ?: ConnectionMode.WIFI.name
        _state.value = _state.value.copy(mode = runCatching { ConnectionMode.valueOf(savedMode) }.getOrDefault(ConnectionMode.WIFI))
        setupBluetoothHid()
        startAutoConnectLoop()
    }

    fun selectMode(mode: ConnectionMode) {
        prefs.edit().putString("mode", mode.name).apply()
        _state.value = _state.value.copy(
            mode = mode,
            isConnected = false,
            connectedDevice = null,
            discoveredDevices = emptyList(),
            statusText = when (mode) {
                ConnectionMode.BLUETOOTH -> "Bluetooth TV શોધી રહ્યું છે..."
                ConnectionMode.WIFI -> "Wi-Fi પર Android TV શોધી રહ્યું છે..."
                ConnectionMode.HOTSPOT -> "Hotspot પર TV સ્કેન થઈ રહ્યું છે..."
            }
        )
        scanForCurrentMode()
    }

    fun toggleAutoConnect(enabled: Boolean) {
        _state.value = _state.value.copy(autoConnect = enabled)
    }

    fun scanForCurrentMode() {
        when (_state.value.mode) {
            ConnectionMode.BLUETOOTH -> loadPairedBluetoothDevices()
            ConnectionMode.WIFI -> {
                startNsdDiscovery()
                scanSubnet(ConnectionMode.WIFI)
            }
            ConnectionMode.HOTSPOT -> scanSubnet(ConnectionMode.HOTSPOT)
        }
    }

    private fun startAutoConnectLoop() {
        autoLoopJob?.cancel()
        autoLoopJob = scope.launch {
            while (isActive) {
                if (_state.value.autoConnect && !_state.value.isConnected) {
                    val mode = _state.value.mode
                    if (mode == ConnectionMode.BLUETOOTH) {
                        val lastMac = prefs.getString("last_bt_mac", null)
                        if (lastMac != null) connectBluetoothByMac(lastMac)
                    } else {
                        val lastIp = prefs.getString("last_tv_ip", null)
                        val lastPort = prefs.getInt("last_tv_port", 5555)
                        if (lastIp != null && checkPortOpen(lastIp, lastPort, 450)) {
                            _state.value = _state.value.copy(
                                isConnected = true,
                                connectedDevice = TvDevice("Android TV", lastIp, mode, lastPort),
                                statusText = "Auto-Connected ($lastIp)"
                            )
                        } else if (!_state.value.isScanning) {
                            scanSubnet(mode, autoJoin = true)
                        }
                    }
                }
                delay(4000)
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
                            "Remote TV", "Android TV Remote", "Zalavanraj",
                            BluetoothHidDevice.SUBCLASS1_COMBO, hidDescriptor
                        )
                        hidDevice?.registerApp(sdp, null, null, Executors.newSingleThreadExecutor(), object : BluetoothHidDevice.Callback() {
                            override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
                                if (state == BluetoothProfile.STATE_CONNECTED) {
                                    btConnectedHost = device
                                    prefs.edit().putString("last_bt_mac", device.address).apply()
                                    _state.value = _state.value.copy(
                                        mode = ConnectionMode.BLUETOOTH,
                                        isConnected = true,
                                        connectedDevice = TvDevice(device.name ?: "Bluetooth TV", device.address, ConnectionMode.BLUETOOTH),
                                        statusText = "BT Connected: ${device.name ?: device.address}"
                                    )
                                } else if (state == BluetoothProfile.STATE_DISCONNECTED && _state.value.mode == ConnectionMode.BLUETOOTH) {
                                    btConnectedHost = null
                                    _state.value = _state.value.copy(isConnected = false, statusText = "BT Disconnected — Auto-waiting")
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
    fun loadPairedBluetoothDevices() {
        runCatching {
            val paired = btAdapter?.bondedDevices?.map {
                TvDevice(it.name ?: "Bluetooth Device", it.address, ConnectionMode.BLUETOOTH)
            } ?: emptyList()
            _state.value = _state.value.copy(
                discoveredDevices = paired,
                statusText = if (paired.isEmpty()) "પહેલા ફોન Bluetooth માં TV Pair કરો" else "${paired.size} Paired ડિવાઇસ મળ્યા"
            )
        }.onFailure {
            _state.value = _state.value.copy(statusText = "Bluetooth Permission આપો")
        }
    }

    @SuppressLint("MissingPermission")
    fun connectBluetoothByMac(mac: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        runCatching {
            val dev = btAdapter?.getRemoteDevice(mac) ?: return
            prefs.edit().putString("last_bt_mac", mac).apply()
            hidDevice?.connect(dev)
            _state.value = _state.value.copy(statusText = "Bluetooth કનેક્ટ થઈ રહ્યું છે...")
        }
    }

    fun connectManualIp(ip: String, port: Int = 5555) {
        scope.launch {
            _state.value = _state.value.copy(statusText = "$ip સાથે કનેક્ટ થઈ રહ્યું છે...")
            val activePort = when {
                checkPortOpen(ip, port, 700) -> port
                checkPortOpen(ip, 6466, 700) -> 6466
                else -> -1
            }
            if (activePort != -1) {
                prefs.edit().putString("last_tv_ip", ip).putInt("last_tv_port", activePort).apply()
                _state.value = _state.value.copy(
                    isConnected = true,
                    connectedDevice = TvDevice("Android TV", ip, _state.value.mode, activePort),
                    statusText = "Connected: $ip ($activePort)"
                )
            } else {
                _state.value = _state.value.copy(statusText = "$ip પર TV મળ્યું નથી (IP/Wi-Fi તપાસો)")
            }
        }
    }

    fun connectDevice(device: TvDevice) {
        if (device.mode == ConnectionMode.BLUETOOTH) {
            connectBluetoothByMac(device.address)
        } else {
            connectManualIp(device.address, device.port)
        }
    }

    @Suppress("DEPRECATION")
    private fun startNsdDiscovery() {
        runCatching {
            nsdListener?.let { runCatching { nsdManager?.stopServiceDiscovery(it) } }
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    nsdManager?.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(si: NsdServiceInfo, code: Int) {}
                        override fun onServiceResolved(si: NsdServiceInfo) {
                            val ip = si.host?.hostAddress ?: return
                            val tv = TvDevice(si.serviceName, ip, _state.value.mode, si.port)
                            addDiscoveredDevice(tv)
                        }
                    })
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            nsdListener = listener
            nsdManager?.discoverServices("_androidtvremote2._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun scanSubnet(mode: ConnectionMode, autoJoin: Boolean = false) {
        scope.launch {
            _state.value = _state.value.copy(isScanning = true)
            val prefixes = getLocalSubnetPrefixes(mode)
            val found = mutableListOf<TvDevice>()
            prefixes.forEach { prefix ->
                (1..254).chunked(32).forEach { chunk ->
                    chunk.map { last ->
                        async {
                            val ip = "$prefix.$last"
                            when {
                                checkPortOpen(ip, 5555, 160) -> TvDevice("Android TV (ADB)", ip, mode, 5555)
                                checkPortOpen(ip, 6466, 160) -> TvDevice("Android TV", ip, mode, 6466)
                                else -> null
                            }
                        }
                    }.awaitAll().filterNotNull().forEach { tv ->
                        found.add(tv)
                        addDiscoveredDevice(tv)
                    }
                }
            }
            _state.value = _state.value.copy(isScanning = false)
            if (autoJoin && found.isNotEmpty() && !_state.value.isConnected) {
                val first = found.first()
                prefs.edit().putString("last_tv_ip", first.address).putInt("last_tv_port", first.port).apply()
                _state.value = _state.value.copy(
                    isConnected = true,
                    connectedDevice = first,
                    statusText = "Auto-Connected: ${first.address}"
                )
            } else if (!_state.value.isConnected && found.isEmpty()) {
                _state.value = _state.value.copy(statusText = "TV મળ્યું નથી — TV ચાલુ થતાં જ Auto-Connect થશે")
            }
        }
    }

    private fun addDiscoveredDevice(device: TvDevice) {
        val current = _state.value.discoveredDevices.toMutableList()
        if (current.none { it.address == device.address }) {
            current.add(device)
            _state.value = _state.value.copy(discoveredDevices = current)
        }
    }

    private fun getLocalSubnetPrefixes(mode: ConnectionMode): List<String> {
        val result = mutableSetOf<String>()
        if (mode == ConnectionMode.HOTSPOT) result.add("192.168.43")
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val parts = ip.split(".")
                        if (parts.size == 4) result.add("${parts[0]}.${parts[1]}.${parts[2]}")
                    }
                }
            }
        }
        return result.toList()
    }

    private fun checkPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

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
                        delay(45)
                        hid.sendReport(host, 1, ByteArray(8))
                    } else if (key.consumerCode != 0) {
                        val lo = (key.consumerCode and 0xFF).toByte()
                        val hi = ((key.consumerCode shr 8) and 0xFF).toByte()
                        hid.sendReport(host, 2, byteArrayOf(lo, hi))
                        delay(45)
                        hid.sendReport(host, 2, byteArrayOf(0, 0))
                    } else if (key.appPkg != null) {
                        _state.value = st.copy(statusText = "એપ લોન્ચ કરવા Wi-Fi/Hotspot વાપરો")
                    }
                    return@launch
                }
            }
            val ip = st.connectedDevice?.address ?: prefs.getString("last_tv_ip", null)
            if (ip != null) {
                val cmd = if (key.appPkg != null) {
                    "shell:monkey -p ${key.appPkg} -c android.intent.category.LEANBACK_LAUNCHER 1 \vert{}\vert{} monkey -p${key.appPkg} 1"
                } else {
                    "shell:input keyevent ${key.adbKey}"
                }
                sendAdbCommand(ip, cmd)
            } else {
                _state.value = st.copy(statusText = "પહેલા ઉપરથી TV કનેક્ટ કરો")
            }
        }
    }

    private fun sendAdbCommand(ip: String, command: String) {
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, 5555), 800)
                val out = DataOutputStream(socket.getOutputStream())
                writeAdbPacket(out, 0x4e584e43, 0x01000000, 4096, "host::\u0000".toByteArray())
                Thread.sleep(60)
                writeAdbPacket(out, 0x4e45504f, 1, 0, "$command\u0000".toByteArray())
                out.flush()
            }
        }
    }

    private fun writeAdbPacket(out: DataOutputStream, cmd: Int, arg0: Int, arg1: Int, data: ByteArray) {
        val checksum = data.sumOf { it.toInt() and 0xFF }
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(cmd).putInt(arg0).putInt(arg1).putInt(data.size).putInt(checksum).putInt(cmd xor -1)
            .array()
        out.write(header)
        out.write(data)
    }

    fun release() {
        autoLoopJob?.cancel()
        scope.cancel()
        nsdListener?.let { runCatching { nsdManager?.stopServiceDiscovery(it) } }
    }
}
