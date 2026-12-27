
package com.raju.qovra

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

class CallActivity : Activity() {

    companion object {
        const val EXTRA_FRIEND_ID = "friend_id"
        const val EXTRA_CALL_ID = "call_id"
        const val EXTRA_INCOMING = "incoming"
        const val ACTION_CALL_EVENT = "com.raju.qovra.CALL_EVENT"
        const val ACTION_CONNECTION_LOST =
            "com.raju.qovra.CONNECTION_LOST"
        const val EXTRA_EVENT = "event"

        @Volatile
        var activeCallId: String? = null
    }

    private val bg = Color.rgb(7, 10, 25)
    private val card = Color.rgb(18, 24, 48)
    private val cyan = Color.rgb(0, 220, 255)
    private val purple = Color.rgb(170, 100, 255)
    private val green = Color.rgb(25, 155, 95)
    private val red = Color.rgb(185, 50, 70)
    private val white = Color.WHITE
    private val muted = Color.rgb(150, 165, 190)

    private lateinit var friendId: String
    private lateinit var callId: String
    private lateinit var statusText: TextView
    private lateinit var actionArea: LinearLayout

    private var incoming = false
    private var connected = false
    private var finishedCall = false
    private var receiverRegistered = false

    private var incomingRingtone: Ringtone? = null
    private var callVibrator: Vibrator? = null
    private var alertActive = false

    private val mainHandler = Handler(Looper.getMainLooper())

    private val callTimeoutRunnable = Runnable {
        if (!incoming && !connected && !finishedCall) {
            statusText.text = "No answer"

            sendSignal("end")

            Toast.makeText(
                this,
                "No answer. Call ended.",
                Toast.LENGTH_SHORT
            ).show()

            mainHandler.postDelayed({
                finishCall()
            }, 1500L)
        }
    }

    private val incomingCallTimeoutRunnable = Runnable {
        if (incoming && !connected && !finishedCall) {
            statusText.text = "Missed call"

            stopIncomingAlert()
            sendSignal("end")

            Toast.makeText(
                this,
                "Missed call",
                Toast.LENGTH_SHORT
            ).show()

            mainHandler.postDelayed({
                finishCall()
            }, 1500L)
        }
    }

