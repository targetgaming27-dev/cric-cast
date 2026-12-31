package com.askar.criccast

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import android.util.Base64

/**
 * Facebook Page live (v6.32, Askar approved design).
 *
 * Seedha login: user kuch paste nahi karta. Meta App ID CRIC CAST
 * server se aata hai aur App Secret sirf server par rehta hai
 * (FACEBOOK_APP_ID / FACEBOOK_APP_SECRET Railway Variables me).
 * Login ke baad Facebook server callback par aata hai, wahan se
 * app deep link se khulta hai, phir code server par exchange hota
 * hai. Server/Meta setup taiyaar na ho to app saaf
 * "Facebook login setup pending" dikhata hai — jhootha Connected
 * kabhi nahi.
 *
 * Page access token app-private prefs me rehta hai. Live stream
 * URL (stream key ke saath) sirf memory me rehta hai, save/log
 * kabhi nahi hota.
 */
object FacebookLive {
    private const val GRAPH = "https://graph.facebook.com/v21.0"
    private const val SCOPE =
        "pages_show_list,pages_read_engagement,pages_manage_posts,publish_video"

    data class Config(val appId: String, val redirectUri: String)
    data class Page(val id: String, val name: String, val accessToken: String)
    data class Broadcast(val liveVideoId: String, val streamUrl: String)

    fun newState(): String {
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(
            bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun authUrl(config: Config, state: String): String =
        "https://www.facebook.com/v21.0/dialog/oauth" +
            "?client_id=${enc(config.appId)}" +
            "&redirect_uri=${enc(config.redirectUri)}" +
            "&state=${enc(state)}&response_type=code" +
            "&scope=${enc(SCOPE)}"

    private fun serverJson(path: String, body: JSONObject?): JSONObject {
        val conn = URL(UserTracking.SERVER_URL + path)
            .openConnection() as HttpURLConnection
        conn.requestMethod = if (body == null) "GET" else "POST"
        conn.connectTimeout = 15000; conn.readTimeout = 20000
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: "{}"
        conn.disconnect()
        val j = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
        if (code !in 200..299 || !j.optBoolean("ok", false)) {
            throw IllegalStateException(
                "Facebook login setup pending")
        }
        return j
    }

    /** Server se sirf public App ID + callback URL. Blocking. */
    fun fetchConfig(): Config {
        val j = serverJson("/facebook/config", null)
        val appId = j.optString("appId").trim()
        val redirect = j.optString("redirectUri").trim()
        if (appId.isBlank() || redirect.isBlank())
            throw IllegalStateException("Facebook login setup pending")
        return Config(appId, redirect)
    }

    /** Code -> user access token, secret server lagata hai. Blocking. */
    fun exchangeCode(code: String, redirectUri: String): String {
        val j = serverJson("/facebook/token", JSONObject()
            .put("code", code).put("redirectUri", redirectUri))
        val token = j.optString("access_token")
        if (token.isBlank())
            throw IllegalStateException("Facebook login failed")
        return token
    }

    private fun graph(
        method: String, path: String, accessToken: String,
        form: Map<String, String> = emptyMap()
    ): JSONObject {
        val conn = URL("$GRAPH/$path").openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15000; conn.readTimeout = 20000
        conn.setRequestProperty("Authorization", "Bearer $accessToken")
        if (method == "POST") {
            conn.doOutput = true
            conn.setRequestProperty(
                "Content-Type", "application/x-www-form-urlencoded")
            val body = form.entries.joinToString("&") {
                "${enc(it.key)}=${enc(it.value)}"
            }
            conn.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: "{}"
        conn.disconnect()
        val j = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
        if (code !in 200..299) {
            val msg = j.optJSONObject("error")?.optString("message")
                ?: "HTTP $code"
            throw IllegalStateException("Facebook: $msg")
        }
        return j
    }

    /** User ke Pages (naam + page token). Blocking. */
    fun pages(userAccessToken: String): List<Page> {
        val j = graph(
            "GET", "me/accounts?fields=id,name,access_token&limit=100",
            userAccessToken)
        val data = j.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<Page>()
        for (i in 0 until data.length()) {
            val p = data.optJSONObject(i) ?: continue
            val id = p.optString("id"); val name = p.optString("name")
            val token = p.optString("access_token")
            if (id.isNotBlank() && name.isNotBlank() && token.isNotBlank())
                out += Page(id, name, token)
        }
        return out
    }

    /** Page par live video banao; RTMPS stream URL memory me. Blocking. */
    fun createLive(
        page: Page, title: String, description: String
    ): Broadcast {
        val j = graph(
            "POST", "${page.id}/live_videos", page.accessToken,
            mapOf(
                "status" to "LIVE_NOW",
                "title" to title,
                "description" to description
            ))
        val streamUrl = j.optString("secure_stream_url")
            .ifBlank { j.optString("stream_url") }
        if (streamUrl.isBlank())
            throw IllegalStateException("Facebook live URL not found")
        return Broadcast(j.optString("id"), streamUrl)
    }

    /** Live band karo (best effort). Blocking. */
    fun endLive(pageAccessToken: String, liveVideoId: String) {
        if (liveVideoId.isBlank()) return
        try {
            graph("POST", liveVideoId, pageAccessToken,
                mapOf("end_live_video" to "true"))
        } catch (_: Exception) {}
    }
}
