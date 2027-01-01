package com.askar.criccast

import org.junit.Assert.assertEquals
import org.junit.Test

/** v4.7: bowler + this-over parser routes (sample page text). */
class CricHeroesParserTest {

    @Test fun splitCellBowlingTable() {
        val p = CricHeroes.parseScore("""
            Bestballers
            8/3 (1.4 Ov)
            CRR 4.80
            Bowlers
            O
            M
            R
            W
            ECON
            Ramesh Kumar
            1.0
            0
            5
            1
            5.00
            Suresh Patel
            0.4
            0
            3
            2
            4.50
        """.trimIndent(), "Bestballers", "Crickmasters")
        assertEquals(8, p.runs); assertEquals(10, p.legalBalls)
        assertEquals("Suresh Patel", p.bowlerName)
        assertEquals(2, p.bowlerWickets); assertEquals(3, p.bowlerRuns)
        assertEquals(4, p.bowlerBalls)
    }

    @Test fun commentaryBallsAndBowler() {
        val p = CricHeroes.parseScore("""
            Bestballers 8/3 (1.3 Ov)
            1.4 Suresh Patel to Narayan K, 1 run
            1.3 Suresh Patel to Amol Uchukar, no run
            1.2 Suresh Patel to Amol Uchukar, OUT bowled
            1.1 Suresh Patel to Amol Uchukar, wide
            0.6 Ramesh Kumar to Narayan K, FOUR
        """.trimIndent(), "Bestballers", "Crickmasters")
        assertEquals(listOf("WD", "W", "0", "1"), p.thisOver)
        assertEquals("Suresh Patel", p.bowlerName)
    }

    @Test fun jsonBowlerAndOver() {
        val p = CricHeroes.parseScore(
            """{"totalRun":8,"totalWicket":3,"oversPlayed":1.3,""" +
            """"current_bowler":{"player":{"name":"Suresh Patel"},""" +
            """"runs_conceded":3,"wickets":2,"overs_bowled":0.4},""" +
            """"this_over":["WD","W","0","1"]}""",
            "Bestballers", "Crickmasters")
        assertEquals("Suresh Patel", p.bowlerName)
        assertEquals(2, p.bowlerWickets); assertEquals(4, p.bowlerBalls)
        assertEquals(listOf("WD", "W", "0", "1"), p.thisOver)
    }

    @Test fun recentBallsOwnLines() {
        val p = CricHeroes.parseScore("""
            Bestballers 8/3 (1.3 Ov)
            Recent Balls
            wd
            W
            0
            1
        """.trimIndent(), "Bestballers", "Crickmasters")
        assertEquals(listOf("WD", "W", "0", "1"), p.thisOver)
    }

    @Test fun teamScoreLineIsNotBowler() {
        // v5.1: Askar screenshot — "vs SNEHRAJ FI 69/3 (5.5)" bowler jagah
        // me ghus gaya tha; ye team score hai, bowler figures nahi.
        val p = CricHeroes.parseScore("""
            Team A 68/6 (7.0 Ov)
            vs Snehraj Fighters 69/3 (5.5 Ov)
        """.trimIndent(), "Team A", "Snehraj Fighters")
        assertEquals("", p.bowlerName)
    }

    @Test fun chaseNeedSetsTarget() {
        val p = CricHeroes.parseScore("""
            Team A 68/6 (7.0 Ov)
            Team A need 45 runs in 30 balls
        """.trimIndent(), "Team A", "Team B")
        assertEquals(113, p.target)
        assertEquals(12, p.totalOvers)
    }

    @Test fun batterRunsBallsOnlyRow() {
        val p = CricHeroes.parseScore("""
            Bestballers 68/6 (7.0 Ov)
            Batters
            Amol Uchukar* 32 18
            Narayan K 12 9
        """.trimIndent(), "Bestballers", "Crickmasters")
        assertEquals("Amol Uchukar", p.batter1Name)
        assertEquals(32, p.batter1Runs); assertEquals(18, p.batter1Balls)
        assertEquals("Narayan K", p.batter2Name)
    }

