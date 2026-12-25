
package com.raju.qovra

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.EditText

class MainActivity : Activity() {

    private val bg = Color.rgb(7, 10, 25)
    private val card = Color.rgb(18, 24, 48)
    private val cyan = Color.rgb(0, 220, 255)
    private val purple = Color.rgb(170, 100, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(150, 165, 190)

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

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun section(title: String): TextView {
        return text(title, 18f, white, true).apply {
            setPadding(0, dp(22), 0, dp(12))
        }
    }

    private fun makeCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(card, 20)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = bg
        window.navigationBarColor = bg

        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(20))
        }

        // HEADER
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }

        brand.addView(text("QOVRA", 30f, cyan, true))
        brand.addView(
            text("Connect Beyond Boundaries", 12f, muted)
        )

        val status = text("● ONLINE", 12f, cyan, true).apply {
            setPadding(dp(13), dp(9), dp(13), dp(9))
            background = rounded(Color.rgb(15, 55, 65), 30)
        }

        header.addView(brand)
        header.addView(status)
        content.addView(header)

        // SEARCH
        val search = EditText(this).apply {
            hint = "Search people or conversations"
            setHintTextColor(muted)
            setTextColor(white)
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(17), 0, dp(17), 0)
            background = rounded(card, 15)
        }

        content.addView(search, LinearLayout.LayoutParams(
            -1, dp(52)
        ).apply {
            topMargin = dp(25)
        })

        // NEARBY CONNECTION
        content.addView(section("NEARBY CONNECTION"))

        val nearby = makeCard()

        nearby.addView(
            text("⌁  Connect Without Internet", 19f, cyan, true)
        )

        nearby.addView(text(
            "Find and connect with people around you using direct wireless connections.",
            13f, muted
        ).apply {
            setPadding(0, dp(10), 0, dp(16))
        })

        val nearbyStatus = text(
            "NEARBY CONNECTION SETUP",
            12f, white, true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(13), dp(12), dp(13))
            background = rounded(Color.rgb(32, 48, 82), 12)
        }

        nearby.addView(nearbyStatus)
        content.addView(nearby)

        // MESSAGES
        content.addView(section("MESSAGES"))

        val empty = makeCard().apply {
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(30), dp(20), dp(30))
        }

        empty.addView(text("✉", 36f, purple, true))

        empty.addView(text(
            "Your conversations will appear here",
            15f, white, true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(7))
        })

        empty.addView(text(
            "Connect with someone nearby or start an online chat.",
            12f, muted
        ).apply {
            gravity = Gravity.CENTER
        })

        content.addView(empty)

        // ONLINE CONNECTION
        content.addView(section("STAY CONNECTED"))

        val online = makeCard()

        online.addView(
            text("Global Messaging", 18f, purple, true)
        )

        online.addView(text(
            "Connect with friends and family in other cities through the internet.",
            13f, muted
        ).apply {
            setPadding(0, dp(9), 0, 0)
        })

        content.addView(online)

        // FOOTER
        content.addView(text(
            "Created by RAJU",
            12f,
            Color.rgb(255, 195, 75)
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, dp(10))
        })

        scroll.addView(content)

        main.addView(scroll, LinearLayout.LayoutParams(
            -1, 0, 1f
        ))

        // BOTTOM NAVIGATION
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(13), dp(8), dp(13))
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
                if (index == 0) cyan else muted,
                index == 0
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, dp(3))
                layoutParams =
                    LinearLayout.LayoutParams(0, -2, 1f)
            }

            nav.addView(navItem)
        }

        main.addView(nav)
        setContentView(main)
    }
}
