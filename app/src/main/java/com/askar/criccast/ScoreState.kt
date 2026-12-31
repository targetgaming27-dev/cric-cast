package com.askar.criccast

import kotlin.math.max

/** One batter's figures. */
data class Batter(var name: String = "", var runs: Int = 0, var balls: Int = 0)

/** Current bowler's figures in this innings. */
data class Bowler(var name: String = "", var runs: Int = 0, var wickets: Int = 0, var balls: Int = 0) {
    val oversText: String get() = if (balls < 0) "-" else "${balls / 6}.${balls % 6}"
    // v4.7: figures na milein to "-" — fake 0/0 nahi
    val figuresText: String get() =
        if (name.isBlank() || balls < 0 || runs < 0 || wickets < 0) "-"
        else "$wickets/$runs ($oversText)"
    // v5.9 (Askar photo): strip par figures is type — 0-7 (0.5)
    val figuresDashText: String get() =
        if (name.isBlank() || balls < 0 || runs < 0 || wickets < 0) "-"
        else "$wickets-$runs ($oversText)"
}

/** Career stats shown on the NEW BOWLER card (entered manually). */
data class CareerStats(
    var matches: String = "",
    var wickets: String = "",
    var average: String = "",
    var economy: String = "",
    var best: String = ""
)

/** Career stats shown on the NEW BATSMAN card (entered manually). */
data class BatterCareer(
    var matches: String = "",
    var innings: String = "",
    var runs: String = "",
    var average: String = "",
    var strikeRate: String = "",
    var fifties: String = "",
    var hundreds: String = ""
)

/**
 * Dismissed batter shown on the OUT card. Name/runs/balls are filled from
 * the live score when a wicket falls; dismissal text and 4s/6s are manual.
 * Blank fields render as "-" — stats are never invented.
 */
data class OutBatter(
    var name: String = "",
    var dismissal: String = "",
    var runs: String = "",
    var balls: String = "",
    var fours: String = "",
    var sixes: String = "",
    var strikeRate: String = ""
)

/**
 * Full manual scoring state for one innings.
 * All updates go through [applyBall] so undo snapshots stay consistent.
 */
data class ScoreState(
    var teamName: String = "",
    var opponentName: String = "",
    var runs: Int = 0,
    var wickets: Int = 0,
    var legalBalls: Int = 0,
    var extras: Int = 0,
    var totalOvers: Int = 20,
    // v6.49: total overs asal data se mila hai ya sirf purana
    // default hai. Na mila ho to OFF balls "-" dikhega, fake nahi.
    var totalOversKnown: Boolean = false,
    var target: Int = 0, // 0 = first innings / no target
    var batter1: Batter = Batter(""),
    var batter2: Batter = Batter(""),
    var strikerIsBatter1: Boolean = true,
    var bowler: Bowler = Bowler(""),
    var thisOver: MutableList<String> = mutableListOf(),
    // Opponent's completed innings (chase centre block). -1 = unknown;
    // runs then fall back to target-1, wickets are simply not shown.
    // v4.6: false until a real score (CricHeroes) or manual ball arrives.
    // Strip renders clean/blank while false — no pre-filled 0/0, BATTER 1,
    // PROJECTED 0 or old team names (Askar's complaint 2026-12-17).
    var scoreStarted: Boolean = false,
    var opponentRuns: Int = -1,
    var opponentWickets: Int = -1,
    // v6.45: innings break par strip TARGET dikhayegi.
    var inningsBreak: Boolean = false,
    // v6.51 (Askar): jeet ho jaye to result strip par likha aaye,
    // jaise "ALLEN 11 WON BY 4 WICKETS". Khali = match chal raha hai.
    var matchResult: String = "",
    var matchResultAt: Long = 0L
) {
    val striker: Batter get() = if (strikerIsBatter1) batter1 else batter2
    val nonStriker: Batter get() = if (strikerIsBatter1) batter2 else batter1

    val oversText: String get() = "${legalBalls / 6}.${legalBalls % 6}"
    val oversDecimal: Double get() = legalBalls / 6.0
    val crr: Double get() = if (legalBalls == 0) 0.0 else runs / oversDecimal
    val projected: Int get() = (crr * totalOvers).toInt()
    val ballsLeft: Int get() = max(0, totalOvers * 6 - legalBalls)
    val runsNeeded: Int get() = max(0, target - runs)
    val isChase: Boolean get() = target > 0

    fun deepCopy(): ScoreState = copy(
        batter1 = batter1.copy(),
        batter2 = batter2.copy(),
        bowler = bowler.copy(),
        thisOver = thisOver.toMutableList()
    )

    private fun swapStrike() { strikerIsBatter1 = !strikerIsBatter1 }

    /**
     * Apply one delivery. [code] is one of 0,1,2,3,4,6,W,WD,NB.
     * WD/NB add 1 extra run and do not count as a legal ball.
     */
    fun applyBall(code: String) {
        scoreStarted = true
        // Start a fresh over display once the previous over is complete.
        val legalInOver = thisOver.count { it != "WD" && it != "NB" }
        if (legalInOver >= 6) thisOver.clear()

        when (code) {
            "WD" -> {
                runs += 1; extras += 1; bowler.runs += 1
                thisOver.add("WD")
            }
            "NB" -> {
                runs += 1; extras += 1; bowler.runs += 1
                striker.balls += 1
                thisOver.add("NB")
            }
            "W" -> {
                wickets += 1; legalBalls += 1
                striker.balls += 1
                bowler.wickets += 1; bowler.balls += 1
                thisOver.add("W")
                // New batter comes in: reset striker figures, keep name editable in UI.
                striker.runs = 0; striker.balls = 0
                if (legalBalls % 6 == 0) swapStrike()
            }
            else -> {
                val r = code.toIntOrNull() ?: 0
                runs += r; legalBalls += 1
                striker.runs += r; striker.balls += 1
                bowler.runs += r; bowler.balls += 1
                thisOver.add(code)
                if (r % 2 == 1) swapStrike()
                if (legalBalls % 6 == 0) swapStrike()
            }
        }
    }


}

/** One batter row on the full scorecard overlay. Blank = "-". */
data class ScorecardBatter(
    var name: String = "", var status: String = "",
    var runs: String = "", var balls: String = "",
    var fours: String = "", var sixes: String = ""
)

/** One bowler row on the full scorecard overlay. Blank = "-". */
data class ScorecardBowler(
    var name: String = "", var overs: String = "", var maidens: String = "",
    var runs: String = "", var wickets: String = ""
)

/** One fall-of-wicket row. */
data class FallWicket(var name: String = "", var score: String = "", var over: String = "")

/** Full scorecard overlay data (manual lists; empty = build from live score). */
data class ScorecardData(
    var batters: List<ScorecardBatter> = emptyList(),
    var bowlers: List<ScorecardBowler> = emptyList(),
    var fallOfWickets: List<FallWicket> = emptyList(),
    var extrasDetail: String = "",
    // v6.53 (Askar): niche aane wale batsman ki detail
    var yetToBat: List<String> = emptyList()
)

/** v7.4 Highlights clip: app folder wali file ya gallery (MediaStore) wala video. */
data class ClipItem(val name: String, val modifiedMs: Long, val sizeBytes: Long,
                    val file: java.io.File? = null,
                    val uri: android.net.Uri? = null)