    @Test fun completedOverCommentaryBalls() {
        // v5.2 Askar screenshot: 71/6 (8.0 Ov) par gole khali the —
        // pure hue over ki gendein 7.1..7.6 hoti hain.
        val p = CricHeroes.parseScore("""
            Team A 71/6 (8.0 Ov)
            7.6 Adreem Umarani to Barkat Barmeri, 1 run
            7.5 Adreem Umarani to Barkat Harpaliya, SIX
            7.4 Adreem Umarani to Barkat Harpaliya, 2 runs
            7.3 Adreem Umarani to Barkat Harpaliya, no run
            7.2 Adreem Umarani to Barkat Harpaliya, 1 run
            7.1 Adreem Umarani to Barkat Harpaliya, FOUR
        """.trimIndent(), "Team A", "Team B")
        // v6.55 Askar: over poora hone par bhi us over ki har
        // gend + bowler strip par rahenge, khaali gole nahi.
        assertEquals(listOf("4","1","0","2","6","1"), p.thisOver)
        assertEquals("Adreem Umarani", p.bowlerName)
    }

    @Test fun bowlerFiguresFilledFromTableWhenNameKnown() {
        // v5.2: naam commentary se, figures bowling table se.
        val p = CricHeroes.parseScore("""
            Team A 71/6 (8.0 Ov)
            Bowlers
            Ramesh Kumar 3.0 0 20 1 6.67
            Adreem Umarani 2.0 0 15 2 7.50
            7.6 Adreem Umarani to Barkat Barmeri, 1 run
        """.trimIndent(), "Team A", "Team B")
        // v6.55: over poora hone par bowler figures rahenge.
        assertEquals("Adreem Umarani", p.bowlerName)
        assertEquals(12, p.bowlerBalls); assertEquals(15, p.bowlerRuns)
        assertEquals(2, p.scorecardBowlers.size)
    }

    @Test fun bowlingHeaderOneLineAndRowWithoutEcon() {
        // v5.9: header "Bowler O M R W ECON" ek line me, row bina ECON
        val p = CricHeroes.parseScore("""
            Allen 11 71/6 (8.0 Ov)
            Bowler O M R W ECON
            Ramesh Kumar 3.0 0 20 1
            Adreem Umarani 2.0 0 15 2
        """.trimIndent(), "Allen 11", "Team B")
        assertEquals("Adreem Umarani", p.bowlerName)
        assertEquals(2, p.scorecardBowlers.size)
    }

    @Test fun recentBallsSameLine() {
        // v5.9: gole label wali line me hi — "Recent Balls W 0 1 6 W"
        val p = CricHeroes.parseScore("""
            Salasar Avengers 82/7 (10.0 Ov)
            Recent Balls W 0 1 6 W
        """.trimIndent(), "Salasar Avengers", "Salasar Lions")
        // v6.61: poora over / aadhi list bhi asal gendein hain
        assertEquals(listOf("W","0","1","6","W"), p.thisOver)
    }

    @Test fun thisOverSameLine() {
        val p = CricHeroes.parseScore("""
            Umrani 11 50/0 (2.5 Ov)
            This Over 1 6 0 0 0
        """.trimIndent(), "Umrani 11", "Team B")
        assertEquals(listOf("1", "6", "0", "0", "0"), p.thisOver)
    }

    @Test fun oneLineBowlingTableCurrentIsLast() {
        val p = CricHeroes.parseScore("""
            Bestballers 8/3 (1.4 Ov)
            Bowlers
            Ramesh Kumar 1.0 0 5 1 5.00
            Suresh Patel 0.4 0 3 2 4.50
        """.trimIndent(), "Bestballers", "Crickmasters")
        assertEquals("Suresh Patel", p.bowlerName)
        assertEquals(2, p.bowlerWickets)
    }

    @Test fun secondInningsScoreFirstOnPage() {
        // v6.45: dusri pari ka score page par pehle, pehli pari
        // baad me — chase wala hi chunna hai, order par nahi.
        val p = CricHeroes.parseScore("""
            Team B 23/1 (2.3 Ov)
            Team B need 46 runs in 45 balls
            Team A 68/6 (10.0 Ov)
        """.trimIndent(), "Team A", "Team B")
        assertEquals(23, p.runs); assertEquals(15, p.legalBalls)
        assertEquals(69, p.target); assertEquals(2, p.innings)
        assertEquals("Team B", p.battingTeam)
    }

