package com.zalavanraj.remotetv

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.ServerSocket
import java.util.concurrent.Executors

class TvRemoteService : AccessibilityService() {
    companion object {
        @Volatile var isRunning = false
        const val TCP_PORT = 8765
        const val UDP_PORT = 8766
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newCachedThreadPool()
    private var tcpServer: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        startTcpServer()
        startUdpDiscoveryResponder()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        isRunning = false
        runCatching { tcpServer?.close() }
        runCatching { udpSocket?.close() }
        executor.shutdownNow()
        super.onDestroy()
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
                        val tvName = (Build.MODEL ?: "Android TV").replace("|", " ")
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
                                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                                val line = reader.readLine()?.trim() ?: return@use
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
            "BACK" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "HOME" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "MENU" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "POWER" -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            "VOL_UP" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "VOL_DOWN" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "MUTE" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                } else {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                }
            }
            "UP" -> moveFocus(View.FOCUS_UP)
            "DOWN" -> moveFocus(View.FOCUS_DOWN)
            "LEFT" -> moveFocus(View.FOCUS_LEFT)
            "RIGHT" -> moveFocus(View.FOCUS_RIGHT)
            "OK", "PLAY_PAUSE" -> clickFocused()
            "CH_UP" -> moveFocus(View.FOCUS_UP)
            "CH_DOWN" -> moveFocus(View.FOCUS_DOWN)
        }
    }

    private fun getFocusedOrFirstNode(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        return root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            ?: findFirstFocusable(root)
    }

    private fun findFirstFocusable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isFocusable && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            val found = findFirstFocusable(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    private fun moveFocus(direction: Int) {
        val cur = getFocusedOrFirstNode() ?: return
        val next = cur.focusSearch(direction)
        if (next != null) {
            next.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        } else {
            cur.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        }
    }

    private fun clickFocused() {
        var node = getFocusedOrFirstNode()
        while (node != null) {
            if (node.isClickable) {
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
            node = node.parent
        }
    }

    private fun launchApp(pkg: String) {
        val pm = packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { startActivity(intent) }
        }
    }
}
