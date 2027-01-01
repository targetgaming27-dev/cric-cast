package com.askar.criccast

import java.net.HttpURLConnection
import java.net.URL

/**
 * CricHeroes match connect (v1.3 — robust extraction).
 *
 * Flow: paste any share text/link -> resolve to scorecard URL + match id +
 * team names -> load the public summary page in a real-sized (off-screen)
 * WebView on the phone and parse its text every ~10 s, with a direct HTML
 * fetch as fallback. No official public API exists (api.cricheroes.in needs
 * credentials), so parsing is defensive with several fallback patterns:
 * "123/4 (15.3 Ov)", "123/4 (15.3 ov)", "123/4 (15.3)", "123/4 in 15.3
 * overs", split lines, __NEXT_DATA__ JSON, meta description. Nothing is
 * faked: if no score is found the UI says so honestly.
 */
object CricHeroes {

    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    data class ResolvedMatch(
        val scorecardUrl: String,
        val matchId: String,
        val teamA: String,
        val teamB: String
    ) {
        private fun withSuffix(suffix: String): String {
            val base = scorecardUrl.trimEnd('/')
                .removeSuffix("/summary").removeSuffix("/scorecard")
                .removeSuffix("/commentary").removeSuffix("/live")
            return base + suffix
        }
        val summaryUrl: String get() = withSuffix("/summary")
        val liveUrl: String get() = withSuffix("/live")
        val scorecardTabUrl: String get() = withSuffix("/scorecard")
        val commentaryUrl: String get() = withSuffix("/commentary")
        /** v3.8: every public tab on both hosts (.in redirects to .com,
         *  but try both — one may pass Cloudflare when the other doesn't). */

    }

    data class LiveScore(
        var battingTeam: String = "",
        var opponentTeam: String = "",
        var runs: Int = -1,
        var wickets: Int = -1,
        var legalBalls: Int = -1,
        var totalOvers: Int = 0,
        var extras: Int = -1,
        var target: Int = 0,
        var crr: Double = 0.0,
        var batter1Name: String = "",
        var batter1Runs: Int = -1,
        var batter1Balls: Int = -1,
        var batter2Name: String = "",
        var batter2Runs: Int = -1,
        var batter2Balls: Int = -1,
        var strikerIsBatter1: Boolean = true,
        var bowlerName: String = "",
        var bowlerRuns: Int = -1,
        var bowlerWickets: Int = -1,
        var bowlerBalls: Int = -1,
        var thisOver: List<String> = emptyList(),
        var statusLine: String = "",
        // v6.30 (Askar): full scorecard list — sab batsman (out wale
        // bhi, dismissal ke saath) aur sab bowler, har design me.
        var scorecardBatters: List<ScorecardBatter> = emptyList(),
        var scorecardBowlers: List<ScorecardBowler> = emptyList(),
        // v6.45: dusri pari pehchan — overs reset hone par purana
        // score stale samajh kar roka nahi jayega.
        var innings: Int = 0,
        // v6.49: NEED line ke asal number + target page par saaf
        // likha tha ya NEED se bana tha; striker "*" se pakka hai
        // ya default hai. Purani NEED line se target badhna rokne
        // aur bat nishan sahi striker par rakhne ke liye.
        var needRuns: Int = -1,
        var needBalls: Int = -1,
        var targetExplicit: Boolean = false,
        var strikerKnown: Boolean = false,
        // v10.0 (Askar): batting team pakki pehchan se mili ya
        // sirf default guess hai. Guess se team naam nahi badlega.
        var teamKnown: Boolean = false,
        var inningsBreak: Boolean = false,
        var opponentRuns: Int = -1,
        var opponentWickets: Int = -1,
        // v6.53 (Askar): Yet To Bat naam page se asal wale hi
        var yetToBat: List<String> = emptyList()
    ) {
        val hasScore: Boolean get() = runs >= 0 && wickets >= 0 && legalBalls >= 0
        val oversText: String get() = if (legalBalls >= 0) "${legalBalls / 6}.${legalBalls % 6}" else "0.0"
    }

    /** Extract the first URL from pasted share text. */
    fun extractUrl(text: String): String? {
        val m = Regex("""https?://[^\s<>"']+""").find(text)
            ?: Regex("""(?:chshare\.link|crichero\.es|cricheroes\.(?:in|com))/[^\s<>"']+""")
                .find(text)?.let { return "https://" + it.value.trimEnd('.', ',', ')') }
            ?: return null
        return m.value.trimEnd('.', ',', ')', ']', '।')
    }

    fun isBlockedPage(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("just a moment") || t.contains("verify you are human") ||
            t.contains("attention required") || t.contains("cf-challenge") ||
            t.contains("checking your browser") ||
            t.contains("cloudflare") ||
            t.contains("सुरक्षा वेरिफ़िकेशन") ||
            t.contains("वेरिफ़ाई कर रहा")
    }