    @Test fun needVariantsAndExplicitTargetWin() {
        // v6.49: "needs 22 off 36" roop bhi; saaf TARGET ho to
        // purani NEED line se target nahi badhega.
        val p = CricHeroes.parseScore("""
            Allen 11 71/6 (8.0 Ov)
            Target 93
            Allen 11 needs 25 off 40
        """.trimIndent(), "Allen 11", "Team B")
        assertEquals(93, p.target)
        assertEquals(true, p.targetExplicit)
        assertEquals(25, p.needRuns); assertEquals(40, p.needBalls)
        // 48 + 40 = 88, 6 se nahi batta: total overs andaze se nahi
        assertEquals(0, p.totalOvers)
    }

    @Test fun strikerStarKnownSecondBatter() {
        // v6.49: dusre batter par "*" = wahi striker, pakka data.
        val p = CricHeroes.parseScore("""
            Team A 71/6 (8.0 Ov)
            Batters
            Barkat Harpaliya 29 8
            Barkat Barmeri* 13 4
        """.trimIndent(), "Team A", "Team B")
        assertEquals(false, p.strikerIsBatter1)
        assertEquals(true, p.strikerKnown)
    }

    @Test fun matchResultWonByWickets() {
        // v6.51 (Askar): jeet ka result strip par dikhana hai.
        val p = CricHeroes.parseScore("""
            Allen 11 93/6 (8.4 Ov)
            Allen 11 won by 4 wickets
        """.trimIndent(), "Allen 11", "Team B")
        assertEquals("Allen 11 won by 4 wickets", p.statusLine)
    }

    @Test fun matchResultWonByRunsAndTied() {
        val p = CricHeroes.parseScore("""
            Team B 70/10 (10.0 Ov)
            Team A won by 22 runs
        """.trimIndent(), "Team A", "Team B")
        assertEquals("Team A won by 22 runs", p.statusLine)
        val t = CricHeroes.parseScore("""
            Team B 92/8 (10.0 Ov)
            Match tied
        """.trimIndent(), "Team A", "Team B")
        assertEquals("Match tied", t.statusLine)
    }

    @Test fun wrongScoreHitFixedFromBatters() {
        // v6.53 Askar screenshot: strip par 3/2, batter 8+20.
        // Page par asal score bhi hai — wahi chunna hai.
        val p = CricHeroes.parseScore("""
            Marathahalli Strickers 3/2 (1.5 Ov)
            Batters
            Yug 8 3
            N. Sarath* 20 16
            Marathahalli Strickers 35/2 (3.5 Ov)
        """.trimIndent(), "Marathahalli Strickers", "Team B")
        assertEquals(35, p.runs); assertEquals(23, p.legalBalls)
        assertEquals("N. Sarath", p.batter2Name)
    }

    @Test fun inconsistentBattersDroppedNotShown() {
        val p = CricHeroes.parseScore("""
            Team A 3/2 (1.5 Ov)
            Batters
            Yug 8 3
            N. Sarath* 20 16
        """.trimIndent(), "Team A", "Team B")
        assertEquals(3, p.runs)
        // v6.54: naam rahega, galat figures "-" honge
        assertEquals(-1, p.batter1Runs); assertEquals(-1, p.batter2Balls)
    }

    @Test fun yetToBatNamesParsed() {
        val p = CricHeroes.parseScore("""
            Team A 35/2 (3.5 Ov)
            Batters
            Yug 8 3
            N. Sarath* 20 16
            Yet To Bat
            Rahul Kumar, Aman Singh, Vikram Das
            Fall Of Wickets
        """.trimIndent(), "Team A", "Team B")
        assertEquals(listOf("Rahul Kumar", "Aman Singh", "Vikram Das"),
            p.yetToBat)
    }

