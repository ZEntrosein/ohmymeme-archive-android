// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Uses platform views so a broken main screen or library configuration cannot block diagnostics. */
class CrashReportActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = CrashReports.read(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
            setBackgroundColor(Color.rgb(13, 13, 15))
        }
        fun label(value: String, size: Float): TextView = TextView(this).apply {
            this.text = value; textSize = size; setTextColor(Color.WHITE)
        }
        box.addView(label(getString(R.string.crash_title), 20f))
        box.addView(label(getString(R.string.crash_explanation), 14f))
        box.addView(Button(this).apply {
            setText(R.string.crash_copy)
            setOnClickListener {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("OMM 崩溃报告", text))
            }
        })
        box.addView(Button(this).apply {
            setText(R.string.crash_retry)
            setOnClickListener {
                CrashReports.clear(this@CrashReportActivity)
                startActivity(Intent(this@CrashReportActivity, MainActivity::class.java))
                finish()
            }
        })
        box.addView(Button(this).apply { setText(R.string.close); setOnClickListener { finishAffinity() } })
        box.addView(label(text, 12f).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true) })
        setContentView(ScrollView(this).apply { addView(box) })
    }
}
