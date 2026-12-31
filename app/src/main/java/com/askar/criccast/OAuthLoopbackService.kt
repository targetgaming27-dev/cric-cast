package com.askar.criccast

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * v6.6: YouTube login loopback server FOREGROUND service me.
 *
 * v6.5 me server Activity ke thread me tha — browser khulte hi app
 * background me gaya, Samsung ne process freeze/kill kar diya (battery
 * bhi 3-4% thi), aur Google ka redirect 127.0.0.1:8765 par
 * ERR_CONNECTION_TIMED_OUT de gaya. Foreground service + wake lock
 * process ko login pura hone tak zinda rakhte hain.
 *
 * Server accept-loop chalata hai (favicon jaisi extra request par band
 * nahi hota), code milte hi token exchange + channel naam yahi se
 * karke prefs me save kar deta hai, phir band ho jata hai.
 */
class OAuthLoopbackService : Service() {

    companion object {
        const val PORT = 8765
        @Volatile var listening = false
        @Volatile var startError: String? = null

        fun start(ctx: Context) {
            listening = false
            startError = null
            val intent = Intent(ctx, OAuthLoopbackService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent)
            else ctx.startService(intent)
        }
    }

    private var server: ServerSocket? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground("Waiting for Google sign-in…")
        if (!running) {
            running = true
            thread(name = "oauth-loopback") { runServer() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        listening = false
        try { server?.close() } catch (_: Exception) {}
        try { wakeLock?.release() } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun prefs() = getSharedPreferences("criccast", Context.MODE_PRIVATE)

    private fun runServer() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK, "criccast:oauth"
            ).apply { acquire(6 * 60 * 1000L) }

            val srv = ServerSocket()
            srv.reuseAddress = true
            srv.bind(java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 5)
            server = srv
            srv.soTimeout = 1000
            listening = true

            val deadline = System.currentTimeMillis() + 5 * 60 * 1000L
            while (running && System.currentTimeMillis() < deadline) {
                val socket: Socket = try {
                    srv.accept()
                } catch (e: java.net.SocketTimeoutException) {
                    continue
                }
                val done = handle(socket)
                if (done) return
            }
            fail("Google login timed out. Tap Connect YouTube and try again.")
        } catch (e: Exception) {
            if (running) {
                startError = e.message
                fail("Google login failed: ${e.message}. " +
                    "Manual stream key works meanwhile.")
            }
        } finally {
            listening = false
            try { server?.close() } catch (_: Exception) {}
            try { wakeLock?.release() } catch (_: Exception) {}
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /** Ek connection sambhalo. True = login khatam (safal ya fail). */
    private fun handle(socket: Socket): Boolean {
        try {
            socket.soTimeout = 10_000
            val reader = socket.getInputStream().bufferedReader()
            val requestLine = reader.readLine() ?: return false
            // Baaki headers padh kar khatam karo taaki browser khush rahe
            var line = reader.readLine()
            var guard = 0
            while (!line.isNullOrEmpty() && guard++ < 50) line = reader.readLine()

            val path = requestLine.split(" ").getOrNull(1) ?: "/"
            val query = path.substringAfter("?", "")
            val params = query.split("&").mapNotNull {
                val kv = it.split("=", limit = 2)
                if (kv.size == 2) kv[0] to
                    URLDecoder.decode(kv[1], "UTF-8") else null
            }.toMap()

            val code = params["code"]
            val error = params["error"]
            if (code.isNullOrBlank() && error.isNullOrBlank()) {
                // favicon / khaali request — jawab do, intezaar jaari rakho
                respond(socket, "CRIC CAST",
                    "Waiting for Google sign-in…")
                return false
            }
            if (code.isNullOrBlank()) {
                respond(socket, "CRIC CAST",
                    "Google login failed. Go back to the CRIC CAST app.")
                fail("Google login failed: $error. Check your Gmail is " +
                    "added in Google Cloud > Audience > Test users.")
                return true
            }

            respond(socket, "CRIC CAST",
                "Google login done. Go back to the CRIC CAST app.")
            socket.close()

            val p = prefs()
            val clientId = p.getString("yt_client_id", "") ?: ""
            val clientSecret = p.getString("yt_client_secret", "") ?: ""
            val viaServer = p.getBoolean("yt_auth_via_server", false)
            val verifier = p.getString("yt_code_verifier", "") ?: ""
            val (access, refresh) = YouTubeLive.exchangeCodeAuto(
                clientId, clientSecret, viaServer, code, verifier)
            val info = YouTubeLive.channelInfo(access)
            val channel = info.title
            p.edit().putString("yt_refresh", refresh)
                .putString("yt_channel", channel)
                .putString("yt_channel_logo", info.logoUrl)
                .remove("yt_code_verifier")
                .remove("yt_login_error")
                .apply()
            notifyDone("$channel connected ✓",
                "YouTube is connected in CRIC CAST.")
            // App ko saamne laane ki koshish (na aaye to notification hai)
            try {
                startActivity(Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP)
                })
            } catch (_: Exception) {}
            return true
        } catch (e: Exception) {
            if (running) fail("Google login failed: ${e.message}. " +
                "Tap Connect YouTube and try again.")
            return true
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun respond(socket: Socket, title: String, message: String) {
        val html = "<html><head><meta name='viewport' " +
            "content='width=device-width,initial-scale=1'></head>" +
            "<body style='font-family:sans-serif;background:#071629;" +
            "color:#fff;text-align:center;padding-top:60px'>" +
            "<h2>$title</h2><p>$message</p></body></html>"
        val bytes = html.toByteArray(Charsets.UTF_8)
        socket.getOutputStream().apply {
            write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; " +
                "charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n").toByteArray())
            write(bytes)
            flush()
        }
    }

    private fun fail(message: String) {
        prefs().edit().putString("yt_login_error", message).apply()
        notifyDone("YouTube login failed", message)
    }

    private fun notification(text: String): Notification {
        val channelId = "oauth_login"
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(NotificationChannel(
                    channelId, "YouTube login",
                    NotificationManager.IMPORTANCE_LOW))
            }
        }
        val tap = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26)
            Notification.Builder(this, channelId)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder
            .setContentTitle("CRIC CAST — YouTube login")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setColor(0xFFFFC619.toInt())
            .setContentIntent(tap)
            .setOngoing(true)
            .build()
    }

    private fun startInForeground(text: String) {
        val notif = notification(text)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(8765, notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(8765, notif)
        }
    }

    private fun notifyDone(title: String, text: String) {
        try {
            val channelId = "oauth_login"
            val tap = PendingIntent.getActivity(
                this, 1,
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
            )
            val builder = if (Build.VERSION.SDK_INT >= 26)
                Notification.Builder(this, channelId)
            else @Suppress("DEPRECATION") Notification.Builder(this)
            val notif = builder.setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setColor(0xFFFFC619.toInt())
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            getSystemService(NotificationManager::class.java)
                .notify(8766, notif)
        } catch (_: Exception) {}
    }
}
