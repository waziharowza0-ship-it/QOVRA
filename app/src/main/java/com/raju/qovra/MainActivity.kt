
package com.raju.qovra

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.ParcelUuid
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.UUID
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val bg = Color.rgb(8, 6, 17)
    private val card = Color.rgb(25, 19, 38)
    private val cyan = Color.rgb(196, 161, 255)
    private val purple = Color.rgb(160, 104, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(169, 157, 187)

    private val serviceUuid: UUID =
        UUID.fromString("0000a6f0-0000-1000-8000-00805f9b34fb")

    private val serviceParcelUuid = ParcelUuid(serviceUuid)

    private lateinit var main: LinearLayout
    private lateinit var content: LinearLayout

    private var selectedTab = 0

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bluetoothScanner: BluetoothLeScanner? = null
    private var bluetoothAdvertiser: BluetoothLeAdvertiser? = null

    private var connectionManager: NearbyConnectionManager? = null

    private var nearbyRunning = false

    private var nearbyStatus: TextView? = null
    private var nearbyDeviceList: LinearLayout? = null
    private var nearbyButton: TextView? = null

    private val discoveredDevices =
        LinkedHashMap<String, BluetoothDevice>()

    private val permissionRequestCode = 501
    private val bluetoothEnableRequestCode = 502

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun text(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun section(value: String) =
        text(value, 16f, white, true).apply {
            setPadding(0, dp(22), 0, dp(12))
        }

    private fun makeCard() =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(card, 20)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }

    private fun addMessage(
        parent: LinearLayout,
        title: String,
        description: String
    ) {
        val item = makeCard()

        item.addView(text(title, 16f, white, true))

        item.addView(text(description, 13f, muted).apply {
            setPadding(0, dp(8), 0, 0)
        })

        parent.addView(
            item,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(12)
            }
        )
    }

    private fun actionButton(
        title: String,
        color: Int = cyan,
        action: () -> Unit
    ): TextView {
        return text(title, 14f, white, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(15), dp(15), dp(15), dp(15))
            background = rounded(color, 13)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = bg
        window.navigationBarColor = bg

        val manager =
            getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager

        bluetoothAdapter = manager.adapter

        connectionManager = NearbyConnectionManager(
            this,
            object : NearbyConnectionManager.Listener {

                override fun onStatusChanged(status: String) {
    updateNearbyStatus(status)

    val ready = connectionManager?.isConnectionReady() == true

    sendBroadcast(
        Intent("com.raju.qovra.CONNECTION_STATUS").apply {
            setPackage(packageName)
            putExtra("connected", ready)
        }
    )
}

                override fun onDeviceConnected(device: BluetoothDevice) {
                    runOnUiThread {
                        updateNearbyStatus("Connected: QOVRA device")
                        renderDevices()

                        sendBroadcast(
                            Intent("com.raju.qovra.CONNECTION_STATUS").apply {
                                setPackage(packageName)
                                putExtra("connected", true)
                            }
                        )
                    }
                }

                override fun onDeviceDisconnected(device: BluetoothDevice) {
                    runOnUiThread {
                        updateNearbyStatus("Device disconnected")

                        sendBroadcast(
                            Intent("com.raju.qovra.CONNECTION_STATUS").apply {
                                setPackage(packageName)
                                putExtra(
    "connected",
    connectionManager?.isConnectionReady() == true
)
                            }
                        )

                        val disconnectedCallId =
                            CallActivity.activeCallId

                        if (!disconnectedCallId.isNullOrBlank()) {
                            CallActivity.connectionLostCallId =
                                disconnectedCallId

                            sendBroadcast(
                                Intent(
                                    CallActivity.ACTION_CONNECTION_LOST
                                ).apply {
                                    setPackage(packageName)
                                    putExtra(
                                        CallActivity.EXTRA_CALL_ID,
                                        disconnectedCallId
                                    )
                                }
                            )
                        }
                    }
                }

                override fun onMessageReceived(
                    device: BluetoothDevice,
                    message: ByteArray
                ) {
                    receiveIncomingMessage(message)
                }
            }
        )

        main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(25))
        }

        val scroll = ScrollView(this)
        scroll.addView(content)

        main.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        setContentView(main)
        showPage(0)
    }

    private fun showPage(tab: Int) {
        selectedTab = tab
        content.removeAllViews()

        when (tab) {
            0 -> showHome()
            1 -> showChats()
            2 -> showNearby()
            3 -> showProfile()
        }

        showNavigation()
    }

    private fun showHeader(subtitle: String) {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        header.addView(text("QOVRA", 30f, cyan, true))
        header.addView(text(subtitle, 12f, muted))

        content.addView(header)
    }

    
