package com.askar.criccast

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app update system (v1.2; screenshot-style dialog + 24h snooze in v1.5).
 *
 * Hosting model: a small version.json + the release APK hosted somewhere
 * public over HTTPS (free option: GitHub repo, see UPDATE-GUIDE-HINDI.md).
 * The app fetches version.json, compares versionCode, and if newer offers
 * to download + install the APK. It never installs silently.
 *
 * version.json format:
 *   {"versionCode":3,"versionName":"1.2","apkUrl":"https://.../CricCast.apk","notes":"..."}
 */
object UpdateChecker {

    // =====================================================================
    // UPDATE HOSTING URL — single place to change the default.
    // Live GitHub hosting: repo targetgaming27-dev/cric-cast (version.json on
    // main, APKs as Release assets). Users can still override via the app's
    // "Update URL" field (saved in prefs, works without rebuild).
    // =====================================================================
    const val UPDATE_JSON_URL =
        "https://raw.githubusercontent.com/targetgaming27-dev/cric-cast/main/version.json"

    const val PREF_URL = "update_json_url"
    const val PREF_LAST_CHECK = "update_last_check_ms"
    // "REMIND LATER" snooze: hide the auto dialog for that version for 24h.
    // Manual CHECK UPDATE ignores the snooze and always shows the dialog.
    const val PREF_SNOOZE_VERSION = "update_snooze_version_code"
    const val PREF_SNOOZE_UNTIL = "update_snooze_until_ms"
    const val SNOOZE_MS = 24L * 60 * 60 * 1000

    data class UpdateInfo(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val notes: String,
        val sizeBytes: Long = 0L
    )

    /** URL actually used: in-app override (prefs) wins over the constant. */
    fun effectiveUrl(context: Context): String {
        val saved = context.getSharedPreferences("criccast", Context.MODE_PRIVATE)
            .getString(PREF_URL, "")?.trim().orEmpty()
        // Migrate anyone who saved the old placeholder URL to the live default.
        if (saved.contains("raw.githubusercontent.com/askar/cric-cast")) return UPDATE_JSON_URL
        return saved.ifBlank { UPDATE_JSON_URL }
    }

    /** Blocking network call — run on a background thread. Throws on any problem. */
    fun fetch(url: String): UpdateInfo {
        require(url.startsWith("https://")) { "Update URL must start with https://" }
        // v6.8: GitHub raw CDN 5 minute cache karta hai — har baar naya
        // cache-buster lagao taaki publish ke turant baad bhi naya
        // version.json mile, purana cached wala nahi.
        val sep = if (url.contains("?")) "&" else "?"
        val freshUrl = url + sep + "t=" + System.currentTimeMillis()
        val conn = (URL(freshUrl).openConnection() as HttpURLConnection).apply {
            useCaches = false
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "CRIC-CAST-Android")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("Pragma", "no-cache")
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("Server error $code")
            }
            val text = conn.inputStream.bufferedReader().use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(4096)
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    sb.append(buf, 0, n)
                    if (sb.length > 65_536) throw IllegalStateException("version.json too large")
                }
                sb.toString()
            }
            val json = JSONObject(text)
            val versionCode = json.optInt("versionCode", -1)
            val versionName = json.optString("versionName", "").trim()
            val apkUrl = json.optString("apkUrl", "").trim()
            val notes = json.optString("notes", "").trim()
            if (versionCode <= 0) throw IllegalStateException("version.json versionCode invalid")
            if (!apkUrl.startsWith("https://")) {
                throw IllegalStateException("version.json apkUrl must be https://")
            }
            return UpdateInfo(
                versionCode,
                versionName.ifBlank { versionCode.toString() },
                apkUrl,
                notes,
                json.optLong("sizeBytes", 0L).coerceAtLeast(0L)
            )
        } finally {
            conn.disconnect()
        }
    }

    fun updateDir(context: Context): File =
        File(context.getExternalFilesDir(null), "updates").apply { mkdirs() }

    /**
     * v7.1: update card par asal size dikhane ke liye APK ka size server se
     * poochho (HEAD). Na mile to 0 — card me size wala hissa nahi dikhega,
     * sample size kabhi nahi. Blocking — background thread only.
     */
    fun fetchApkSize(apkUrl: String): Long {
        if (!apkUrl.startsWith("https://")) return 0L
        val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "CRIC-CAST-Android")
        }
        return try {
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.contentLengthLong.coerceAtLeast(0L)
            } else 0L
        } catch (_: Exception) {
            0L
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Downloads the APK into the app's external files dir (no storage
     * permission needed). Blocking — background thread only.
     * onProgress receives 0..100, or -1 when total size is unknown.
     * Verifies the file exists, is non-empty and (when the server reports a
     * size) fully downloaded. Throws with a Hindi-friendly message on failure.
     */
    fun downloadApk(
        context: Context,
        info: UpdateInfo,
        isCancelled: () -> Boolean = { false },
        onProgress: (percent: Int, downloaded: Long, total: Long) -> Unit
    ): File {
        val dir = updateDir(context)
        val safeName = info.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(dir, "CricCast-v$safeName.apk")
        val tmp = File(dir, "CricCast-v$safeName.apk.tmp")
        if (tmp.exists()) tmp.delete()

        val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true // GitHub release links redirect (https -> https)
            setRequestProperty("User-Agent", "CRIC-CAST-Android")
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("APK download fail — server ne $code jawab diya")
            }
            val total = conn.contentLengthLong
            var downloaded = 0L
            var lastPercent = -2
            onProgress(0, 0L, total)
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) {
                            throw IllegalStateException("Download cancelled")
                        }
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        downloaded += n
                        val percent = if (total > 0) (downloaded * 100 / total).toInt() else -1
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent, downloaded, total)
                        }
                    }
                }
            }
            onProgress(100, downloaded, if (total > 0) total else downloaded)
            if (downloaded <= 0L || !tmp.exists() || tmp.length() <= 0L) {
                tmp.delete()
                throw IllegalStateException("Download empty — check internet")
            }
            if (total > 0 && downloaded != total) {
                tmp.delete()
                throw IllegalStateException(
                    "Download incomplete ($downloaded / $total bytes)"
                )
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            if (!target.exists() || target.length() <= 0L) {
                throw IllegalStateException("APK save failed — check storage")
            }
            return target
        } catch (e: Exception) {
            if (tmp.exists()) tmp.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }
}