    @Test fun inningsBreakShowsTarget() {
        val p = CricHeroes.parseScore("""
            Team A 68/6 (10.0 Ov)
            Innings Break
        """.trimIndent(), "Team A", "Team B")
        assertEquals(true, p.inningsBreak)
        assertEquals(69, p.target)
        assertEquals(0, p.runs); assertEquals(0, p.legalBalls)
        assertEquals("Team B", p.battingTeam)
    }

    @Test fun screenshot31StaleBattersAndOldOverDropped() {
        // v6.54 Askar screenshot: 31/0 (2.0), batter 1(1)+16(7),
        // This Over purane over ki 4 0 0 6 0 0, naya bowler 0-0.
        val p = CricHeroes.parseScore("""
            Joravarnagar XI 31/0 (2.0 Ov)
            Batters
            M. Chhabhaiya* 1 1
            Nayan Patel 16 7
            Bowlers
            Rishi Mavani 0.0 0 0 0 0.00
            This Over 4 0 0 6 0 0
        """.trimIndent(), "Joravarnagar XI", "Team B")
        assertEquals(31, p.runs); assertEquals(12, p.legalBalls)
        // v10.0: figures kuch ball peeche hon to asal number
        // dikhega, -1 karke nahi mitaya jayega (12+ ball peeche
        // ho tabhi purana mana jata hai).
        assertEquals(1, p.batter1Runs); assertEquals(7, p.batter2Balls)
        assertEquals(listOf("4","0","0","6","0","0"), p.thisOver)
        assertEquals("Rishi Mavani", p.bowlerName)
        assertEquals(0, p.bowlerBalls)
    }

    @Test fun screenshot32StaleBowlerZeroBallsDropped() {
        // v6.54 Askar screenshot: 32/0 (2.1), wahi purane batter,
        // bowler 0 BALLS, This Over sirf 1.
        val p = CricHeroes.parseScore("""
            Joravarnagar XI 32/0 (2.1 Ov)
            Batters
            M. Chhabhaiya* 1 1
            Nayan Patel 16 7
            Bowlers
            Rishi Mavani 0.0 0 0 0 0.00
            This Over 1
        """.trimIndent(), "Joravarnagar XI", "Team B")
        assertEquals(32, p.runs); assertEquals(13, p.legalBalls)
        assertEquals(1, p.batter1Runs); assertEquals(7, p.batter2Balls)
        assertEquals(listOf("1"), p.thisOver)
        assertEquals("Rishi Mavani", p.bowlerName)
        assertEquals(-1, p.bowlerBalls); assertEquals(-1, p.bowlerRuns)
    }

    @Test fun screenshot23CompletedOverWholeData() {
        // v6.55 Askar screenshot: 23/0 (4.0), dusra batsman '-',
        // bowler RAJ '-', This Over khaali gole. Table me ek
        // batter, dusra anywhere route se, bowler figures
        // anywhere se, completed over ki 6 gendein rakho.
        val p = CricHeroes.parseScore("""
            Purvanchal Cricket Academy 23/0 (4.0 Ov)
            Batters
            L. Varyani* 4 7
            A. Sharma 15 (17)
            Bowlers
            Raj
            Raj 2-0-10-0
            This Over 1 0 4 0 1 0
        """.trimIndent(), "Purvanchal Cricket Academy", "Team B")
        assertEquals(23, p.runs); assertEquals(24, p.legalBalls)
        assertEquals("L. Varyani", p.batter1Name)
        assertEquals("A. Sharma", p.batter2Name)
        assertEquals(15, p.batter2Runs); assertEquals(17, p.batter2Balls)
        assertEquals(listOf("1","0","4","0","1","0"), p.thisOver)
        assertEquals(12, p.bowlerBalls); assertEquals(10, p.bowlerRuns)
    }

    @Test fun recentBallsTrimmedToCurrentOver() {
        val p = CricHeroes.parseScore("""
            Team A 40/1 (4.2 Ov)
            Recent Balls 1 1 1 1 1 1 4 0
        """.trimIndent(), "Team A", "Team B")
        assertEquals(listOf("4","0"), p.thisOver)
    }

