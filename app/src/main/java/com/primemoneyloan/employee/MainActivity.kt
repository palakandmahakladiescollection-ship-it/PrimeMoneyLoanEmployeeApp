package com.primemoneyloan.employee

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import android.view.Gravity

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER
        layout.setPadding(32, 32, 32, 32)

        val title = TextView(this)
        title.text = "Prime Money Loan"
        title.textSize = 26f
        title.setTextColor(Color.BLACK)

        val subtitle = TextView(this)
        subtitle.text = "Employee App"
        subtitle.textSize = 18f

        layout.addView(title)
        layout.addView(subtitle)

        setContentView(layout)
    }
}
