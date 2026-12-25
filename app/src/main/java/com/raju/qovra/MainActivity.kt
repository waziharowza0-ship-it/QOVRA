
package com.raju.qovra

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.EditText
import android.widget.Toast

class MainActivity : Activity() {

    private val bg = Color.rgb(7, 10, 25)
    private val card = Color.rgb(18, 24, 48)
    private val cyan = Color.rgb(0, 220, 255)
    private val purple = Color.rgb(170, 100, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(150, 165, 190)

    private lateinit var main: LinearLayout
    private lateinit var content: LinearLayout
    private var selectedTab = 0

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
        parent.addView(item, LinearLayout.LayoutParams(
            -1, -2
        ).apply {
            bottomMargin = dp(12)
        })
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

        main.addView(scroll, LinearLayout.LayoutParams(
            -1, 0, 1f
        ))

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
        showHeader("Connect Beyond Boundaries")

        content.addView(section("WELCOME"))

        val welcome = makeCard()
        welcome.addView(text(
            "Stay connected with QOVRA",
            20f, white, true
        ))
        welcome.addView(text(
            "Message people nearby without internet or connect with friends around the world.",
            13f, muted
        ).apply {
            setPadding(0, dp(10), 0, dp(16))
        })

        welcome.addView(actionButton("EXPLORE NEARBY", Color.rgb(20, 85, 110)) {
            showPage(2)
        })

        content.addView(welcome)

        content.addView(section("QUICK ACCESS"))

        addMessage(
            content,
            "⌁  Nearby Connection",
            "Discover people around you using direct wireless connections."
        )

        addMessage(
            content,
            "✉  Your Messages",
            "Your conversations will appear here."
        )

        addMessage(
            content,
            "◎  Global Messaging",
            "Stay connected with friends in other cities."
        )

        content.addView(text(
            "Created by RAJU",
            12f,
            Color.rgb(255, 195, 75)
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(25), 0, dp(10))
        })
    }

    private fun showChats() {
        showHeader("Your conversations")

        content.addView(section("MESSAGES"))

        val empty = makeCard().apply {
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(35), dp(20), dp(35))
        }

        empty.addView(text("✉", 42f, purple, true))
        empty.addView(text(
            "No conversations yet",
            17f, white, true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(8))
        })

        empty.addView(text(
            "Connect with someone nearby to start chatting.",
            13f, muted
        ).apply {
            gravity = Gravity.CENTER
        })

        empty.addView(actionButton(
            "FIND PEOPLE NEARBY",
            Color.rgb(20, 85, 110)
        ) {
            showPage(2)
        }.apply {
            setPadding(dp(20), dp(14), dp(20), dp(14))
            val params = LinearLayout.LayoutParams(
                -1, -2
            )
            params.topMargin = dp(22)
            empty.addView(this, params)
        })

        content.addView(empty)
    }

    private fun showNearby() {
        showHeader("Connect without boundaries")

        content.addView(section("NEARBY CONNECTION"))

        val nearby = makeCard()

        nearby.addView(text(
            "⌁  Discover Nearby Devices",
            20f, cyan, true
        ))

        nearby.addView(text(
            "Find people close to you and connect directly without using mobile internet.",
            13f, muted
        ).apply {
            setPadding(0, dp(12), 0, dp(20))
        })

        nearby.addView(actionButton(
            "START NEARBY SETUP",
            Color.rgb(15, 85, 110)
        ) {
            android.app.AlertDialog.Builder(this)
                .setTitle("Nearby connection")
                .setMessage(
                    "The nearby wireless connection system is the next development step. Device discovery and connection are not active yet."
                )
                .setPositiveButton("OK", null)
                .show()
        })

        content.addView(nearby)

        content.addView(section("HOW IT WORKS"))

        addMessage(
            content,
            "01  Discover",
            "Find other QOVRA users nearby."
        )

        addMessage(
            content,
            "02  Connect",
            "Create a direct wireless connection."
        )

        addMessage(
            content,
            "03  Communicate",
            "Send messages and make calls."
        )

        content.addView(section("CONNECTION STATUS"))

        val status = makeCard()
        status.addView(text(
            "Not connected",
            17f, muted, true
        ))
        status.addView(text(
            "No nearby device has been connected.",
            13f, muted
        ).apply {
            setPadding(0, dp(8), 0, 0)
        })
        content.addView(status)
    }

    private fun showProfile() {
        showHeader("Your QOVRA account")

        content.addView(section("PROFILE"))

        val profile = makeCard().apply {
            gravity = Gravity.CENTER
        }

        profile.addView(text("◉", 52f, cyan, true))
        profile.addView(text(
            "QOVRA USER",
            19f, white, true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(5))
        })

        profile.addView(text(
            "Your profile setup will be available here.",
            13f, muted
        ).apply {
            gravity = Gravity.CENTER
        })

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
        if (oldNav != null) main.removeView(oldNav)

        val nav = LinearLayout(this).apply {
            tag = "qovra_navigation"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(12), dp(5), dp(12))
            background = rounded(Color.rgb(13, 18, 38), 18)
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

        main.addView(nav, LinearLayout.LayoutParams(
            -1, -2
        ).apply {
            setMargins(dp(10), dp(5), dp(10), dp(8))
        })
    }

    override fun onBackPressed() {
        if (selectedTab != 0) {
            showPage(0)
        } else {
            super.onBackPressed()
        }
    }
}