    @Test fun consistentSnapshotKeptWhole() {
        // Sahi snapshot: 32/0 (2.1), batter 17(7)+14(6)=31 run
        // 13 ball (+1 wide), bowler 0.1 over 1 run, This Over 1.
        val p = CricHeroes.parseScore("""
            Joravarnagar XI 32/0 (2.1 Ov)
            Batters
            M. Chhabhaiya* 17 7
            Nayan Patel 14 6
            Bowlers
            Rishi Mavani 0.1 0 1 0 6.00
            This Over 1
        """.trimIndent(), "Joravarnagar XI", "Team B")
        assertEquals(17, p.batter1Runs); assertEquals(14, p.batter2Runs)
        assertEquals(listOf("1"), p.thisOver)
        assertEquals(1, p.bowlerBalls); assertEquals(1, p.bowlerRuns)
    }

    @Test fun screenshot34BowlerFiguresRoutes() {
        // v6.56 Askar screenshot: 34/3 (9.2), bowler RAJ figures
        // '-' strip aur card dono par. Split-cell row bina ECON
        // ke bhi figures degi.
        val p = CricHeroes.parseScore("""
            Purvanchal Cricket Academy 34/3 (9.2 Ov)
            Batters
            L. Varyani* 3 5
            S. Srivastava 0 2
            Bowlers
            Raj
            2.2
            0
            11
            1
            This Over 1 wd wd 0 wd
        """.trimIndent(), "Purvanchal Cricket Academy", "Kalighat Cricket Club")
        assertEquals("Raj", p.bowlerName)
        assertEquals(14, p.bowlerBalls)
        assertEquals(11, p.bowlerRuns); assertEquals(1, p.bowlerWickets)
        assertEquals(listOf("1","WD","WD","0","WD"), p.thisOver)
    }

    @Test fun bowlerRowWithoutMaidens() {
        val p = CricHeroes.parseScore("""
            Team A 34/3 (9.2 Ov)
            Bowlers
            Raj 2.2 11 1 4.71
        """.trimIndent(), "Team A", "Team B")
        assertEquals(14, p.bowlerBalls)
        assertEquals(11, p.bowlerRuns); assertEquals(1, p.bowlerWickets)
    }

    @Test fun screenshotWicketBallWithZeroWicketsDropped() {
        // v6.60 Askar screenshot: RAILWAYS REIDERS 3/0 (0.3),
        // This Over W 0 0, bowler 0-0 (0.3), batsman '-'.
        // W ke saath 3/0 galat mix hai — galat gendein hatengi,
        // split-cell R B SR se batsman naam/runs aayenge.
        val p = CricHeroes.parseScore("""
            Railways Reiders 3/0 (0.3 Ov)
            Batters
            R
            B
            SR
            Aman Kumar
            3
            2
            150.00
            Vikram Das
            0
            1
            0.00
            Bowlers
            K. Mishra 0.3 0 0 0 0.00
            This Over W 0 0
        """.trimIndent(), "Railways Reiders", "Team B")
        assertEquals(3, p.runs); assertEquals(0, p.wickets)
        assertEquals(emptyList<String>(), p.thisOver)
        assertEquals("Aman Kumar", p.batter1Name)
        assertEquals(3, p.batter1Runs); assertEquals(2, p.batter1Balls)
        assertEquals("Vikram Das", p.batter2Name)
    }

    @Test fun wicketBallFixesScoreFromAltHit() {
        // Page par asal 3/1 bhi hai — W dekh kar wahi score lo.
        val p = CricHeroes.parseScore("""
            Railways Reiders 3/0 (0.3 Ov)
            Railways Reiders 3/1 (0.3 Ov)
            This Over W 0 0
        """.trimIndent(), "Railways Reiders", "Team B")
        assertEquals(1, p.wickets)
        assertEquals(listOf("W","0","0"), p.thisOver)
    }

    @Test fun commentaryBatterNamesFilled() {
        val p = CricHeroes.parseScore("""
            Railways Reiders 3/1 (0.3 Ov)
            0.3 K. Mishra to Vikram Das, no run
            0.2 K. Mishra to Aman Kumar, no run
            0.1 K. Mishra to Aman Kumar, OUT bowled
        """.trimIndent(), "Railways Reiders", "Team B")
        assertEquals("Vikram Das", p.batter1Name)
        assertEquals("", p.batter2Name)
        assertEquals(listOf("W","0","0"), p.thisOver)
    }

