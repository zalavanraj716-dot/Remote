package com.zalavanraj.remotetv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.ServerSocket
import java.util.concurrent.Executors

class TvBackgroundService : Service() {
    companion object {
        @Volatile var isRunning = false
        const val TCP_PORT = 8765
        const val UDP_PORT = 8766
        private const val CH_ID = "remote_tv_bg"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newCachedThreadPool()
    private var tcpServer: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        if (!isRunning) {
            isRunning = true
            startTcpServer()
            startUdpDiscoveryResponder()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        runCatching { tcpServer?.close() }
        runCatching { udpSocket?.close() }
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CH_ID, "Remote TV Receiver", NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(ch)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CH_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notif = builder
            .setContentTitle("Remote TV Receiver ચાલુ છે")
            .setContentText("Port $TCP_PORT પર ફોન Remote ની રાહ જોઈ રહ્યું છે")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .build()
        startForeground(101, notif)
    }

    private fun startUdpDiscoveryResponder() {
        executor.execute {
            runCatching {
                val sock = DatagramSocket(UDP_PORT)
                sock.broadcast = true
                udpSocket = sock
                val buf = ByteArray(256)
                while (isRunning && !sock.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val msg = String(pkt.data, 0, pkt.length).trim()
                    if (msg == "REMOTE_TV_DISCOVER") {
                        val tvName = (Build.MODEL ?: "Daiwa TV").replace("|", " ")
                        val reply = "REMOTE_TV_HERE|$tvName|$TCP_PORT".toByteArray()
                        sock.send(DatagramPacket(reply, reply.size, pkt.address, pkt.port))
                    }
                }
            }
        }
    }

    private fun startTcpServer() {
        executor.execute {
            runCatching {
                val server = ServerSocket(TCP_PORT)
                tcpServer = server
                while (isRunning && !server.isClosed) {
                    val client = server.accept()
                    executor.execute {
                        runCatching {
                            client.use { s ->
                                val line = BufferedReader(InputStreamReader(s.getInputStream())).readLine()?.trim() ?: return@use
                                mainHandler.post { handleCommand(line) }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun handleCommand(cmd: String) {
        if (cmd.startsWith("APP:")) {
            launchApp(cmd.removePrefix("APP:").trim())
            return
        }
        val key = cmd.removePrefix("KEY:").trim()
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (key) {
            "VOL_UP" -> audio.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "VOL_DOWN" -> audio.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "MUTE" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    audio.adjustVolume(AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                } else {
                    audio.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                }
            }
            "HOME" -> {
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { startActivity(homeIntent) }
            }
            "PLAY_PAUSE" -> dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "REWIND" -> dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_REWIND)
            "FORWARD" -> dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
            "UP" -> tryShellKey(19)
            "DOWN" -> tryShellKey(20)
            "LEFT" -> tryShellKey(21)
            "RIGHT" -> tryShellKey(22)
            "OK" -> tryShellKey(23)
            "BACK" -> tryShellKey(4)
            "MENU" -> tryShellKey(82)
            "POWER" -> tryShellKey(26)
            "CH_UP" -> tryShellKey(166)
            "CH_DOWN" -> tryShellKey(167)
        }
    }

    private fun dispatchMediaKey(audio: AudioManager, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun tryShellKey(keyCode: Int) {
        executor.execute {
            runCatching { Runtime.getRuntime().exec(arrayOf("input", "keyevent", keyCode.toString())) }
        }
    }

    private fun launchApp(pkg: String) {
        val pm = packageManager
        val candidates = if (pkg.contains("youtube")) {
            listOf(pkg, "com.google.android.youtube", "com.teamsmart.videomanager.tv", "com.zalavanraj.playtv")
        } else {
            listOf(pkg)
        }
        for (pName in candidates) {
            val intent = pm.getLeanbackLaunchIntentForPackage(pName) ?: pm.getLaunchIntentForPackage(pName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(intent) }
                return
            }
        }
    }
}