    private val callReceiver = object : BroadcastReceiver() {
        override fun onReceive(
            context: Context?,
            intent: Intent?
        ) {
            if (intent?.action == ACTION_CONNECTION_LOST) {
                if (activeCallId != callId || finishedCall) {
                    return
                }

                runOnUiThread {
                    if (finishedCall) return@runOnUiThread

                    statusText.text = "Connection lost"

                    mainHandler.removeCallbacks(
                        callTimeoutRunnable
                    )

                    mainHandler.removeCallbacks(
                        incomingCallTimeoutRunnable
                    )

                    stopIncomingAlert()

                    Toast.makeText(
                        this@CallActivity,
                        "Bluetooth connection lost",
                        Toast.LENGTH_SHORT
                    ).show()

                    mainHandler.postDelayed({
                        finishCall()
                    }, 1000L)
                }

                return
            }

            if (intent?.action != ACTION_CALL_EVENT) return

            val eventFriend =
                intent.getStringExtra("friend_id").orEmpty()

            val eventCallId =
                intent.getStringExtra("call_id").orEmpty()

            val event =
                intent.getStringExtra(EXTRA_EVENT).orEmpty()

            if (eventFriend != friendId ||
                eventCallId != callId
            ) {
                return
            }

            runOnUiThread {
                handleRemoteEvent(event)
            }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(
        color: Int,
        radius: Int
    ) = GradientDrawable().apply {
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
        gravity = Gravity.CENTER

        if (bold) {
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun button(
        value: String,
        color: Int,
        action: () -> Unit
    ) = label(value, 14f, white, true).apply {
        background = rounded(color, 16)

        setPadding(
            dp(12),
            dp(17),
            dp(12),
            dp(17)
        )

        isClickable = true
        isFocusable = true

        setOnClickListener {
            if (!finishedCall) {
                action()
            }
        }
    }

    private fun addButton(
        parent: LinearLayout,
        title: String,
        color: Int,
        weight: Float = 1f,
        action: () -> Unit
    ) {
        parent.addView(
            button(title, color, action),
            LinearLayout.LayoutParams(
                0,
                -2,
                weight
            ).apply {
                setMargins(
                    dp(5),
                    0,
                    dp(5),
                    0
                )
            }
        )
    }

    private fun startIncomingAlert() {
        if (!incoming || alertActive || finishedCall) {
            return
        }

        alertActive = true

        try {
            val ringtoneUri: Uri? =
                RingtoneManager.getDefaultUri(
                    RingtoneManager.TYPE_RINGTONE
                )

            if (ringtoneUri != null) {
                incomingRingtone =
                    RingtoneManager.getRingtone(
                        applicationContext,
                        ringtoneUri
                    )

                if (Build.VERSION.SDK_INT >= 28) {
                    incomingRingtone?.isLooping = true
                }

                incomingRingtone?.play()
            }
        } catch (_: Exception) {
            incomingRingtone = null
        }

        try {
            val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                getSystemService(VibratorManager::class.java)
                    ?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(
                    Context.VIBRATOR_SERVICE
                ) as? Vibrator
            }

            callVibrator = vibrator

            if (vibrator?.hasVibrator() == true) {
                val pattern = longArrayOf(
                    0L,
                    700L,
                    500L,
                    700L,
                    1000L
                )

                if (Build.VERSION.SDK_INT >= 26) {
                    vibrator.vibrate(
                        VibrationEffect.createWaveform(
                            pattern,
                            0
                        )
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, 0)
                }
            }
        } catch (_: Exception) {
            callVibrator = null
        }
    }

    private fun stopIncomingAlert() {
        alertActive = false

        try {
            incomingRingtone?.stop()
        } catch (_: Exception) {
        }

        incomingRingtone = null

        try {
            callVibrator?.cancel()
        } catch (_: Exception) {
        }

        callVibrator = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        friendId =
            intent.getStringExtra(EXTRA_FRIEND_ID).orEmpty()

        callId =
            intent.getStringExtra(EXTRA_CALL_ID).orEmpty()

        incoming =
            intent.getBooleanExtra(EXTRA_INCOMING, false)

        if (!friendId.matches(
                Regex("^QV-[A-F0-9]{8}$")
            ) || callId.isBlank() || callId.length > 100
        ) {
            finish()
            return
        }

        activeCallId = callId

        window.statusBarColor = bg
        window.navigationBarColor = bg

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER

            setPadding(
                dp(22),
                dp(20),
                dp(22),
                dp(20)
            )

            setBackgroundColor(bg)
        }

        root.addView(
            label(
                "QOVRA",
                32f,
                cyan,
                true
            )
        )

        root.addView(
            label(
                if (incoming) {
                    "INCOMING CALL"
                } else {
                    "VOICE CALL"
                },
                12f,
                muted,
                true
            ).apply {
                setPadding(
                    0,
                    dp(8),
                    0,
                    dp(35)
                )
            }
        )

        val avatar = LinearLayout(this).apply {
            gravity = Gravity.CENTER

            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(card)
                setStroke(dp(2), purple)
            }

            setPadding(
                dp(30),
                dp(30),
                dp(30),
                dp(30)
            )
        }

        avatar.addView(
            label(
                "◉",
                58f,
                purple,
                true
            )
        )

        root.addView(
            avatar,
            LinearLayout.LayoutParams(
                dp(145),
                dp(145)
            ).apply {
                gravity = Gravity.CENTER
            }
        )

        root.addView(
            label(
                friendId,
                22f,
                white,
                true
            ).apply {
                setPadding(
                    0,
                    dp(25),
                    0,
                    dp(8)
                )
            }
        )

        root.addView(
            label(
                "QOVRA FRIEND",
                11f,
                cyan,
                true
            ).apply {
                setPadding(
                    0,
                    0,
                    0,
                    dp(18)
                )
            }
        )

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(card, 16)

            setPadding(
                dp(18),
                dp(15),
                dp(18),
                dp(15)
            )
        }

        statusText = label(
            if (incoming) {
                "Incoming call request"
            } else {
                "Calling..."
            },
            15f,
            white,
            true
        )

        statusCard.addView(statusText)

        statusCard.addView(
            label(
                if (incoming) {
                    "Someone is trying to reach you"
                } else {
                    "Waiting for the other person..."
                },
                11f,
                muted
            ).apply {
                setPadding(
                    0,
                    dp(7),
                    0,
                    0
                )
            }
        )

        root.addView(
            statusCard,
            LinearLayout.LayoutParams(
                -1,
                -2
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(25)
            }
        )

        actionArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }

        root.addView(
            actionArea,
            LinearLayout.LayoutParams(
                -1,
                -2
            )
        )

        root.addView(
            label(
                "CALL SIGNALING ONLY",
                10f,
                cyan,
                true
            ).apply {
                setPadding(
                    0,
                    dp(28),
                    0,
                    dp(7)
                )
            }
        )

        root.addView(
            label(
                "Live voice audio is not available yet.",
                11f,
                muted
            )
        )

