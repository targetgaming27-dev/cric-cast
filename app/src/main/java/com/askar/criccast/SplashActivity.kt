package com.askar.criccast

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.VideoView

/** v7.0 (Askar): app khulte opening video chale, phir home.
 *  Video jaisa bheja waisa hi hai (3.5 second, 1080x1920,
 *  awaz nahi hai, isliye kuch joda nahi). Purani opening HTML
 *  ki jagah ye video hai. Tap par skip, video khatm hote hi
 *  home, galti ho to bhi home — zyada lamba nahi rokta. */
class SplashActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var navigated = false
    private var video: VideoView? = null
    private val goHome = Runnable {
        if (navigated || isFinishing || isDestroyed) return@Runnable
        navigated = true
        try { video?.stopPlayback() } catch (_: Throwable) {}
        try { startActivity(Intent(this, MainActivity::class.java)) } catch (_: Throwable) {}
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Video 3.5 sec ka hai; kisi wajah se atke to 4 sec me home.
        handler.postDelayed(goHome, 4000)
        try {
            @Suppress("DEPRECATION")
            window.setFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN
            )
            val navy = Color.rgb(7, 22, 42)
            window.statusBarColor = navy
            window.navigationBarColor = navy
            val root = FrameLayout(this).apply { setBackgroundColor(navy) }
            val vv = VideoView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                setVideoURI(Uri.parse(
                    "android.resource://$packageName/${R.raw.opening}"))
                setOnPreparedListener { it.start() }
                setOnCompletionListener { goHome.run() }
                setOnErrorListener { _, _, _ -> goHome.run(); true }
            }
            video = vv
            root.addView(vv)
            root.setOnClickListener { goHome.run() }
            setContentView(root)
            vv.requestFocus()
            vv.start()
        } catch (_: Throwable) { goHome.run() }
    }

    override fun onDestroy() {
        handler.removeCallbacks(goHome)
        try { video?.stopPlayback() } catch (_: Throwable) {}
        super.onDestroy()
    }
}