    @Test fun screenshot94BattersAndPartialThisOver() {
        // v6.61 Askar screenshot: 94/6 (16.4), batsmen '-',
        // bowler 2-12 (2.4), This Over khaali gole. Striker
        // runs par "*" aur aadhi this-over list bhi chalegi.
        val p = CricHeroes.parseScore("""
            Railways Reiders 94/6 (16.4 Ov)
            Batters
            R
            B
            SR
            Aman Kumar
            23*
            18
            127.78
            Vikram Das
            9
            7
            128.57
            Bowlers
            K. Mishra 2.4 0 12 2 4.50
            This Over 1 0 4
        """.trimIndent(), "Railways Reiders", "Team B")
        assertEquals(94, p.runs); assertEquals(100, p.legalBalls)
        assertEquals("Aman Kumar", p.batter1Name)
        assertEquals(23, p.batter1Runs); assertEquals(18, p.batter1Balls)
        assertEquals("Vikram Das", p.batter2Name)
        assertEquals(9, p.batter2Runs)
        assertEquals(listOf("1","0","4"), p.thisOver)
        assertEquals(12, p.bowlerRuns); assertEquals(16, p.bowlerBalls)
    }

    @Test fun visibleZeroZeroStartScoreAccepted() {
        // v10.4 Askar recording: match connect, title auto, par
        // strip khaali — page par dikhai dene wala 0/0 asal
        // start score hai, strip par team + 0/0 aana chahiye.
        val p = CricHeroes.parseScore("""
            Harish Jangid Club Siyani 0/0 (0.0 Ov)
            Batters
            Aman Kumar* 0 0
            Vikram Das 0 0
        """.trimIndent(), "Harish Jangid Club Siyani", "Jcc Ramsar")
        assertEquals(true, p.hasScore)
        assertEquals(0, p.runs); assertEquals(0, p.legalBalls)
        assertEquals("Harish Jangid Club Siyani", p.battingTeam)
    }

    @Test fun jsonZeroPlaceholderAloneRejected() {
        // Dusri pari ka khaali JSON object score nahi hai.
        val p = CricHeroes.parseScore(
            """{"totalRun":0,"totalWicket":0,"oversPlayed":0}""",
            "Team A", "Team B")
        assertEquals(false, p.hasScore)
    }

    @Test fun visibleZeroDoesNotHideRealJsonScore() {
        val p = CricHeroes.parseScore(
            "Team A 0/0 (0.0 Ov)\n" +
            """{"totalRun":12,"totalWicket":0,"oversPlayed":1.2}""",
            "Team A", "Team B")
        assertEquals(12, p.runs); assertEquals(8, p.legalBalls)
    }

    @Test fun jsonBowlerNameOnlyDoesNotEraseFigures() {
        val p = CricHeroes.parseScore(
            "Team A 34/3 (9.2 Ov)\nBowlers\nRaj 2.2 0 11 1 4.71\n" +
            "{\"current_bowler\":{\"name\":\"Raj\"}}",
            "Team A", "Team B")
        assertEquals(11, p.bowlerRuns); assertEquals(14, p.bowlerBalls)
    }

    @Test fun splitScoreElementsJoined() {
        // v10.5 Askar: score strip par nahi aa raha tha — page
        // par score ke hisse alag element me toot kar aate hain.
        val p = CricHeroes.parseScore("""
            Harish Jangid Club Siyani
            38
            /1
            4.0 Ov
            CRR 9.50
        """.trimIndent(), "Harish Jangid Club Siyani", "Jcc Ramsar")
        assertEquals(true, p.hasScore)
        assertEquals(38, p.runs); assertEquals(1, p.wickets)
        assertEquals(24, p.legalBalls)
    }

    @Test fun splitScoreSlashLineJoined() {
        val p = CricHeroes.parseScore(
            "Team A\n52/\n4\n(7.4 Ov)", "Team A", "Team B")
        assertEquals(52, p.runs); assertEquals(4, p.wickets)
        assertEquals(46, p.legalBalls)
    }
}
