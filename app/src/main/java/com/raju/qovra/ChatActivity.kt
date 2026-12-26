
package com.raju.qovra

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.content.Context
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatActivity : Activity() {

    private val bg = Color.rgb(7, 10, 25)
    private val card = Color.rgb(18, 24, 48)
    private val cyan = Color.rgb(0, 220, 255)
    private val purple = Color.rgb(170, 100, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(150, 165, 190)

    private lateinit var friendId: String
    private lateinit var messageList: LinearLayout
    private lateinit var messageScroll: ScrollView
    private lateinit var messageInput: EditText

    private val prefs by lazy {
        getSharedPreferences(
            "qovra_local_messages",
            Context.MODE_PRIVATE
        )
    }

    private data class LocalMessage(
        val mine: Boolean,
        val text: String,
        val time: Long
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

        if (bold) {
            typeface = Typeface.DEFAULT_BOLD
        }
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
            setPadding(
                dp(16),
                dp(14),
                dp(16),
                dp(12)
            )
            setBackgroundColor(bg)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }

        val back = label("‹", 34f, purple, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(16), 0)
            setOnClickListener {
                finish()
            }
        }

        header.addView(back)

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        titleBox.addView(
            label(friendId, 18f, cyan, true)
        )

        titleBox.addView(
            label("LOCAL CHAT • NOT CONNECTED", 10f, muted)
        )

        header.addView(
            titleBox,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        root.addView(header)

        messageScroll = ScrollView(this).apply {
            isFillViewport = true
        }

        messageList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(4),
                dp(10),
                dp(4),
                dp(12)
            )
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
            setPadding(
                dp(10),
                dp(6),
                dp(6),
                dp(6)
            )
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

            setPadding(
                dp(8),
                dp(8),
                dp(8),
                dp(8)
            )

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
            background = rounded(
                Color.rgb(15, 85, 110),
                12
            )

            setPadding(
                dp(15),
                dp(13),
                dp(15),
                dp(13)
            )

            setOnClickListener {
                sendMessage()
            }
        }

        composer.addView(send)
        root.addView(composer)

        setContentView(root)
        renderMessages()
    }

    private fun storageKey(): String {
        return "chat_" + friendId
    }

    private fun readMessages(): MutableList<LocalMessage> {
        val raw = prefs.getString(
            storageKey(),
            "[]"
        ) ?: "[]"

        val result = mutableListOf<LocalMessage>()

        try {
            val array = org.json.JSONArray(raw)

            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue

                val text = item.optString("text", "")

                if (text.isEmpty()) continue

                result.add(
                    LocalMessage(
                        mine = item.optBoolean("mine", false),
                        text = text,
                        time = item.optLong("time", 0L)
                    )
                )
            }
        } catch (_: Exception) {
        }

        return result
    }

    private fun saveMessages(
        messages: List<LocalMessage>
    ) {
        val array = org.json.JSONArray()

        messages.forEach { message ->
            val item = org.json.JSONObject()

            item.put("mine", message.mine)
            item.put("text", message.text)
            item.put("time", message.time)

            array.put(item)
        }

        prefs.edit()
            .putString(storageKey(), array.toString())
            .apply()
    }

    private fun sendMessage() {
        val value = messageInput.text
            .toString()
            .trim()

        if (value.isEmpty()) return

        val messages = readMessages()

        messages.add(
            LocalMessage(
                mine = true,
                text = value,
                time = System.currentTimeMillis()
            )
        )

        saveMessages(messages)

        messageInput.text.clear()

        renderMessages()
    }

    private fun renderMessages() {
        messageList.removeAllViews()

        val messages = readMessages()

        if (messages.isEmpty()) {
            val empty = label(
                "Your local conversation starts here.\nMessages are saved on this phone only.",
                13f,
                muted
            ).apply {
                gravity = Gravity.CENTER

                setPadding(
                    dp(18),
                    dp(35),
                    dp(18),
                    dp(35)
                )
            }

            messageList.addView(empty)
            return
        }

        messages.forEach { message ->

            val bubbleContent = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL

                background = rounded(
                    if (message.mine) {
                        Color.rgb(15, 85, 110)
                    } else {
                        card
                    },
                    16
                )

                setPadding(
                    dp(14),
                    dp(10),
                    dp(14),
                    dp(7)
                )
            }

            val messageText = label(
                message.text,
                15f,
                white
            ).apply {
                maxWidth = (
                    resources.displayMetrics.widthPixels * 0.76f
                ).toInt()
            }

            bubbleContent.addView(messageText)

            val timeText = label(
                formatTime(message.time),
                10f,
                Color.rgb(190, 205, 220)
            ).apply {
                gravity = Gravity.END
                setPadding(0, dp(5), 0, 0)
            }

            if (message.time > 0L) {
                bubbleContent.addView(timeText)
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL

                gravity = if (message.mine) {
                    Gravity.END
                } else {
                    Gravity.START
                }

                setPadding(
                    0,
                    dp(4),
                    0,
                    dp(4)
                )
            }

            row.addView(
                bubbleContent,
                LinearLayout.LayoutParams(-2, -2)
            )

            messageList.addView(row)
        }

        messageScroll.post {
            messageScroll.fullScroll(
                ScrollView.FOCUS_DOWN
            )
        }
    }
}