private fun showHome() {
    val account = getSharedPreferences(
        "qovra_account",
        Context.MODE_PRIVATE
    )

    val name = account.getString("display_name", "QOVRA User")
        ?: "QOVRA User"

    val myId = account.getString("qovra_id", "")
        ?: ""

    val connected = NearbyConnectionManager.activeInstance
        ?.isConnectionReady() == true

    val friends = getSharedPreferences(
        "qovra_friends",
        Context.MODE_PRIVATE
    ).getStringSet("friend_ids", emptySet())
        ?.toList()?.sorted() ?: emptyList()

    val cyanColor = Color.rgb(196, 161, 255)
    val greenColor = Color.rgb(191, 148, 255)
    val darkBlue = Color.rgb(15, 10, 27)

    fun gradient(colors: IntArray): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            colors
        ).apply {
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), Color.rgb(101, 68, 150))
        }
    }

    val header = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(5), 0, dp(18))
    }

    val avatar = TextView(this).apply {
        text = name.take(1).uppercase()
        textSize = 27f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(white)
        gravity = Gravity.CENTER
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(cyanColor, Color.rgb(151, 83, 255))
        ).apply {
            shape = GradientDrawable.OVAL
            setStroke(dp(2), cyanColor)
        }
    }

    header.addView(
        avatar,
        LinearLayout.LayoutParams(dp(58), dp(58))
    )

    val titleBox = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), 0, 0, 0)
    }

    titleBox.addView(text("QOVRA", 27f, cyanColor, true))
    titleBox.addView(text("Connect • Chat • Call", 11f, muted))
    titleBox.addView(
        text("Created by RAJU", 11f, Color.rgb(205, 169, 255), true)
    )

    header.addView(
        titleBox,
        LinearLayout.LayoutParams(0, -2, 1f)
    )

    val settings = text("⚙", 28f, cyanColor, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(8), dp(10), dp(8))
        setOnClickListener {
            showPage(3)
        }
    }

    header.addView(settings)
    content.addView(header)

    // BLUETOOTH AND ACCOUNT CARD

    val statusCard = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = gradient(
            intArrayOf(
                Color.rgb(39, 20, 66),
                Color.rgb(24, 13, 42)
            )
        )
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    statusCard.addView(
        text("BLUETOOTH STATUS", 11f, muted, true)
    )

    statusCard.addView(
        text(
            if (connected) "● CONNECTED" else "● DISCONNECTED",
            19f,
            if (connected) greenColor else Color.rgb(205, 169, 255),
            true
        ).apply {
            setPadding(0, dp(7), 0, dp(12))
        }
    )

    val idRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    val idBox = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }

    idBox.addView(text("YOUR QOVRA ID", 10f, muted, true))
    idBox.addView(
        text(
            if (myId.isBlank()) "Account not created" else myId,
            17f,
            cyanColor,
            true
        ).apply {
            setPadding(0, dp(5), 0, 0)
        }
    )

    idRow.addView(
        idBox,
        LinearLayout.LayoutParams(0, -2, 1f)
    )

    val copyButton = actionButton(
        "COPY ID",
        Color.rgb(116, 59, 190)
    ) {
        if (myId.isNotBlank()) {
            val clipboard =
                getSystemService(Context.CLIPBOARD_SERVICE)
                    as ClipboardManager

            clipboard.setPrimaryClip(
                ClipData.newPlainText("QOVRA ID", myId)
            )

            Toast.makeText(
                this,
                "QOVRA ID copied",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            startActivity(
                Intent(this, AccountActivity::class.java)
            )
        }
    }

    idRow.addView(copyButton)
    statusCard.addView(idRow)

    content.addView(
        statusCard,
        LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(20)
        }
    )

    // FOUR COLORFUL FEATURE TILES

    fun featureTile(
        icon: String,
        title: String,
        subtitle: String,
        colors: IntArray,
        action: () -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = gradient(colors)
            setPadding(dp(14), dp(17), dp(10), dp(17))
            minimumHeight = dp(116)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }

            addView(
                text(icon, 29f, white, true)
            )

            addView(
                text(title, 18f, white, true).apply {
                    setPadding(0, dp(7), 0, dp(3))
                }
            )

            addView(text(subtitle, 10f, Color.WHITE))
        }
    }

    fun addFeatureRow(
        left: View,
        right: View
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        row.addView(
            left,
            LinearLayout.LayoutParams(0, -2, 1f).apply {
                rightMargin = dp(7)
            }
        )

        row.addView(
            right,
            LinearLayout.LayoutParams(0, -2, 1f).apply {
                leftMargin = dp(7)
            }
        )

        content.addView(
            row,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(13)
            }
        )
    }

    addFeatureRow(
        featureTile(
            "✉",
            "Chat",
            "Message Friends",
            intArrayOf(
                Color.rgb(125, 64, 220),
                Color.rgb(72, 35, 132)
            )
        ) {
            showPage(1)
        },
        featureTile(
            "☎",
            "Call",
            "Open a Friend Chat",
            intArrayOf(
                Color.rgb(113, 55, 190),
                Color.rgb(54, 28, 91)
            )
        ) {
            showPage(1)
        }
    )

    addFeatureRow(
        featureTile(
            "♧",
            "Friends",
            "Find & Manage",
            intArrayOf(
                Color.rgb(176, 105, 255),
                Color.rgb(91, 42, 160)
            )
        ) {
            startActivity(
                Intent(this, FriendsActivity::class.java)
            )
        },
        featureTile(
            "⌖",
            "Nearby",
            "Discover Devices",
            intArrayOf(
                Color.rgb(128, 75, 195),
                Color.rgb(61, 31, 105)
            )
        ) {
            showPage(2)
        }
    )

    addFeatureRow(
        featureTile(
            "⌁",
            "Offline Link",
            "Wi-Fi Direct · No Internet",
            intArrayOf(Color.rgb(135, 74, 220), Color.rgb(65, 31, 112))
        ) {
            startActivity(Intent(this, OfflineLinkActivity::class.java))
        },
        featureTile(
            "◎",
            "Offline Help",
            "Bluetooth & Wi-Fi Direct",
            intArrayOf(Color.rgb(92, 48, 155), Color.rgb(48, 25, 88))
        ) {
            android.app.AlertDialog.Builder(this)
                .setTitle("QOVRA offline connectivity")
                .setMessage("Bluetooth LE currently supports messaging and call signalling only. Wi-Fi Direct can discover and connect nearby devices without internet. Live voice/video media and Bluetooth audio calling still require a media transport implementation.")
                .setPositiveButton("OK", null)
                .show()
        }
    )

    // FRIEND LIST

    val friendHeader = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(12), 0, dp(12))
    }

    friendHeader.addView(
        text("NEARBY FRIENDS", 16f, white, true),
        LinearLayout.LayoutParams(0, -2, 1f)
    )

    friendHeader.addView(
        text("${friends.size} SAVED", 11f, cyanColor, true)
    )

    content.addView(friendHeader)

    val friendCard = makeCard()

    if (friends.isEmpty()) {
        friendCard.addView(
            text("No friends added yet.", 14f, muted)
        )

        friendCard.addView(
            actionButton(
                "ADD YOUR FIRST FRIEND",
                Color.rgb(116, 59, 190)
            ) {
                startActivity(
                    Intent(this, FriendsActivity::class.java)
                )
            },
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(12)
            }
        )
    } else {
        friends.take(5).forEach { friendId ->
            val friendRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(9), 0, dp(9))
            }

            val friendInfo = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }

            friendInfo.addView(
                text(friendId, 14f, cyanColor, true)
            )

            friendInfo.addView(
                text("Saved QOVRA friend", 10f, muted)
            )

            friendRow.addView(
                friendInfo,
                LinearLayout.LayoutParams(0, -2, 1f)
            )

            friendRow.addView(
                actionButton(
                    "CHAT",
                    Color.rgb(106, 52, 176)
                ) {
                    startActivity(
                        Intent(this, ChatActivity::class.java).apply {
                            putExtra("friend_id", friendId)
                        }
                    )
                }
            )

            friendCard.addView(friendRow)
        }
    }

    content.addView(friendCard)
    
    // RECENT CONVERSATIONS

    content.addView(section("RECENT CHATS"))

    val recentCard = makeCard()

    val messagePrefs = getSharedPreferences(
        "qovra_local_messages",
        Context.MODE_PRIVATE
    )

    data class RecentChat(
        val friendId: String,
        val message: String,
        val time: Long,
        val unread: Int
    )

    val recentChats = friends.mapNotNull { friendId ->
        try {
            val raw = messagePrefs.getString(
                "chat_$friendId",
                "[]"
            ) ?: "[]"

            val array = org.json.JSONArray(raw)

            if (array.length() == 0) {
                null
            } else {
                val last = array.optJSONObject(array.length() - 1)
                    ?: return@mapNotNull null

                var unreadCount = 0

                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue

                    if (!item.optBoolean("mine", false) &&
                        !item.optBoolean("read", false)
                    ) {
                        unreadCount++
                    }
                }

                RecentChat(
                    friendId = friendId,
                    message = last.optString("text", "Message"),
                    time = last.optLong("time", 0L),
                    unread = unreadCount
                )
            }
        } catch (_: Exception) {
            null
        }
    }.sortedByDescending { it.time }.take(5)

    if (recentChats.isEmpty()) {

        recentCard.addView(
            text(
                "Your recent conversations will appear here.",
                13f,
                muted
            )
        )

    } else {

        recentChats.forEachIndexed { index, chat ->

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, dp(12))
                isClickable = true
                isFocusable = true

                setOnClickListener {
                    startActivity(
                        Intent(
                            this@MainActivity,
                            ChatActivity::class.java
                        ).apply {
                            putExtra("friend_id", chat.friendId)
                        }
                    )
                }
            }

            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }

            info.addView(
                text(chat.friendId, 14f, cyanColor, true)
            )

            info.addView(
                text(chat.message, 12f, muted).apply {
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(5), 0, 0)
                }
            )

            row.addView(
                info,
                LinearLayout.LayoutParams(0, -2, 1f)
            )

            val rightSide = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }

            val timeText = if (chat.time > 0L) {
                SimpleDateFormat(
                    "hh:mm a",
                    Locale.getDefault()
                ).format(Date(chat.time))
            } else {
                ""
            }

            rightSide.addView(
                text(timeText, 10f, muted)
            )

            if (chat.unread > 0) {
                val badge = TextView(this).apply {
                    text = if (chat.unread > 99) {
                        "99+"
                    } else {
                        chat.unread.toString()
                    }

                    textSize = 10f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER

                    background = GradientDrawable().apply {
                        setColor(cyanColor)
                        cornerRadius = dp(20).toFloat()
                    }

                    setPadding(
                        dp(8),
                        dp(3),
                        dp(8),
                        dp(3)
                    )
                }

                rightSide.addView(
                    badge,
                    LinearLayout.LayoutParams(-2, -2).apply {
                        topMargin = dp(5)
                    }
                )
            }

            row.addView(rightSide)
            recentCard.addView(row)

            if (index < recentChats.lastIndex) {
                val divider = View(this).apply {
                    setBackgroundColor(Color.rgb(40, 52, 80))
                }

                recentCard.addView(
                    divider,
                    LinearLayout.LayoutParams(-1, dp(1))
                )
            }
        }
    }

    content.addView(recentCard)


    // FOOTER

    val footer = TextView(this).apply {
        text = "Stay Connected with QOVRA ✦"
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(cyanColor)
        gravity = Gravity.CENTER
        setPadding(0, dp(24), 0, dp(8))
    }

    content.addView(footer)
}


    private fun showChats() {
        showHeader("Your conversations")

        content.addView(section("FRIENDS"))

        val addFriendCard = makeCard()

        addFriendCard.addView(
            text("Connect with QOVRA friends", 17f, white, true)
        )

        addFriendCard.addView(
            text(
                "Add a friend using their unique QOVRA ID.",
                13f,
                muted
            ).apply {
                setPadding(0, dp(8), 0, dp(15))
            }
        )

        addFriendCard.addView(
            actionButton(
                "ADD FRIEND BY QOVRA ID",
                Color.rgb(116, 59, 190)
            ) {
                startActivity(
                    Intent(this, FriendsActivity::class.java)
                )
            }
        )

        content.addView(addFriendCard)

        val friends = getSharedPreferences(
            "qovra_friends",
            Context.MODE_PRIVATE
        ).getStringSet(
            "friend_ids",
            emptySet()
        )?.toList()?.sorted() ?: emptyList()

        content.addView(section("MY FRIENDS"))

        val friendsCard = makeCard()

        if (friends.isEmpty()) {
            friendsCard.addView(
                text("No friends added yet.", 14f, muted)
            )
        } else {
            friends.forEach { friendId ->

                val friendRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(8), 0, dp(8))
                }

                friendRow.addView(
                    text(friendId, 14f, cyan, true),
                    LinearLayout.LayoutParams(0, -2, 1f)
                )

                friendRow.addView(
                    actionButton(
                        "CHAT",
                        Color.rgb(116, 59, 190)
                    ) {
                        startActivity(
                            Intent(this, ChatActivity::class.java).apply {
                                putExtra("friend_id", friendId)
                            }
                        )
                    }
                )

                friendsCard.addView(friendRow)
            }
        }

        content.addView(friendsCard)

        content.addView(section("MESSAGES"))

        val messagesCard = makeCard()

        val messagePrefs = getSharedPreferences(
            "qovra_local_messages",
            Context.MODE_PRIVATE
        )

        val conversations = friends.map { friendId ->
            var preview = "No messages yet"
            var lastTime = 0L

            try {
                val raw = messagePrefs.getString(
                    "chat_$friendId",
                    "[]"
                ) ?: "[]"

                val array = org.json.JSONArray(raw)

                if (array.length() > 0) {
                    val last = array.optJSONObject(array.length() - 1)

                    if (last != null) {
                        val message = last.optString("text", "")
                        val mine = last.optBoolean("mine", false)

                        preview = if (mine) {
                            "You: $message"
                        } else {
                            message
                        }

                        lastTime = last.optLong("time", 0L)
                    }
                }
            } catch (_: Exception) {
            }

            Triple(friendId, preview, lastTime)
        }.sortedByDescending { it.third }

        if (conversations.isEmpty()) {
            messagesCard.addView(
                text("Your conversations will appear here.", 14f, muted)
            )
        } else {
            conversations.forEach { conversation ->

                val friendId = conversation.first
                val preview = conversation.second
                val timestamp = conversation.third

                val messageRow = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(12), 0, dp(12))
                }

                val topRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                topRow.addView(
                    text(friendId, 14f, cyan, true),
                    LinearLayout.LayoutParams(0, -2, 1f)
                )

                val timeText = if (timestamp <= 0L) {
                    ""
                } else {
                    val dateFormat = SimpleDateFormat(
                        "yyyyMMdd",
                        Locale.getDefault()
                    )

                    val today = dateFormat.format(Date())
                    val messageDay = dateFormat.format(Date(timestamp))

                    if (today == messageDay) {
                        SimpleDateFormat(
                            "hh:mm a",
                            Locale.getDefault()
                        ).format(Date(timestamp))
                    } else {
                        SimpleDateFormat(
                            "dd MMM",
                            Locale.getDefault()
                        ).format(Date(timestamp))
                    }
                }

                topRow.addView(
                    text(timeText, 11f, muted)
                )

                messageRow.addView(topRow)

                messageRow.addView(
                    text(
                        preview,
                        13f,
                        muted
                    ).apply {
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setPadding(0, dp(6), 0, 0)
                    }
                )

                messageRow.setOnClickListener {
                    startActivity(
                        Intent(this, ChatActivity::class.java).apply {
                            putExtra("friend_id", friendId)
                        }
                    )
                }

                messagesCard.addView(messageRow)

                if (conversation != conversations.last()) {
                    val divider = View(this).apply {
                        setBackgroundColor(Color.rgb(39, 29, 56))
                    }

                    messagesCard.addView(
                        divider,
                        LinearLayout.LayoutParams(-1, dp(1))
                    )
                }
            }
        }

        content.addView(messagesCard)
    }

    private fun showNearby() {
        showHeader("Connect without boundaries")

        content.addView(section("NEARBY CONNECTION"))

        val nearby = makeCard()

        nearby.addView(
            text("⌁  Discover Nearby Devices", 20f, cyan, true)
        )

        nearby.addView(
            text(
                "Find other QOVRA devices nearby using Bluetooth. Both devices must have QOVRA installed and nearby discovery active.",
                13f,
                muted
            ).apply {
                setPadding(0, dp(12), 0, dp(20))
            }
        )

        nearbyStatus = text(
            "Not scanning",
            15f,
            muted,
            true
        )

        nearby.addView(nearbyStatus)

        nearbyButton = actionButton(
            "START NEARBY DISCOVERY",
            Color.rgb(111, 55, 190)
        ) {
            if (nearbyRunning) {
                stopNearby()
            } else {
                startNearby()
            }
        }

        nearby.addView(
            nearbyButton,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(18)
            }
        )

        content.addView(nearby)

        content.addView(section("DISCOVERED DEVICES"))

        val deviceCard = makeCard()

        nearbyDeviceList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        deviceCard.addView(nearbyDeviceList)

        renderDevices()

        content.addView(deviceCard)

        content.addView(section("HOW IT WORKS"))

        addMessage(
            content,
            "01  Discover",
            "Find other QOVRA devices nearby."
        )

        addMessage(
            content,
            "02  Connect",
            "Create a direct wireless connection."
        )

        addMessage(
            content,
            "03  Communicate",
            "Chat messages and call requests work over Bluetooth. Live voice audio is not available yet."
        )
    }

    private fun renderDevices() {
        val list = nearbyDeviceList ?: return

        list.removeAllViews()

        if (discoveredDevices.isEmpty()) {
            list.addView(
                text(
                    "No QOVRA devices found yet.",
                    13f,
                    muted
                )
            )
            return
        }

        discoveredDevices.forEach { (address, device) ->

            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(10), 0, dp(14))
            }

            val deviceName = try {
                device.name ?: "QOVRA device"
            } catch (_: SecurityException) {
                "QOVRA device"
            }

            item.addView(text(deviceName, 15f, cyan, true))

            item.addView(
                text(address, 11f, muted).apply {
                    setPadding(0, dp(5), 0, dp(8))
                }
            )

                        item.addView(
                actionButton(
                    "CONNECT",
                    Color.rgb(82, 42, 135)
                ) {
                    if (!hasBluetoothPermissions()) {
                        updateNearbyStatus(
                            "Bluetooth permission required"
                        )
                        requestBluetoothPermissions()
                    } else {
                        updateNearbyStatus(
                            "Connecting to $deviceName..."
                        )

                        val manager = connectionManager

                        if (manager == null) {
                            updateNearbyStatus(
                                "Connection manager unavailable"
                            )
                        } else {
                            val started = manager.connect(device)

                            if (!started) {
                                updateNearbyStatus(
                                    "Could not start connection. Check Bluetooth."
                                )
                            }
                        }
                    }
                }
            )
                        
            list.addView(item)
        }
    }
    private fun updateNearbyStatus(value: String) {
        runOnUiThread {
            nearbyStatus?.text = value
        }
    }

    private fun updateNearbyButton() {
        nearbyButton?.text =
            if (nearbyRunning) "STOP NEARBY DISCOVERY"
            else "START NEARBY DISCOVERY"
    }

    private fun hasBluetoothPermissions(): Boolean {
        val required = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }

        return required.all {
            checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestBluetoothPermissions() {
        val required = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }

        requestPermissions(required, permissionRequestCode)
    }

    private fun startNearby() {
        if (!hasBluetoothPermissions()) {
            requestBluetoothPermissions()
            return
        }

        val adapter = bluetoothAdapter

        if (adapter == null) {
            updateNearbyStatus("Bluetooth is not supported on this device.")
            return
        }

        try {
            if (!adapter.isEnabled) {
                val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                startActivityForResult(intent, bluetoothEnableRequestCode)
                return
            }

            bluetoothScanner = adapter.bluetoothLeScanner
            bluetoothAdvertiser = adapter.bluetoothLeAdvertiser

            if (bluetoothScanner == null) {
                updateNearbyStatus("Bluetooth scanning is unavailable.")
                return
            }

            discoveredDevices.clear()
            renderDevices()

            if (connectionManager?.startServer() == true) {
                updateNearbyStatus("QOVRA connection service is ready.")
            }

            nearbyRunning = true
            updateNearbyButton()
            updateNearbyStatus("Searching for nearby QOVRA devices...")

            startAdvertising()
            startScanning()

        } catch (e: SecurityException) {
            nearbyRunning = false
            updateNearbyButton()
            updateNearbyStatus("Bluetooth permission is required.")
        } catch (e: Exception) {
            nearbyRunning = false
            updateNearbyButton()
            updateNearbyStatus("Could not start nearby discovery.")
        }
    }

    private fun startScanning() {
        val scanner = bluetoothScanner ?: return

        try {
            val filter = ScanFilter.Builder()
                .setServiceUuid(serviceParcelUuid)
                .build()

            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()

            scanner.startScan(
                listOf(filter),
                settings,
                scanCallback
            )

        } catch (e: SecurityException) {
            updateNearbyStatus("Scanning permission is missing.")
        } catch (e: Exception) {
            updateNearbyStatus("Unable to scan for devices.")
        }
    }

    private fun startAdvertising() {
        val advertiser = bluetoothAdvertiser

        if (advertiser == null) {
            updateNearbyStatus(
                "Scanning is active. Advertising is unavailable on this device."
            )
            return
        }

        try {
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(
                    AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY
                )
                .setConnectable(true)
                .setTxPowerLevel(
                    AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM
                )
                .build()

            val data = AdvertiseData.Builder()
                .addServiceUuid(serviceParcelUuid)
                .setIncludeDeviceName(false)
                .build()

            advertiser.startAdvertising(
                settings,
                data,
                advertiseCallback
            )

        } catch (e: SecurityException) {
            updateNearbyStatus("Advertising permission is missing.")
        } catch (e: Exception) {
            updateNearbyStatus("Could not start Bluetooth advertising.")
        }
    }

    private val scanCallback = object : ScanCallback() {

        override fun onScanResult(
            callbackType: Int,
            result: ScanResult
        ) {
            super.onScanResult(callbackType, result)

            try {
                val device = result.device
                val address = device.address ?: return

                runOnUiThread {
                    discoveredDevices[address] = device
                    renderDevices()

                    nearbyStatus?.text =
                        "Searching... ${discoveredDevices.size} device(s) found."
                }

            } catch (_: SecurityException) {
                updateNearbyStatus("Bluetooth permission was denied.")
            }
        }

        override fun onScanFailed(errorCode: Int) {
            super.onScanFailed(errorCode)

            updateNearbyStatus(
                "Bluetooth scan failed. Error: $errorCode"
            )
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {

        override fun onStartSuccess(
            settingsInEffect: AdvertiseSettings?
        ) {
            super.onStartSuccess(settingsInEffect)

            updateNearbyStatus(
                "Nearby discovery active. Searching for QOVRA devices..."
            )
        }

        override fun onStartFailure(errorCode: Int) {
            super.onStartFailure(errorCode)

            updateNearbyStatus(
                "Advertising failed. Error: $errorCode"
            )
        }
    }

    private fun stopNearby() {
        try {
            bluetoothScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }

        try {
            bluetoothAdvertiser?.stopAdvertising(advertiseCallback)
        } catch (_: Exception) {
        }

        nearbyRunning = false
        updateNearbyButton()
        updateNearbyStatus("Nearby discovery stopped.")
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == permissionRequestCode) {
            if (grantResults.isNotEmpty() &&
                grantResults.all {
                    it == PackageManager.PERMISSION_GRANTED
                }
            ) {
                startNearby()
            } else {
                updateNearbyStatus(
                    "Bluetooth permissions are needed for nearby discovery."
                )
                Toast.makeText(
                    this,
                    "Bluetooth permission denied",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == bluetoothEnableRequestCode) {
            if (resultCode == RESULT_OK) {
                startNearby()
            } else {
                updateNearbyStatus("Bluetooth is turned off.")
            }
        }
    }

    private fun showProfile() {
        showHeader("Your QOVRA account")

        val prefs = getSharedPreferences(
            "qovra_account",
            Context.MODE_PRIVATE
        )

        val name = prefs.getString(
            "display_name",
            null
        )

        val id = prefs.getString(
            "qovra_id",
            null
        )

        content.addView(section("MY PROFILE"))

        val profile = makeCard().apply {
            gravity = Gravity.CENTER
        }

        profile.addView(text("◉", 52f, cyan, true))

        if (name.isNullOrBlank() || id.isNullOrBlank()) {

            profile.addView(
                text("Create your QOVRA account", 18f, white, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(12), 0, dp(10))
                }
            )

            profile.addView(
                text(
                    "Create your name and unique QOVRA ID to get started.",
                    13f,
                    muted
                ).apply {
                    gravity = Gravity.CENTER
                }
            )

            profile.addView(
                actionButton(
                    "CREATE ACCOUNT",
                    Color.rgb(116, 59, 190)
                ) {
                    startActivity(
                        Intent(this, AccountActivity::class.java)
                    )
                },
                LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(20)
                }
            )

        } else {

            profile.addView(
                text(name, 22f, white, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(12), 0, dp(8))
                }
            )

            profile.addView(
                text("YOUR QOVRA ID", 12f, cyan, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(10), 0, dp(5))
                }
            )

            profile.addView(
                text(id, 22f, white, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(5), 0, dp(18))
                }
            )

            profile.addView(
                actionButton(
                    "COPY MY ID",
                    Color.rgb(111, 55, 190)
                ) {
                    val clipboard =
                        getSystemService(Context.CLIPBOARD_SERVICE)
                            as ClipboardManager

                    clipboard.setPrimaryClip(
                        ClipData.newPlainText("QOVRA ID", id)
                    )

                    Toast.makeText(
                        this,
                        "QOVRA ID copied",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )

            profile.addView(
                actionButton(
                    "SHARE MY ID",
                    Color.rgb(82, 42, 135)
                ) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "Connect with me on QOVRA.\nMy QOVRA ID: $id"
                        )
                    }

                    startActivity(
                        Intent.createChooser(
                            shareIntent,
                            "Share QOVRA ID"
                        )
                    )
                },
                LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(12)
                }
            )
        }

        content.addView(profile)

        content.addView(section("ABOUT"))

        addMessage(
            content,
            "QOVRA",
            "Connect Beyond Boundaries"
        )

        addMessage(
            content,
            "Created by RAJU",
            "Version 1.0"
        )
    }

    private fun showNavigation() {
        val oldNav = main.findViewWithTag<View>("qovra_navigation")

        if (oldNav != null) {
            main.removeView(oldNav)
        }

        val nav = LinearLayout(this).apply {
            tag = "qovra_navigation"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(12), dp(5), dp(12))
            background = rounded(Color.rgb(18, 13, 29), 18)
        }

        val items = listOf(
            "⌂\nHome",
            "✉\nChats",
            "⌖\nNearby",
            "◉\nProfile"
        )

        items.forEachIndexed { index, item ->
            val navItem = text(
                item,
                12f,
                if (selectedTab == index) cyan else muted,
                selectedTab == index
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(5), 0, dp(5))
                layoutParams =
                    LinearLayout.LayoutParams(0, -2, 1f)

                isClickable = true
                isFocusable = true

                setOnClickListener {
                    showPage(index)
                }
            }

            nav.addView(navItem)
        }

        main.addView(
            nav,
            LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(dp(10), dp(5), dp(10), dp(8))
            }
        )
    }

    
