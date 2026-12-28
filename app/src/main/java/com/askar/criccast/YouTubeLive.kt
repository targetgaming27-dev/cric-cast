package com.askar.criccast

import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * YouTube account live (v1.1, optional).
 *
 * OAuth 2.0 Authorization Code + PKCE via browser with a LOOPBACK
 * redirect (http://127.0.0.1:8765/) — Google's rule for a Web OAuth
 * client: custom scheme URIs are not allowed for WEB client type
 * (Error 400 invalid_request, seen 2026-12-19). Needs Askar's own
 * Google Cloud project: Web OAuth client ("Cric Cast Web") with
 * http://127.0.0.1:8765/ added under Authorized redirect URIs,
 * YouTube Data API v3 enabled, External consent screen, and his
 * Gmail added under Audience > Test users. v6.26: user kuch paste
 * nahi karta — Client ID CRIC CAST server se aata hai aur Client
 * Secret server par hi rehta hai (token exchange/refresh server
 * karta hai). Secret app code me nahi hai. Purane install par
 * pehle se save login server taiyaar hone tak fallback rehta hai.
 *
 * The ingestion stream key returned by the API is used in-memory only:
 * never logged, never saved. Refresh token is stored in app-private prefs.
 * If not configured, every entry point fails gracefully and the manual
 * stream-key flow keeps working.
 */
object YouTubeLive {
    const val REDIRECT_URI = "http://127.0.0.1:8765/"
    private const val SCOPE = "https://www.googleapis.com/auth/youtube"

    var codeVerifier: String = ""

    /** v6.6: verifier prefs me save hota hai taaki app background me
     *  band ho jaye to bhi code exchange / paste-link fallback chale. */
    fun newCodeVerifier(): String {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        codeVerifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return codeVerifier
    }

    fun authUrl(clientId: String): String = authUrl(clientId, newCodeVerifier())

    fun authUrl(clientId: String, verifier: String): String {
        codeVerifier = verifier
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        return "https://accounts.google.com/o/oauth2/v2/auth" +
            "?client_id=${enc(clientId)}&redirect_uri=${enc(REDIRECT_URI)}" +
            "&response_type=code&scope=${enc(SCOPE)}" +
            "&code_challenge=$challenge&code_challenge_method=S256" +
            "&access_type=offline&prompt=consent"
    }

    private fun postForm(url: String, form: Map<String, String>): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 15000; conn.readTimeout = 20000
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        val body = form.entries.joinToString("&") {
            "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
        }
        conn.outputStream.use { it.write(body.toByteArray()) }
        val text = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: "{}"
        conn.disconnect()
        return JSONObject(text)
    }

    /** Exchange auth code -> (accessToken, refreshToken). Blocking.
     *  Web client token exchange needs the client secret too. */
    fun exchangeCode(clientId: String, clientSecret: String,
                     code: String): Pair<String, String> =
        exchangeCode(clientId, clientSecret, code, codeVerifier)

    fun exchangeCode(clientId: String, clientSecret: String,
                     code: String, verifier: String): Pair<String, String> {
        val form = mutableMapOf(
            "client_id" to clientId.replace(Regex("[\\s\"']"), ""),
            "code" to code,
            "code_verifier" to verifier,
            "grant_type" to "authorization_code",
            "redirect_uri" to REDIRECT_URI
        )
        val cleanSecret = clientSecret.replace(Regex("[\\s\"\']"), "")
        if (cleanSecret.isNotBlank()) form["client_secret"] = cleanSecret
        val j = postForm("https://oauth2.googleapis.com/token", form)
        val access = j.optString("access_token")
        if (access.isBlank()) throw IllegalStateException(
            "Google login failed: " + j.optString("error_description", j.optString("error", "unknown"))
        )
        return access to j.optString("refresh_token")
    }

    fun refreshAccessToken(clientId: String, clientSecret: String,
                           refreshToken: String): String {
        val form = mutableMapOf(
            "client_id" to clientId, "refresh_token" to refreshToken,
            "grant_type" to "refresh_token"
        )
        val cleanSecret = clientSecret.replace(Regex("[\\s\"\']"), "")
        if (cleanSecret.isNotBlank()) form["client_secret"] = cleanSecret
        val j = postForm("https://oauth2.googleapis.com/token", form)
        val access = j.optString("access_token")
        if (access.isBlank()) throw IllegalStateException(
            "YouTube session expired — sign in again (" +
                j.optString("error", "refresh failed") + ")"
        )
        return access
    }


    // ---------- v6.26: seedha login, secret server par ----------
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
                "YouTube login server HTTP $code: " +
                    j.optString("error", "not ready"))
        }
        return j
    }

    /** Server se sirf public Client ID aata hai. Blocking. */
    fun fetchServerClientId(): String {
        val id = serverJson("/youtube/config", null)
            .optString("clientId").trim()
        if (id.isBlank()) throw IllegalStateException(
            "YouTube login server not configured")
        return id
    }

    private fun exchangeCodeViaServer(code: String,
                                      verifier: String): Pair<String, String> {
        val j = serverJson("/youtube/token", JSONObject()
            .put("code", code)
            .put("codeVerifier", verifier)
            .put("redirectUri", REDIRECT_URI))
        val access = j.optString("access_token")
        if (access.isBlank()) throw IllegalStateException(
            "Google login failed on server")
        return access to j.optString("refresh_token")
    }

    private fun refreshViaServer(refreshToken: String): String {
        val j = serverJson("/youtube/refresh", JSONObject()
            .put("refreshToken", refreshToken))
        val access = j.optString("access_token")
        if (access.isBlank()) throw IllegalStateException(
            "YouTube session expired — sign in again")
        return access
    }

    private fun serverUnavailable(e: Exception): Boolean {
        val m = e.message ?: ""
        return m.contains("HTTP 404") || m.contains("HTTP 503") ||
            m.contains("not configured") || m.contains("not ready") ||
            e is java.io.IOException
    }

    /** viaServer ho to secret server par; server taiyaar na ho aur
     *  purana save login ho to wahi chale, user ko paste nahi. */
    fun exchangeCodeAuto(clientId: String, clientSecret: String,
                         viaServer: Boolean, code: String,
                         verifier: String): Pair<String, String> {
        if (viaServer) {
            try { return exchangeCodeViaServer(code, verifier) }
            catch (e: Exception) {
                if (clientSecret.isBlank() || !serverUnavailable(e)) throw e
            }
        }
        return exchangeCode(clientId, clientSecret, code, verifier)
    }

    fun refreshAccessTokenAuto(clientId: String, clientSecret: String,
                               viaServer: Boolean,
                               refreshToken: String): String {
        if (viaServer || clientSecret.isBlank()) {
            try { return refreshViaServer(refreshToken) }
            catch (e: Exception) {
                if (clientSecret.isBlank() || !serverUnavailable(e)) throw e
            }
        }
        return refreshAccessToken(clientId, clientSecret, refreshToken)
    }

    private fun api(
        method: String, path: String, accessToken: String, body: JSONObject? = null
    ): JSONObject {
        val conn = URL("https://www.googleapis.com/youtube/v3/$path")
            .openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15000; conn.readTimeout = 20000
        conn.setRequestProperty("Authorization", "Bearer $accessToken")
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: "{}"
        conn.disconnect()
        val j = JSONObject(text)
        if (code !in 200..299) {
            val msg = j.optJSONObject("error")?.optString("message") ?: "HTTP $code"
            throw IllegalStateException("YouTube API: $msg")
        }
        return j
    }

    data class ChannelInfo(val title: String, val logoUrl: String)

    /** Connected channel title + asal channel logo URL. Blocking. */
    fun channelInfo(accessToken: String): ChannelInfo {
        val j = api("GET", "channels?part=snippet&mine=true", accessToken)
        val items = j.optJSONArray("items")
        if (items == null || items.length() == 0) {
            throw IllegalStateException("No YouTube channel found on this Google account")
        }
        val snippet = items.getJSONObject(0).getJSONObject("snippet")
        val thumbs = snippet.optJSONObject("thumbnails")
        val logo = listOf("high", "medium", "default")
            .firstNotNullOfOrNull { key ->
                thumbs?.optJSONObject(key)?.optString("url")
                    ?.takeIf { it.isNotBlank() }
            } ?: ""
        return ChannelInfo(snippet.optString("title", "YouTube"), logo)
    }

    /** Connected channel title. Blocking. */
    fun channelTitle(accessToken: String): String =
        channelInfo(accessToken).title

    data class Broadcast(
        val broadcastId: String,
        val watchUrl: String,
        val ingestionUrl: String // rtmp://…/live2/<streamName> — in-memory only
    )

    /** Create broadcast + stream, bind them. Blocking. Key never logged/saved.
     *  v5.6: title/description/privacy setup sheet se asal me lagte hain. */
    fun createBroadcast(accessToken: String, title: String,
                        description: String = "", privacy: String = "public"): Broadcast {
        val now = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            .format(java.util.Date())
        val broadcast = api(
            "POST",
            "liveBroadcasts?part=snippet,status,contentDetails",
            accessToken,
            JSONObject()
                .put(
                    "snippet", JSONObject()
                        .put("title", title)
                        .put("description", description)
                        .put("scheduledStartTime", now)
                )
                .put(
                    "status", JSONObject()
                        .put("privacyStatus",
                            if (privacy == "unlisted") "unlisted" else "public")
                        .put("selfDeclaredMadeForKids", false)
                )
                .put(
                    "contentDetails", JSONObject()
                        .put("enableAutoStart", true)
                        .put("enableAutoStop", true)
                )
        )
        val broadcastId = broadcast.getString("id")
        val stream = api(
            "POST", "liveStreams?part=snippet,cdn", accessToken,
            JSONObject()
                .put("snippet", JSONObject().put("title", "CRIC CAST"))
                .put(
                    "cdn", JSONObject()
                        .put("ingestionType", "rtmp")
                        .put("resolution", "variable")
                        .put("frameRate", "variable")
                )
        )
        val streamId = stream.getString("id")
        val ingestion = stream.getJSONObject("cdn").getJSONObject("ingestionInfo")
        val address = ingestion.getString("ingestionAddress").trimEnd('/')
        val streamName = ingestion.getString("streamName")
        api(
            "POST",
            "liveBroadcasts/bind?id=$broadcastId&part=id,contentDetails&streamId=$streamId",
            accessToken
        )
        return Broadcast(
            broadcastId,
            "https://www.youtube.com/watch?v=$broadcastId",
            "$address/$streamName"
        )
    }

    /** Monetization ON karne ki asal koshish (v5.6). Sirf YouTube Partner
     *  Program channel par chalega; na chale to exception — caller sach
     *  bata deta hai, fake ON nahi dikhaya jata. Blocking. */
    fun enableMonetization(accessToken: String, videoId: String) {
        api(
            "PUT", "videos?part=monetizationDetails", accessToken,
            JSONObject()
                .put("id", videoId)
                .put("monetizationDetails", JSONObject()
                    .put("access", JSONObject().put("enabled", true)))
        )
    }

    /** Upload custom thumbnail for a broadcast. Blocking. */
    fun uploadThumbnail(accessToken: String, videoId: String, jpeg: ByteArray) {
        val conn = URL("https://www.googleapis.com/upload/youtube/v3/thumbnails/set?videoId=" +
            URLEncoder.encode(videoId, "UTF-8") + "&uploadType=media")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "POST"; conn.doOutput = true
        conn.connectTimeout = 15000; conn.readTimeout = 30000
        conn.setRequestProperty("Authorization", "Bearer $accessToken")
        conn.setRequestProperty("Content-Type", "image/jpeg")
        conn.outputStream.use { it.write(jpeg) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("Thumbnail upload HTTP $code $text")
    }

    /** Poll stream status then transition to live (auto-start may already do it). Blocking. */
    fun goLive(accessToken: String, broadcastId: String) {
        repeat(12) {
            try {
                val j = api(
                    "GET", "liveBroadcasts?part=status&id=$broadcastId", accessToken
                )
                val status = j.optJSONArray("items")?.optJSONObject(0)
                    ?.optJSONObject("status")?.optString("lifeCycleStatus") ?: ""
                if (status == "live" || status == "liveStarting") return
                if (status == "ready" || status == "testStarting") {
                    api(
                        "POST",
                        "liveBroadcasts/transition?broadcastStatus=live&id=$broadcastId&part=status",
                        accessToken
                    )
                    return
                }
            } catch (_: Exception) { /* retry */ }
            Thread.sleep(5000)
        }
    }

    /** Live chat id of a broadcast (snippet.liveChatId). Blocking. */
    fun liveChatId(accessToken: String, broadcastId: String): String {
        val j = api("GET", "liveBroadcasts?part=snippet&id=$broadcastId", accessToken)
        return j.optJSONArray("items")?.optJSONObject(0)
            ?.optJSONObject("snippet")?.optString("liveChatId") ?: ""
    }

    data class ChatMsg(val id: String, val author: String, val text: String)
    data class ChatPage(val msgs: List<ChatMsg>, val nextPageToken: String,
                        val pollingMillis: Long)

    /** Asal live chat comments. Blocking. */
    fun chatMessages(accessToken: String, chatId: String,
                     pageToken: String): ChatPage {
        var path = "liveChat/messages?liveChatId=" +
            URLEncoder.encode(chatId, "UTF-8") +
            "&part=snippet,authorDetails&maxResults=200"
        if (pageToken.isNotBlank())
            path += "&pageToken=" + URLEncoder.encode(pageToken, "UTF-8")
        val j = api("GET", path, accessToken)
        val out = mutableListOf<ChatMsg>()
        val items = j.optJSONArray("items")
        if (items != null) for (i in 0 until items.length()) {
            val it = items.optJSONObject(i) ?: continue
            val sn = it.optJSONObject("snippet") ?: continue
            if (sn.optString("type") != "textMessageEvent") continue
            val text = sn.optJSONObject("textMessageDetails")
                ?.optString("messageText")?.takeIf { t -> t.isNotBlank() }
                ?: sn.optString("displayMessage")
            if (text.isBlank()) continue
            val author = it.optJSONObject("authorDetails")
                ?.optString("displayName")?.takeIf { a -> a.isNotBlank() }
                ?: "Viewer"
            out.add(ChatMsg(it.optString("id"), author, text))
        }
        return ChatPage(out, j.optString("nextPageToken"),
            j.optLong("pollingIntervalMillis", 5000L))
    }

    data class ChannelLive(
        val broadcastId: String,
        val title: String,
        val lifeCycleStatus: String,
        val actualStartTime: String,
        val scheduledStartTime: String
    )

    /** v6.23: channel par asal me chal rahi / taiyaar lives ki list.
     *  Koi fake live nahi — jo YouTube API de, wahi dikhta hai.
     *  Blocking. */
    fun listChannelLives(accessToken: String): List<ChannelLive> {
        val out = linkedMapOf<String, ChannelLive>()
        for (status in listOf("active", "upcoming")) {
            val j = api(
                "GET",
                "liveBroadcasts?part=snippet,status&mine=true" +
                    "&broadcastStatus=$status&maxResults=10",
                accessToken
            )
            val items = j.optJSONArray("items") ?: continue
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isBlank() || out.containsKey(id)) continue
                val snippet = item.optJSONObject("snippet")
                val st = item.optJSONObject("status")
                out[id] = ChannelLive(
                    broadcastId = id,
                    title = snippet?.optString("title")
                        ?.takeIf { it.isNotBlank() } ?: "Live Cricket Match",
                    lifeCycleStatus = st?.optString("lifeCycleStatus") ?: "",
                    actualStartTime = snippet?.optString("actualStartTime") ?: "",
                    scheduledStartTime =
                        snippet?.optString("scheduledStartTime") ?: ""
                )
            }
        }
        return out.values.toList()
    }

    /** v6.23: pehle se bani hui channel live se camera connect karo —
     *  nayi live nahi banti. Us broadcast ke bound stream ka ingestion
     *  pata API se milta hai; stream bandha na ho to naya stream
     *  banakar usi broadcast se baandh dete hain. Key sirf memory me.
     *  Blocking. */
    fun connectExistingBroadcast(accessToken: String,
                                 broadcastId: String): Broadcast {
        val j = api(
            "GET",
            "liveBroadcasts?part=snippet,contentDetails&id=" +
                URLEncoder.encode(broadcastId, "UTF-8"),
            accessToken
        )
        val item = j.optJSONArray("items")?.optJSONObject(0)
            ?: throw IllegalStateException("Live not found on channel")
        var streamId = item.optJSONObject("contentDetails")
            ?.optString("boundStreamId") ?: ""
        if (streamId.isBlank()) {
            val stream = api(
                "POST", "liveStreams?part=snippet,cdn", accessToken,
                JSONObject()
                    .put("snippet", JSONObject().put("title", "CRIC CAST"))
                    .put(
                        "cdn", JSONObject()
                            .put("ingestionType", "rtmp")
                            .put("resolution", "variable")
                            .put("frameRate", "variable")
                    )
            )
            streamId = stream.getString("id")
            api(
                "POST",
                "liveBroadcasts/bind?id=$broadcastId" +
                    "&part=id,contentDetails&streamId=$streamId",
                accessToken
            )
        }
        val sj = api(
            "GET",
            "liveStreams?part=cdn&id=" +
                URLEncoder.encode(streamId, "UTF-8"),
            accessToken
        )
        val ingestion = sj.optJSONArray("items")?.optJSONObject(0)
            ?.optJSONObject("cdn")?.optJSONObject("ingestionInfo")
            ?: throw IllegalStateException("Live stream address not found")
        val address = ingestion.getString("ingestionAddress").trimEnd('/')
        val streamName = ingestion.getString("streamName")
        return Broadcast(
            broadcastId,
            "https://www.youtube.com/watch?v=$broadcastId",
            "$address/$streamName"
        )
    }

    fun complete(accessToken: String, broadcastId: String) {
        try {
            api(
                "POST",
                "liveBroadcasts/transition?broadcastStatus=complete&id=$broadcastId&part=status",
                accessToken
            )
        } catch (_: Exception) { /* auto-stop handles it */ }
    }
}