    private fun fetch(url: String): Pair<String, String> {
        var current = url
        repeat(6) {
            val conn = URL(current).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 5000
            conn.readTimeout = 6000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml")
            conn.setRequestProperty("Accept-Language", "en-IN,en;q=0.9,hi;q=0.8")
            conn.setRequestProperty("Accept-Encoding", "gzip")
            // v1.9: never accept a CDN-cached score page.
            conn.setRequestProperty("Cache-Control", "no-cache, no-store")
            conn.setRequestProperty("Pragma", "no-cache")
            conn.useCaches = false
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location") ?: return current to ""
                current = URL(URL(current), loc).toString()
                conn.disconnect()
            } else {
                val body = try {
                    val stream = if (conn.contentEncoding?.contains("gzip", true) == true)
                        java.util.zip.GZIPInputStream(conn.inputStream) else conn.inputStream
                    stream.bufferedReader().use { it.readText() }
                } catch (e: Exception) {
                    conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                }
                conn.disconnect()
                return current to body
            }
        }
        return current to ""
    }

    private fun teamsFromSlug(url: String): Pair<String, String> {
        val clean = url.trimEnd('/')
            .removeSuffix("/summary").removeSuffix("/scorecard")
            .removeSuffix("/commentary").removeSuffix("/live")
        val slug = clean.substringAfterLast('/').substringBefore('?')
        val parts = slug.split("-vs-")
        fun tidy(s: String) = s.replace('-', ' ').trim()
            .split(' ').filter { it.isNotBlank() }
            .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        return if (parts.size >= 2) tidy(parts[0]) to tidy(parts.drop(1).joinToString("-vs-"))
        else "" to ""
    }

    private fun teamsFromTitle(html: String): Pair<String, String> {
        val title = Regex("""<title>([^<]+)</title>""").find(html)?.groupValues?.get(1) ?: ""
        val clean = title.replace("&amp;", "&")
            .substringBefore(" Live Score").substringBefore(" - ").trim()
        val parts = clean.split(Regex("""\s+vs\s+""", RegexOption.IGNORE_CASE))
        return if (parts.size == 2) {
            fun cap(s: String) = s.trim().split(' ')
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            cap(parts[0]) to cap(parts[1])
        } else "" to ""
    }

    /**
     * Resolve any pasted link to scorecard URL + match id + teams. Blocking.
     * Short links (chshare.link) are Next.js pages whose __NEXT_DATA__ carries
     * link_data.url and whose og:url carries the scorecard URL — try both,
     * in both attribute orders, plus canonical. Host is kept as given
     * (cricheroes.in) — rewriting to .com only adds a Cloudflare hop.
     */
    fun resolve(pasted: String): ResolvedMatch {
        val url = extractUrl(pasted)
            ?: throw IllegalArgumentException("Link not found — paste the full CricHeroes link")
        var scorecard = url
        var titleTeams = "" to ""
        if (!url.contains("/scorecard/") || url.contains("chshare.link")) {
            val (finalUrl, body) = fetch(url)
            titleTeams = teamsFromTitle(body)
            val candidates = listOfNotNull(
                Regex(""""url"\s*:\s*"(https?://[^"]*?/scorecard/[^"]*)"""")
                    .find(body)?.groupValues?.get(1),
                Regex("""property="og:url"\s+content="([^"]+)"""")
                    .find(body)?.groupValues?.get(1),
                Regex("""content="([^"]+)"\s+property="og:url"""")
                    .find(body)?.groupValues?.get(1),
                Regex("""rel="canonical"\s+href="([^"]+)"""")
                    .find(body)?.groupValues?.get(1),
                finalUrl.takeIf { it.contains("/scorecard/") }
            ).map { it.replace("&amp;", "&").replace("\\u0026", "&") }
            scorecard = candidates.firstOrNull { it.contains("/scorecard/") }
                ?: throw IllegalStateException(
                    "Match link could not be opened — copy and paste it again"
                )
        }
        val id = Regex("""/scorecard/(\d+)""").find(scorecard)?.groupValues?.get(1)
            ?: throw IllegalStateException("Match ID not found — this does not look like a scorecard link")
        // Slug teams are exact; title teams can be mangled ("king vs of navinal").
        val slugTeams = teamsFromSlug(scorecard)
        val teamA = slugTeams.first.ifBlank { titleTeams.first }
        val teamB = slugTeams.second.ifBlank { titleTeams.second }
        return ResolvedMatch(scorecard.substringBefore('?'), id, teamA, teamB)
    }


    data class FetchResult(val finalUrl: String, val code: Int, val body: String)

    /** v3.8: fetch that also reports the HTTP code (for on-screen debug). */
    fun fetchWithCode(url: String): FetchResult {
        var current = url
        repeat(6) {
            val conn = URL(current).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 5000
            conn.readTimeout = 6000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json")
            conn.setRequestProperty("Accept-Language", "en-IN,en;q=0.9,hi;q=0.8")
            conn.setRequestProperty("Accept-Encoding", "gzip")
            conn.setRequestProperty("Cache-Control", "no-cache, no-store")
            conn.useCaches = false
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                    ?: return FetchResult(current, code, "")
                current = URL(URL(current), loc).toString()
                conn.disconnect()
            } else {
                val body = try {
                    val stream = if (conn.contentEncoding?.contains("gzip", true) == true)
                        java.util.zip.GZIPInputStream(conn.inputStream) else conn.inputStream
                    stream.bufferedReader().use { it.readText() }
                } catch (e: Exception) {
                    try { conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "" }
                    catch (_: Exception) { "" }
                }
                conn.disconnect()
                return FetchResult(current, code, body)
            }
        }
        return FetchResult(current, -1, "")
    }

    private fun oversToBalls(overs: String): Int {
        val parts = overs.split('.')
        val o = parts[0].toIntOrNull() ?: return -1
        val b = if (parts.size > 1) parts[1].toIntOrNull() ?: 0 else 0
        return o * 6 + b.coerceIn(0, 5)
    }

    /**
     * Parse visible page text / raw HTML / __NEXT_DATA__ JSON.
     * Returns hasScore=false when nothing matched (never invents a score).
     */
    fun parseScore(raw: String, teamA: String, teamB: String): LiveScore {
        val out = LiveScore()
        var text = raw
        // v4.0: initial text can be nav-only while score is in JS-rendered
        // DOM, __NEXT_DATA__, RSC flight scripts or JSON script payloads.
        // Preserve EVERY script payload before stripping tags.
        val nextData = Regex("""(?is)<script[^>]*>(.*?)</script>""")
            .findAll(text).joinToString("\n") { it.groupValues[1] }
            .replace("\\u0022", "\"").replace("\\u0026", "&")
            .replace("&quot;", "\"").replace("&#34;", "\"")
        if (text.contains("<")) {
            text = text
                .replace(Regex("""(?is)<script.*?</script>"""), "\n")
                .replace(Regex("""(?is)<style.*?</style>"""), "\n")
                .replace(Regex("""(?i)<br\s*/?>"""), "\n")
                .replace(Regex("""</(p|div|tr|li|h\d|span)>"""), "\n")
                .replace(Regex("""</t[dh]>"""), "\t")
                .replace(Regex("""<[^>]+>"""), " ")
                .replace("&amp;", "&").replace("&nbsp;", " ")
                .replace("&quot;", "\"")
        }
        if (nextData.isNotBlank()) text += "\n" + nextData
        val lines = text.lines().map { it.replace(Regex("""[ \t]+"""), " ").trim() }
            .filter { it.isNotEmpty() }
        var joined = lines.joinToString("\n")
        // Join split score lines: "29/2\n(3.0 Ov)" -> "29/2 (3.0 Ov)"
        joined = joined.replace(
            Regex("""(\d{1,3}/\d{1,2})\s*\n\s*(\()"""), "$1 $2"
        )
        // "52/4\n7.4 Ov" / "52/4\n(7.4)" split across lines
        joined = joined.replace(
            Regex("""(\d{1,3}/\d{1,2})\s*\n\s*(\d{1,3}(?:\.\d)?\s*(?:ov|overs?))""" ,
                RegexOption.IGNORE_CASE), "$1 ($2)")
        // v10.5 (Askar: score strip par nahi aa raha): page par
        // score ke hisse alag-alag element me hote hain, innerText
        // me "38\n/1\n4.0 Ov" jaisa toot kar aata hai — pehle
        // pattern use pakad hi nahi pata tha, strip khaali rehti
        // thi. Toote hisse jod kar asal score banao.
        joined = joined
            .replace(Regex("""(\d{1,3})\s*\n\s*/\s*(\d{1,2})\b"""), "$1/$2")
            .replace(Regex("""(\d{1,3})/\s*\n\s*(\d{1,2})\b"""), "$1/$2")
            .replace(Regex("""(\d{1,3}/\d{1,2})\s*\n\s*(\d{1,3}\.\d)\b"""), "$1 ($2 Ov)")
            .replace(Regex("""(\d{1,3})\s*/\s*(\d{1,2})\s*\n\s*\(?\s*(\d{1,3}(?:\.\d)?)\s*(?:ov|overs?)""" ,
                RegexOption.IGNORE_CASE), "$1/$2 ($3 Ov)")

        // --- Score patterns (case-insensitive; several shapes) ---
        data class Hit(val runs: Int, val wkts: Int, val balls: Int,
                       val totalOv: Int, val index: Int, val src: Int = 0)
        val hits = mutableListOf<Hit>()
        val patterns = listOf(
            // 123/4 (15.3 Ov) | 123/4 (15.3/20 ov) | 123/4 (15.3) | 123/4 (15.3 overs)
            Regex("""(\d{1,3})/(\d{1,2})\s*\(\s*(\d{1,3}(?:\.\d)?)\s*(?:/\s*(\d{1,3}))?\s*(?:ov|overs?)?\s*\)""",
                RegexOption.IGNORE_CASE),
            // 123/4 in 15.3 overs
            Regex("""(\d{1,3})/(\d{1,2})\s+in\s+(\d{1,3}(?:\.\d)?)\s*overs?""",
                RegexOption.IGNORE_CASE),
            // 123/4 - 15.3 Ov | 123/4 15.3 ov (no brackets)
            Regex("""(\d{1,3})/(\d{1,2})\s*[-–—]?\s*(\d{1,3}(?:\.\d)?)\s*(?:ov|overs?)\b""",
                RegexOption.IGNORE_CASE),
            // 123 / 4 (15.3 Ov) — spaces around the slash (split elements)
            Regex("""(\d{1,3})\s*/\s*(\d{1,2})\s*\(\s*(\d{1,3}(?:\.\d)?)\s*(?:ov|overs?)?\s*\)""",
                RegexOption.IGNORE_CASE),
            // 123-4 (15.3 Ov)
            Regex("""(\d{1,3})\s*-\s*(\d{1,2})\s*\(\s*(\d{1,3}(?:\.\d)?)\s*(?:ov|overs?)?\s*\)""",
                RegexOption.IGNORE_CASE),
            // 123 for 4 (15.3 ov)
            Regex("""(\d{1,3})\s+for\s+(\d{1,2})\s*\(\s*(\d{1,3}(?:\.\d)?)""",
                RegexOption.IGNORE_CASE)
        )
        for (re in patterns) {
            for (m in re.findAll(joined)) {
                val wkts = m.groupValues[2].toInt()
                if (wkts > 10) continue
                val balls = oversToBalls(m.groupValues[3])
                if (balls < 0) continue
                hits.add(Hit(m.groupValues[1].toInt(), wkts, balls,
                    m.groupValues.getOrNull(4)?.toIntOrNull() ?: 0, m.range.first))
            }
        }
        // JSON fallback (v4.0): scan every total-runs-like key and require
        // wickets + overs nearby in the same object, so a player's runs
        // elsewhere cannot be mistaken for the team score. Keys include
        // CricHeroes template names totalRun / oversPlayed / totalExtra.
        // Escaped JSON (\"totalRun\":52) is normalised first.
        val jsonText = joined.replace("\\\"", "\"")
        val runKey = Regex(
            """"(?:total_?runs?|totalRun|runs_scored|runsScored|team_?runs?|innings_?runs?|score)"\s*:\s*"?(\d{1,3})"?""",
            RegexOption.IGNORE_CASE)
        val wicketKey = Regex(
            """"(?:total_?wickets?|totalWicket|wickets_lost|wicketsLost|wickets|wkts?)"\s*:\s*"?(\d{1,2})"?""",
            RegexOption.IGNORE_CASE)
        val overKey = Regex(
            """"(?:overs_?played|oversPlayed|over_?played|total_?overs_?played|current_?overs?|overs|over)"\s*:\s*"?(\d{1,3}(?:\.\d)?)"?""",
            RegexOption.IGNORE_CASE)
        for (m in runKey.findAll(jsonText)) {
            val from = maxOf(0, m.range.first - 700)
            val window = jsonText.substring(from,
                minOf(jsonText.length, m.range.last + 700))
            val w = wicketKey.find(window)?.groupValues?.get(1)?.toIntOrNull()
            val o = overKey.find(window)?.groupValues?.get(1)
            if (w != null && w in 0..10 && o != null) {
                val balls = oversToBalls(o)
                if (balls >= 0) hits.add(Hit(m.groupValues[1].toInt(), w,
                    balls, 0, m.range.first, src = 1))
            }
        }
        // JSON score string: "score":"87/5" / "currentScore":"87/5 (10.4 Ov)"
        for (m in Regex(
            """"(?:current_?score|team_?score|innings_?score|score)"\s*:\s*"(\d{1,3})/(\d{1,2})(?:\s*\(\s*(\d{1,3}(?:\.\d)?))?""",
            RegexOption.IGNORE_CASE).findAll(jsonText)) {
            val w = m.groupValues[2].toInt()
            if (w > 10) continue
            val ov = m.groupValues.getOrNull(3)?.takeIf { it.isNotBlank() }
            val balls = if (ov != null) oversToBalls(ov) else run {
                val from = maxOf(0, m.range.first - 500)
                val window = jsonText.substring(from,
                    minOf(jsonText.length, m.range.last + 500))
                overKey.find(window)?.groupValues?.get(1)?.let { oversToBalls(it) } ?: -1
            }
            if (balls >= 0) hits.add(Hit(m.groupValues[1].toInt(), w,
                balls, 0, m.range.first, src = 1))
        }
        // Meta shape: "51 runs in 4 overs" + wickets nearby.
        if (hits.isEmpty()) {
            val m = Regex("""(\d{1,3})\s+runs?\s+in\s+(\d{1,3}(?:\.\d)?)\s+overs?""",
                RegexOption.IGNORE_CASE).find(joined)
            val w = Regex("""(\d{1,2})\s+wickets?""", RegexOption.IGNORE_CASE)
                .find(joined)?.groupValues?.get(1)?.toIntOrNull()
            if (m != null && w != null && w in 0..10) {
                hits.add(Hit(m.groupValues[1].toInt(), w,
                    oversToBalls(m.groupValues[2]), 0, m.range.first, src = 2))
            }
        }
        if (hits.isEmpty()) {
            // v3.8: score and overs in separate elements, e.g.
            // "Coastal Warriors\n22/0\n2.3 Ov\nCRR: 8.80"
            // v10.5: page par pehla "x/y" tarikh ya kuch aur ho
            // sakta hai — wahi score lo jiske paas overs ya team
            // naam ho, warna asal score chhoot jata tha.
            val omAll = Regex("""\(?\s*(\d{1,3}\.\d)\s*(?:ov|overs?)\b""",
                RegexOption.IGNORE_CASE).findAll(joined).toList()
            val smAll = Regex("""(\d{1,3})/(\d{1,2})\b""")
                .findAll(joined).filter { it.groupValues[2].toInt() <= 10 }
                .toList()
            val near = smAll.firstOrNull { sm ->
                omAll.any {
                    kotlin.math.abs(it.range.first - sm.range.first) < 120
                } || listOf(teamA, teamB).any { t -> t.isNotBlank() &&
                    joined.substring(maxOf(0, sm.range.first - 160),
                        sm.range.first).contains(t, true) }
            } ?: smAll.firstOrNull()
            val om = near?.let { sm -> omAll.minByOrNull {
                kotlin.math.abs(it.range.first - sm.range.first) } }
            if (near != null && om != null) {
                hits.add(Hit(near.groupValues[1].toInt(),
                    near.groupValues[2].toInt(),
                    oversToBalls(om.groupValues[1]), 0, near.range.first, src = 2))
            }
        }
        val distinct = hits.distinctBy { Triple(it.runs, it.wkts, it.balls) }
            .sortedBy { it.index }

        // v6.49: NEED line ke aam roop — "need 22 runs in 36 balls",
        // "needs 22 off 36", "22 runs needed off 36 balls" sab.
        val need = Regex("""(?i)(?:need|needs|require|requires)\s+(\d+)\s+(?:runs?\s+)?(?:in|off|from)\s+(\d+)\s*(?:balls?)?\b""")
            .find(joined)
            ?: Regex("""(?i)(\d+)\s+runs?\s+needed\s+(?:in|off|from)\s+(\d+)\s*(?:balls?)?\b""")
                .find(joined)
        val targetM = Regex("""(?i)target\s*[:\-]?\s*(\d{1,3})""").find(joined)
        Regex("""(?i)\bCRR\s*[:\-]?\s*([\d.]+)""").find(joined)
            ?.groupValues?.get(1)?.toDoubleOrNull()?.let { out.crr = it }

        // v4.6 ROOT CAUSE: page JSON me dusri innings ka placeholder
        // totalRun:0 / wickets:0 / overs:0 object asli score se pehle aa
        // sakta hai; purana code distinct[0] utha kar 0/0 par atak jata tha
        // (team naam aa gaya, score 0/0, BATTER 1 — Askar ka screenshot).
        // Ab all-zero hit kabhi nahi chuna jata jab koi asli hit ho, aur
        // dikhai dene wala text JSON se upar rakha jata hai.
        // v10.4 (Askar recording: match connect, title/thumbnail
        // auto, par strip khaali): match shuru par page par dikhai
        // dene wala "0/0 (0.0 Ov)" asal score hai — use fenkne se
        // strip tab tak khaali rehti thi jab tak pehla run/wicket
        // na aaye. Sirf JSON placeholder zero (src=1, dusri pari
        // ka khaali object) ab bhi nahi chuna jayega.
        val nonZero = distinct.filter {
            it.runs > 0 || it.wkts > 0 || it.balls > 0 }
        val real = nonZero.ifEmpty {
            distinct.filter { it.src == 0 }
        }
        val breakNow = Regex("(?i)innings\\s+break").containsMatchIn(joined)
        if (real.isNotEmpty()) {
            val pool = real.filter { it.src == real.minOf { h -> h.src } }
            val needRuns = need?.groupValues?.get(1)?.toIntOrNull()
            val explicitTarget = targetM?.groupValues?.get(1)?.toIntOrNull()
            // v6.45: page par dono innings ke score kisi bhi order me
            // aa sakte hain. Dusri pari wahi hai jiske runs + NEED
            // pehli pari ke runs + 1 (target) bane; na mile to kam
            // overs wali pari chase hai. Purana pool[1] order par
            // nirbhar tha, isliye dusri pari update nahi hoti thi.
            val pick = when {
                needRuns != null && pool.size > 1 ->
                    pool.firstOrNull { cand ->
                        pool.any { it !== cand &&
                            it.runs == cand.runs + needRuns - 1 }
                    } ?: pool.minByOrNull { it.balls } ?: pool[0]
                explicitTarget != null && pool.size > 1 ->
                    pool.firstOrNull { cand ->
                        cand.runs < explicitTarget && pool.any {
                            it !== cand && it.runs == explicitTarget - 1 }
                    } ?: pool.minByOrNull { it.balls } ?: pool[0]
                breakNow && pool.size > 1 ->
                    pool.maxByOrNull { it.balls } ?: pool[0]
                else -> pool[0]
            }
            val other = pool.firstOrNull { it !== pick }
            if (other != null) {
                out.opponentRuns = other.runs
                out.opponentWickets = other.wkts
            }
            if (breakNow && need == null) {
                // Innings break: pehli pari poori, dusri 0/0 se
                // shuru hogi aur target pehli pari + 1 hai.
                out.opponentRuns = pick.runs
                out.opponentWickets = pick.wkts
                out.runs = 0; out.wickets = 0; out.legalBalls = 0
                out.target = explicitTarget ?: (pick.runs + 1)
                out.targetExplicit = true
                out.innings = 2; out.inningsBreak = true
            } else {
                out.runs = pick.runs; out.wickets = pick.wkts
                out.legalBalls = pick.balls
            }
            if (pick.totalOv > 0) out.totalOvers = pick.totalOv
            // Which team is batting? Look at text just before the score.
            val before = joined.substring(maxOf(0, pick.index - 160), pick.index).lowercase()
            fun mentionsIn(text: String, team: String, other: String): Boolean {
                if (team.isBlank()) return false
                val t = team.lowercase(); val o = other.lowercase()
                if (text.contains(t)) return true
                // "Team" jaisa dono me aane wala shabd pehchan nahi hai.
                return t.split(' ').any { word ->
                    word.length >= 3 && !o.split(' ').contains(word) &&
                        text.contains(word)
                }
            }
            fun mentions(team: String): Boolean = mentionsIn(
                before, team, if (team == teamA) teamB else teamA)
            // NEED wali line me batting team ka naam hota hai.
            val needBefore = need?.let {
                joined.substring(maxOf(0, it.range.first - 100),
                    it.range.first).lowercase()
            } ?: ""
            val pickIsB = when {
                need != null && mentionsIn(needBefore, teamB, teamA) &&
                    !mentionsIn(needBefore, teamA, teamB) -> true
                need != null && mentionsIn(needBefore, teamA, teamB) &&
                    !mentionsIn(needBefore, teamB, teamA) -> false
                mentions(teamB) && !mentions(teamA) -> true
                mentions(teamA) && !mentions(teamB) -> false
                else -> false
            }
            // Pakki pehchan: NEED line ya score se pehle sirf ek
            // team ka naam. Dono/koi nahi = guess, lock nahi hoga.
            out.teamKnown =
                (need != null &&
                    (mentionsIn(needBefore, teamB, teamA) xor
                        mentionsIn(needBefore, teamA, teamB))) ||
                (mentions(teamB) xor mentions(teamA))
            // Break par pick pehli pari hai, batting dusri team karegi.
            val battingIsB = if (out.inningsBreak) !pickIsB else pickIsB
            out.battingTeam = if (battingIsB) teamB else teamA
            out.opponentTeam = if (battingIsB) teamA else teamB
            if (need != null) {
                out.needRuns = need.groupValues[1].toInt()
                out.needBalls = need.groupValues[2].toInt()
                // v6.49: page par TARGET saaf likha ho to wahi pakka
                // hai — NEED line purani ho sakti hai, usse bana
                // target score ke saath badhta rehta tha aur strip
                // par NEED sthir dikhta tha.
                if (explicitTarget != null && explicitTarget > out.runs) {
                    out.target = explicitTarget
                    out.targetExplicit = true
                } else {
                    out.target = out.runs + out.needRuns
                }
                out.innings = 2; out.inningsBreak = false
                if (out.totalOvers == 0) {
                    // Bowled + bachi balls = kul balls, 6 se poora
                    // batna chahiye. Na bate to NEED line purani hai;
                    // total overs andaze se nahi banayenge.
                    val totalBalls = out.legalBalls + out.needBalls
                    if (totalBalls % 6 == 0) out.totalOvers = totalBalls / 6
                }
            } else if (targetM != null) {
                out.target = targetM.groupValues[1].toInt()
                out.targetExplicit = true
                out.innings = 2
            } else if (!out.inningsBreak) {
                out.innings = 1
            }
            if (out.crr == 0.0 && out.legalBalls > 0) {
                out.crr = out.runs / (out.legalBalls / 6.0)
            }
        }
        if (out.totalOvers == 0) {
            Regex("""(?i)(?:limited overs,?\s*)?(\d{1,3})\s*Ov\.?(?:\s|,|$)""")
                .find(joined)?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it in 1..50 }?.let { out.totalOvers = it }
        }
        Regex("""(?i)extras\s*[:\-]?\s*(\d{1,3})""").find(joined)
            ?.groupValues?.get(1)?.toIntOrNull()?.let { out.extras = it }
        // v6.51 (Askar): jeet ka result strip par dikhana hai —
        // "Team won by 4 wickets / 22 runs", tied/drawn/no result
        // sab pakdo. Team naam line ke shuru se, beech ke shabd nahi.
        Regex("""(?im)^[^\n]{0,60}?\bwon by\s+[^\n]+""").find(joined)?.let {
            out.statusLine = it.value.trim().trim('.', ' ')
        } ?: Regex("""(?im)^[^\n]{0,60}?\bwon the match\b[^\n]*""")
            .find(joined)?.let {
                out.statusLine = it.value.trim().trim('.', ' ')
            } ?: Regex("""(?i)(match tied|match drawn|no result|match abandoned)""")
            .find(joined)?.let {
                out.statusLine = it.value.trim()
            } ?: Regex("""(?i)(match yet to start|yet to bat|innings break|toss:[^\n]+)""")
            .find(joined)?.let { out.statusLine = it.value.trim() }

        // --- Batters / bowler tables ---
        var section = ""
        val batters = mutableListOf<Triple<String, Int, Int>>()
        // v6.30: full batting list segments (har innings ka alag
        // segment; aakhir me current pair wala segment chuna jayega)
        val batSegments = mutableListOf<MutableList<ScorecardBatter>>()
        var batSeg = mutableListOf<ScorecardBatter>()
        fun closeBatSeg() {
            if (batSeg.isNotEmpty()) { batSegments.add(batSeg); batSeg = mutableListOf() }
        }
        val dismissalRe = Regex(
            """^(not out|c\s+.+?\s+b\s+.+|st\s+.+?\s+b\s+.+|b\s+.+|lbw\s+b\s+.+|run out.*|hit wicket.*|retired.*|obstructing.*|timed out)$""",
            RegexOption.IGNORE_CASE)
        data class BowlRow(val name: String, val balls: Int, val runs: Int,
                           val wickets: Int, val starred: Boolean,
                           val maidens: Int = -1)
        val bowlRows = mutableListOf<BowlRow>()
        var strikerIdx = -1
        for (line in lines) {
            val low = line.lowercase()
            when {
                low == "batters" || low.startsWith("batters ") || low == "batsmen" ||
                    low == "batting" || low.startsWith("batting ") ||
                    // v5.9: header ek line me — "Batter R B 4s 6s SR"
                    Regex("""^batter\s+r\b""").containsMatchIn(low) -> section = "bat"
                low == "bowlers" || low.startsWith("bowlers ") ||
                    low == "bowling" || low.startsWith("bowling ") ||
                    // v5.9: header ek line me — "Bowler O M R W ECON"
                    Regex("""^bowler\s+o\b""").containsMatchIn(low) -> section = "bowl"
                low.startsWith("yet to bat") || low.startsWith("fall of") ||
                    low.startsWith("partnership") -> if (section == "bat") section = ""
            }
            if (section != "bat" && batSeg.isNotEmpty() &&
                (section == "bowl" || low.startsWith("yet to bat") ||
                 low.startsWith("fall of") || low.startsWith("extras"))) closeBatSeg()
            if (section == "bat") {
                // v6.30: dismissal ek hi line me — "Naam c X b Y 8 6 1 0 133.33"
                val md = Regex(
                    """^(.+?)(\*)?\s+(not out|c\s+.+?\s+b\s+.+?|st\s+.+?\s+b\s+.+?|lbw\s+b\s+.+?|run out\b.*?|hit wicket\b.*?|retired\b.*?|b\s+.+?)\s+(\d{1,3})\s+(\d{1,3})\s+(\d{1,2})\s+(\d{1,2})\s+[\d.]+$""",
                    RegexOption.IGNORE_CASE).find(line)
                val m1 = Regex("""^(.+?)(\*)?\s+(\d{1,3})\s+(\d{1,3})\s+(\d{1,2})\s+(\d{1,2})\s+[\d.]+$""")
                    .find(line)
                val m2 = Regex("""^(.+?)(\*)?\s+(\d{1,3})\s*\(\s*(\d{1,3})\s*\)$""").find(line)
                // v5.1: sirf "Naam runs balls" wali row bhi (4s/6s/SR na hon)
                val m3 = Regex("""^([A-Za-z][A-Za-z .'-]{2,30}?)(\*)?\s+(\d{1,3})\s+(\d{1,3})$""")
                    .find(line)
                val m = m1 ?: m2 ?: m3
                if (md != null && !md.groupValues[1].contains("Batter", true) &&
                    md.groupValues[1].trim().length in 2..40) {
                    val nm = md.groupValues[1].trim().trimEnd('*').trim()
                    if (md.groupValues[2] == "*") strikerIdx = batters.size
                    batters.add(Triple(nm, md.groupValues[4].toInt(),
                        md.groupValues[5].toInt()))
                    batSeg.add(ScorecardBatter(nm,
                        md.groupValues[3].trim().let {
                            if (it.equals("not out", true)) "not out" else it },
                        md.groupValues[4], md.groupValues[5],
                        md.groupValues[6], md.groupValues[7]))
                } else if (m != null && !m.groupValues[1].contains("Batter", true)) {
                    if (m.groupValues[2] == "*") strikerIdx = batters.size
                    val nm = m.groupValues[1].trim().trimEnd('*').trim()
                    batters.add(Triple(nm,
                        m.groupValues[3].toInt(), m.groupValues[4].toInt()))
                    batSeg.add(ScorecardBatter(nm, "",
                        m.groupValues[3], m.groupValues[4],
                        if (m === m1) m.groupValues[5] else "",
                        if (m === m1) m.groupValues[6] else ""))
                }
            } else if (section == "bowl") {
                // v4.7: saari bowling rows jama karo (pehli row purana bowler
                // ho sakti hai). One-line row, EX column ke saath ya bina,
                // naam ke aage * = abhi bowling kar raha hai.
                val m = Regex("""^(.+?)(\*)?\s+(\d{1,3}(?:\.\d)?)\s+(\d{1,2})\s+(\d{1,3})\s+(\d{1,2})(?:\s+\d+)?(?:\s+[\d.]+)?$""")
                    .find(line)
                // v6.56: maidens column na ho to "Naam O R W" row bhi.
                val mNoM = if (m == null) Regex(
                    """^(.+?)(\*)?\s+(\d{1,3}(?:\.\d)?)\s+(\d{1,3})\s+(\d{1,2})(?:\s+[\d.]+)?$""")
                    .find(line) else null
                if (mNoM != null && !mNoM.groupValues[1].contains("Bowler", true) &&
                    !mNoM.groupValues[1].trim().equals("This Over", true) &&
                    mNoM.groupValues[1].trim().length in 2..40) {
                    bowlRows.add(BowlRow(mNoM.groupValues[1].trim().trimEnd('*').trim(),
                        oversToBalls(mNoM.groupValues[3]),
                        mNoM.groupValues[4].toInt(),
                        mNoM.groupValues[5].toInt(),
                        mNoM.groupValues[2] == "*"))
                } else if (m != null && !m.groupValues[1].contains("Bowler", true) &&
                    // v6.54: "This Over 4 0 0 6 0 0" bowler row nahi hai
                    !m.groupValues[1].trim().equals("This Over", true) &&
                    !m.groupValues[1].trim().equals("Recent Balls", true) &&
                    m.groupValues[1].trim().length in 2..40) {
                    bowlRows.add(BowlRow(m.groupValues[1].trim().trimEnd('*').trim(),
                        oversToBalls(m.groupValues[3]), m.groupValues[5].toInt(),
                        m.groupValues[6].toInt(), m.groupValues[2] == "*",
                        m.groupValues[4].toInt()))
                }
            }
        }
        closeBatSeg()
        val pair = if (batters.size > 2) batters.takeLast(2) else batters
        if (pair.isNotEmpty()) {
            out.batter1Name = pair[0].first; out.batter1Runs = pair[0].second
            out.batter1Balls = pair[0].third
        }
        if (pair.size > 1) {
            out.batter2Name = pair[1].first; out.batter2Runs = pair[1].second
            out.batter2Balls = pair[1].third
        }
        out.strikerIsBatter1 = strikerIdx != batters.lastIndex || batters.size <= 1
        // v6.49: "*" mila tabhi striker pakka; na mile to default
        // ko asal strike samajh kar bat nishan galat nahi lagega.
        if (strikerIdx >= 0) out.strikerKnown = true

        // --- This over (v4.7: token variants, har gend alag line bhi) ---
        fun ballToken(raw: String): String? {
            val t = raw.trim().uppercase().trim('.', ',', '|')
            return when {
                t in setOf("0", "1", "2", "3", "4", "6") -> t
                t == "W" || t == "OUT" -> "W"
                t == "WD" || t == "WIDE" || Regex("""\d*WD""").matches(t) -> "WD"
                t == "NB" || Regex("""\d*NB""").matches(t) -> "NB"
                t == "•" || t == "·" || t == "-" -> "0"
                else -> null
            }
        }
        val overIdx = lines.indexOfFirst {
            it.equals("This Over", true) || it.equals("Recent Balls", true) ||
                it.equals("Recent", true) || it.startsWith("This over", true) ||
                it.startsWith("Recent balls", true)
        }
        if (overIdx >= 0) {
            val tokens = mutableListOf<String>()
            // v5.9: gole usi line me bhi ho sakte hain —
            // "Recent Balls W 0 1 6 W" / "This Over 1 6 0 0 0"
            val sameLine = lines[overIdx]
                .replace(Regex("""(?i)^(this over|recent balls|recent)\s*[:\-]?\s*"""), "")
            tokens += sameLine.split(Regex("""[\s,|]+"""))
                .mapNotNull { ballToken(it) }
            for (i in overIdx + 1 until minOf(overIdx + 14, lines.size)) {
                val parts = lines[i].split(Regex("""[\s,|]+"""))
                    .mapNotNull { ballToken(it) }
                if (parts.isEmpty()) {
                    if (tokens.isNotEmpty()) break else continue
                }
                tokens += parts
                if (tokens.size >= 12) break
            }
            if (tokens.isNotEmpty()) out.thisOver = tokens.takeLast(12)
        }
        // "Over 2: 1 4 W 0" / "Over 2 - 1,4,W" summary line (current over).
        if (out.thisOver.isEmpty() && out.legalBalls > 0) {
            // v5.2: over pura (8.0) ho to pichle over ki gendein dikhao
            val curOver = if (out.legalBalls % 6 == 0) out.legalBalls / 6
                          else out.legalBalls / 6 + 1
            for (m in Regex("""(?i)\bover\s+(\d{1,3})\s*[:\-]\s*([0-9Ww.,| ]{1,40})""")
                .findAll(joined)) {
                if (m.groupValues[1].toIntOrNull() != curOver) continue
                val toks = m.groupValues[2].split(Regex("""[\s,|]+"""))
                    .mapNotNull { ballToken(it) }
                if (toks.isNotEmpty()) { out.thisOver = toks.takeLast(12); break }
            }
        }

        // --- v3.4 extra formats (summary page / split cells / JSON) ---
        // Bowler figures "Name 2.3-0-18-1" anywhere.
        if (out.bowlerName.isEmpty() || out.bowlerBalls < 0) {
            Regex("""([A-Za-z][A-Za-z .'-]{2,30}?)\s*\*?\s+(\d{1,2}(?:\.\d)?)-\d+-(\d{1,3})-(\d{1,2})\b""")
                .find(joined)?.let { m ->
                    val nm = m.groupValues[1].trim()
                    // v5.1: "vs Team ..." wali team-score line bowler nahi hai
                    if (!nm.contains("over", true) && !nm.contains("won", true) &&
                        !nm.contains(" vs ", true) && !nm.startsWith("vs ", true) &&
                        (out.bowlerName.isEmpty() ||
                            nm.equals(out.bowlerName, true))) {
                        out.bowlerName = nm
                        out.bowlerBalls = oversToBalls(m.groupValues[2])
                        out.bowlerRuns = m.groupValues[3].toInt()
                        out.bowlerWickets = m.groupValues[4].toInt()
                    }
                }
        }
        // Batters "Name 23 (15)" / "Name* 23(15)" anywhere (not just table),
        // excluding team names and header words.
        if (out.batter1Name.isEmpty() || out.batter2Name.isEmpty()) {
            val found = mutableListOf<Triple<String, Int, Int>>()
            var starIdx = -1
            for (m in Regex("""(?m)^([A-Za-z][A-Za-z .'-]{2,30}?)(\*)?\s+(\d{1,3})\*?\s*\(\s*(\d{1,3})\s*\)""")
                .findAll(joined)) {
                val nm = m.groupValues[1].trim()
                val low = nm.lowercase()
                if (low in setOf("extras", "total", "target", "overs", "score") ||
                    nm.contains(" vs ", true) || nm.startsWith("vs ", true) ||
                    nm.equals(teamA, true) || nm.equals(teamB, true)) continue
                if (found.any { it.first.equals(nm, true) }) continue
                if (m.groupValues[2] == "*") starIdx = found.size
                found.add(Triple(nm, m.groupValues[3].toInt(), m.groupValues[4].toInt()))
                if (found.size >= 4) break
            }
            // v6.55: sirf khaali jagah bharo, table wala batter
            // dusre route se badlo mat.
            for (cand in found) {
                when {
                    out.batter1Name.isEmpty() &&
                        !cand.first.equals(out.batter2Name, true) -> {
                        out.batter1Name = cand.first
                        out.batter1Runs = cand.second
                        out.batter1Balls = cand.third
                    }
                    out.batter2Name.isEmpty() &&
                        !cand.first.equals(out.batter1Name, true) -> {
                        out.batter2Name = cand.first
                        out.batter2Runs = cand.second
                        out.batter2Balls = cand.third
                    }
                }
            }
            if (starIdx >= 0 && !out.strikerKnown) {
                out.strikerIsBatter1 =
                    found[starIdx].first == out.batter1Name
                out.strikerKnown = true
            }
        }
        // Split-cell table: name line, then numeric lines R B 4s 6s SR
        // (innerText puts every cell on its own line).
        if (out.batter1Name.isEmpty() || out.batter2Name.isEmpty()) {
            val found = mutableListOf<Triple<String, Int, Int>>()
            var i = 0
            while (i < lines.size - 2 && found.size < 4) {
                val name = lines[i].trimEnd('*').trim()
                // v4.6: dismissal line ("c X b Y" / "not out") naam aur
                // numbers ke beech aati hai — ek line skip karke bhi dekho.
                fun numAt(idx: Int): Int? =
                    lines.getOrNull(idx)?.trim()?.trimEnd('*')?.toIntOrNull()
                val skip = if (numAt(i + 1) == null &&
                    numAt(i + 2) != null) 1 else 0
                // v6.61: striker ke runs par "*" chipka hota hai
                // ("23*") — pehle row hi chhoot jati thi.
                val r = numAt(i + 1 + skip)
                val b = numAt(i + 2 + skip)
                val nameOk = name.length in 3..32 &&
                    name.any { it.isLetter() } && name.none { it.isDigit() } &&
                    !name.contains("Batter", true) && !name.contains("Bowler", true) &&
                    !name.equals(teamA, true) && !name.equals(teamB, true) &&
                    name.lowercase() !in setOf("extras", "total", "yet to bat",
                        "fall of wickets", "partnership", "this over", "recent balls")
                // v6.60: summary par sirf R B SR hota hai (4s/6s nahi) —
                // teesri line SR decimal ya agla naam/header ho tab bhi
                // row asal hai. Pehle int na milne par dono batsman
                // '-' reh jate the (Askar screenshot 3/0 0.3).
                val third = lines.getOrNull(i + 3 + skip)
                val thirdOk = third == null || third.toIntOrNull() != null ||
                    third.toDoubleOrNull() != null ||
                    (third.any { it.isLetter() } && third.none { it.isDigit() })
                if (nameOk && r != null && b != null && r in 0..300 && b in 0..300 &&
                    thirdOk) {
                    found.add(Triple(name, r, b)); i += 3 + skip
                } else i++
            }
            for (cand in found) {
                when {
                    out.batter1Name.isEmpty() &&
                        !cand.first.equals(out.batter2Name, true) -> {
                        out.batter1Name = cand.first
                        out.batter1Runs = cand.second
                        out.batter1Balls = cand.third
                    }
                    out.batter2Name.isEmpty() &&
                        !cand.first.equals(out.batter1Name, true) -> {
                        out.batter2Name = cand.first
                        out.batter2Runs = cand.second
                        out.batter2Balls = cand.third
                    }
                }
            }
        }
        // JSON (__NEXT_DATA__): striker/non-striker/bowler objects.
        // v10.0: batter object ke andar nested player object ho
        // sakta hai — poora object brace mila kar padho, pehle
        // } par rukne se naam/figures chhoot jate the.
        fun jsonObj(key: String): String {
            val jt = joined.replace("\\\"", "\"")
            val m = Regex("\"$key\"\\s*:\\s*\\{").find(jt) ?: return ""
            var depth = 0; var j = m.range.last
            while (j < jt.length) {
                when (jt[j]) {
                    '{' -> depth++
                    '}' -> { depth--
                        if (depth == 0) return jt.substring(m.range.last, j + 1) }
                }
                j++
            }
            return ""
        }
        fun jsonName(key: String): String {
            val obj = jsonObj(key); if (obj.isBlank()) return ""
            return Regex(""""(?:player_name|full_name|playerName|fullName|name)"\s*:\s*"([^"]{2,40})"""")
                .find(obj)?.groupValues?.get(1)?.trim() ?: ""
        }
        fun jsonNum(key: String, field: String): Int {
            val obj = jsonObj(key); if (obj.isBlank()) return -1
            return Regex(""""$field"\s*:\s*"?(\d{1,3})"""")
                .find(obj)?.groupValues?.get(1)?.toIntOrNull() ?: -1
        }
        // v6.55: ek batter table se mila ho to dusra JSON se bharo;
        // pehle batter1 hote hi ye route band ho jata tha aur
        // dusra batsman '-' reh jata tha (Askar screenshot).
        if (out.batter1Name.isEmpty() || out.batter2Name.isEmpty()) {
            // v6.60: key/field ke aur roop — current_batter,
            // batter1, playerName, batting_runs, balls_faced.
            fun jName(vararg keys: String): String {
                for (k in keys) {
                    val v = jsonName(k); if (v.isNotBlank()) return v
                    Regex("\"$k\"\\s*:\\s*\\{[^}]*?\"(?:playerName|fullName)\"\\s*:\\s*\"([^\"]{2,40})\"")
                        .find(joined)?.groupValues?.get(1)?.trim()
                        ?.takeIf { it.isNotBlank() }?.let { return it }
                }
                return ""
            }
            fun jNum(keys: List<String>, fields: List<String>): Int {
                for (k in keys) for (f in fields) {
                    val v = jsonNum(k, f); if (v >= 0) return v
                }
                return -1
            }
            val sKeys = listOf("striker", "current_batter", "currentBatter",
                "batter1", "batsman1", "batter_1", "striker_batter",
                "strikerBatter", "batting_player")
            val nKeys = listOf("non_striker", "nonStriker", "batter2",
                "batsman2", "batter_2", "non_striker_batter",
                "nonStrikerBatter")
            val rFields = listOf("runs", "batting_runs", "runs_scored", "score")
            val bFields = listOf("balls", "balls_faced", "ball_faced")
            val sn = jName(*sKeys.toTypedArray())
            val nn0 = jName(*nKeys.toTypedArray())
            if (sn.isNotBlank() && out.batter1Name.isEmpty()) {
                out.batter1Name = sn
                out.batter1Runs = jNum(sKeys, rFields)
                out.batter1Balls = jNum(sKeys, bFields)
                out.strikerIsBatter1 = true
                out.strikerKnown = true
            }
            if (nn0.isNotBlank() && out.batter2Name.isEmpty() &&
                !nn0.equals(out.batter1Name, true)) {
                out.batter2Name = nn0
                out.batter2Runs = jNum(nKeys, rFields)
                out.batter2Balls = jNum(nKeys, bFields)
            }
            if (sn.isNotBlank() && out.batter2Name.isEmpty() &&
                !sn.equals(out.batter1Name, true)) {
                out.batter2Name = sn
                out.batter2Runs = jNum(sKeys, rFields)
                out.batter2Balls = jNum(sKeys, bFields)
            }
        }
        // --- v4.7: bowler + this over ke baaki routes ---
        // Split-cell bowling table: naam line, phir O M R W ECON alag-alag
        // line me (innerText har cell ko alag line deta hai). Yahi sabse
        // aam wajah thi ki summary page par bowler khali rehta tha.
        run {
            var sec = ""
            var i = 0
            while (i < lines.size) {
                val low = lines[i].lowercase()
                when {
                    low == "bowlers" || low.startsWith("bowlers ") ||
                        low == "bowling" || low.startsWith("bowling ") ||
                        Regex("""^bowler\s+o\b""").containsMatchIn(low) -> sec = "bowl"
                    low == "batters" || low.startsWith("batters ") ||
                        low == "batting" || low.startsWith("batting ") ||
                        low.startsWith("yet to bat") || low.startsWith("fall of") ->
                        if (sec == "bowl") sec = ""
                }
                if (sec == "bowl" && i + 5 < lines.size) {
                    val name = lines[i].trimEnd('*').trim()
                    val o = lines[i + 1].toDoubleOrNull()
                    val mdn = lines[i + 2].toIntOrNull()
                    val r = lines[i + 3].toIntOrNull()
                    val w = lines[i + 4].toIntOrNull()
                    val econ = lines[i + 5].toDoubleOrNull()
                    // v6.56: ECON na ho / dots column ho tab bhi row
                    // milegi — pehle econ na milne par poori row
                    // chhoot jati thi aur figures "-" reh jate the.
                    val econOk = econ != null ||
                        lines[i + 5].toIntOrNull() != null ||
                        lines[i + 5].any { it.isLetter() }
                    val nameOk = name.length in 2..40 && name.any { it.isLetter() } &&
                        name.none { it.isDigit() } &&
                        !name.contains("Bowler", true) &&
                        !name.equals("This Over", true) &&
                        !name.equals("Recent Balls", true) &&
                        !name.equals(teamA, true) && !name.equals(teamB, true)
                    if (nameOk && o != null && mdn != null && r != null &&
                        w != null && econOk && w in 0..10 && r in 0..400 &&
                        o <= 50.0) {
                        bowlRows.add(BowlRow(name, oversToBalls(lines[i + 1]),
                            r, w, lines[i].trim().endsWith("*"), mdn))
                        i += 6; continue
                    }
                }
                i++
            }
        }
        // v6.56 split-cell bina maidens: naam / O / R / W / ECON
        run {
            var sec = ""
            var i = 0
            while (i + 4 < lines.size) {
                val low = lines[i].lowercase()
                when {
                    low == "bowlers" || low.startsWith("bowlers ") ||
                        low == "bowling" || low.startsWith("bowling ") ||
                        Regex("""^bowler\s+o\b""").containsMatchIn(low) -> sec = "bowl"
                    low == "batters" || low.startsWith("batting") ||
                        low.startsWith("yet to bat") ->
                        if (sec == "bowl") sec = ""
                }
                if (sec == "bowl") {
                    val name = lines[i].trimEnd('*').trim()
                    val o = lines[i + 1].toDoubleOrNull()
                    val r = lines[i + 2].toIntOrNull()
                    val w = lines[i + 3].toIntOrNull()
                    val econ = lines[i + 4].toDoubleOrNull()
                    val nameOk = name.length in 2..40 &&
                        name.any { it.isLetter() } && name.none { it.isDigit() } &&
                        !name.contains("Bowler", true) &&
                        !name.equals(teamA, true) && !name.equals(teamB, true)
                    // 5-number wali asal row (O M R W ECON) upar wale
                    // route se aa chuki hogi; yahan sirf tab lo jab
                    // chauthi line econ jaisi decimal ho.
                    if (nameOk && o != null && o <= 50.0 && r != null &&
                        w != null && w in 0..10 && r in 0..400 &&
                        econ != null && lines[i + 4].contains('.') &&
                        bowlRows.none { it.name.equals(name, true) }) {
                        bowlRows.add(BowlRow(name, oversToBalls(lines[i + 1]),
                            r, w, lines[i].trim().endsWith("*")))
                        i += 5; continue
                    }
                }
                i++
            }
        }
        // Commentary ball-by-ball: "1.4 Bowler to Batter, FOUR" ya split
        // lines "1.4" / "Bowler to Batter" / "1 run". Isi se this over ki
        // har gend aur current bowler ka naam milta hai.
        data class CommBall(val over: Int, val ball: Int, val code: String,
                            val bowler: String, val batter: String = "")
        val commBalls = mutableListOf<CommBall>()
        fun outcomeOf(txt: String): String? {
            val t = txt.lowercase()
            return when {
                Regex("""\b(wicket|out|bowled|caught|lbw|stumped|run out)\b""")
                    .containsMatchIn(t) -> "W"
                t.contains("wide") -> "WD"
                t.contains("no ball") || t.contains("noball") -> "NB"
                t.contains("four") || Regex("""\b4 runs?\b""").containsMatchIn(t) -> "4"
                t.contains("six") || Regex("""\b6 runs?\b""").containsMatchIn(t) -> "6"
                Regex("""\b([123]) runs?\b""").find(t) != null ->
                    Regex("""\b([123]) runs?\b""").find(t)!!.groupValues[1]
                t.contains("no run") || t.contains("dot") ||
                    Regex("""\b0 runs?\b""").containsMatchIn(t) -> "0"
                else -> null
            }
        }
        for (i in lines.indices) {
            val m = Regex("""^(\d{1,3})\.(\d)\b[\s:.-]*(.*)$""").find(lines[i])
                ?: continue
            val ov = m.groupValues[1].toInt(); val bl = m.groupValues[2].toInt()
            if (bl !in 1..6) continue
            val rest = m.groupValues[3]
            val ctx = (rest + " " + (lines.getOrNull(i + 1) ?: "") + " " +
                (lines.getOrNull(i + 2) ?: ""))
            val code = outcomeOf(rest) ?: outcomeOf(ctx) ?: ballToken(rest.trim()) ?: continue
            val bm = Regex("""([A-Za-z][A-Za-z .'-]{2,30}?)\s+to\s+([A-Za-z][A-Za-z .'-]{1,30}?)(?:,|$)""")
                .find(ctx)
            val bowler = bm?.groupValues?.get(1)?.trim() ?: ""
            val commBatter = bm?.groupValues?.get(2)?.trim() ?: ""
            commBalls.add(CommBall(ov, bl, code, bowler, commBatter))
        }
        // v10.0: commentary JSON objects (over/ball/runs/bowler/
        // batter naam wale) — text na mile to yahi se this-over
        // aur batsman/bowler naam aayenge.
        run {
            val jt = joined.replace("\\\"", "\"")
            for (om in Regex("""\{[^{}]{10,700}\}""").findAll(jt)) {
                val o = om.value
                fun num(vararg keys: String): Int? {
                    for (k in keys) Regex(
                        """"$k"\s*:\s*"?(\d{1,3})"""",
                        RegexOption.IGNORE_CASE).find(o)
                        ?.groupValues?.get(1)?.toIntOrNull()
                        ?.let { return it }
                    return null
                }
                fun str(vararg keys: String): String {
                    for (k in keys) Regex(
                        """"$k"\s*:\s*"([^"]{2,40})"""",
                        RegexOption.IGNORE_CASE).find(o)
                        ?.groupValues?.get(1)?.trim()
                        ?.takeIf { it.isNotBlank() }?.let { return it }
                    return ""
                }
                val ov = num("over_number", "overNumber", "over_no") ?: continue
                val bl = num("ball_number", "ballNumber", "ball_no",
                    "ball_in_over") ?: continue
                if (ov !in 0..50 || bl !in 1..6) continue
                val bowler = str("bowler_name", "bowlerName")
                val batter = str("batter_name", "batterName",
                    "striker_name", "batsman_name")
                val low = o.lowercase()
                val code = when {
                    low.contains("\"is_wicket\":true") ||
                        low.contains("\"wicket\":true") ||
                        num("wickets", "wicket") == 1 -> "W"
                    low.contains("wide") -> "WD"
                    low.contains("no_ball") || low.contains("noball") ||
                        low.contains("no ball") -> "NB"
                    else -> (num("runs_scored", "runs", "run") ?: continue)
                        .takeIf { it in 0..6 }?.toString() ?: continue
                }
                if (bowler.isBlank() && batter.isBlank() &&
                    code != "W" && code != "WD" && code != "NB") continue
                commBalls.add(CommBall(ov, bl, code, bowler, batter))
            }
        }
        if (out.thisOver.isEmpty() && commBalls.isNotEmpty()) {
            // v5.2: 8.0 over pura — us over ki gendein 7.1..7.6 likhi
            // hoti hain; pehle 8.x dhoondhne se gole khali reh jate the.
            val curOver = when {
                out.legalBalls > 0 && out.legalBalls % 6 == 0 ->
                    out.legalBalls / 6 - 1
                out.legalBalls > 0 -> out.legalBalls / 6
                else -> commBalls.maxOf { it.over }
            }
            val inOver = commBalls.filter { it.over == curOver }
                .groupBy { it.ball }.mapValues { it.value.last() }
                .toSortedMap().values.toList()
            if (inOver.isNotEmpty()) out.thisOver = inOver.map { it.code }
        }
        val commBowler = commBalls.maxWithOrNull(
            compareBy<CommBall> { it.over }.thenBy { it.ball })?.bowler ?: ""
        // v6.60: table se naam na aaye to commentary ke asal
        // batsman naam bharo — sirf current over ke, taaki dusri
        // pari ke naam na ghusein. Figures andaze se nahi.
        if ((out.batter1Name.isEmpty() || out.batter2Name.isEmpty()) &&
            commBalls.isNotEmpty() && out.legalBalls > 0) {
            val curOv = if (out.legalBalls % 6 == 0)
                out.legalBalls / 6 - 1 else out.legalBalls / 6
            val names = commBalls.filter { it.over == curOv }
                .sortedWith(compareBy<CommBall> { it.ball })
                .map { it.batter }.filter { it.isNotBlank() }
            val latest = names.lastOrNull() ?: ""
            // W wali gend par out hua batter pair me nahi aayega.
            val outNames = commBalls.filter {
                it.over == curOv && it.code == "W" }
                .map { it.batter.lowercase() }
            val other = names.lastOrNull {
                !it.equals(latest, true) &&
                    it.lowercase() !in outNames } ?: ""
            if (latest.isNotBlank()) {
                when {
                    out.batter1Name.isEmpty() &&
                        !latest.equals(out.batter2Name, true) -> {
                        out.batter1Name = latest
                        out.strikerIsBatter1 = true
                        out.strikerKnown = true
                    }
                    out.batter2Name.isEmpty() &&
                        !latest.equals(out.batter1Name, true) ->
                        out.batter2Name = latest
                }
                if (other.isNotBlank() && out.batter2Name.isEmpty() &&
                    !other.equals(out.batter1Name, true))
                    out.batter2Name = other
            }
        }
        // Bowling rows se current bowler chuno: * wala, warna commentary
        // wala naam, warna jiske overs ka hissa current over ki gendo se
        // mile, warna aakhiri row. v5.2: naam pehle kisi route se mil
        // gaya ho par figures "-" hon (Askar screenshot) to matching
        // row se figures bharo; * / commentary row purane naam par
        // bhi tarjeeh payegi.
        if (bowlRows.isNotEmpty()) {
            val rows = bowlRows.groupBy { it.name.lowercase() }
                .values.map { it.last() }
            fun nameMatch(a: String, b: String) = a.isNotBlank() && b.isNotBlank() &&
                (a.equals(b, true) || a.contains(b, true) || b.contains(a, true))
            val trusted = rows.firstOrNull { it.starred }
                ?: rows.firstOrNull { nameMatch(it.name, commBowler) }
            val pick = trusted
                ?: rows.firstOrNull { nameMatch(it.name, out.bowlerName) }
                ?: if (out.bowlerName.isEmpty()) {
                    rows.lastOrNull { out.legalBalls > 0 &&
                        out.legalBalls % 6 != 0 && it.balls % 6 == out.legalBalls % 6 }
                        ?: rows.last()
                } else null
            if (pick != null && (trusted != null || out.bowlerName.isEmpty() ||
                    nameMatch(pick.name, out.bowlerName))) {
                out.bowlerName = pick.name
                if (out.bowlerBalls < 0 || trusted != null) out.bowlerBalls = pick.balls
                if (out.bowlerRuns < 0 || trusted != null) out.bowlerRuns = pick.runs
                if (out.bowlerWickets < 0 || trusted != null) out.bowlerWickets = pick.wickets
            }
        }
        if (out.bowlerName.isEmpty() && commBowler.isNotBlank()) {
            out.bowlerName = commBowler
        }
        // Text variants: "Bowler: Name" / "Name 1/15 (1.4)" figures.
        if (out.bowlerName.isEmpty()) {
            Regex("""(?im)^\s*(?:current\s+)?bowl(?:er|ing)\s*[:\-]\s*([A-Za-z][A-Za-z .'-]{2,40})$""")
                .find(joined)?.let { out.bowlerName = it.groupValues[1].trim() }
        }
        if (out.bowlerName.isEmpty() || out.bowlerRuns < 0 ||
            out.bowlerBalls < 0) {
            Regex("""([A-Za-z][A-Za-z .'-]{2,30}?)\s+(\d{1,2})/(\d{1,3})\s*\(\s*(\d{1,3}(?:\.\d)?)\s*(?:ov)?\s*\)""")
                .findAll(joined).firstOrNull { m ->
                    val nm = m.groupValues[1].trim()
                    // v5.1: "vs SNEHRAJ FI... 69/3 (5.5)" team score hai,
                    // bowler figures nahi — Askar ke screenshot wali galti
                    !nm.equals(teamA, true) && !nm.equals(teamB, true) &&
                        !nm.contains("over", true) &&
                        !nm.contains(" vs ", true) && !nm.startsWith("vs ", true) &&
                        !(m.groupValues[3].toInt() == out.runs &&
                            m.groupValues[2].toInt() == out.wickets) &&
                        (out.bowlerName.isEmpty() ||
                            m.groupValues[1].trim().equals(out.bowlerName, true))
                }?.let { m ->
                    out.bowlerName = m.groupValues[1].trim()
                    out.bowlerWickets = m.groupValues[2].toInt()
                    out.bowlerRuns = m.groupValues[3].toInt()
                    out.bowlerBalls = oversToBalls(m.groupValues[4])
                }
        }
        // JSON bowler object (nested player object bhi) + naam wale keys.
        // v6.55: naam mil gaya par figures '-' hon tab bhi chalao.
        if (out.bowlerName.isEmpty() || out.bowlerBalls < 0 ||
            out.bowlerRuns < 0) {
            val jt = joined.replace("\\\"", "\"")
            fun objFor(key: String): String {
                val m = Regex("\"$key\"\\s*:\\s*\\{").find(jt) ?: return ""
                var depth = 0; var j = m.range.last
                while (j < jt.length) {
                    when (jt[j]) {
                        '{' -> depth++
                        '}' -> { depth--; if (depth == 0) return jt.substring(m.range.last, j + 1) }
                    }
                    j++
                }
                return ""
            }
            for (key in listOf("current_bowler", "currentBowler", "bowler",
                               "bowling", "current_bowling")) {
                val obj = objFor(key)
                if (obj.isBlank()) continue
                val nm = Regex("\"(?:player_name|full_name|name)\"\\s*:\\s*\"([^\"]{2,40})\"")
                    .find(obj)?.groupValues?.get(1)?.trim() ?: ""
                if (nm.isBlank()) continue
                if (out.bowlerName.isNotBlank() &&
                    !nm.equals(out.bowlerName, true)) continue
                fun num(vararg fields: String): Int {
                    for (f in fields) {
                        Regex("\"$f\"\\s*:\\s*\"?(\\d{1,3})")
                            .find(obj)?.groupValues?.get(1)?.toIntOrNull()
                            ?.let { return it }
                    }
                    return -1
                }
                out.bowlerName = nm
                // v6.56: JSON me figure na mile to purana asal
                // figure "-" se overwrite nahi hoga.
                val jr = num("runs_conceded", "bowling_runs", "total_runs", "runs")
                val jw = num("wickets_taken", "bowling_wickets", "total_wickets", "wickets")
                if (jr >= 0) out.bowlerRuns = jr
                if (jw >= 0) out.bowlerWickets = jw
                val ovTxt = Regex("\"(?:overs_bowled|bowling_overs|overs|over)\"\\s*:\\s*\"?(\\d{1,3}(?:\\.\\d)?)")
                    .find(obj)?.groupValues?.get(1)
                if (ovTxt != null) out.bowlerBalls = oversToBalls(ovTxt)
                break
            }
            if (out.bowlerName.isEmpty()) {
                Regex("\"(?:current_?bowler_?name|bowler_?name|bowler)\"\\s*:\\s*\"([A-Za-z][^\"]{1,40})\"")
                    .find(jt)?.let { out.bowlerName = it.groupValues[1].trim() }
            }
        }
        // JSON this-over arrays: strings ya objects.
        if (out.thisOver.isEmpty()) {
            val jt = joined.replace("\\\"", "\"")
            val arrM = Regex(
                "\"(?:this_?over|current_?over_?balls|recent_?balls|over_?balls|last_?over_?balls)\"\\s*:\\s*\\[([^\\]]{0,600})\\]",
                RegexOption.IGNORE_CASE).find(jt)
            if (arrM != null) {
                val body = arrM.groupValues[1]
                val toks = mutableListOf<String>()
                if (body.contains("{")) {
                    for (obj in Regex("\\{[^}]*\\}").findAll(body)) {
                        val o = obj.value.lowercase()
                        toks.add(when {
                            o.contains("\"wicket\":true") || o.contains("\"is_wicket\":true") ||
                                Regex("\"wickets?\"\\s*:\\s*1").containsMatchIn(o) -> "W"
                            o.contains("wide") -> "WD"
                            o.contains("no_ball") || o.contains("noball") -> "NB"
                            else -> Regex("\"(?:runs?|run_scored|score)\"\\s*:\\s*\"?(\\d)")
                                .find(o)?.groupValues?.get(1) ?: "0"
                        })
                    }
                } else {
                    toks += body.split(',').mapNotNull {
                        ballToken(it.trim().trim('"'))
                    }
                }
                if (toks.isNotEmpty()) out.thisOver = toks.takeLast(12)
            }
        }
        // ---- v6.30: FULL SCORECARD LIST (Askar) ----
        // Sab batsman (out wale dismissal ke saath) + sab bowler.
        // Routes: (1) one-line table segments, (2) split-cell table
        // (naam / dismissal / R / B / 4s / 6s / SR alag line),
        // (3) JSON objects. Current pair/bowler wala list chuna
        // jata hai taaki dusri innings ki list na aa jaye.
        run {
            val splitBat = mutableListOf<ScorecardBatter>()
            var i = 0
            while (i < lines.size - 5) {
                val name = lines[i].trimEnd('*').trim()
                val nameOk = name.length in 2..40 && name.any { it.isLetter() } &&
                    name.none { it.isDigit() } &&
                    !name.contains("Batter", true) && !name.contains("Bowler", true) &&
                    !name.equals(teamA, true) && !name.equals(teamB, true) &&
                    name.lowercase() !in setOf("extras", "total", "yet to bat",
                        "fall of wickets", "partnership", "this over",
                        "recent balls", "batting", "bowling", "batters", "bowlers")
                if (!nameOk) { i++; continue }
                val dis = lines[i + 1].trim()
                val hasDis = dismissalRe.matches(dis)
                val base = if (hasDis) i + 2 else i + 1
                val nums = (0..4).map { lines.getOrNull(base + it)?.trim() ?: "" }
                val numsOk = nums[0].toIntOrNull() != null &&
                    nums[1].toIntOrNull() != null &&
                    nums[2].toIntOrNull() != null &&
                    nums[3].toIntOrNull() != null &&
                    (nums[4].toDoubleOrNull() != null || nums[4] == "-")
                if (numsOk && (nums[0].toInt() in 0..400) &&
                    (nums[1].toInt() in 0..400)) {
                    splitBat.add(ScorecardBatter(name,
                        if (hasDis) {
                            if (dis.equals("not out", true)) "not out" else dis
                        } else "",
                        nums[0], nums[1], nums[2], nums[3]))
                    i = base + 5
                } else i++
            }
            // JSON objects: naam + runs + balls + (fours/dismissal)
            val jsonBat = mutableListOf<ScorecardBatter>()
            val jsonBowl = mutableListOf<ScorecardBowler>()
            val jt2 = joined.replace("\\\"", "\"")
            for (om in Regex("""\{[^{}]{10,600}\}""").findAll(jt2)) {
                val o = om.value
                fun str(vararg keys: String): String {
                    for (k in keys) Regex(
                        """"$k"\s*:\s*"([^"]{1,60})"""",
                        RegexOption.IGNORE_CASE).find(o)
                        ?.groupValues?.get(1)?.trim()
                        ?.takeIf { it.isNotBlank() }?.let { return it }
                    return ""
                }
                fun num(vararg keys: String): String {
                    for (k in keys) Regex(
                        """"$k"\s*:\s*"?(\d{1,3}(?:\.\d)?)"?""",
                        RegexOption.IGNORE_CASE).find(o)
                        ?.groupValues?.get(1)?.let { return it }
                    return ""
                }
                val nm = str("player_name", "full_name", "name")
                if (nm.length !in 2..40 || nm.any { it.isDigit() }) continue
                val dis = str("dismissal", "how_out", "howOut", "out_by",
                    "dismissal_type", "wicket_type")
                val fours = num("fours", "total_fours", "four")
                val sixes = num("sixes", "total_sixes", "six")
                val bRuns = num("batting_runs", "runs_scored", "runs")
                val bBalls = num("balls_faced", "balls")
                if (bRuns.isNotBlank() && bBalls.isNotBlank() &&
                    (fours.isNotBlank() || dis.isNotBlank())) {
                    jsonBat.add(ScorecardBatter(nm,
                        if (dis.equals("not out", true)) "not out" else dis,
                        bRuns, bBalls, fours, sixes))
                    continue
                }
                val ov = num("overs_bowled", "bowling_overs", "overs")
                val wk = num("wickets_taken", "bowling_wickets", "wickets")
                val mdn = num("maidens", "maiden_overs", "maiden")
                val rCon = num("runs_conceded", "bowling_runs",
                    "runs_given", "runs")
                if (ov.isNotBlank() && wk.isNotBlank() &&
                    (mdn.isNotBlank() || rCon.isNotBlank())) {
                    jsonBowl.add(ScorecardBowler(nm, ov, mdn, rCon, wk))
                }
            }
            fun dedupeBat(list: List<ScorecardBatter>): List<ScorecardBatter> {
                val seen = LinkedHashMap<String, ScorecardBatter>()
                for (r in list) {
                    val k = r.name.lowercase()
                    val old = seen[k]
                    if (old == null) seen[k] = r
                    else {
                        if (old.status.isBlank() && r.status.isNotBlank())
                            old.status = r.status
                        if ((r.runs.toIntOrNull() ?: 0) >=
                            (old.runs.toIntOrNull() ?: 0)) {
                            old.runs = r.runs; old.balls = r.balls
                            if (r.fours.isNotBlank()) old.fours = r.fours
                            if (r.sixes.isNotBlank()) old.sixes = r.sixes
                        }
                    }
                }
                return seen.values.toList()
            }
            val curPair = listOf(out.batter1Name, out.batter2Name)
                .filter { it.isNotBlank() }
            fun batScore(list: List<ScorecardBatter>): Int {
                if (list.isEmpty() || list.size > 11) return -1
                var sc = list.size
                for (n in curPair) if (list.any {
                        it.name.equals(n, true) }) sc += 20
                sc += list.count { it.status.isNotBlank() }
                return sc
            }
            val batCandidates = (batSegments.map { dedupeBat(it) } +
                listOf(dedupeBat(splitBat), dedupeBat(jsonBat)))
                .filter { it.isNotEmpty() }
            var bestBat = batCandidates.maxByOrNull { batScore(it) }
                ?: emptyList()
            // Dono innings mil gayi hon to current innings ke aakhiri
            // (wickets + 2) batsman hi asal list hai.
            // v6.53: khali status/runs wale naam (current pair
            // chhod kar) Yet To Bat hain — list se alag rakho,
            // feko mat.
            run {
                val yetRows = bestBat.filter {
                    it.status.isBlank() && it.runs.isBlank() &&
                        curPair.none { n -> n.equals(it.name, true) }
                }
                if (yetRows.isNotEmpty()) {
                    if (out.yetToBat.isEmpty())
                        out.yetToBat = yetRows.map { it.name }
                    bestBat = bestBat - yetRows.toSet()
                }
            }
            if (out.wickets >= 0 && bestBat.size > out.wickets + 2)
                bestBat = bestBat.takeLast(out.wickets + 2)
            // Current pair ki halat "Not out" (dismissal na mila ho to)
            for (r in bestBat) {
                if (r.status.isBlank() && curPair.any {
                        it.equals(r.name, true) }) r.status = "not out"
            }
            if (bestBat.isNotEmpty()) out.scorecardBatters = bestBat
            // v6.30: scorecard page se pair bhi sahi — not out wale
            // do batsman hi current pair hain (split-cell page par
            // purana fallback galat pair utha sakta tha).
            val notOuts = bestBat.filter {
                it.status.contains("not out", true) }
            if (notOuts.size >= 2) {
                val pairRows = notOuts.takeLast(2)
                val strikerName = if (out.strikerIsBatter1)
                    out.batter1Name else out.batter2Name
                out.batter1Name = pairRows[0].name
                out.batter1Runs = pairRows[0].runs.toIntOrNull() ?: -1
                out.batter1Balls = pairRows[0].balls.toIntOrNull() ?: -1
                out.batter2Name = pairRows[1].name
                out.batter2Runs = pairRows[1].runs.toIntOrNull() ?: -1
                out.batter2Balls = pairRows[1].balls.toIntOrNull() ?: -1
                out.strikerIsBatter1 =
                    !strikerName.equals(pairRows[1].name, true)
            } else if (bestBat.isNotEmpty() &&
                (out.batter1Name.isEmpty() || out.batter2Name.isEmpty())) {
                // v6.60: status na mile tab bhi list ke aakhiri
                // do hi current pair hain (wickets+2 tak ki list).
                val rows = bestBat.takeLast(2)
                if (out.batter1Name.isEmpty()) {
                    out.batter1Name = rows[0].name
                    out.batter1Runs = rows[0].runs.toIntOrNull() ?: -1
                    out.batter1Balls = rows[0].balls.toIntOrNull() ?: -1
                }
                if (rows.size > 1 && out.batter2Name.isEmpty() &&
                    !rows[1].name.equals(out.batter1Name, true)) {
                    out.batter2Name = rows[1].name
                    out.batter2Runs = rows[1].runs.toIntOrNull() ?: -1
                    out.batter2Balls = rows[1].balls.toIntOrNull() ?: -1
                }
            }

            val textBowl = bowlRows.groupBy { it.name.lowercase() }
                .values.map { it.last() }
                .map { r -> ScorecardBowler(r.name,
                    if (r.balls >= 0) "${r.balls / 6}.${r.balls % 6}" else "",
                    if (r.maidens >= 0) r.maidens.toString() else "",
                    r.runs.toString(), r.wickets.toString()) }
            val jsonBowlDedup = run {
                val seen = LinkedHashMap<String, ScorecardBowler>()
                for (r in jsonBowl) seen[r.name.lowercase()] = r
                seen.values.toList()
            }
            fun bowlScore(list: List<ScorecardBowler>): Int {
                if (list.isEmpty() || list.size > 11) return -1
                var sc = list.size
                if (out.bowlerName.isNotBlank() && list.any {
                        it.name.equals(out.bowlerName, true) }) sc += 20
                return sc
            }
            val bestBowl = listOf(textBowl, jsonBowlDedup)
                .filter { it.isNotEmpty() }
                .maxByOrNull { bowlScore(it) } ?: emptyList()
            if (bestBowl.isNotEmpty()) out.scorecardBowlers = bestBowl
        }
        // This over inline: "This Over: 1 4 W 0" on one line.
        if (out.thisOver.isEmpty()) {
            Regex("""(?i)this over\s*[:\-]?\s*([0-9Ww.,| ]{1,30})""").find(joined)?.let { m ->
                out.thisOver = m.groupValues[1].split(Regex("""[\s,|]+"""))
                    .mapNotNull { ballToken(it) }
                    .takeLast(12)
            }
        }
        // v6.41 (Askar screenshot): bowler ke peeche 25.0 aa raha tha —
        // match ke kul overs bowler ke overs ban gaye the. Bowler ki
        // gendein innings ki kul gendon se zyada ho hi nahi sakti;
        // aisa mile to scorecard ki sahi row lo, warna "-" rakho.
        if (out.legalBalls > 0 && out.bowlerBalls > out.legalBalls) {
            val row = out.scorecardBowlers.firstOrNull {
                it.name.equals(out.bowlerName, true) }
            val rowBalls = row?.overs?.takeIf { it.isNotBlank() }
                ?.let { oversToBalls(it) } ?: -1
            out.bowlerBalls = if (rowBalls in 0..out.legalBalls) rowBalls else -1
        }
        // ---- v6.53 (Askar): Yet To Bat detail ----
        // Page par "Yet To Bat" ke neeche naam comma se ya alag
        // line me aate hain. Asal naam hi lo, andaza nahi.
        if (out.yetToBat.isEmpty()) {
            val yet = mutableListOf<String>()
            var inYet = false
            for (line in lines) {
                val low = line.lowercase()
                if (low.startsWith("yet to bat")) {
                    inYet = true
                    val rest = line.substringAfter(":", "")
                        .ifBlank { line.removePrefix("Yet To Bat")
                            .removePrefix("yet to bat") }
                    rest.split(',', '•', '|').map { it.trim() }
                        .filter { it.length in 2..40 &&
                            it.any { ch -> ch.isLetter() } &&
                            it.none { ch -> ch.isDigit() } }
                        .forEach { yet.add(it) }
                    continue
                }
                if (!inYet) continue
                if (low.startsWith("fall of") || low.startsWith("extras") ||
                    low.startsWith("bowling") || low.startsWith("bowlers") ||
                    low.startsWith("batting") || low.startsWith("batters") ||
                    low.startsWith("partnership") || low.startsWith("total") ||
                    Regex("""\d{1,3}/\d{1,2}""").containsMatchIn(line)) break
                line.split(',', '•', '|').map { it.trim().trimEnd('*') }
                    .filter { it.length in 2..40 &&
                        it.any { ch -> ch.isLetter() } &&
                        it.none { ch -> ch.isDigit() } &&
                        !it.equals(teamA, true) && !it.equals(teamB, true) }
                    .forEach { yet.add(it) }
                if (yet.size >= 11) break
            }
            // JSON roop: "yet_to_bat":["Naam",...] ya objects
            if (yet.isEmpty()) {
                val jt3 = joined.replace("\\\"", "\"")
                Regex(""""(?:yet_?to_?bat|yetToBat)"\s*:\s*\[([^\]]{0,900})\]""",
                    RegexOption.IGNORE_CASE).find(jt3)?.let { m ->
                    val body = m.groupValues[1]
                    Regex(""""(?:player_name|full_name|name)"\s*:\s*"([^"]{2,40})"""")
                        .findAll(body).forEach { yet.add(it.groupValues[1].trim()) }
                    if (yet.isEmpty())
                        Regex(""""([A-Za-z][A-Za-z .'-]{1,39})"""")
                            .findAll(body).forEach { yet.add(it.groupValues[1].trim()) }
                }
            }
            val pairNames = listOf(out.batter1Name, out.batter2Name)
            out.yetToBat = yet.distinctBy { it.lowercase() }
                .filter { n -> pairNames.none { it.equals(n, true) } }
                .take(11)
        }
        // ---- v6.54 (Askar screenshot 25 Dec): strip value naye
        // sire se saaf. 31/0 (2.0) par batter 1(1)+16(7)=17 run /
        // 8 ball aur purane over ki 6 gendein dikhi; 32/0 (2.1)
        // par wahi batter aur bowler 0 BALLS. Matlab score fresh
        // route se, batter/bowler/this-over purane route se mix
        // ho rahe the. Ab ek hi snapshot ki consistency pakki:
        // 0 wicket par dono batter ki balls = legal balls (+NB),
        // scorecard ki kul balls legal se kam nahi, This Over ki
        // legal gendein current over ki gendon barabar, over
        // khatam hote hi This Over reset. Na mile to galat value
        // ki jagah "-" — purani value chipki nahi rahegi.
        if (out.hasScore && !out.inningsBreak) {
            val batRuns = listOf(out.batter1Runs, out.batter2Runs)
                .filter { it >= 0 }.sum()
            val batBalls = listOf(out.batter1Balls, out.batter2Balls)
                .filter { it >= 0 }.sum()
            val pairKnown = out.batter1Name.isNotBlank() &&
                out.batter2Name.isNotBlank() &&
                out.batter1Balls >= 0 && out.batter2Balls >= 0
            val nbCount = out.thisOver.count { it == "NB" }
            val cardRuns = out.scorecardBatters
                .mapNotNull { it.runs.toIntOrNull() }.sum()
            val cardBalls = out.scorecardBatters
                .mapNotNull { it.balls.toIntOrNull() }.sum()
            val cardComplete = out.scorecardBatters.size >= out.wickets + 2
            val needRunsMin = maxOf(batRuns, cardRuns)
            val batterStale = needRunsMin > out.runs ||
                batBalls > out.legalBalls + nbCount ||
                // v10.0: figures ek-do ball peeche hon to asal
                // number hi dikhega, -1 karke nahi mitayenge.
                // Bahut peeche (12+ ball) ho tabhi purana mana.
                (out.wickets == 0 && pairKnown &&
                    batBalls < out.legalBalls - 12) ||
                (cardComplete && cardBalls in 1 until out.legalBalls - 12)
            if (batterStale) {
                val alt = distinct.filter { h ->
                    h.runs >= needRunsMin &&
                        h.balls <= batBalls + 36 &&
                        h.wkts >= out.wickets
                }.maxByOrNull { it.balls }
                if (alt != null && alt.balls != out.legalBalls) {
                    out.runs = alt.runs; out.wickets = alt.wkts
                    out.legalBalls = alt.balls
                    if (alt.totalOv > 0) out.totalOvers = alt.totalOv
                } else {
                    // Naam asal ho sakta hai, figures purane hain —
                    // figures "-" karo, galat number mat dikhao.
                    out.batter1Runs = -1; out.batter1Balls = -1
                    out.batter2Runs = -1; out.batter2Balls = -1
                    if (cardComplete && cardBalls < out.legalBalls - 12)
                        out.scorecardBatters = emptyList()
                }
            }
            // This Over: current over ki legal gendon barabar hi
            // chalega. Over poora (2.0) = naye over ke liye reset,
            // purani 6 gendein naye bowler ke saath nahi dikhengi.
            val inOver = out.legalBalls % 6
            // v6.55 (Askar khaas: This Over): over poora hote hi
            // gole khaali nahi — poore hue over ki 6 gendein naye
            // over ki pehli gend tak dikhengi. Recent-balls list
            // lambi ho to current/completed over ka hissa kaato.
            val wantLegal = if (inOver == 0) 6 else inOver
            if (out.legalBalls > 0 && out.thisOver.isNotEmpty()) {
                val legalIdx = out.thisOver.indices.filter {
                    out.thisOver[it] != "WD" && out.thisOver[it] != "NB" }
                out.thisOver = when {
                    legalIdx.size == wantLegal -> out.thisOver
                    legalIdx.size > wantLegal ->
                        out.thisOver.subList(
                            legalIdx[legalIdx.size - wantLegal],
                            out.thisOver.size)
                    // v6.61: aadhi list bhi asal gendein hain —
                    // khaali gole se behtar hai jo gend mili woh
                    // dikhe (94/6 16.4 par gole khaali the).
                    else -> out.thisOver
                }
            }
            // Bowler figures scorecard row se bharo jab naam mil
            // gaya ho par figures "-" hon, par row is over se
            // peeche ki na ho (2.1 par 0.0 overs wali row purani).
            if (out.bowlerName.isNotBlank() &&
                (out.bowlerRuns < 0 || out.bowlerWickets < 0 ||
                    out.bowlerBalls < 0)) {
                val row = out.scorecardBowlers.firstOrNull {
                    it.name.equals(out.bowlerName, true) }
                val rowBalls = row?.overs?.takeIf { it.isNotBlank() }
                    ?.let { oversToBalls(it) } ?: -1
                if (row != null && !(inOver > 0 && rowBalls == 0)) {
                    if (out.bowlerRuns < 0)
                        out.bowlerRuns = row.runs.toIntOrNull() ?: -1
                    if (out.bowlerWickets < 0)
                        out.bowlerWickets = row.wickets.toIntOrNull() ?: -1
                    if (out.bowlerBalls < 0 && rowBalls >= 0)
                        out.bowlerBalls = rowBalls
                }
            }
            // Over chal raha hai aur bowler 0 ball par hai = purani
            // row; figures "-" rakho, 0 BALLS galat nahi dikhega.
            // Over poora ho aur bowler ne poora over dala ho to woh
            // purana bowler hai — naya bowler aane tak naam/figures
            // saaf (0 overs wali row naya bowler ho sakti hai).
            when {
                inOver > 0 && out.bowlerBalls == 0 -> {
                    out.bowlerRuns = -1; out.bowlerWickets = -1
                    out.bowlerBalls = -1
                }
                // v6.55: over poora hone par bowler figures strip
                // par rahenge (RAJ '-' wali galti yahi thi); naya
                // bowler naam aate hi purane figures badal jayenge.
                false -> Unit
                out.bowlerBalls > out.legalBalls -> {
                    out.bowlerRuns = -1; out.bowlerWickets = -1
                    out.bowlerBalls = -1
                }
            }
            if (out.bowlerRuns > out.runs && out.runs >= 0) {
                out.bowlerRuns = -1; out.bowlerWickets = -1
                out.bowlerBalls = -1
            }
            // v6.60 (Askar screenshot): 3/0 (0.3) ke saath This
            // Over W 0 0 — W hai to wicket gira hai, 3/0 galat
            // mix hai. Page par wahi balls wala asal score hit
            // ho to woh lo; na ho to galat This Over hatao,
            // score ke saath jhoothi gend nahi dikhegi.
            val wInOver = out.thisOver.count { it == "W" }
            if (wInOver > out.wickets) {
                val alt = distinct.firstOrNull { h ->
                    h.balls == out.legalBalls &&
                        h.wkts >= wInOver && h.runs >= out.runs
                }
                if (alt != null) {
                    out.runs = alt.runs; out.wickets = alt.wkts
                } else {
                    out.thisOver = emptyList()
                }
            }
            // Pehle over me This Over ke runs team runs se zyada
            // ho hi nahi sakte — aisa ho to dusre snapshot ki
            // gendein hain, hatao.
            if (out.legalBalls in 1..6 && out.thisOver.isNotEmpty()) {
                val overRuns = out.thisOver.sumOf {
                    it.toIntOrNull() ?: if (it == "WD" || it == "NB") 1 else 0
                }
                if (overRuns > out.runs) out.thisOver = emptyList()
            }
        }
        if (out.inningsBreak) {
            // Break par pehli pari ke batter/bowler strip par nahi.
            out.batter1Name = ""; out.batter1Runs = -1; out.batter1Balls = -1
            out.batter2Name = ""; out.batter2Runs = -1; out.batter2Balls = -1
            out.bowlerName = ""; out.bowlerRuns = -1
            out.bowlerWickets = -1; out.bowlerBalls = -1
            out.thisOver = emptyList()
            out.statusLine = "Innings Break - Target ${out.target}"
        }
        return out
    }
}