        setContentView(root)

        renderActions()

        if (incoming) {
            startIncomingAlert()

            mainHandler.postDelayed(
                incomingCallTimeoutRunnable,
                30_000L
            )
        } else {
            mainHandler.postDelayed(
                callTimeoutRunnable,
                30_000L
            )
        }
    }

    override fun onStart() {
        super.onStart()

        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_CALL_EVENT)
                addAction(ACTION_CONNECTION_LOST)
            }

            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(
                    callReceiver,
                    filter,
                    Context.RECEIVER_NOT_EXPORTED
                )
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(
                    callReceiver,
                    filter
                )
            }

            receiverRegistered = true
        }
    }

    override fun onStop() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(callReceiver)
            } catch (_: Exception) {
            }

            receiverRegistered = false
        }

        super.onStop()
    }

    private fun handleRemoteEvent(event: String) {
        if (finishedCall) return

        when (event) {
            "accept" -> {
                if (!incoming && !connected) {
                    mainHandler.removeCallbacks(
                        callTimeoutRunnable
                    )

                    connected = true
                    statusText.text = "Call accepted"

                    renderActions()
                }
            }

            "reject" -> {
                statusText.text = "Call rejected"

                Toast.makeText(
                    this,
                    "Call was rejected",
                    Toast.LENGTH_SHORT
                ).show()

                finishCall()
            }

            "end" -> {
                statusText.text = "Call ended"

                Toast.makeText(
                    this,
                    "The other person ended the call",
                    Toast.LENGTH_SHORT
                ).show()

                finishCall()
            }
        }
    }

    private fun renderActions() {
        actionArea.removeAllViews()

        if (incoming) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }

            addButton(
                row,
                "ACCEPT",
                green
            ) {
                if (sendSignal("accept")) {
                    mainHandler.removeCallbacks(
                        incomingCallTimeoutRunnable
                    )

                    stopIncomingAlert()

                    incoming = false
                    connected = true

                    statusText.text = "Call connected"

                    renderActions()
                }
            }

            addButton(
                row,
                "REJECT",
                red
            ) {
                sendSignal("reject")
                finishCall()
            }

            actionArea.addView(
                row,
                LinearLayout.LayoutParams(
                    -1,
                    -2
                )
            )
        } else {
            actionArea.addView(
                button(
                    if (connected) {
                        "END CALL"
                    } else {
                        "CANCEL CALL"
                    },
                    red
                ) {
                    sendSignal("end")
                    finishCall()
                },
                LinearLayout.LayoutParams(
                    -1,
                    -2
                )
            )
        }
    }

    private fun sendSignal(event: String): Boolean {
        val myId = getSharedPreferences(
            "qovra_account",
            Context.MODE_PRIVATE
        ).getString(
            "qovra_id",
            ""
        ).orEmpty()

        if (!myId.matches(
                Regex("^QV-[A-F0-9]{8}$")
            )
        ) {
            Toast.makeText(
                this,
                "Create your QOVRA account first",
                Toast.LENGTH_SHORT
            ).show()

            return false
        }

        val packet = JSONObject().apply {
            put("type", "call")
            put("event", event)
            put("from", myId)
            put("to", friendId)
            put("call_id", callId)
            put("time", System.currentTimeMillis())
        }

        val sent = NearbyConnectionManager.activeInstance
            ?.sendMessage(
                packet.toString().toByteArray(
                    Charsets.UTF_8
                )
            ) ?: false

        if (!sent) {
            Toast.makeText(
                this,
                "Bluetooth connection is not ready",
                Toast.LENGTH_SHORT
            ).show()
        }

        return sent
    }

    private fun finishCall() {
        if (finishedCall) return

        finishedCall = true

        mainHandler.removeCallbacks(
            callTimeoutRunnable
        )

        mainHandler.removeCallbacks(
            incomingCallTimeoutRunnable
        )

        stopIncomingAlert()

        finish()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(
            callTimeoutRunnable
        )

        mainHandler.removeCallbacks(
            incomingCallTimeoutRunnable
        )

        if (activeCallId == callId) {
            activeCallId = null
        }

        stopIncomingAlert()

        super.onDestroy()
    }

    override fun onBackPressed() {
        if (!finishedCall) {
            AlertDialog.Builder(this)
                .setTitle("End call?")
                .setMessage(
                    "Do you want to leave this call?"
                )
                .setNegativeButton(
                    "STAY",
                    null
                )
                .setPositiveButton(
                    "END"
                ) { _, _ ->
                    sendSignal("end")
                    finishCall()
                }
                .show()
        } else {
            super.onBackPressed()
        }
    }
}