private fun receiveIncomingMessage(message: ByteArray) {
    runOnUiThread {
        try {
            val packet = org.json.JSONObject(
                String(message, Charsets.UTF_8)
            )

            val from = packet.optString("from", "")
            val to = packet.optString("to", "")
            val type = packet.optString("type", "message")
            val idPattern = Regex("^QV-[A-F0-9]{8}$")
            val uuidPattern = Regex(
                "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
            )

            if (!from.matches(idPattern) ||
                !to.matches(idPattern)
            ) {
                return@runOnUiThread
            }

            val myId = getSharedPreferences(
                "qovra_account",
                Context.MODE_PRIVATE
            ).getString("qovra_id", "").orEmpty()

            if (!myId.matches(idPattern) || to != myId) {
                return@runOnUiThread
            }

            val friends = getSharedPreferences(
                "qovra_friends",
                Context.MODE_PRIVATE
            ).getStringSet("friend_ids", emptySet())
                ?: emptySet()

            if (!friends.contains(from)) {
                updateNearbyStatus(
                    "Received data from unknown QOVRA ID"
                )
                return@runOnUiThread
            }

            // CALL SIGNALING
            if (type == "call") {
                val event = packet.optString("event", "")
                val callId = packet.optString("call_id", "")

                val validCallId = callId.matches(uuidPattern)

                if (!validCallId ||
                    event !in setOf(
                        "request",
                        "accept",
                        "reject",
                        "end"
                    )
                ) {
                    return@runOnUiThread
                }

                val packetTime = packet.optLong("time", 0L)
                val currentTime = System.currentTimeMillis()

                if (packetTime <= 0L ||
                    packetTime > currentTime + 30_000L ||
                    currentTime - packetTime > 60_000L
                ) {
                    return@runOnUiThread
                }

                if (event == "request") {
                    val currentCall = CallActivity.activeCallId

                    if (currentCall == callId) {
                        return@runOnUiThread
                    }

                    if (!currentCall.isNullOrBlank()) {
                        val busyPacket = org.json.JSONObject().apply {
                            put("type", "call")
                            put("event", "reject")
                            put("from", myId)
                            put("to", from)
                            put("call_id", callId)
                            put("time", System.currentTimeMillis())
                        }

                        NearbyConnectionManager.activeInstance?.sendMessage(
                            busyPacket.toString().toByteArray(Charsets.UTF_8)
                        )

                        return@runOnUiThread
                    }

                    CallActivity.activeCallId = callId

                    try {
                        startActivity(
                            Intent(
                                this,
                                CallActivity::class.java
                            ).apply {
                                putExtra(
                                    CallActivity.EXTRA_FRIEND_ID,
                                    from
                                )
                                putExtra(
                                    CallActivity.EXTRA_CALL_ID,
                                    callId
                                )
                                putExtra(
                                    CallActivity.EXTRA_INCOMING,
                                    true
                                )
                            }
                        )
                    } catch (_: Exception) {
                        if (CallActivity.activeCallId == callId) {
                            CallActivity.activeCallId = null
                        }
                    }
                } else {
                    sendBroadcast(
                        Intent(
                            CallActivity.ACTION_CALL_EVENT
                        ).apply {
                            setPackage(packageName)
                            putExtra("friend_id", from)
                            putExtra("call_id", callId)
                            putExtra(
                                CallActivity.EXTRA_EVENT,
                                event
                            )
                        }
                    )
                }

                return@runOnUiThread
            }

            val messagePrefs = getSharedPreferences(
                "qovra_local_messages",
                Context.MODE_PRIVATE
            )

            val key = "chat_$from"

            // MESSAGE DELIVERY ACKNOWLEDGEMENT
            if (type == "message_ack") {
                val messageId = packet.optString("message_id", "")

                if (!messageId.matches(uuidPattern)) {
                    return@runOnUiThread
                }

                val array = org.json.JSONArray(
                    messagePrefs.getString(key, "[]") ?: "[]"
                )

                var updated = false

                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue

                    if (item.optBoolean("mine", false) &&
                        item.optString("id", "") == messageId
                    ) {
                        item.put("status", "DELIVERED")
                        updated = true
                        break
                    }
                }

                if (updated) {
                    messagePrefs.edit()
                        .putString(key, array.toString())
                        .apply()

                    sendBroadcast(
                        Intent(
                            "com.raju.qovra.MESSAGE_RECEIVED"
                        ).apply {
                            setPackage(packageName)
                            putExtra("friend_id", from)
                        }
                    )

                    updateNearbyStatus(
                        "Message delivered to $from"
                    )
                }

                return@runOnUiThread
            }

            // NORMAL CHAT MESSAGE
            if (type != "message") {
                return@runOnUiThread
            }

            val messageText = packet.optString(
                "text",
                ""
            ).trim()

            val messageId = packet.optString(
                "message_id",
                ""
            )

            val time = packet.optLong(
                "time",
                System.currentTimeMillis()
            )

            if (messageText.isEmpty() ||
                messageText.length > 2000 ||
                !messageId.matches(uuidPattern)
            ) {
                return@runOnUiThread
            }

            val array = org.json.JSONArray(
                messagePrefs.getString(key, "[]") ?: "[]"
            )

            var alreadySaved = false

            for (i in 0 until array.length()) {
                val oldItem = array.optJSONObject(i) ?: continue

                if (oldItem.optString("id", "") == messageId) {
                    alreadySaved = true
                    break
                }
            }

            // Save incoming message only once.
            if (!alreadySaved) {
                val item = org.json.JSONObject().apply {
                    put("mine", false)
                    put("text", messageText)
                    put("time", time)
                    put("id", messageId)
                    put("status", "RECEIVED")
                }

                array.put(item)

                messagePrefs.edit()
                    .putString(key, array.toString())
                    .apply()

                sendBroadcast(
                    Intent(
                        "com.raju.qovra.MESSAGE_RECEIVED"
                    ).apply {
                        setPackage(packageName)
                        putExtra("friend_id", from)
                    }
                )

                updateNearbyStatus(
                    "New message received from $from"
                )
            }

            // Send ACK after the message is saved.
            val ackPacket = org.json.JSONObject().apply {
                put("type", "message_ack")
                put("from", myId)
                put("to", from)
                put("message_id", messageId)
                put("time", System.currentTimeMillis())
            }

            val ackBytes = ackPacket.toString()
                .toByteArray(Charsets.UTF_8)

            val ackSent = NearbyConnectionManager.activeInstance
                ?.sendMessage(ackBytes) ?: false

            if (!ackSent) {
                updateNearbyStatus(
                    "Message saved; delivery acknowledgement pending"
                )
            }

        } catch (_: Exception) {
            updateNearbyStatus(
                "Could not read incoming data"
            )
        }
    }
}


    override fun onBackPressed() {
        if (selectedTab != 0) {
            showPage(0)
        } else {
            super.onBackPressed()
        }
    }
}
