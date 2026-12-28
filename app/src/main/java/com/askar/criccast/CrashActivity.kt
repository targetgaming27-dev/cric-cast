package com.askar.criccast

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** v2.8: shown instead of the app silently closing; error can be copied/shared. */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val error = intent.getStringExtra("error")
            ?: try { File(filesDir, "crash.log").readText() } catch (_: Throwable) { "Unknown error" }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(48, 64, 48, 48)
        }
        root.addView(TextView(this).apply {
            text = "CRIC CAST\nSomething went wrong"
            setTextColor(Color.rgb(240, 193, 78)); textSize = 20f
        })
        root.addView(Button(this).apply {
            text = "Copy error"
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("CRIC CAST error", error))
                Toast.makeText(this@CrashActivity, "Copied ✅", Toast.LENGTH_SHORT).show()
            }
        })
        root.addView(Button(this).apply {
            text = "Reopen app"
            setOnClickListener {
                startActivity(Intent(this@CrashActivity, SplashActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                })
                finish()
            }
        })
        val scroll = ScrollView(this)
        scroll.addView(TextView(this).apply {
            text = error; setTextColor(Color.WHITE); textSize = 12f
            setTextIsSelectable(true)
        })
        root.addView(scroll)
        setContentView(root)
    }
}
