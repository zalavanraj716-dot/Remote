package com.zalavanraj.remotetv

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.net.Inet4Address
import java.net.NetworkInterface

class TvMainActivity : Activity() {
    private lateinit var statusView: TextView
    private lateinit var ipView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0D121C"))
            setPadding(60, 60, 60, 60)
        }

        val title = TextView(this).apply {
            text = "Remote TV Receiver (v1.5.0)"
            textSize = 28f
            setTextColor(Color.parseColor("#38BDF8"))
            gravity = Gravity.CENTER
        }

        statusView = TextView(this).apply {
            textSize = 20f
            setPadding(0, 28, 0, 12)
            gravity = Gravity.CENTER
        }

        ipView = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, 0, 0, 36)
            gravity = Gravity.CENTER
        }

        val btn = Button(this).apply {
            text = "Accessibility સેટિંગ ખોલો (ON કરો)"
            textSize = 18f
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener {
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            }
        }

        root.addView(title)
        root.addView(statusView)
        root.addView(ipView)
        root.addView(btn)
        setContentView(root)
        btn.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        val on = TvRemoteService.isRunning
        statusView.text = if (on) "સ્ટેટસ: ચાલુ છે (ફોન Remote થી કનેક્ટ થવા તૈયાર)" else "સ્ટેટસ: બંધ છે — નીચે બટન દબાવી 'Remote TV Receiver' ON કરો"
        statusView.setTextColor(if (on) Color.parseColor("#22C55E") else Color.parseColor("#F59E0B"))
        ipView.text = "TV IP: ${getLocalIp()}  |  Port: ${TvRemoteService.TCP_PORT}"
    }

    private fun getLocalIp(): String {
        runCatching {
            val ifs = NetworkInterface.getNetworkInterfaces()
            while (ifs.hasMoreElements()) {
                val nif = ifs.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    if (a is Inet4Address && !a.isLoopbackAddress) return a.hostAddress ?: "Unknown"
                }
            }
        }
        return "Wi-Fi/Hotspot જોડો"
    }
}
