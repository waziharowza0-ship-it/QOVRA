
package com.raju.qovra

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(8, 10, 25))
            setPadding(24, 24, 24, 24)
        }

        val title = TextView(this).apply {
            text = "QOVRA"
            textSize = 46f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(Color.rgb(0, 220, 255))
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Connect Beyond Boundaries"
            textSize = 16f
            setTextColor(Color.rgb(190, 120, 255))
            gravity = Gravity.CENTER
        }

        val credit = TextView(this).apply {
            text = "Created by RAJU"
            textSize = 17f
            setTextColor(Color.rgb(255, 195, 70))
            gravity = Gravity.CENTER
        }

        root.addView(title)
        root.addView(subtitle)

        root.addView(credit, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 100
        ))

        setContentView(root)
    }
}
