package com.raju.qovra

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.content.Intent
import android.widget.*

class FriendsActivity : Activity() {

    private val bg = Color.rgb(8, 6, 17)
    private val card = Color.rgb(25, 19, 38)
    private val cyan = Color.rgb(196, 161, 255)
    private val purple = Color.rgb(160, 104, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(169, 157, 187)

    private lateinit var friendInput: EditText
    private lateinit var friendList: LinearLayout

    private val prefs by lazy {
        getSharedPreferences("qovra_friends", MODE_PRIVATE)
    }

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = bg
        window.navigationBarColor = bg

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(20))
            setBackgroundColor(bg)
        }

        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        scroll.addView(body)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        body.addView(label("QOVRA", 30f, cyan, true))
        body.addView(
            label("Add and manage your friends", 13f, muted)
        )

        body.addView(
            label("ADD FRIEND", 16f, white, true).apply {
                setPadding(0, dp(28), 0, dp(12))
            }
        )

        val addCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(card, 18)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        friendInput = EditText(this).apply {
            hint = "Enter QOVRA ID (QV-XXXXXXXX)"
            setHintTextColor(muted)
            setTextColor(white)
            textSize = 15f
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            background = rounded(Color.rgb(35, 27, 51), 12)
            setPadding(dp(14), dp(13), dp(14), dp(13))
        }

        addCard.addView(
            friendInput,
            LinearLayout.LayoutParams(-1, -2)
        )

        val addButton = label("ADD FRIEND", 14f, white, true).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(111, 55, 190), 12)
            setPadding(dp(15), dp(15), dp(15), dp(15))
            isClickable = true
            isFocusable = true
            setOnClickListener { addFriend() }
        }

        addCard.addView(
            addButton,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(14)
            }
        )

        body.addView(addCard)

        body.addView(
            label("MY FRIENDS", 16f, white, true).apply {
                setPadding(0, dp(28), 0, dp(12))
            }
        )

        val listCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(card, 18)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        friendList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        listCard.addView(friendList)
        body.addView(listCard)

        val backButton = label("BACK", 14f, white, true).apply {
            gravity = Gravity.CENTER
            background = rounded(purple, 12)
            setPadding(dp(15), dp(15), dp(15), dp(15))
            isClickable = true
            setOnClickListener { finish() }
        }

        root.addView(
            backButton,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(12)
            }
        )

        setContentView(root)
        renderFriends()
    }

    private fun addFriend() {
        val id = friendInput.text.toString()
            .trim()
            .uppercase()

        if (!id.matches(Regex("^QV-[A-F0-9]{8}$"))) {
            Toast.makeText(
                this,
                "Invalid QOVRA ID",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val account = getSharedPreferences(
            "qovra_account",
            MODE_PRIVATE
        )

        val myId = account.getString(
            "qovra_id",
            ""
        )?.uppercase()

        if (id == myId) {
            Toast.makeText(
                this,
                "You cannot add your own ID",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val friends = prefs.getStringSet(
            "friend_ids",
            emptySet()
        )?.toMutableSet() ?: mutableSetOf()

        if (!friends.add(id)) {
            Toast.makeText(
                this,
                "Friend already added",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        prefs.edit()
            .putStringSet("friend_ids", friends)
            .apply()

        friendInput.text.clear()
        renderFriends()

        Toast.makeText(
            this,
            "Friend ID saved",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun renderFriends() {
        friendList.removeAllViews()

        val friends = prefs.getStringSet(
            "friend_ids",
            emptySet()
        )?.toList()?.sorted() ?: emptyList()

        if (friends.isEmpty()) {
            friendList.addView(
                label("No friends added yet.", 14f, muted)
            )
            return
        }

        friends.forEach { id ->

            val item = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }

            val idText = label(id, 14f, cyan, true)

            item.addView(
                idText,
                LinearLayout.LayoutParams(0, -2, 1f)
            )

            // OPEN CHAT BUTTON
            val chat = label("CHAT", 11f, white, true).apply {
                gravity = Gravity.CENTER
                background = rounded(
                    Color.rgb(111, 55, 190),
                    8
                )
                setPadding(dp(10), dp(9), dp(10), dp(9))
                isClickable = true
                isFocusable = true

                setOnClickListener {
                    val intent = Intent(
                        this@FriendsActivity,
                        ChatActivity::class.java
                    )

                    intent.putExtra("friend_id", id)
                    startActivity(intent)
                }
            }

            item.addView(
                chat,
                LinearLayout.LayoutParams(-2, -2).apply {
                    marginEnd = dp(8)
                }
            )

            // REMOVE FRIEND BUTTON
            val remove = label(
                "REMOVE",
                11f,
                white,
                true
            ).apply {
                gravity = Gravity.CENTER
                background = rounded(
                    Color.rgb(115, 40, 65),
                    8
                )
                setPadding(dp(10), dp(9), dp(10), dp(9))
                isClickable = true
                isFocusable = true

                setOnClickListener {
                    val updated = prefs.getStringSet(
                        "friend_ids",
                        emptySet()
                    )?.toMutableSet() ?: mutableSetOf()

                    updated.remove(id)

                    prefs.edit()
                        .putStringSet("friend_ids", updated)
                        .apply()

                    renderFriends()

                    Toast.makeText(
                        this@FriendsActivity,
                        "Friend removed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            item.addView(remove)
            friendList.addView(item)
        }
    }
}
