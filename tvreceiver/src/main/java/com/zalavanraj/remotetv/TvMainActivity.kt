package com.zalavanraj.remotetv

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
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
        startReceiverService()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0D121C"))
            setPadding(60, 60, 60, 60)
        }

        val title = TextView(this).apply {
            text = "Remote TV Receiver (v1.5.2)"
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
            setPadding(0, 0, 0, 32)
            gravity = Gravity.CENTER
        }

        val btn = Button(this).apply {
            text = "સર્વિસ રીસ્ટાર્ટ કરો"
            textSize = 18f
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener {
                startReceiverService()
                refreshUi()
            }
        }

        root.addView(title)
        root.addView(statusView)
        root.addView(ipView)
        root.addView(btn)

        val settingsBtn = Button(this).apply {
            text = "છુપાયેલું Android Settings ખોલો (Accessibility/ADB)"
            textSize = 16f
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener {
                runCatching { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
            }
        }
        root.addView(settingsBtn)
        setContentView(root)
        btn.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        startReceiverService()
        refreshUi()
    }

    private fun startReceiverService() {
        val svc = Intent(this, TvBackgroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc)
        } else {
            startService(svc)
        }
    }

    private fun refreshUi() {
        statusView.text = "સ્ટેટસ: ચાલુ છે (Accessibility વગર બેકગ્રાઉન્ડમાં એક્ટિવ)"
        statusView.setTextColor(Color.parseColor("#22C55E"))
        ipView.text = "TV IP: ${getLocalIp()}  |  Port: ${TvBackgroundService.TCP_PORT}"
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
