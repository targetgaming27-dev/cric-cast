package com.askar.criccast

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread

/**
 * v2.4 user tracking: first-open login (name + mobile, or Guest) is saved
 * locally and registered with the CRIC CAST server so Askar can see who
 * uses the app (admin dashboard). Heartbeat while the app is open and
 * live started/stopped events. All calls are best-effort and silent —
 * tracking must never break streaming.
 */
object UserTracking {

    const val SERVER_URL = "https://criccast-server-production.up.railway.app"

    fun prefs(ctx: Context) = ctx.getSharedPreferences("criccast", Context.MODE_PRIVATE)

    fun deviceId(ctx: Context): String {
        val p = prefs(ctx)
        var id = p.getString("device_id", "") ?: ""
        if (id.isBlank()) {
            id = UUID.randomUUID().toString()
            p.edit().putString("device_id", id).apply()
        }
        return id
    }

    fun isLoggedIn(ctx: Context): Boolean =
        (prefs(ctx).getString("user_name", "") ?: "").isNotBlank() ||
            prefs(ctx).getBoolean("user_guest", false)

    fun userName(ctx: Context): String =
        prefs(ctx).getString("user_name", "") ?: ""

    fun userMobile(ctx: Context): String =
        prefs(ctx).getString("user_mobile", "") ?: ""

    fun isGuest(ctx: Context): Boolean = prefs(ctx).getBoolean("user_guest", false)

    fun saveLogin(ctx: Context, name: String, mobile: String, guest: Boolean) {
        prefs(ctx).edit()
            .putString("user_name", name)
            .putString("user_mobile", mobile)
            .putBoolean("user_guest", guest)
            .apply()
    }

    fun logout(ctx: Context) {
        prefs(ctx).edit()
            .remove("user_name").remove("user_mobile").remove("user_guest")
            .apply()
    }

    private fun baseBody(ctx: Context, versionName: String): JSONObject =
        JSONObject()
            .put("deviceId", deviceId(ctx))
            .put("name", if (isGuest(ctx)) "Guest" else userName(ctx))
            .put("mobile", userMobile(ctx))
            .put("guest", isGuest(ctx))
            .put("appVersion", versionName)

    fun register(ctx: Context, versionName: String) =
        post("/register", baseBody(ctx, versionName))

    fun heartbeat(ctx: Context, versionName: String) =
        post("/heartbeat", baseBody(ctx, versionName))

    fun liveEvent(ctx: Context, versionName: String, started: Boolean) =
        post("/live", baseBody(ctx, versionName)
            .put("event", if (started) "started" else "stopped"))

    private fun post(path: String, body: JSONObject) {
        thread {
            try {
                val conn = URL(SERVER_URL + path).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                conn.inputStream.use { it.readBytes() }
                conn.disconnect()
            } catch (_: Exception) {
                // Server not deployed yet / offline — ignore silently.
            }
        }
    }
}
