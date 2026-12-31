package com.raju.qovra

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.UUID

class AccountActivity : Activity() {

    private val bg = Color.rgb(8, 6, 17)
    private val card = Color.rgb(25, 19, 38)
    private val cyan = Color.rgb(196, 161, 255)
    private val purple = Color.rgb(160, 104, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(169, 157, 187)

    private val prefs by lazy {
        getSharedPreferences("qovra_account", Context.MODE_PRIVATE)
    }

    private lateinit var root: LinearLayout

    private fun dp(v: Int) =
        (v * resources.displayMetrics.density).toInt()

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

    private fun panel() =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(card)
                cornerRadius = dp(20).toFloat()
            }
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }

    private fun button(
        value: String,
        action: () -> Unit
    ) = label(value, 15f, white, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply {
            setColor(Color.rgb(111, 55, 190))
            cornerRadius = dp(14).toFloat()
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = bg
        window.navigationBarColor = bg

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(25), dp(24), dp(25))
            setBackgroundColor(bg)
        }

        setContentView(root)

        val existingId = prefs.getString("qovra_id", null)

        if (existingId.isNullOrBlank()) {
            showCreateAccount()
        } else {
            showExistingAccount()
        }
    }

    private fun showCreateAccount() {
        root.removeAllViews()

        root.addView(
            label("QOVRA", 38f, cyan, true).apply {
                gravity = Gravity.CENTER
            }
        )

        root.addView(
            label(
                "CONNECT BEYOND BOUNDARIES",
                11f,
                purple,
                true
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(30))
            }
        )

        val box = panel()

        box.addView(
            label("CREATE YOUR ACCOUNT", 19f, white, true)
        )

        box.addView(
            label(
                "No phone number required. Create your own QOVRA identity.",
                13f,
                muted
            ).apply {
                setPadding(0, dp(10), 0, dp(20))
            }
        )

        box.addView(
            label("YOUR DISPLAY NAME", 12f, cyan, true)
        )

        val nameInput = EditText(this).apply {
            hint = "Enter your name"
            setHintTextColor(muted)
            setTextColor(white)
            textSize = 16f
            setSingleLine(true)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable().apply {
                setColor(Color.rgb(14, 10, 24))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.rgb(91, 62, 133))
            }
        }

        box.addView(
            nameInput,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(10)
                bottomMargin = dp(20)
            }
        )

        box.addView(button("CREATE QOVRA ID") {
            val name = nameInput.text.toString().trim()

            if (name.length < 2) {
                nameInput.error = "Enter at least 2 characters"
                return@button
            }

            val id = "QV-" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .take(8)
                .uppercase()

            prefs.edit()
                .putString("display_name", name)
                .putString("qovra_id", id)
                .putLong("created_at", System.currentTimeMillis())
                .apply()

            showExistingAccount()
        })

        root.addView(
            box,
            LinearLayout.LayoutParams(-1, -2)
        )

        root.addView(
            label(
                "Created by RAJU",
                12f,
                Color.rgb(205, 169, 255)
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(28), 0, 0)
            }
        )
    }

    private fun showExistingAccount() {
        root.removeAllViews()

        val name = prefs.getString("display_name", "QOVRA USER")
            ?: "QOVRA USER"

        val id = prefs.getString("qovra_id", "")
            ?: ""

        root.addView(
            label("QOVRA", 36f, cyan, true).apply {
                gravity = Gravity.CENTER
            }
        )

        root.addView(
            label("YOUR ACCOUNT IS READY", 12f, purple, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(25))
            }
        )

        val box = panel()

        box.addView(
            label("WELCOME", 13f, muted, true)
        )

        box.addView(
            label(name, 24f, white, true).apply {
                setPadding(0, dp(8), 0, dp(20))
            }
        )

        box.addView(
            label("YOUR QOVRA ID", 12f, cyan, true)
        )

        box.addView(
            label(id, 25f, white, true).apply {
                setPadding(0, dp(12), 0, dp(18))
            }
        )

        box.addView(button("COPY QOVRA ID") {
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
        })

        box.addView(
            button("SHARE MY ID") {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(
                        Intent.EXTRA_TEXT,
                        "Connect with me on QOVRA.\nMy QOVRA ID: $id"
                    )
                }

                startActivity(
                    Intent.createChooser(send, "Share QOVRA ID")
                )
            }.apply {
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = GradientDrawable().apply {
                    setColor(Color.rgb(82, 42, 135))
                    cornerRadius = dp(14).toFloat()
                }
            },
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(12)
            }
        )

        box.addView(button("CONTINUE TO QOVRA") {
            startActivity(
                Intent(this, MainActivity::class.java)
            )
            finish()
        }.apply {
            setPadding(dp(16), dp(17), dp(16), dp(17))
        }, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(22)
        })

        root.addView(
            box,
            LinearLayout.LayoutParams(-1, -2)
        )

        root.addView(
            label("Created by RAJU", 12f, Color.rgb(205, 169, 255))
                .apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(25), 0, 0)
                }
        )
    }
}
