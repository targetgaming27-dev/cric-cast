package com.askar.criccast

import android.app.Application
import android.content.Intent
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** v2.8: global crash handler — show the error instead of silently closing. */
class CrashApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val report = buildString {
                    append("CRIC CAST crash report\n")
                    append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
                    append("\nThread: ").append(thread.name).append("\n\n")
                    append(sw.toString())
                }
                File(filesDir, "crash.log").writeText(report)
                // Don't loop if the crash screen itself crashed.
                if (!report.contains("CrashActivity")) {
                    startActivity(
                        Intent(this, CrashActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TASK
                            )
                            putExtra("error", report.take(6000))
                        }
                    )
                }
            } catch (_: Throwable) {
                // Fall through to the system handler below.
            }
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
}
