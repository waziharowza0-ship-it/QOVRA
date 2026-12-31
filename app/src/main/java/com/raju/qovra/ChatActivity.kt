package com.raju.qovra

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

class ChatActivity : Activity() {

    private val bg = Color.rgb(8, 6, 17)
    private val card = Color.rgb(25, 19, 38)
    private val cyan = Color.rgb(196, 161, 255)
    private val purple = Color.rgb(160, 104, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(169, 157, 187)

    private lateinit var friendId: String
    private lateinit var messageList: LinearLayout
    private lateinit var messageScroll: ScrollView
    private lateinit var messageInput: EditText
    private lateinit var searchInput: EditText
    private lateinit var connectionStatus: TextView

    private var receiverRegistered = false
    private var connectionReceiverRegistered = false

    private val prefs by lazy {
        getSharedPreferences("qovra_local_messages", Context.MODE_PRIVATE)
    }

    private val messageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.getStringExtra("friend_id") == friendId) {
                runOnUiThread {
                    markConversationRead()
                    renderMessages()
                }
            }
        }
    }

    private val connectionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val connected = intent?.getBooleanExtra("connected", false) ?: false
            updateConnectionStatus(connected)
        }
    }

    private data class LocalMessage(
        val mine: Boolean,
        val text: String,
        val time: Long,
        val id: String = "",
        val status: String = "",
        val read: Boolean = false
    )

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun label(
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

    private fun updateConnectionStatus(connected: Boolean) {
        if (!::connectionStatus.isInitialized) return

        connectionStatus.text = if (connected) {
            "BLUETOOTH: CONNECTED"
        } else {
            "BLUETOOTH: DISCONNECTED"
        }

        connectionStatus.setTextColor(
            if (connected) cyan else muted
        )
    }

    private fun formatTime(time: Long): String {
        if (time <= 0L) return ""
        return SimpleDateFormat(
            "dd MMM, hh:mm a",
            Locale.getDefault()
        ).format(Date(time))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        friendId = intent.getStringExtra("friend_id").orEmpty()
        if (!friendId.matches(Regex("^QV-[A-F0-9]{8}$"))) {
            finish()
            return
        }

        window.statusBarColor = bg
        window.navigationBarColor = bg

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(12))
            setBackgroundColor(bg)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }

        val back = label("鈥�", 34f, purple, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(16), 0)
            setOnClickListener { finish() }
        }
        header.addView(back)

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        titleBox.addView(label(friendId, 17f, cyan, true))
        titleBox.addView(label("BLUETOOTH CHAT", 9f, muted))

        connectionStatus = label(
            "BLUETOOTH: CHECKING",
            10f,
            muted
        )

        titleBox.addView(connectionStatus)
        header.addView(titleBox, LinearLayout.LayoutParams(0, -2, 1f))

        val callButton = label(
            "CALL",
            10f,
            Color.rgb(191, 148, 255),
            true
        ).apply {
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setOnClickListener {
                startCall()
            }
        }
        header.addView(callButton)

        val searchButton = label("SEARCH", 10f, cyan, true).apply {
            setPadding(dp(7), dp(10), dp(7), dp(10))
            setOnClickListener {
                if (searchInput.visibility == View.VISIBLE) {
                    searchInput.text.clear()
                    searchInput.visibility = View.GONE
                } else {
                    searchInput.visibility = View.VISIBLE
                    searchInput.requestFocus()
                }
                renderMessages()
            }
        }
        header.addView(searchButton)

        val clearButton = label("CLEAR", 10f, white, true).apply {
            setPadding(dp(7), dp(10), dp(2), dp(10))
            setOnClickListener { confirmClearConversation() }
        }
        header.addView(clearButton)
        root.addView(header)

        searchInput = EditText(this).apply {
            hint = "Search messages..."
            setHintTextColor(muted)
            setTextColor(white)
            textSize = 14f
            setSingleLine(true)
            background = rounded(card, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = View.GONE

            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?, start: Int, count: Int, after: Int
                ) {}

                override fun onTextChanged(
                    s: CharSequence?, start: Int, before: Int, count: Int
                ) {
                    renderMessages()
                }

                override fun afterTextChanged(s: Editable?) {}
            })
        }

        root.addView(
            searchInput,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(8)
            }
        )

        messageScroll = ScrollView(this).apply {
            isFillViewport = true
        }

        messageList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(10), dp(4), dp(12))
        }

        messageScroll.addView(messageList)
        root.addView(
            messageScroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(card, 16)
            setPadding(dp(10), dp(6), dp(6), dp(6))
        }

        messageInput = EditText(this).apply {
            hint = "Write a message..."
            setHintTextColor(muted)
            setTextColor(white)
            textSize = 14f
            maxLines = 4
            minLines = 1
            imeOptions = EditorInfo.IME_ACTION_SEND
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))

            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendMessage()
                    true
                } else {
                    false
                }
            }
        }

        composer.addView(
            messageInput,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val send = label("SEND", 12f, white, true).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(111, 55, 190), 12)
            setPadding(dp(15), dp(13), dp(15), dp(13))
            setOnClickListener { sendMessage() }
        }

        composer.addView(send)
        root.addView(composer)

        setContentView(root)
        renderMessages()
    }

    override fun onStart() {
        super.onStart()

        if (!receiverRegistered) {
            val filter = IntentFilter("com.raju.qovra.MESSAGE_RECEIVED")

            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(
                    messageReceiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED
                )
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(messageReceiver, filter)
            }

            receiverRegistered = true
        }

        if (!connectionReceiverRegistered) {
            val connectionFilter = IntentFilter(
                "com.raju.qovra.CONNECTION_STATUS"
            )

            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(
                    connectionReceiver,
                    connectionFilter,
                    Context.RECEIVER_NOT_EXPORTED
                )
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(
                    connectionReceiver,
                    connectionFilter
                )
            }

            connectionReceiverRegistered = true
        }

        updateConnectionStatus(
            NearbyConnectionManager.activeInstance
                ?.isConnectionReady() == true
        )

        markConversationRead()
        renderMessages()
    }

    override fun onStop() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(messageReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }

        if (connectionReceiverRegistered) {
            try {
                unregisterReceiver(connectionReceiver)
            } catch (_: Exception) {
            }
            connectionReceiverRegistered = false
        }

        super.onStop()
    }

    private fun storageKey(): String = "chat_" + friendId

    private fun readMessages(): MutableList<LocalMessage> {
        val raw = prefs.getString(storageKey(), "[]") ?: "[]"
        val result = mutableListOf<LocalMessage>()

        try {
            val array = JSONArray(raw)

            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val text = item.optString("text", "")

                if (text.isEmpty()) continue

                result.add(
                    LocalMessage(
                        mine = item.optBoolean("mine", false),
                        text = text,
                        time = item.optLong("time", 0L),
                        id = item.optString("id", ""),
                        status = item.optString("status", ""),
                        read = item.optBoolean("read", false)
                    )
                )
            }
        } catch (_: Exception) {
        }

        return result
    }

    private fun saveMessages(messages: List<LocalMessage>) {
        val array = JSONArray()

        messages.forEach { message ->
            val item = JSONObject()
            item.put("mine", message.mine)
            item.put("text", message.text)
            item.put("time", message.time)
            item.put("id", message.id)
            item.put("status", message.status)
            item.put("read", message.read)
            array.put(item)
        }

        prefs.edit()
            .putString(storageKey(), array.toString())
            .apply()
    }

    private fun markConversationRead() {
        try {
            val messages = readMessages()
            var changed = false

            val updated = messages.map { message ->
                if (!message.mine && !message.read) {
                    changed = true
                    message.copy(read = true)
                } else {
                    message
                }
            }

            if (changed) {
                saveMessages(updated)
            }
        } catch (_: Exception) {
        }
    }

    // START OUTGOING CALL

    private fun startCall() {

        if (!CallActivity.activeCallId.isNullOrBlank()) {
            Toast.makeText(
                this,
                "A call is already active",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val myId = getSharedPreferences(
            "qovra_account",
            Context.MODE_PRIVATE
        ).getString("qovra_id", "").orEmpty()

        if (!myId.matches(Regex("^QV-[A-F0-9]{8}$"))) {
            Toast.makeText(
                this,
                "Create your QOVRA account first",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val callId = UUID.randomUUID().toString()

        CallActivity.activeCallId = callId
        CallActivity.connectionLostCallId = null

        val packet = JSONObject().apply {
            put("type", "call")
            put("event", "request")
            put("from", myId)
            put("to", friendId)
            put("call_id", callId)
            put("time", System.currentTimeMillis())
        }

        val sent = NearbyConnectionManager.activeInstance
            ?.sendMessage(packet.toString().toByteArray(Charsets.UTF_8))
            ?: false

        if (!sent) {
            if (CallActivity.activeCallId == callId) {
                CallActivity.activeCallId = null
            }
            if (CallActivity.connectionLostCallId == callId) {
                CallActivity.connectionLostCallId = null
            }

            Toast.makeText(
                this,
                "Bluetooth connection is not ready",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        try {
            startActivity(
                Intent(this, CallActivity::class.java).apply {
                    putExtra(CallActivity.EXTRA_FRIEND_ID, friendId)
                    putExtra(CallActivity.EXTRA_CALL_ID, callId)
                    putExtra(CallActivity.EXTRA_INCOMING, false)
                }
            )
        } catch (_: Exception) {
            if (CallActivity.activeCallId == callId) {
                CallActivity.activeCallId = null
            }
            Toast.makeText(
                this,
                "Unable to open call screen",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun sendMessage() {
        val value = messageInput.text.toString().trim()
        if (value.isEmpty()) return

        val accountPrefs = getSharedPreferences(
            "qovra_account",
            Context.MODE_PRIVATE
        )

        val myId = accountPrefs.getString(
            "qovra_id",
            ""
        ).orEmpty()

        if (!myId.matches(Regex("^QV-[A-F0-9]{8}$"))) {
            Toast.makeText(
                this,
                "Create your QOVRA account first",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val messageId = UUID.randomUUID().toString()
        val messageTime = System.currentTimeMillis()

        val packet = JSONObject().apply {
            put("type", "message")
            put("from", myId)
            put("to", friendId)
            put("text", value)
            put("message_id", messageId)
            put("time", messageTime)
        }

        val bytes = packet.toString().toByteArray(Charsets.UTF_8)

        val manager = NearbyConnectionManager.activeInstance

        if (manager == null || !manager.sendMessage(bytes)) {
            Toast.makeText(
                this,
                "Bluetooth chat connection is not ready",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val messages = readMessages()

        messages.add(
            LocalMessage(
                mine = true,
                text = value,
                time = messageTime,
                id = messageId,
                status = "SENDING",
                read = true
            )
        )

        saveMessages(messages)
        messageInput.text.clear()
        renderMessages()

        Toast.makeText(
            this,
            "Message submitted to Bluetooth",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun confirmClearConversation() {
        val messages = readMessages()

        if (messages.isEmpty()) {
            Toast.makeText(
                this,
                "No messages to clear",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Clear conversation?")
            .setMessage(
                "All messages saved on this phone for $friendId will be deleted."
            )
            .setNegativeButton("CANCEL", null)
            .setPositiveButton("CLEAR") { _, _ ->
                saveMessages(emptyList())
                renderMessages()
                Toast.makeText(
                    this,
                    "Conversation cleared",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .show()
    }

    private fun confirmDeleteMessage(index: Int) {
        AlertDialog.Builder(this)
            .setTitle("Delete message?")
            .setMessage("This message will be deleted from this phone.")
            .setNegativeButton("CANCEL", null)
            .setPositiveButton("DELETE") { _, _ ->
                val messages = readMessages()

                if (index in messages.indices) {
                    messages.removeAt(index)
                    saveMessages(messages)
                    renderMessages()
                }
            }
            .show()
    }

    private fun renderMessages() {
        if (!::messageList.isInitialized) return

        messageList.removeAllViews()

        val allMessages = readMessages()

        val query = if (
            ::searchInput.isInitialized &&
            searchInput.visibility == View.VISIBLE
        ) {
            searchInput.text.toString().trim()
        } else {
            ""
        }

        val filtered = allMessages.withIndex().filter {
            query.isEmpty() ||
                it.value.text.contains(query, ignoreCase = true)
        }

        if (allMessages.isEmpty()) {
            messageList.addView(
                label(
                    "Your conversation starts here.\nConnect another QOVRA phone to send messages.",
                    13f,
                    muted
                ).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(18), dp(35), dp(18), dp(35))
                }
            )
            return
        }

        if (filtered.isEmpty()) {
            messageList.addView(
                label("No matching messages found.", 13f, muted).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(30), dp(12), dp(30))
                }
            )
            return
        }

        filtered.forEach { indexed ->
            val index = indexed.index
            val message = indexed.value

            val bubbleContent = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL

                background = rounded(
                    if (message.mine) {
                        Color.rgb(111, 55, 190)
                    } else {
                        card
                    },
                    16
                )

                setPadding(dp(14), dp(10), dp(14), dp(7))
            }

            val messageText = label(message.text, 15f, white).apply {
                maxWidth =
                    (resources.displayMetrics.widthPixels * 0.76f).toInt()
            }

            bubbleContent.addView(messageText)

            if (message.time > 0L) {
                bubbleContent.addView(
                    label(
                        formatTime(message.time),
                        10f,
                        Color.rgb(201, 190, 218)
                    ).apply {
                        gravity = Gravity.END
                        setPadding(0, dp(5), 0, 0)
                    }
                )
            }

            if (message.mine && message.id.isNotBlank()) {
                val delivered = message.status == "DELIVERED"

                bubbleContent.addView(
                    label(
                        if (delivered) "鉁撯湏 DELIVERED" else "鈥� SENDING",
                        9f,
                        if (delivered) cyan else muted
                    ).apply {
                        gravity = Gravity.END
                        setPadding(0, dp(3), 0, 0)
                    }
                )
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = if (message.mine) Gravity.END else Gravity.START
                setPadding(0, dp(4), 0, dp(4))

                setOnLongClickListener {
                    confirmDeleteMessage(index)
                    true
                }
            }

            bubbleContent.setOnLongClickListener {
                confirmDeleteMessage(index)
                true
            }

            row.addView(
                bubbleContent,
                LinearLayout.LayoutParams(-2, -2)
            )

            messageList.addView(row)
        }

        if (query.isEmpty()) {
            messageScroll.post {
                messageScroll.fullScroll(ScrollView.FOCUS_DOWN)
            }
        }
    }
}
