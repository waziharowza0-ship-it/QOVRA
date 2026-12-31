package com.raju.qovra

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Local, internet-free Wi-Fi Direct peer discovery and link setup.
 * This is a transport foundation; it does not yet carry live call media.
 */
class OfflineLinkActivity : Activity() {
    private val bg = Color.rgb(8, 6, 17)
    private val card = Color.rgb(25, 19, 38)
    private val purple = Color.rgb(160, 104, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(169, 157, 187)
    private val permissionRequest = 7104

    private lateinit var manager: WifiP2pManager
    private lateinit var channel: WifiP2pManager.Channel
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private var peers: List<WifiP2pDevice> = emptyList()
    private var receiverRegistered = false
    private var connected = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val enabled = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1) == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    setStatus(if (enabled) "Wi-Fi Direct is enabled" else "Turn on Wi-Fi to use offline links")
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (hasPermissions()) manager.requestPeers(channel) { list: WifiP2pDeviceList ->
                        peers = list.deviceList.toList()
                        renderPeers()
                    }
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    if (hasPermissions()) manager.requestConnectionInfo(channel) { info ->
                        connected = info.groupFormed
                        setStatus(
                            if (info.groupFormed) {
                                "Offline Wi-Fi Direct link established" + if (info.isGroupOwner) " (group owner)" else ""
                            } else "Not connected — discover or create a group"
                        )
                    }
                }
                WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> Unit
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        manager = getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
        channel = manager.initialize(this, mainLooper, null)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(20), dp(18), dp(20), dp(20))
        }
        val scroll = ScrollView(this)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        content.addView(label("QOVRA OFFLINE LINK", 23f, purple, true))
        content.addView(label("Connect nearby phones directly — no router or internet required.", 13f, muted).apply {
            setPadding(0, dp(8), 0, dp(18))
        })
        status = label("Ready to set up a local link", 14f, white, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(15), dp(14), dp(15))
            background = rounded(card, 14)
        }
        content.addView(status)
        content.addView(actionButton("CREATE OFFLINE GROUP") { createGroup() })
        content.addView(actionButton("FIND NEARBY QOVRA DEVICES") { discover() })
        content.addView(actionButton("REFRESH DEVICE LIST") { requestPeers() })
        content.addView(label("NEARBY DEVICES", 12f, purple, true).apply {
            setPadding(0, dp(24), 0, dp(10))
        })
        renderPeers()
        content.addView(label(
            "Important: this screen establishes Wi-Fi Direct connectivity only. Live voice/video media and Bluetooth audio calling are not implemented in this build yet. The existing Bluetooth LE link is for messages, not audio streaming.",
            12f, muted
        ).apply { setPadding(0, dp(20), 0, dp(10)) })
        ensurePermissions()
    }

    private fun ensurePermissions() {
        val needed = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), permissionRequest)
    }

    private fun hasPermissions(): Boolean = if (Build.VERSION.SDK_INT >= 33) {
        checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
    } else checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == permissionRequest && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            setStatus("Permission granted — ready for offline discovery")
        } else if (requestCode == permissionRequest) setStatus("Nearby-device permission is required for Wi-Fi Direct")
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(receiver, filter)
        }
        receiverRegistered = true
    }

    override fun onStop() {
        if (receiverRegistered) {
            try { unregisterReceiver(receiver) } catch (_: Exception) { }
            receiverRegistered = false
        }
        super.onStop()
    }

    private fun createGroup() {
        if (!hasPermissions()) { ensurePermissions(); return }
        manager.createGroup(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() = setStatus("Offline group created — ask the other phone to find nearby devices")
            override fun onFailure(reason: Int) = setStatus("Could not create group (code $reason). Check Wi-Fi and device support.")
        })
    }

    private fun discover() {
        if (!hasPermissions()) { ensurePermissions(); return }
        setStatus("Searching for nearby Wi-Fi Direct devices…")
        manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() { setStatus("Discovery started — wait for nearby devices") }
            override fun onFailure(reason: Int) { setStatus("Discovery failed (code $reason). Turn Wi-Fi on and retry.") }
        })
    }

    private fun requestPeers() {
        if (!hasPermissions()) { ensurePermissions(); return }
        manager.requestPeers(channel) { list -> peers = list.deviceList.toList(); renderPeers() }
    }

    private fun connect(device: WifiP2pDevice) {
        if (!hasPermissions()) { ensurePermissions(); return }
        val config = WifiP2pConfig().apply { deviceAddress = device.deviceAddress }
        setStatus("Connecting to ${device.deviceName}…")
        manager.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() { setStatus("Connection request sent to ${device.deviceName}") }
            override fun onFailure(reason: Int) { setStatus("Could not connect (code $reason)") }
        })
    }

    private fun renderPeers() {
        if (!::content.isInitialized) return
        // Keep the fixed controls and replace only device rows.
        while (content.childCount > 7) content.removeViewAt(7)
        if (peers.isEmpty()) {
            content.addView(label("No devices listed yet. On one phone create a group; on the other, start discovery.", 12f, muted))
        } else peers.forEach { device ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(card, 12)
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            row.addView(label(device.deviceName.ifBlank { "QOVRA device" }, 15f, white, true))
            row.addView(label(device.deviceAddress, 11f, muted).apply { setPadding(0, dp(4), 0, dp(8)) })
            row.addView(actionButton("CONNECT · ${device.statusLabel()}") { connect(device) })
            content.addView(row)
        }
    }

    private fun WifiP2pDevice.statusLabel(): String = when (status) {
        WifiP2pDevice.AVAILABLE -> "AVAILABLE"
        WifiP2pDevice.INVITED -> "INVITED"
        WifiP2pDevice.CONNECTED -> "CONNECTED"
        WifiP2pDevice.FAILED -> "FAILED"
        WifiP2pDevice.UNAVAILABLE -> "UNAVAILABLE"
        else -> "UNKNOWN"
    }

    private fun setStatus(value: String) { if (::status.isInitialized) runOnUiThread { status.text = value } }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun actionButton(value: String, action: () -> Unit) = label(value, 13f, white, true).apply {
        gravity = Gravity.CENTER
        background = rounded(Color.rgb(91, 45, 155), 12)
        setPadding(dp(12), dp(14), dp(12), dp(14))
        isClickable = true; isFocusable = true
        setOnClickListener { action() }
        val params = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) }
        layoutParams = params
    }
}
