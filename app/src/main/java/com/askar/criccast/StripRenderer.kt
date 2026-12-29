package com.askar.criccast

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.util.Locale
import kotlin.math.min

/**
 * One player card drawn above the strip (v2.2, blue broadcast style).
 * [side] 0 = left stack (NEW BATSMAN / OUT), 1 = right stack
 * (NEW BOWLER / BOWLER RETURN). Blank values render as "-".
 */
data class PlayerCard(
    val side: Int,
    val title: String,      // player name
    val badge: String,      // e.g. NEW BATSMAN
    val subBadge: String,   // e.g. CAREER / dismissal text
    val labels: List<String>,
    val values: List<String>,
    val team: String = "",
    val bigValue: String = "",
    val bigLabel: String = ""
)

/**
 * Renders the broadcast overlay (score strip, ticker, player cards,
 * watermark) into a transparent full-frame bitmap. The bitmap is fed to an
 * ImageObjectFilterRender so it is burned into the streamed video and also
 * visible in the camera preview — preview and stream look identical.
 *
 * v2.2 default design "International Blue": angled deep-blue gradient and
 * white segments like an international TV broadcast strip (layout inspired
 * by Askar's reference photo, original CRIC CAST branding).
 */
object StripRenderer {

    // v6.50 (Askar): Navy-Gold Premium strip remove. Uski PNG
    // strip ab number 1 par, naam "CricCast Default", aur app
    // khulte hi yahi lagi hoti hai; baad me user Design se
    // badal sakta hai. Andar ke design number purane hi rakhe
    // hain taaki matching rang/card/event na badlein — list me
    // dikhne ka order STRIP_DESIGN_ORDER se aata hai:
    // 1 CricCast Default, 2 Hara-Sona (Askar ne 3 colour design
    // photo me se number 2 chuna), 3 Dark Blue-White
    // International, 4 Black-Red Bold, 5 Emerald Teal,
    // 6 Neon Purple.
    const val DEFAULT_STRIP_DESIGN = 15
    @Volatile var stripDesign: Int = DEFAULT_STRIP_DESIGN
    // v6.64 (Askar): sabhi 6 strip wapas, blue Marudi strip
    // bhi rakhi — kul 7. Design/kone bilkul waisi, kuch kata nahi.
    val STRIP_DESIGN_NAMES = listOf(
        "Navy-Gold Premium", "Dark Blue-White International", "Black-Red Bold",
        "Emerald Teal", "Neon Purple", "CricCast Default", "Hara-Sona",
        "CRIC CAST Strip", "Blue-White-Orange", "Final Score Strip",
        "Purple PNG Strip", "Peeli Strip", "Navy-Yellow CricCast Strip",
        "CRIC CAST Navy-Yellow Strip", "Purple Cyan Strip", "CricCast Default",
        "Purple Strip", "Black-Red Strip", "Green Strip")
    // v6.71 (Askar): Neon Purple, CRIC CAST Strip aur
    // Blue-White-Orange hata di; nayi Purple PNG Strip jodi.
    // Kul 7: Final, Default, Hara-Sona, Dark Blue-White,
    // Black-Red, Emerald Teal, Purple PNG.
    // v6.94 (Askar): 1 aur 5 ke siva saari strip hata do —
    // sirf 1. Score Strip 1920 aur 2. Final Score Strip.
    // v6.95 (Askar): purple teesri, black-red chothi.
    // v7.2 (Askar): 1 number strip ki jagah nayi CricCast
    // Default strip (1800x100 file), purani Score Strip
    // 1920 hata di; Green strip panchvi jodi — kul 5:
    // 1 CricCast Default, 2 Final Score, 3 Purple,
    // 4 Black-Red, 5 Green. Default strip 1 hi rahegi.
    val STRIP_DESIGN_ORDER = listOf(15, 9, 16, 17, 18)

    // v6.42 (Askar ki bheji PNG): asal PNG hi background hai,
    // design dobara nahi banaya — sirf khali jagah me live
    // score values. MainActivity resource se load karke deta hai.
    // v6.62: Askar ki bheji Neon strip image same-to-same background.
    // v6.71: Askar ki khali purple strip PNG byte-to-byte waisi
    // hi background; nayi design/box/rang bilkul nahi, sirf
    // text uske box ke hisab se upar rakha jata hai.
    // v6.80: Askar ki nayi navy-yellow CricCast strip image
    // byte-to-byte waisi hi background; design/color/size/border
    // change nahi, sirf live score text uske box me upar.
    // v6.83: Askar ki CRIC CAST wali strip, right me CRIC CAST,
    // asal image background, safed kone transparent, design same.
    // v6.87: Askar purple-cyan strip, asal image background,
    // safed kone transparent, design/code exact (viewBox 1080x80).
    // v6.68: Askar ka final HTML code WebView me jaisa hai waisa
    // render hokar 1280x720 transparent bitmap banta hai; sirf
    // score data JS se badalta hai, design/color/size/border nahi.
    @Volatile var finalStripBitmap: Bitmap? = null
    // v6.95 (Askar file criccast_strip_1_k0aj.html): black_red
    // background asal PNG jaisi hai waisi, MainActivity load
    // karke deta hai; design/resize/safed background nahi.
    @Volatile var blackRedStripBitmap: Bitmap? = null
    @Volatile var finalStripPreviewBitmap: Bitmap? = null
    // v6.69: Design panel preview blank aa raha tha (WebView
    // capture khali). Final code se bani preview photo hamesha
    // dikhegi; strip design/color/size bilkul wahi hai.
    @Volatile var finalStripFallbackPreviewBitmap: Bitmap? = null

    // v6.53 (Askar): har strip ke matching REPLAY card (blast
    // design photo wale hi PNG). Design number -> card bitmap.
    @Volatile var replayCardBitmaps: Map<Int, Bitmap> = emptyMap()

    // v6.48: asal file bilkul same, sirf screen par bahar wala
    // safed background aur halki black kinari transparent dikhegi;
    // peeli border halki-patli waisi hi rahegi.

    /**
     * PNG ke chaaron taraf ka safed background transparent karo.
     * File/design/size/quality change nahi hoti: wahi bitmap ke
     * sirf kinare se jude safed pixels ka alpha 0 hota hai.
     * Strip ke andar ke safed akshar/logo kinare se jude nahi
     * hain, isliye woh bilkul same rehte hain.
     */
    /** Ek matching set ke rang — strip/scoreboard/card/event sab isi se. */
    private data class Palette(
        val bodyHi: Int, val bodyLo: Int,      // strip/card/scoreboard body gradient
        val accent: Int, val accentDeep: Int,  // score/innings block, kinari
        val accentText: Int,                   // accent block par akshar
        val secondary: Int,                    // runs/figures/heading rang
        val muted: Int,                        // halka text (This Over, labels)
        val rowA: Int, val rowB: Int           // scoreboard table patti
    )

    private fun paletteFor(design: Int): Palette = when (design) {
        // v6.50 Hara-Sona matching set (hara body, sona accent)
        6 -> Palette(
            bodyHi = Color.rgb(6, 84, 44), bodyLo = Color.rgb(2, 40, 22),
            accent = Color.rgb(255, 196, 0), accentDeep = Color.rgb(245, 158, 11),
            accentText = Color.rgb(10, 24, 14),
            secondary = Color.rgb(255, 196, 0),
            muted = Color.rgb(196, 236, 210),
            rowA = Color.rgb(7, 80, 42), rowB = Color.rgb(4, 52, 28))
        // v6.18 Emerald Teal matching set
        3 -> Palette(
            bodyHi = Color.rgb(4, 64, 52), bodyLo = Color.rgb(2, 34, 30),
            accent = Color.rgb(45, 230, 170), accentDeep = Color.rgb(20, 190, 140),
            accentText = Color.rgb(3, 32, 28),
            secondary = Color.rgb(45, 230, 170),
            muted = Color.rgb(170, 235, 215),
            rowA = Color.rgb(5, 62, 52), rowB = Color.rgb(3, 42, 38))
        // v6.35 Neon Purple matching set (Askar ki photo)
        4, 10, 14, 16 -> Palette(
            bodyHi = Color.rgb(38, 10, 92), bodyLo = Color.rgb(10, 4, 38),
            accent = Color.rgb(140, 60, 255), accentDeep = Color.rgb(90, 20, 200),
            accentText = Color.WHITE,
            secondary = Color.rgb(255, 210, 0),
            muted = Color.rgb(210, 190, 255),
            rowA = Color.rgb(42, 14, 96), rowB = Color.rgb(24, 8, 58))
        7, 8, 9 -> Palette(
            bodyHi = Color.rgb(0, 32, 84), bodyLo = Color.rgb(0, 16, 48),
            accent = Color.rgb(255, 140, 0), accentDeep = Color.rgb(245, 110, 0),
            accentText = Color.rgb(10, 16, 32),
            secondary = Color.rgb(255, 170, 0),
            muted = Color.rgb(190, 215, 250),
            rowA = Color.rgb(0, 38, 96), rowB = Color.rgb(0, 24, 64))
        1 -> Palette(
            bodyHi = Color.rgb(13, 58, 130), bodyLo = Color.rgb(5, 28, 72),
            accent = Color.WHITE, accentDeep = Color.rgb(219, 232, 248),
            accentText = Color.rgb(6, 34, 84),
            secondary = Color.rgb(125, 200, 255),
            muted = Color.rgb(196, 220, 248),
            rowA = Color.rgb(15, 62, 134), rowB = Color.rgb(9, 44, 102))
        2, 17 -> Palette(
            bodyHi = Color.rgb(34, 34, 38), bodyLo = Color.rgb(8, 8, 10),
            accent = Color.rgb(230, 25, 35), accentDeep = Color.rgb(178, 12, 24),
            accentText = Color.WHITE,
            secondary = Color.rgb(255, 92, 92),
            muted = Color.rgb(216, 216, 222),
            rowA = Color.rgb(38, 38, 42), rowB = Color.rgb(24, 24, 28))
        // v7.2 Green strip matching set (hara body, lime accent)
        18 -> Palette(
            bodyHi = Color.rgb(15, 90, 56), bodyLo = Color.rgb(4, 48, 29),
            accent = Color.rgb(198, 242, 78), accentDeep = Color.rgb(169, 217, 74),
            accentText = Color.rgb(4, 48, 29),
            secondary = Color.rgb(198, 242, 78),
            muted = Color.rgb(183, 197, 227),
            rowA = Color.rgb(13, 78, 48), rowB = Color.rgb(6, 56, 34))
        else -> Palette(
            bodyHi = Color.rgb(8, 44, 110), bodyLo = Color.rgb(3, 18, 48),
            accent = Color.rgb(255, 196, 0), accentDeep = Color.rgb(245, 158, 11),
            accentText = Color.rgb(10, 16, 32),
            secondary = Color.rgb(255, 196, 0),
            muted = Color.rgb(200, 218, 240),
            rowA = Color.rgb(8, 42, 102), rowB = Color.rgb(5, 30, 78))
    }

    private val palette: Palette get() = paletteFor(stripDesign)

    // International Blue palette
    private val blueHi = Color.rgb(0, 122, 230)
    private val blueMid = Color.rgb(0, 71, 171)
    private val blueDeep = Color.rgb(2, 32, 84)
    private val iceText = Color.rgb(6, 38, 92)
    private val paleBlue = Color.rgb(158, 199, 245)

    private fun paint(color: Int, size: Float, bold: Boolean = true): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        // v5.3 (Askar photo): saaf mota professional sans-serif — pehle
        // patla condensed tha jo sahi nahi lag raha tha. Naam safed bold,
        // score/FIRST INNINGS kala bold, number bade saaf. Strip, card
        // aur scoreboard teeno isi ek font parivar me.
        typeface = if (bold) Typeface.create("sans-serif-condensed", Typeface.BOLD)
        else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    /** Draw text, shrinking the font until it fits [maxWidth] (auto-shrink long names). */
    private fun fitText(
        c: Canvas, text: String, x: Float, y: Float, maxWidth: Float,
        color: Int, size: Float, align: Paint.Align = Paint.Align.LEFT, bold: Boolean = true
    ) {
        val p = paint(color, size, bold)
        p.textAlign = align
        var s = size
        while (p.measureText(text) > maxWidth && s > 8f) {
            s -= 1f; p.textSize = s
        }
        c.drawText(text, x, y, p)
    }

    /**
     * v6.0 (Askar): text box ke bilkul beechon-beech — horizontal aur
     * vertical dono center, font ke asal naap se, andaze wale baseline
     * se nahi. Lamba text ho to akshar chhote hokar box me rahenge.
     */
    private fun fitTextCentered(
        c: Canvas, text: String, box: RectF, maxWidth: Float,
        color: Int, size: Float
    ) {
        val p = paint(color, size)
        p.textAlign = Paint.Align.CENTER
        var s = size
        while (p.measureText(text) > maxWidth && s > 8f) {
            s -= 1f; p.textSize = s
        }
        val fm = p.fontMetrics
        val baseline = box.centerY() - (fm.ascent + fm.descent) / 2f
        c.drawText(text, box.centerX(), baseline, p)
    }

    /**
     * v6.0 (Askar): batsman naam usi jagah thode bade dikhein. Lamba
     * poora naam (BARKAT HARPALIYA) chhoti jagah me apne aap bahut
     * chhota ho jata tha, isliye photo ki tarah pehla akshar + aakhiri
     * naam (B. HARPALIYA) — akshar bade aur saaf rahte hain. Chhota
     * naam poora hi likha jata hai.
     */
    // v6.54: batter figures pakke na hon (-1) to sabhi strip
    // par "-" — purana/galat number kabhi nahi dikhega.
    private fun batterFig(bat: Batter, striker: Boolean = false): String =
        if (bat.name.isBlank() || bat.runs < 0 || bat.balls < 0) "-"
        else "${bat.runs}${if (striker) "*" else ""} (${bat.balls})"

    private fun batterDisplayName(name: String): String {
        val n = name.trim().uppercase(Locale.ROOT)
        if (n.isEmpty()) return "-"
        if (n.length <= 12) return n
        val words = n.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size < 2) return n
        // v6.66: naam kata nahi, ... nahi — pehla akshar + aakhiri naam.
        val short = words.first().take(1) + ". " + words.drop(1).joinToString(" ")
        return if (short.length <= 14) short
            else words.first().take(1) + ". " + words.last()
    }

    /** Slanted (parallelogram) segment, optionally with a vertical gradient. */
    private fun segment(
        c: Canvas, x0: Float, x1: Float, top: Float, bottom: Float,
        slant: Float, color: Int, gradTo: Int? = null
    ) {
        val path = Path().apply {
            moveTo(x0 + slant, top)
            lineTo(x1, top)
            lineTo(x1 - slant, bottom)
            lineTo(x0, bottom)
            close()
        }
        val p = paint(color, 1f)
        if (gradTo != null) {
            p.shader = LinearGradient(x0, top, x0, bottom, color, gradTo, Shader.TileMode.CLAMP)
        }
        c.drawPath(path, p)
    }

    /** v6.55 (Askar "KC aage"): team short-name box strip me
     *  sabse aage, team naam se pehle, akshar box ke centre me.
     *  Sabhi strip par yahi helper. */
    private fun teamShort(name: String): String {
        val words = name.trim().uppercase(Locale.ROOT)
            .split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            words.isEmpty() -> "-"
            words.size > 1 && words.last().all { it.isDigit() } ->
                words.first().take(1) + words.last()
            words.size > 1 -> words.take(3).joinToString("") { it.take(1) }
            else -> words[0].take(3)
        }
    }

    private fun drawShortBox(c: Canvas, box: RectF, team: String,
                             accent: Int, textColor: Int) {
        c.drawRoundRect(box, box.height() * 0.18f, box.height() * 0.18f,
            paint(Color.argb(90, 0, 0, 0), 1f))
        c.drawRoundRect(box, box.height() * 0.18f, box.height() * 0.18f,
            paint(accent, 1f).apply {
                style = Paint.Style.STROKE
                strokeWidth = box.height() * 0.035f })
        fitTextCentered(c, teamShort(team), box, box.width() * 0.88f,
            textColor, box.height() * 0.52f)
    }

    /** v6.56 (Askar): lamba team naam do line me bada saaf,
     *  ek line me sikud kar chhota nahi hoga, katega bhi nahi.
     *  Short-name box aage waisa hi rahega. Sabhi strip par. */
    private fun drawTeamName(c: Canvas, name: String, box: RectF,
                             color: Int, size: Float,
                             align: Paint.Align = Paint.Align.CENTER) {
        val team = name.trim().uppercase(Locale.ROOT).ifBlank { "-" }
        val words = team.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val x = when (align) {
            Paint.Align.LEFT -> box.left
            Paint.Align.RIGHT -> box.right
            else -> box.centerX()
        }
        if (words.size < 2 || team.length <= 12) {
            fitText(c, team, x, box.top + box.height() * 0.66f,
                box.width(), color, size, align)
            return
        }
        // Barabar do hisse: PURVANCHAL / CRICKET ACADEMY jaisa.
        var splitAt = 1; var best = Int.MAX_VALUE
        for (i in 1 until words.size) {
            val a = words.take(i).joinToString(" ").length
            val b = words.drop(i).joinToString(" ").length
            val score = maxOf(a, b)
            if (score < best) { best = score; splitAt = i }
        }
        val lineSize = size * 0.92f
        fitText(c, words.take(splitAt).joinToString(" "), x,
            box.top + box.height() * 0.42f, box.width(), color,
            lineSize, align)
        fitText(c, words.drop(splitAt).joinToString(" "), x,
            box.top + box.height() * 0.86f, box.width(), color,
            lineSize, align)
    }

    /** v6.56 (Askar): strip border halki peeli, patli — moti,
     *  safed ya kaali nahi, jaisi pehle thi. */
    private fun lightYellowBorder(width: Float): Paint =
        paint(Color.argb(215, 255, 214, 64), 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = width }

    private fun initials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "CC"
            parts.size == 1 -> parts[0].take(2).uppercase(Locale.ROOT)
            else -> (parts[0].take(1) + parts[1].take(1)).uppercase(Locale.ROOT)
        }
    }

    /** Team shield with initials, drawn inside [box]. */
    private fun drawShield(c: Canvas, box: RectF, name: String, pal: Palette = palette) {
        val w = box.width(); val h = box.height()
        val path = Path().apply {
            moveTo(box.left + w * 0.08f, box.top + h * 0.06f)
            lineTo(box.right - w * 0.08f, box.top + h * 0.06f)
            lineTo(box.right - w * 0.08f, box.top + h * 0.52f)
            quadTo(box.right - w * 0.08f, box.bottom - h * 0.16f,
                box.centerX(), box.bottom - h * 0.02f)
            quadTo(box.left + w * 0.08f, box.bottom - h * 0.16f,
                box.left + w * 0.08f, box.top + h * 0.52f)
            close()
        }
        val fill = paint(pal.bodyLo, 1f).apply {
            shader = LinearGradient(box.left, box.top, box.left, box.bottom,
                pal.bodyHi, pal.bodyLo, Shader.TileMode.CLAMP)
        }
        c.drawPath(path, fill)
        val ring = paint(pal.accent, 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = h * 0.045f
        }
        c.drawPath(path, ring)
        fitText(c, initials(name), box.centerX(), box.top + h * 0.60f,
            w * 0.80f, Color.WHITE, h * 0.42f, Paint.Align.CENTER)
        // little star on top of the shield
        fitText(c, "★", box.centerX(), box.top + h * 0.30f,
            w * 0.4f, pal.secondary, h * 0.24f, Paint.Align.CENTER)
    }

    /**
     * [tickerSegment] rotates the score-ticker text; [tickerFlash]
     * highlights a fresh score change: 0 none, 1 boundary, 2 wicket, 3 update.
     * [cards] are the player cards currently visible (manual or auto-shown).
     */
    fun renderOverlay(
        width: Int, height: Int,
        state: ScoreState, theme: StripTheme,
        ticker: String, premium: Boolean,
        cards: List<PlayerCard> = emptyList(),
        tickerSegment: Int = 0, tickerFlash: Int = 0, showScoreTicker: Boolean = true,
        showScorecard: Boolean = false, scorecard: ScorecardData = ScorecardData(),
        eventText: String = "", eventSub: String = "", eventColor: Int = 0,
        eventProgress: Float = 0f
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val w = width.toFloat(); val h = height.toFloat()

        if (!premium) {
            val p = paint(Color.argb(170, 255, 255, 255), h * 0.032f)
            p.textAlign = Paint.Align.RIGHT
            p.setShadowLayer(4f, 0f, 2f, Color.argb(160, 0, 0, 0))
            c.drawText("CRIC CAST", w * 0.985f, h * 0.055f, p)
            val dot = paint(Color.rgb(229, 57, 53), 1f)
            c.drawCircle(w * 0.985f - p.measureText("CRIC CAST") - h * 0.02f, h * 0.045f, h * 0.011f, dot)
        }

        if (showScorecard) {
            // v6.3 (Askar photo): full scoreboard halka chhota —
            // ~80% chauda beech me, chaaron taraf camera dikhe,
            // T/B/REPLAY/BALL button se na takraye.
            // v6.30: full list ke liye card uncha (upar-neeche
            // kam khali), chaudi wahi ~80% beech me.
            // v6.42 professional design: scoreboard upar, strip neeche
            drawScorecard(c, RectF(w * 0.075f, h * 0.035f, w * 0.925f, h * 0.745f),
                state, scorecard, theme)
            val scMargin = if (stripDesign == 12) w * 0.10f else w * 0.014f // Askar code left:10vw
            val scStripH = when (stripDesign) {
                in 5..6 -> (w - scMargin * 2) * 115f / 1900f
                8 -> (w - scMargin * 2) * 200f / 1920f
                9 -> h * 64f / 720f
                10 -> (w - scMargin * 2) * 98f / 2048f
                12 -> w * 172f * 0.6f / 2300f // Askar code scaleY
                13 -> (w - scMargin * 2) * 151f / 2048f
                14 -> (w - scMargin * 2) * 143f / 1920f
                15, 18 -> (w - scMargin * 2) * 100f / 1800f // Askar file 1800x100 exact
                16 -> (w - scMargin * 2) * 143f / 1920f // Askar SVG 1920x143 exact
                17 -> (w - scMargin * 2) * 169f / 2290f // Askar black_red 2290x169 exact
                else -> h * 0.105f }
            val scStripBottom = h * 0.905f // v6.98: YT live set jagah (neeche)
            if ((stripDesign == 9 || stripDesign == 11)) drawFinalStripBitmap(c, w, h)
            else drawStrip(c, RectF(scMargin, scStripBottom - scStripH,
                w - scMargin, scStripBottom), state, theme)
            // v6.51 (Askar): jeet ka result strip par hi likha aaye.
            if (state.matchResult.isNotBlank() && (state.matchResultAt == 0L || System.currentTimeMillis() - state.matchResultAt < 10000)) drawResultBand(
                c, RectF(scMargin, scStripBottom - scStripH - h * 0.058f,
                    w - scMargin, scStripBottom - scStripH - h * 0.006f), state)
            return bmp
        }
        val margin = w * 0.014f
        // v6.40 (Askar approved photo): Neon strip dono side se
        // screen se thodi andar, side crop saaf dikhe nahi —
        // approved photo jaisi hi chaudi/unchai, design same.
        val stripMargin = when (stripDesign) {
            12 -> w * 0.10f // Askar code left:10vw, scaleX innerWidth*0.8/2300
            4 -> w * 0.037f
            9 -> w * 12f / 1280f // final code: left/right 12px
            else -> margin
        }
        // v6.43 PNG strip: professional border wali asal PNG ka aspect (1894x117) same,
        // stretch nahi hoga isliye design badlegi nahi.
        val stripH = when (stripDesign) {
            4 -> (w - stripMargin * 2) * 147f / 2034f
            5, 6 -> (w - stripMargin * 2) * 115f / 1900f
            8 -> (w - stripMargin * 2) * 200f / 1920f
            9 -> h * 64f / 720f // final code: height 64px
            10 -> (w - stripMargin * 2) * 98f / 2048f // asal PNG aspect
            12 -> w * 172f * 0.6f / 2300f // Askar code scaleY innerWidth*0.6/2300
            13 -> (w - stripMargin * 2) * 151f / 2048f // asal image aspect
            14 -> (w - stripMargin * 2) * 143f / 1920f // asal image aspect
            15, 18 -> (w - stripMargin * 2) * 100f / 1800f // Askar file 1800x100 exact
            16 -> (w - stripMargin * 2) * 143f / 1920f // Askar SVG 1920x143 exact
            17 -> (w - stripMargin * 2) * 169f / 2290f // Askar black_red 2290x169 exact
            else -> h * 0.118f
        }
        val tickerH = if (ticker.isNotBlank()) h * 0.038f else 0f
        // v5.1: strip pakka upar. Preview Fill mode me 16:9 frame phone ki
        // chaudi screen par upar-neeche ~8.5% crop hota hai, isliye bitmap
        // me neeche 14% jagah chhodne par hi phone screen par strip ke
        // neeche ~6.6% khali jagah dikhti hai aur strip katti nahi.
        // v6.70 (Askar screenshot): final strip bottom 12px par
        // phone preview me neeche kat jaati thi. Design/code bilkul
        // waisa hi, sirf poori strip upar uthayi — baaki strips
        // wali jagah (neeche 14% khali) taaki puri dikhe.
        // v6.98 (Askar: "score pati upar h" + "Yt live set ho
        // aisi jagah set karo"): strip ka neeche wala kinara
        // 16:9 stream frame ke 90.5% par. YT live me neeche
        // ~9.5% jagah YT ke button/title ke liye bachi rehti
        // hai, strip dhakti nahi; phone preview Fill crop
        // (upar-neeche ~8%) me bhi strip katti nahi aur
        // screen ke bilkul neeche dikhti hai.
        val bottom = h * 0.905f
        // Final strip apni jagah par rahegi, ticker ho to woh strip
        // ke upar aayega taaki final design dhake nahi.
        val tickerTop = if ((stripDesign == 9 || stripDesign == 11))
            bottom - stripH - (if (tickerH > 0) h * 0.008f + tickerH else 0f)
            else bottom - tickerH
        val stripTop = if ((stripDesign == 9 || stripDesign == 11)) bottom - stripH
            else tickerTop - (if (tickerH > 0) h * 0.008f else 0f) - stripH

        val scoreTickerH = if (showScoreTicker) h * 0.044f else 0f
        val scoreTickerTop = (if ((stripDesign == 9 || stripDesign == 11) && tickerH > 0) tickerTop else stripTop) -
            h * 0.008f - scoreTickerH
        if (cards.isNotEmpty()) {
            drawPlayerCards(c, w, h, margin, scoreTickerTop - h * 0.016f, cards, theme)
        }
        if (showScoreTicker) drawScoreTicker(
            c, RectF(margin, scoreTickerTop, w - margin, scoreTickerTop + scoreTickerH),
            state, tickerSegment, tickerFlash
        )

        if ((stripDesign == 9 || stripDesign == 11)) drawFinalStripBitmap(c, w, h)
        else drawStrip(c, RectF(stripMargin, stripTop, w - stripMargin, stripTop + stripH), state, theme)
        // v5.7: event design strip ke upar aata hai, strip dhakta nahi.
        // v6.53 (Askar): REPLAY pehle likha hua blast card aayega
        // (strip ke matching rang me), fir replay video chalega.
        // FOUR/SIX/WICKET card pehle wale hi hain, badle nahi.
        if (eventText == "REPLAY") drawReplayCard(c, w, h, eventProgress)
        else if (eventText.isNotBlank()) drawEvent(c, w, h, stripTop, eventText, eventSub, eventColor, eventProgress)
        // v6.51 (Askar): jeet ho jaye to result strip ke theek upar
        // usi chaudi patti me likha rahe — har strip design me,
        // strip ka design badle bina. Event ke baad draw hai taaki
        // result hamesha dikhe.
        if (state.matchResult.isNotBlank() && (state.matchResultAt == 0L || System.currentTimeMillis() - state.matchResultAt < 10000)) drawResultBand(
            c, RectF(stripMargin, stripTop - h * 0.058f,
                w - stripMargin, stripTop - h * 0.006f), state)

        if (tickerH > 0) {
            val r = RectF(margin, tickerTop, w - margin, bottom)
            c.drawRoundRect(r, tickerH * 0.25f, tickerH * 0.25f, paint(theme.accent, 1f))
            fitText(c, ticker.uppercase(Locale.ROOT), w / 2, tickerTop + tickerH * 0.72f,
                r.width() * 0.96f, theme.accentText, tickerH * 0.58f, Paint.Align.CENTER)
        }
        return bmp
    }

    /** v6.53: REPLAY blast card — chuni strip ke matching PNG,
     *  beech me blast zoom ke saath, transparent background. */
    private fun drawReplayCard(c: Canvas, w: Float, h: Float,
                               progress: Float) {
        val bmp = replayCardBitmaps[stripDesign] ?: return
        val p = progress.coerceIn(0f, 1f)
        val inP = (p / 0.35f).coerceIn(0f, 1f)
        val ease = 1f - (1f - inP) * (1f - inP) * (1f - inP)
        val scale = 0.45f + 0.55f * ease
        val alpha = when {
            p < 0.10f -> (p / 0.10f * 255).toInt()
            p > 0.88f -> ((1f - p) / 0.12f * 255).toInt()
            else -> 255
        }.coerceIn(0, 255)
        val dw = w * 0.92f * scale
        val dh = dw * bmp.height / bmp.width
        val left = (w - dw) / 2f
        val top = h * 0.46f - dh / 2f
        c.drawBitmap(bmp, null,
            RectF(left, top, left + dw, top + dh),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                .apply { this.alpha = alpha })
    }

    /**
     * v5.7: FOUR! / SIX! / WICKET! / FIFTY! / CENTURY! bada design —
     * Askar ki ok ki hui photo jaisa: baayein peela block me bada
     * number (4 / 6 / W / 50 / 100), beech navy me bada tedha akshar,
     * daayein peele block me ball ka nishan, sunehri kinari. Default
     * strip ke navy+gold rang se matching. Strip ke upar aata hai,
     * strip dhakta nahi. Scale-in animation, ~2.8 s me khud hat jata
     * hai. Preview aur stream dono me dikhta hai (ek hi overlay bitmap).
     */
    private fun drawEvent(c: Canvas, w: Float, h: Float, stripTop: Float,
                          text: String, sub: String, accent: Int, progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        val inP = (p / 0.16f).coerceIn(0f, 1f)
        val ease = 1f - (1f - inP) * (1f - inP) * (1f - inP) // easeOutCubic
        val scale = 0.55f + 0.45f * ease +
            if (inP in 0.7f..1f) 0.04f * kotlin.math.sin((inP - 0.7f) / 0.3f * Math.PI).toFloat() else 0f
        val alpha = when {
            p < 0.08f -> (p / 0.08f * 255).toInt()
            p > 0.82f -> ((1f - p) / 0.18f * 255).toInt()
            else -> 255
        }.coerceIn(0, 255)
        val slideY = if (p > 0.82f) (p - 0.82f) / 0.18f * h * 0.04f
            else (1f - ease) * h * 0.03f

        // v6.3: event design bhi chuni strip ke colour matching me
        val pal = palette
        val gold = pal.accent
        val navy = pal.bodyLo
        val sixColor = if (stripDesign == 2) Color.WHITE else pal.secondary
        // Design parivar: number, main akshar rang, neeche wali line
        val (badge, mainColor, subText, subColor) = when (text) {
            "FOUR!" -> EventStyle("4", Color.WHITE, "BOUNDARY", Color.WHITE)
            "SIX!" -> EventStyle("6", sixColor, "MAXIMUM", Color.WHITE)
            "WICKET!" -> EventStyle("W", Color.rgb(255, 64, 48), "BATTER OUT", Color.WHITE)
            "FIFTY!" -> EventStyle("50", sixColor, sub, Color.WHITE)
            "CENTURY!" -> EventStyle("100", sixColor, sub, Color.WHITE)
            else -> EventStyle("↺", Color.WHITE, sub, pal.secondary) // REPLAY
        }

        val bw = w * 0.80f * scale
        val bh = h * 0.205f * scale
        val cx = w / 2
        // Neeche wala kinara strip se upar rahe — strip kabhi dhake nahi.
        val bottomY = stripTop - h * 0.020f + slideY
        val topY = bottomY - bh
        val cy = (topY + bottomY) / 2
        val left = cx - bw / 2
        val right = cx + bw / 2
        val slant = bh * 0.24f
        val blockW = bw * 0.175f

        fun quad(x0: Float, x1: Float): Path = Path().apply {
            moveTo(x0 + slant, topY); lineTo(x1, topY)
            lineTo(x1 - slant, bottomY); lineTo(x0, bottomY); close()
        }
        fun fill(color: Int): Paint = paint(color, 1f).apply { this.alpha = alpha }

        // Halki sunehri chamak peeche
        val glow = paint(gold, 1f).apply { this.alpha = alpha / 4 }
        c.drawPath(quad(left - bh * 0.05f, right + bh * 0.05f), glow)
        // Beech wala navy hissa (halka gradient, photo jaisa)
        val bodyP = paint(navy, 1f).apply {
            this.alpha = alpha
            shader = LinearGradient(left, topY, left, bottomY,
                pal.bodyHi, navy, Shader.TileMode.CLAMP)
        }
        c.drawPath(quad(left, right), bodyP)
        // Baayein + daayein peele block
        c.drawPath(quad(left, left + blockW + slant), fill(gold))
        c.drawPath(quad(right - blockW - slant, right), fill(gold))
        // Sunehri kinari poore design par
        c.drawPath(quad(left, right), paint(gold, 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = bh * 0.028f; this.alpha = alpha
        })

        val italic = Typeface.create("sans-serif", Typeface.BOLD_ITALIC)
        // Baayein block me bada number / W
        val badgeP = paint(pal.accentText, bh * 0.62f).apply {
            this.alpha = alpha; typeface = italic; textAlign = Paint.Align.CENTER
        }
        var bs = bh * 0.62f
        while (badgeP.measureText(badge) > blockW * 0.92f && bs > 10f) {
            bs *= 0.92f; badgeP.textSize = bs
        }
        c.drawText(badge, left + blockW / 2 + slant * 0.28f, cy + bs * 0.36f, badgeP)

        // Daayein block me ball ka nishan (navy gola, sunehri seam)
        val ballCx = right - blockW / 2 - slant * 0.28f
        val ballR = bh * 0.27f
        c.drawCircle(ballCx, cy, ballR, fill(Color.WHITE))
        val seam = paint(Color.rgb(200, 30, 30), 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = bh * 0.022f; this.alpha = alpha
        }
        c.drawArc(RectF(ballCx - ballR * 1.45f, cy - ballR, ballCx - ballR * 0.05f, cy + ballR),
            -62f, 124f, false, seam)
        c.drawArc(RectF(ballCx + ballR * 0.05f, cy - ballR, ballCx + ballR * 1.45f, cy + ballR),
            118f, 124f, false, seam)

        // Beech me speed wali patli linein (photo jaisi)
        val lineP = paint(Color.WHITE, 1f).apply {
            this.alpha = alpha / 2; strokeWidth = bh * 0.016f
        }
        val midL = left + blockW + slant * 0.9f
        val midR = right - blockW - slant * 0.9f
        c.drawLine(midL + bw * 0.02f, topY + bh * 0.16f, midL + bw * 0.10f, topY + bh * 0.16f, lineP)
        c.drawLine(midR - bw * 0.10f, topY + bh * 0.16f, midR - bw * 0.02f, topY + bh * 0.16f, lineP)
        c.drawLine(midL + bw * 0.02f, bottomY - bh * 0.14f, midL + bw * 0.10f, bottomY - bh * 0.14f, lineP)
        c.drawLine(midR - bw * 0.10f, bottomY - bh * 0.14f, midR - bw * 0.02f, bottomY - bh * 0.14f, lineP)

        // Bada main akshar
        val mainP = paint(mainColor, bh * 0.50f).apply {
            this.alpha = alpha; typeface = italic; textAlign = Paint.Align.CENTER
            setShadowLayer(bh * 0.035f, 0f, bh * 0.025f, Color.argb(alpha, 0, 0, 0))
        }
        var ms = bh * 0.50f
        while (mainP.measureText(text) > (midR - midL) * 0.96f && ms > 10f) {
            ms *= 0.92f; mainP.textSize = ms
        }
        c.drawText(text, cx, cy + ms * 0.16f, mainP)

        // Neeche wali line dono taraf chhoti sunehri rekha ke saath
        if (subText.isNotBlank()) {
            val subP = paint(subColor, bh * 0.155f).apply {
                this.alpha = alpha; textAlign = Paint.Align.CENTER
            }
            var ss = bh * 0.155f
            while (subP.measureText(subText) > (midR - midL) * 0.80f && ss > 8f) {
                ss *= 0.92f; subP.textSize = ss
            }
            val subY = cy + bh * 0.335f
            c.drawText(subText, cx, subY, subP)
            val half = subP.measureText(subText) / 2
            val dash = paint(gold, 1f).apply {
                this.alpha = alpha; strokeWidth = bh * 0.020f
            }
            c.drawLine(cx - half - bw * 0.055f, subY - ss * 0.32f,
                cx - half - bw * 0.018f, subY - ss * 0.32f, dash)
            c.drawLine(cx + half + bw * 0.018f, subY - ss * 0.32f,
                cx + half + bw * 0.055f, subY - ss * 0.32f, dash)
        }
    }

    private data class EventStyle(
        val badge: String, val mainColor: Int, val sub: String, val subColor: Int
    )

    /**
     * v5.7: GO LIVE sheet ke "Event Design" section ke liye preview —
     * FOUR! / SIX! / WICKET! teeno design ek ke neeche ek, navy
     * background par. Wahi asal drawEvent istemal hota hai, isliye
     * preview aur live wala design bilkul ek jaisa dikhta hai.
     */
    fun renderEventDesignPreview(): Bitmap {
        val fw = 1280; val fh = 720
        val cropTop = (fh * 0.70f).toInt()
        val cropH = fh - cropTop
        val out = Bitmap.createBitmap(fw, cropH * 3, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        oc.drawColor(Color.rgb(4, 18, 44))
        listOf("FOUR!", "SIX!", "WICKET!").forEachIndexed { i, ev ->
            val frame = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
            val fc = Canvas(frame)
            drawEvent(fc, fw.toFloat(), fh.toFloat(), fh * 0.98f, ev, "", 0, 0.5f)
            oc.drawBitmap(frame, Rect(0, cropTop, fw, fh),
                RectF(0f, (i * cropH).toFloat(), fw.toFloat(), ((i + 1) * cropH).toFloat()), null)
            frame.recycle()
        }
        return out
    }


    /**
     * v6.31 (Askar): Animation chooser ki photo — 0 Event + Cards
     * (FOUR design + player card), 1 Event Only (FOUR/SIX/WICKET),
     * 2 Off (sirf strip, koi animation nahi). Rang chuni strip se
     * matching; naam-number sirf preview ke sample hain.
     */
    fun renderAnimationPreview(mode: Int): Bitmap {
        if (mode == 1) return renderEventDesignPreview()
        val w = 1280; val h = 460
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(4, 18, 44))
        if (mode == 2) {
            val strip = renderStripPreview(stripDesign, width = w)
            c.drawBitmap(strip, 0f, (h - strip.height) / 2f + 40f, null)
            fitText(c, "NO ANIMATION", w / 2f, 92f, w * 0.8f,
                Color.WHITE, 54f, Paint.Align.CENTER)
            fitText(c, "Sirf score strip dikhegi", w / 2f, 142f, w * 0.8f,
                palette.muted, 34f, Paint.Align.CENTER, bold = false)
            return bmp
        }
        // Event + Cards: upar FOUR design, neeche player card patti
        drawEvent(c, w.toFloat(), 720f, 300f, "FOUR!", "", 0, 0.5f)
        val pal = palette
        val card = RectF(w * 0.10f, 318f, w * 0.90f, 428f)
        c.drawRoundRect(card, 18f, 18f, paint(pal.bodyLo, 1f).apply {
            shader = LinearGradient(card.left, card.top, card.left, card.bottom,
                pal.bodyHi, pal.bodyLo, Shader.TileMode.CLAMP)
        })
        c.drawRoundRect(card, 18f, 18f, paint(pal.accent, 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = 4f
        })
        c.drawRoundRect(RectF(card.left, card.top, card.left + w * 0.20f, card.bottom),
            18f, 18f, paint(pal.accent, 1f))
        fitText(c, "NEW", card.left + w * 0.10f, card.top + 48f, w * 0.17f,
            pal.accentText, 36f, Paint.Align.CENTER)
        fitText(c, "BATSMAN", card.left + w * 0.10f, card.top + 88f, w * 0.17f,
            pal.accentText, 30f, Paint.Align.CENTER)
        fitText(c, "PLAYER CARD", card.left + w * 0.24f, card.top + 52f,
            w * 0.55f, Color.WHITE, 42f)
        fitText(c, "Batsman / Bowler card bhi aayega", card.left + w * 0.24f,
            card.top + 92f, w * 0.60f, pal.muted, 30f, bold = false)
        return bmp
    }

    /** v6.51 (Askar): jeet ka result — strip ke theek upar, usi
     *  chaudi, chuni strip ke rang matching me. Baayein RESULT
     *  label, beech me "TEAM WON BY ..." bada saaf. */
    private fun drawResultBand(c: Canvas, rect: RectF, s: ScoreState) {
        val pal = palette
        val bh = rect.height()
        c.drawRoundRect(rect, bh * 0.22f, bh * 0.22f, paint(pal.bodyLo, 1f))
        val border = paint(pal.accent, 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = bh * 0.045f
        }
        c.drawRoundRect(rect, bh * 0.22f, bh * 0.22f, border)
        val labelW = rect.width() * 0.13f
        val labelRect = RectF(rect.left, rect.top, rect.left + labelW, rect.bottom)
        c.drawRoundRect(labelRect, bh * 0.22f, bh * 0.22f, paint(pal.accent, 1f))
        c.drawRect(rect.left + labelW - bh * 0.22f, rect.top,
            rect.left + labelW, rect.bottom, paint(pal.accent, 1f))
        fitText(c, "RESULT", rect.left + labelW / 2, rect.top + bh * 0.68f,
            labelW * 0.92f, pal.accentText, bh * 0.48f, Paint.Align.CENTER)
        fitText(c, s.matchResult.uppercase(Locale.ROOT),
            rect.left + labelW + (rect.width() - labelW) / 2,
            rect.top + bh * 0.70f, (rect.width() - labelW) * 0.96f,
            Color.WHITE, bh * 0.56f, Paint.Align.CENTER)
    }

    /** Rotating score ticker above the strip (v1.5), blue-styled in v2.2. */
    private fun drawScoreTicker(
        c: Canvas, rect: RectF, s: ScoreState, segmentIndex: Int, flash: Int
    ) {
        val gold = Color.rgb(255, 193, 37)
        val bg = when (flash) {
            1 -> gold
            2 -> Color.rgb(198, 30, 30)
            3 -> blueMid
            else -> blueDeep
        }
        val fg = if (flash == 1) blueDeep else Color.WHITE
        val th = rect.height()
        c.drawRoundRect(rect, th * 0.28f, th * 0.28f, paint(bg, 1f))
        val border = paint(blueHi, 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = th * 0.035f
        }
        c.drawRoundRect(rect, th * 0.28f, th * 0.28f, border)

        val labelW = rect.width() * 0.115f
        val labelRect = RectF(rect.left, rect.top, rect.left + labelW, rect.bottom)
        c.drawRoundRect(labelRect, th * 0.28f, th * 0.28f, paint(gold, 1f))
        c.drawRect(rect.left + labelW - th * 0.28f, rect.top,
            rect.left + labelW, rect.bottom, paint(gold, 1f))
        fitText(c, "● SCORE", rect.left + labelW / 2, rect.top + th * 0.68f,
            labelW * 0.94f, blueDeep, th * 0.46f, Paint.Align.CENTER)

        val lastCode = s.thisOver.lastOrNull()
        val lastBallText = when (lastCode) {
            null -> "Match shuru hone wala hai"
            "4" -> "FOUR! Chauka laga"
            "6" -> "SIX! Lamba chhakka"
            "W" -> "WICKET! Batter out"
            "WD" -> "Wide ball"
            "NB" -> "No ball"
            "0" -> "Dot ball"
            else -> "Last ball: $lastCode run"
        }
        val segments = listOf(
            "${s.teamName.uppercase(Locale.ROOT)} ${s.runs}/${s.wickets} " +
                "(${s.oversText}/${s.totalOvers} OV)  •  CRR " +
                String.format(Locale.US, "%.2f", s.crr),
            "★ ${s.striker.name.uppercase(Locale.ROOT)} ${batterFig(s.striker)}" +
                "  •  ${s.nonStriker.name.uppercase(Locale.ROOT)} " +
                batterFig(s.nonStriker),
            "BOWLER ${s.bowler.name.uppercase(Locale.ROOT)} ${s.bowler.figuresText}" +
                "  •  EXTRAS ${s.extras}",
            if (s.inningsBreak)
                "INNINGS BREAK  •  TARGET ${s.target} RUNS"
            else if (s.isChase)
                "NEED ${s.runsNeeded} OFF ${s.ballsLeft} BALLS  •  TARGET ${s.target}"
            else
                "PROJECTED ${s.projected}  •  VS ${s.opponentName.uppercase(Locale.ROOT)} YET TO BAT",
            lastBallText + if (s.thisOver.isNotEmpty())
                "  •  THIS OVER: " + s.thisOver.joinToString(" ") else ""
        )
        val text = if (flash == 1 || flash == 2) {
            "$lastBallText  •  ${s.teamName.uppercase(Locale.ROOT)} " +
                "${s.runs}/${s.wickets} (${s.oversText} OV)"
        } else {
            segments[((segmentIndex % segments.size) + segments.size) % segments.size]
        }
        fitText(c, text, rect.left + labelW + rect.width() * 0.016f,
            rect.top + th * 0.68f, rect.width() * 0.855f, fg, th * 0.50f)
    }

    /**
     * International Blue strip (v2.2):
     * [blue: shield + team + big score + overs] [white: batters ★ runs(balls)]
     * [white: CRR/EXTRAS] [blue centre: NEED x OFF y BALLS + opponent score,
     * or PROJECTED + opponent YET TO BAT] [white: THIS OVER circles]
     * [blue: CRIC CAST]. Angled segments, clean spacing, auto-shrink names.
     * Non-blue templates keep their colours in the same layout.
     */
    fun drawStrip(c: Canvas, rect: RectF, s: ScoreState, t: StripTheme) {
        drawStripDesign(c, rect, s, t, stripDesign)
    }

    /** Final HTML strip ka pura 1280x720 transparent frame.
     *  v6.70: frame upar shift karke draw hota hai taaki strip
     *  (code me bottom 12px) phone preview crop me kate nahi aur
     *  puri dikhe. Strip ka design/size/color bilkul waisa hi. */
    private fun drawFinalStripBitmap(c: Canvas, w: Float, h: Float) {
        val bmp = finalStripBitmap ?: return
        // v6.98: final strip ka neeche kinara bhi frame ke
        // 90.5% par, baaki strip jaisa hi (YT live set jagah).
        val dy = -(h * 0.095f - h * 12f / 720f)
        c.drawBitmap(bmp, null, RectF(0f, dy, w, h + dy),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    /** Preview/chooser ke liye final strip ka neeche wala hissa. */
    private fun drawFinalStripPreview(c: Canvas, rect: RectF, yellow: Boolean = false) {
        // v6.73: asal HTML capture pehle, taaki Design list me
        // bhi bade batsman/bowler naam dikhein; purani photo
        // sirf tab jab capture abhi na hua ho.
        val bmp = finalStripPreviewBitmap ?: finalStripBitmap
            ?: finalStripFallbackPreviewBitmap ?: return
        // Preview photo sirf strip ki hai — poori dikhao.
        // 1280x720 frame ho to strip bottom 12px + height 64px
        // par hai; shadow ke liye upar jagah ke saath crop.
        val src = if (bmp.height < 300) Rect(0, 0, bmp.width, bmp.height)
            else Rect(0, 632, bmp.width, bmp.height)
        val drawBmp = if (yellow) yellowVersion(bmp) else bmp
        c.drawBitmap(drawBmp, src, rect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    // v6.77 (Askar): peeli strip — wahi final design, sirf
    // chamkeela neela hissa peela. Preview ke liye bitmap me
    // neele pixel peele kiye jate hain; live me JS wahi rang
    // lagata hai. Navy/white/orange hisse waisi hi rehte hain.
    @Volatile private var yellowSrc: Bitmap? = null
    @Volatile private var yellowBmp: Bitmap? = null
    @Synchronized
    private fun yellowVersion(src: Bitmap): Bitmap {
        if (yellowSrc === src) yellowBmp?.let { return it }
        val out = src.copy(Bitmap.Config.ARGB_8888, true) ?: return src
        val px = IntArray(out.width * out.height)
        out.getPixels(px, 0, out.width, 0, 0, out.width, out.height)
        for (i in px.indices) {
            val p = px[i]
            val r = Color.red(p); val g = Color.green(p); val b = Color.blue(p)
            if (b - g > 70 && b - r > 80) {
                px[i] = Color.argb(Color.alpha(p), b, (b * 0.78f).toInt(), r)
            } else if (r > 200 && g > 200 && b > 200 && false) {
                px[i] = p
            }
        }
        out.setPixels(px, 0, out.width, 0, 0, out.width, out.height)
        yellowSrc = src; yellowBmp = out
        return out
    }

    fun drawStripDesign(c: Canvas, rect: RectF, s: ScoreState, t: StripTheme, design: Int) {
        // v6.3: teenon design ek hi professional layout me, sirf
        // rang matching set ke hisab se badalte hain.
        val pal = paletteFor(design.coerceIn(0, STRIP_DESIGN_NAMES.size - 1))
        // v6.17 (Askar): 1 number Navy Gold Floating Capsule —
        // alag-alag gol capsule, channel wali jagah ged + CricCast
        // app ki purani strip jaisa.
        if (design == 9) { drawFinalStripPreview(c, rect); return }
        if (design == 15) { drawDefaultStrip1800(c, rect, s, green = false); return }
        if (design == 18) { drawDefaultStrip1800(c, rect, s, green = true); return }
        if (design == 16) { drawPurpleStrip(c, rect, s); return }
        if (design == 17) { drawBlackRedStrip(c, rect, s); return }
        // v4.6: score shuru hone se pehle strip ekdam saaf/khali —
        // koi team naam, 0/0, BATTER 1, PROJECTED 0 pehle se nahi.
        if (!s.scoreStarted) { drawEmptyStrip(c, rect, pal); return }
        drawStripPro(c, rect, s, pal)
    }




    /** v6.93: live screen par Android view se bhi strip —
     *  GL filter kabhi gir jaye to bhi Askar ko screen par
     *  strip pakki dikhe; stream me GL overlay waisa hi hai. */
    fun renderLiveStripBitmap(state: ScoreState, width: Int = 1280): Bitmap {
        val stripH = (width * when (stripDesign) {
            4 -> 0.067f; 5, 6 -> 0.972f * 115f / 1900f
            8 -> 0.972f * 200f / 1920f; 9, 11 -> 0.972f * 88f / 1280f
            10 -> 0.972f * 98f / 2048f
            12 -> 0.80f * 172f * 0.6f / 2300f
            13 -> 0.972f * 129f / 2048f
            14 -> 0.972f * 143f / 1920f
            15, 18 -> 0.972f * 100f / 1800f
            16 -> 0.972f * 143f / 1920f
            17 -> 0.972f * 169f / 2290f; else -> 0.105f }).toInt().coerceAtLeast(40)
        val bmp = Bitmap.createBitmap(width, stripH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val margin = if (stripDesign == 12) width * 0.10f else width * 0.014f
        drawStripDesign(c, RectF(margin, 0f, width - margin, stripH.toFloat()),
            state, Themes.all[0], stripDesign)
        return bmp
    }

    /**
     * Design list ke liye strip preview — asal strip hi sample
     * data ke saath (sample sirf preview me, live me asli naam/number).
     * [chase] true ho to NEED wali haalat dikhti hai.
     */
    fun renderStripPreview(design: Int, chase: Boolean = false,
                           width: Int = 1280): Bitmap {
        val stripH = width * when (design) {
            4 -> 0.067f; 5, 6 -> 0.972f * 115f / 1900f
            8 -> 0.972f * 200f / 1920f; 9, 11 -> 0.972f * 88f / 1280f
            10 -> 0.972f * 98f / 2048f
            12 -> 0.972f * 167f / 2048f
            13 -> 0.972f * 129f / 2048f
            14 -> 0.972f * 143f / 1920f
            15, 18 -> 0.972f * 100f / 1800f
            16 -> 0.972f * 143f / 1920f
            17 -> 0.972f * 169f / 2290f; else -> 0.085f }
        val height = (stripH * 1.35f).toInt().coerceAtLeast(90)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(4, 18, 44))
        val sample = ScoreState(
            teamName = if (chase) "ALLEN 11" else "UMRANI 11",
            opponentName = "SIYANI",
            runs = if (chase) 71 else 68, wickets = 6,
            legalBalls = if (chase) 48 else 42, extras = 5, totalOvers = 10,
            totalOversKnown = true,
            target = if (chase) 93 else 0,
            batter1 = Batter(if (chase) "BARKAT HARPALIYA" else "AMOL UCHUKAR",
                if (chase) 29 else 32, if (chase) 8 else 18),
            batter2 = Batter(if (chase) "BARKAT BARMERI" else "NARAYAN K",
                if (chase) 13 else 12, if (chase) 4 else 9),
            bowler = Bowler("ADREEM UMARANI", 15, 2, 12),
            thisOver = mutableListOf("1", "4", "0", "2", "6", "W"),
            scoreStarted = true
        )
        val top = height - stripH - height * 0.10f
        val side = if (design == 4) width * 0.037f else width * 0.014f
        drawStripDesign(c, RectF(side, top, width - side, top + stripH),
            sample, Themes.all[0], design)
        return bmp
    }



    /**
     * v6.42 (Askar ki PNG): asal PNG background same-to-same,
     * design change nahi — sirf khali jagah me live values:
     * [team][score/ov][batters][bowler][this over][innings][logo]
     * Score na aaya ho to PNG jaisi hai waisi (ADD MATCH LINK).
     */
    // v6.50 Hara-Sona: wahi asal PNG strip, sirf navy body ka
    // rang hara — design/border lining/size bilkul same, sona
    // hisse aur safed akshar waise ke waise. Border ki sona
    // lining saaf-suthri rehti hai kyunki wahi transparent
    // kinara wala rasta lagta hai jo Default strip par hai.
    @Volatile private var haraSonaSource: Bitmap? = null
    @Volatile private var haraSonaStrip: Bitmap? = null

    @Synchronized

    /**
     * v6.71 (Askar): khali purple strip PNG background me hi —
     * design, color, box, size kuch change nahi. Sirf text
     * PNG ke box ke hisab se absolute position par (Askar ke
     * diye code wali jagah: team 8.5%, score 19%, batsman
     * 32%/47.5%, NEED 63%, bowler 80.5%, logo 94%).
     * Text white bold uppercase, OFF cyan.
     */

    /**
     * v6.80 (Askar): nayi navy-yellow CricCast strip — asal
     * image background same-to-same, design/color/size/border
     * change nahi. Sirf live score text uske box me, Askar ke
     * diye HTML code wali jagah par (canvas 2276x172 ke hisab
     * se): short/team, score/overs peele box me, dono batsman,
     * bowler, This Over 6 gole, NEED/OFF ya CRR/PROJ peele box
     * me, right me CricCast logo image me hi hai.
     */

    /**
     * v6.83 (Askar): CRIC CAST wali navy-yellow strip — asal
     * image background same-to-same, right me CRIC CAST image
     * me hi hai, safed kone transparent. Sirf live text SVG
     * code wali jagah par (viewBox 1592x96): team x115,
     * score centre x436, batsman 520-720, bowler 720-921,
     * THIS OVER gole cx952..1122, peela box 1170-1402.
     */


    // v7.2 (Askar file criccast-strip_1_f2tn.html "CricCast
    // Default Strip" + criccast-strip-green_3_lebq.html
    // "CricCast Green Strip", dono viewBox 1800x100): file
    // jaisi hai waisi geometry/rang, safed background nahi
    // (transparent), sirf live score text code wali jagah.
    // Purani strip 1 Score Strip 1920 hata di, ye nayi strip
    // 1 (default) hai, Green panchvi hai.
    // [short box][team][score/overs][batters][bowler]
    // [THIS OVER gole][CRR/NEED][ball + CricCast]
    private fun drawDefaultStrip1800(c: Canvas, rect: RectF, s: ScoreState, green: Boolean) {
        val x = rect.left; val top = rect.top
        val w = rect.width(); val sh = rect.height()
        fun fx(v: Float) = x + w * v / 1800f
        fun fy(v: Float) = top + sh * v / 100f
        fun fs(v: Float) = sh * v / 100f
        fun fw(v: Float) = w * v / 1800f
        // file ke rang, ek bhi badla nahi
        val dark = if (green) Color.rgb(4, 48, 29) else Color.rgb(10, 23, 48)      // #04301d / #0a1730
        val bodyHi = if (green) Color.rgb(15, 90, 56) else Color.rgb(24, 42, 85)   // #0f5a38 / #182a55
        val bodyLo = if (green) Color.rgb(4, 48, 29) else Color.rgb(10, 20, 51)    // #04301d / #0a1433
        val sideCol = if (green) Color.rgb(29, 138, 82) else Color.rgb(31, 74, 143) // #1d8a52 / #1f4a8f
        val boxHi = if (green) Color.WHITE else Color.rgb(255, 210, 63)             // #ffffff / #ffd23f
        val boxLo = if (green) Color.rgb(223, 238, 228) else Color.rgb(245, 180, 0) // #dfeee4 / #f5b400
        val boxEdge = if (green) Color.rgb(169, 217, 74) else Color.rgb(111, 100, 40) // #a9d94a / #6f6428
        val accent = if (green) Color.rgb(198, 242, 78) else Color.rgb(255, 198, 26)  // #c6f24e / #ffc61a
        val outlineCol = if (green) Color.rgb(85, 90, 110) else Color.rgb(52, 73, 122) // #555a6e / #34497a
        val muted = Color.rgb(183, 197, 227) // #b7c5e3 dono file me
        fun poly(pts: List<Pair<Float, Float>>): Path {
            val pp = Path()
            pts.forEachIndexed { i, (px, py) ->
                if (i == 0) pp.moveTo(fx(px), fy(py)) else pp.lineTo(fx(px), fy(py))
            }
            pp.close(); return pp
        }
        // outline path file jaisa: M45 5 H1772 Q1800 5 1794 28
        // L1780 76 Q1774 95 1754 95 H30 Q4 95 8 74 L19 28 Q25 5 45 5 Z
        val outline = Path().apply {
            moveTo(fx(45f), fy(5f)); lineTo(fx(1772f), fy(5f))
            quadTo(fx(1800f), fy(5f), fx(1794f), fy(28f))
            lineTo(fx(1780f), fy(76f))
            quadTo(fx(1774f), fy(95f), fx(1754f), fy(95f))
            lineTo(fx(30f), fy(95f))
            quadTo(fx(4f), fy(95f), fx(8f), fy(74f))
            lineTo(fx(19f), fy(28f))
            quadTo(fx(25f), fy(5f), fx(45f), fy(5f)); close()
        }
        c.save(); c.clipPath(outline)
        c.drawRect(fx(0f), fy(0f), fx(1800f), fy(100f),
            paint(bodyHi, 1f).apply { shader = LinearGradient(0f, fy(0f), 0f, fy(100f), bodyHi, bodyLo, Shader.TileMode.CLAMP) })
        // leftBlue side gradient + halke gole, file jaise
        val sideP = paint(sideCol, 1f).apply {
            shader = LinearGradient(fx(0f), 0f, fx(420f), 0f,
                sideCol, Color.argb(0, Color.red(sideCol), Color.green(sideCol), Color.blue(sideCol)),
                Shader.TileMode.CLAMP)
        }
        c.drawRect(fx(0f), fy(0f), fx(420f), fy(100f), sideP)
        val ring = paint(Color.argb(20, 255, 255, 255), 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = fs(1.5f) }
        for (r in 25..145 step 15) c.drawCircle(fx(30f), fy(110f), fw(r.toFloat()), ring)
        // yellowBox file jaisa: olive kinara + gradient box + stripes
        fun yellowBox(bx: Float, extra: Float, stripes: Boolean) {
            fun p(pts: List<Pair<Float, Float>>) = poly(pts.map { (px, py) -> (bx + px) to py })
            c.drawPath(p(listOf(29f to 5f, 37f to 5f, 26f to 13f, 7f to 82f,
                -9f to 95f, -18f to 95f, 0f to 82f, 19f to 13f)), paint(boxEdge, 1f))
            c.drawPath(p(listOf(38f to 5f, (159f + extra) to 5f, (148f + extra) to 18f,
                (130f + extra) to 85f, (118f + extra) to 95f, 0f to 95f,
                9f to 82f, 28f to 14f)),
                paint(boxHi, 1f).apply { shader = LinearGradient(0f, fy(0f), 0f, fy(100f), boxHi, boxLo, Shader.TileMode.CLAMP) })
            if (stripes) for (o in listOf(12f, 25f)) {
                val sp = paint(Color.argb(102, 255, 255, 255), 1f).apply {
                    style = Paint.Style.STROKE; strokeWidth = fs(3f) }
                val lp = Path().apply {
                    moveTo(fx(bx + 40f + o), fy(5f)); lineTo(fx(bx + 28f + o), fy(15f))
                    lineTo(fx(bx + 9f + o), fy(83f)); lineTo(fx(bx + o - 2f), fy(95f)) }
                c.drawPath(lp, sp)
            }
        }
        yellowBox(374f, 30f, false)
        yellowBox(1382f, 92f, true)
        c.restore()
        c.drawPath(outline, paint(outlineCol, 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = fs(1.5f) })
        // bat mark + divider, file jaise
        val div = paint(outlineCol, 1f).apply { strokeWidth = fs(2f) }
        c.drawLine(fx(838f), fy(20f), fx(838f), fy(80f), div)
        c.drawLine(fx(1032f), fy(20f), fx(1032f), fy(80f), div)
        fun ballMark(cx: Float, cy: Float, r: Float, fill: Int, seamCol: Int) {
            c.drawCircle(fx(cx), fy(cy), fw(r), paint(fill, 1f))
            val seam = paint(seamCol, 1f).apply {
                style = Paint.Style.STROKE; strokeWidth = fs(r * 0.22f) }
            c.drawPath(Path().apply {
                moveTo(fx(cx - r * .7f), fy(cy + r * .45f))
                quadTo(fx(cx + r * .3f), fy(cy + r * .2f), fx(cx + r * .6f), fy(cy - r * .75f))
            }, seam)
        }
        // logo: ball + CricCast italic, file jagah par (score ho ya na ho)
        ballMark(1664f, 50f, 18f, if (green) Color.rgb(223, 238, 228) else Color.rgb(245, 180, 0),
            if (green) dark else Color.rgb(15, 27, 64))
        val logoP = paint(accent, fs(28f))
        logoP.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)
        logoP.textAlign = Paint.Align.LEFT
        val logoW = logoP.measureText("CricCast")
        if (logoW > fw(90f)) logoP.textScaleX = fw(90f) / logoW
        c.drawText("CricCast", fx(1686f), fy(51f) + fs(10f), logoP)

        if (!s.scoreStarted) {
            // score na aaya ho to box khali saaf, fake score nahi;
            // sirf short box me CC aur team jagah CRICCAST
            c.drawRoundRect(RectF(fx(38f), fy(30f), fx(108f), fy(72f)), fs(8f), fs(8f), paint(accent, 1f))
            fitText(c, "CC", fx(73f), fy(52f) + fs(10f), fw(64f), dark, fs(29f), Paint.Align.CENTER)
            fitText(c, "CRICCAST", fx(122f), fy(52f) + fs(11f), fw(225f), Color.WHITE, fs(31f))
            return
        }
        // short name box + team naam, file jagah
        c.drawRoundRect(RectF(fx(38f), fy(30f), fx(108f), fy(72f)), fs(8f), fs(8f), paint(accent, 1f))
        fitText(c, teamShort(s.teamName), fx(73f), fy(52f) + fs(10f), fw(64f), dark, fs(29f), Paint.Align.CENTER)
        fitText(c, s.teamName.trim().uppercase(Locale.ROOT).ifBlank { "-" },
            fx(122f), fy(52f) + fs(11f), fw(225f), Color.WHITE, fs(31f))
        // score + overs peele/safed box me
        fitText(c, "${s.runs}/${s.wickets}", fx(468f), fy(37f) + fs(15f), fw(150f), dark, fs(42f), Paint.Align.CENTER)
        fitText(c, "${s.oversText} OV", fx(462f), fy(74f) + fs(8f), fw(140f), dark, fs(23f), Paint.Align.CENTER)
        // batters beech me, bat mark ke saath, file jaisa centre
        val batLine = "${batterDisplayName(s.striker.name)} ${batterFig(s.striker, true)}"
        val batLine2 = "${batterDisplayName(s.nonStriker.name)} ${batterFig(s.nonStriker)}"
        val bp1 = paint(Color.WHITE, fs(28f))
        val bp2 = paint(muted, fs(24f))
        var sz1 = fs(28f); while (bp1.measureText(batLine) > fw(200f) && sz1 > fs(14f)) { sz1 -= 1f; bp1.textSize = sz1 }
        var sz2 = fs(24f); while (bp2.measureText(batLine2) > fw(200f) && sz2 > fs(12f)) { sz2 -= 1f; bp2.textSize = sz2 }
        val groupW = fw(42f) + maxOf(bp1.measureText(batLine), bp2.measureText(batLine2))
        val gx = fx(705f) - groupW / 2
        c.drawPath(Path().apply {
            moveTo(gx + fw(2f), fy(54f)); lineTo(gx + fw(20f), fy(34f))
            lineTo(gx + fw(27f), fy(30f)); lineTo(gx + fw(31f), fy(34f))
            lineTo(gx + fw(27f), fy(41f)); lineTo(gx + fw(9f), fy(60f)); close()
        }, paint(accent, 1f))
        c.drawText(batLine, gx + fw(42f), fy(37f) + fs(10f), bp1)
        c.drawText(batLine2, gx + fw(42f), fy(70f) + fs(8f), bp2)
        // bowler ball mark ke saath
        val bowlerName = batterDisplayName(s.bowler.name)
        val bnp = paint(Color.WHITE, fs(28f)); bnp.textAlign = Paint.Align.CENTER
        var bsz = fs(28f); while (bnp.measureText(bowlerName) > fw(132f) && bsz > fs(14f)) { bsz -= 1f; bnp.textSize = bsz }
        ballMark(948f - (bnp.measureText(bowlerName) / fw(1f)) / 2 - 20f, 37f, 12f, accent, dark)
        c.drawText(bowlerName, fx(948f), fy(37f) + fs(10f), bnp)
        fitText(c, s.bowler.figuresDashText, fx(948f), fy(70f) + fs(8f), fw(150f), muted, fs(24f), Paint.Align.CENTER)
        // THIS OVER gole, file jaisa (6 bade, zyada ho to chhote)
        fitText(c, "THIS OVER", fx(1200f), fy(26f) + fs(7f), fw(200f), accent, fs(19f), Paint.Align.CENTER)
        val balls = s.thisOver.takeLast(10)
        val small = balls.size > 6
        val r = if (small) 14f else 19f
        val gap = if (small) 32f else 46f
        balls.forEachIndexed { i, v ->
            val cx = 1200f - (balls.size - 1) * gap / 2 + i * gap
            val fill = when (v) {
                "W" -> Color.rgb(224, 49, 63)
                "4", "6" -> Color.rgb(31, 200, 232)
                else -> 0
            }
            val extra = v == "WD" || v == "NB"
            val cp = paint(if (fill != 0) fill else Color.TRANSPARENT, 1f).apply {
                style = if (fill != 0) Paint.Style.FILL else Paint.Style.STROKE
                strokeWidth = fs(2f)
                if (fill == 0) color = if (extra) accent else Color.rgb(143, 163, 204)
            }
            c.drawCircle(fx(cx), fy(63f), fw(r), cp)
            fitText(c, v, fx(cx), fy(63f) + fs(r * 0.42f), fw(r * 1.9f),
                if (v == "4" || v == "6") dark else Color.WHITE,
                fs(if (v.length > 1) r * .85f else r * 1.2f), Paint.Align.CENTER)
        }
        // CRR / NEED box, result par MATCH TIED/RESULT
        val right = when {
            s.matchResult.isNotBlank() || (s.isChase && s.ballsLeft == 0) ->
                if (s.matchResult.contains("TIED")) "MATCH TIED" else "RESULT"
            s.isChase -> "NEED ${s.runsNeeded} OFF ${s.ballsLeft}"
            else -> "CRR " + if (s.legalBalls > 0) String.format(Locale.US, "%.2f", s.crr) else "0.00"
        }
        fitText(c, right, fx(1512f), fy(51f) + fs(12f), fw(224f), dark,
            fs(if (s.isChase || s.matchResult.isNotBlank()) 25f else 36f), Paint.Align.CENTER)
    }


    // v6.95 (Askar SVG code exact, 1920x143, viewBox 0 0 1920 143):
    // purple gradient strip jaisi bheji waisi — design/color/box/
    // border change nahi, safed/kala background nahi (transparent
    // kone), sirf live score text khali boxon me. Bheji PNG asal me
    // JPEG thi safed kono ke saath, isliye usi ka SVG code canvas
    // par exact geometry/rang se banaya hai (assets/purple-strip.svg).
    // [team][cyan score/overs][non-striker][striker bat wala]
    // [bowler][This Over 6 box + NEED/CRR][Cric Cast]
    private fun drawPurpleStrip(c: Canvas, rect: RectF, s: ScoreState) {
        val x = rect.left; val top = rect.top
        val w = rect.width(); val sh = rect.height()
        fun fx(v: Float) = x + w * v / 1920f
        fun fy(v: Float) = top + sh * v / 143f
        fun fs(v: Float) = sh * v / 143f
        fun fw(v: Float) = w * v / 1920f
        fun poly(points: List<Pair<Float, Float>>): Path {
            val pp = Path()
            points.forEachIndexed { i, (px, py) ->
                if (i == 0) pp.moveTo(fx(px), fy(py)) else pp.lineTo(fx(px), fy(py))
            }
            pp.close(); return pp
        }
        val outer = poly(listOf(10f to 36f, 40f to 7f, 1881f to 7f, 1913f to 43f,
            1913f to 99f, 1881f to 135f, 40f to 135f, 10f to 106f))
        // bg gradient #3a1872 -> #27104f -> #170a33 (code jaisa)
        c.drawPath(outer, paint(Color.rgb(39, 16, 79), 1f).apply {
            shader = LinearGradient(0f, fy(0f), 0f, fy(143f),
                intArrayOf(Color.rgb(58, 24, 114), Color.rgb(39, 16, 79),
                    Color.rgb(23, 10, 51)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        })
        c.save(); c.clipPath(outer)
        c.drawRect(fx(0f), fy(7f), fx(1920f), fy(51f),
            paint(Color.argb(11, 255, 255, 255), 1f))
        c.drawPath(poly(listOf(1745f to 7f, 1913f to 7f, 1913f to 135f, 1700f to 135f)),
            paint(Color.argb(115, 13, 6, 34), 1f))
        val edgeShader = LinearGradient(fx(10f), 0f, fx(1913f), 0f,
            intArrayOf(Color.rgb(240, 79, 216), Color.rgb(139, 108, 255),
                Color.rgb(34, 224, 242)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(poly(listOf(1737f to 7f, 1745f to 7f, 1700f to 135f, 1692f to 135f)),
            paint(Color.rgb(139, 108, 255), 1f).apply {
                shader = edgeShader; alpha = 204 })
        c.restore()
        // kinari: edge gradient, stroke-width 4, round join (code jaisa)
        c.drawPath(outer, paint(Color.rgb(139, 108, 255), 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = fs(4f)
            strokeJoin = Paint.Join.ROUND; shader = edgeShader })
        // cyan score box
        c.drawPath(poly(listOf(345f to 11f, 551f to 11f, 530f to 71f,
            551f to 131f, 324f to 131f, 324f to 35f)),
            paint(Color.rgb(87, 216, 245), 1f).apply {
                shader = LinearGradient(0f, fy(11f), 0f, fy(131f),
                    Color.rgb(166, 244, 255), Color.rgb(87, 216, 245),
                    Shader.TileMode.CLAMP) })
        // batsman + This Over box, border #8058ee width 2.5
        fun box(points: List<Pair<Float, Float>>, hi: Int, lo: Int) {
            val pp = poly(points)
            c.drawPath(pp, paint(lo, 1f).apply {
                shader = LinearGradient(0f, fy(17f), 0f, fy(125f),
                    hi, lo, Shader.TileMode.CLAMP) })
            c.drawPath(pp, paint(Color.rgb(128, 88, 238), 1f).apply {
                style = Paint.Style.STROKE; strokeWidth = fs(2.5f) })
        }
        box(listOf(555f to 35f, 573f to 17f, 782f to 17f, 804f to 39f,
            804f to 103f, 782f to 125f, 573f to 125f, 555f to 107f),
            Color.rgb(40, 33, 122), Color.rgb(22, 16, 70))
        box(listOf(811f to 35f, 829f to 17f, 1042f to 17f, 1063f to 39f,
            1063f to 103f, 1042f to 125f, 829f to 125f, 811f to 107f),
            Color.rgb(101, 24, 136), Color.rgb(58, 11, 80))
        box(listOf(1287f to 71f, 1309f to 17f, 1689f to 17f, 1710f to 71f,
            1689f to 125f, 1309f to 125f),
            Color.rgb(40, 33, 122), Color.rgb(22, 16, 70))
        // bat icon striker box me, code transform translate(827,62) rotate(-45)
        c.save(); c.translate(fx(827f), fy(62f)); c.rotate(-45f)
        c.drawRect(0f, fs(-12f), fw(30f), 0f, paint(Color.WHITE, 1f))
        c.drawRect(fw(34f), fs(-12f), fw(43f), 0f, paint(Color.WHITE, 1f))
        c.restore()
        // This Over cyan gola + 6 ball box (code jagah/size exact)
        c.drawCircle(fx(1331f), fy(46f), fw(14f), paint(Color.rgb(34, 211, 238), 1f))
        val ballXs = listOf(1326f, 1385f, 1444f, 1502f, 1561f, 1620f)
        ballXs.forEach { bx ->
            val r = RectF(fx(bx), fy(74f), fx(bx + 48f), fy(116f))
            c.drawRoundRect(r, fs(9f), fs(9f), paint(Color.rgb(14, 10, 48), 1f))
            c.drawRoundRect(r, fs(9f), fs(9f),
                paint(Color.rgb(128, 88, 238), 1f).apply {
                    style = Paint.Style.STROKE; strokeWidth = fs(2f) })
        }
        // Cric / Cast — code jagah, font-size 42, safed/peela
        val brand = paint(Color.WHITE, fs(42f)).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER }
        c.drawText("Cric", fx(1810f), fy(66f), brand)
        brand.color = Color.rgb(255, 196, 0)
        c.drawText("Cast", fx(1810f), fy(111f), brand)
        if (!s.scoreStarted) return // saaf khali, fake score nahi
        val ink = Color.rgb(23, 10, 51)
        val cyan = Color.rgb(87, 216, 245)
        val muted = Color.rgb(210, 190, 255)
        // team naam baayein khali hisse me, lamba ho to do line
        drawTeamName(c, s.teamName,
            RectF(fx(38f), fy(22f), fx(312f), fy(120f)), Color.WHITE, fs(40f))
        // cyan box: score bada, overs neeche
        fitText(c, "${s.runs}/${s.wickets}", fx(437f), fy(80f), fw(190f),
            ink, fs(56f), Paint.Align.CENTER)
        fitText(c, "${s.oversText} OV", fx(437f), fy(118f), fw(170f),
            ink, fs(32f), Paint.Align.CENTER)
        // box1 non-striker, box2 striker (bat nishan wala)
        fitText(c, batterDisplayName(s.nonStriker.name), fx(679f), fy(62f),
            fw(225f), Color.WHITE, fs(32f), Paint.Align.CENTER)
        fitText(c, batterFig(s.nonStriker), fx(679f), fy(104f),
            fw(200f), muted, fs(34f), Paint.Align.CENTER)
        fitText(c, batterDisplayName(s.striker.name), fx(952f), fy(62f),
            fw(205f), Color.WHITE, fs(32f), Paint.Align.CENTER)
        fitText(c, batterFig(s.striker, true), fx(952f), fy(104f),
            fw(200f), cyan, fs(34f), Paint.Align.CENTER)
        // bowler naam + figures beech khali hisse me
        fitText(c, batterDisplayName(s.bowler.name), fx(1175f), fy(62f),
            fw(205f), Color.WHITE, fs(30f), Paint.Align.CENTER)
        fitText(c, s.bowler.figuresDashText, fx(1175f), fy(104f),
            fw(200f), muted, fs(32f), Paint.Align.CENTER)
        // This Over box upar: NEED/OFF, CRR/PROJ ya result
        val topLine = when {
            s.matchResult.isNotBlank() || (s.isChase && s.ballsLeft == 0) ->
                if (s.matchResult.contains("TIED")) "MATCH TIED" else "RESULT"
            s.inningsBreak -> "TARGET ${s.target}"
            s.isChase -> "NEED ${s.runsNeeded} OFF " +
                if (s.totalOversKnown) "${s.ballsLeft}" else "-"
            s.legalBalls > 0 -> "CRR " + String.format(Locale.US, "%.2f", s.crr) +
                if (s.totalOversKnown) "  PROJ ${s.projected}" else ""
            else -> "CRR -"
        }
        fitText(c, topLine, fx(1532f), fy(58f), fw(320f),
            Color.rgb(255, 196, 0), fs(34f), Paint.Align.CENTER)
        // This Over asal ball, 4/6 cyan, W laal (purani strip jaisa)
        s.thisOver.takeLast(6).forEachIndexed { i, code ->
            val bx = ballXs[i]
            val r = RectF(fx(bx), fy(74f), fx(bx + 48f), fy(116f))
            val fill = when (code) {
                "4", "6" -> Color.rgb(34, 211, 238)
                "W" -> Color.rgb(220, 38, 38)
                else -> 0 }
            if (fill != 0) c.drawRoundRect(r, fs(9f), fs(9f), paint(fill, 1f))
            fitTextCentered(c, code, r, fw(44f),
                if (code == "4" || code == "6") ink else Color.WHITE,
                if (code.length > 1) fs(24f) else fs(30f))
        }
    }


    // v6.95 (Askar file criccast_strip_1_k0aj.html + chat code):
    // black_red background asal PNG same-to-same (2290x169,
    // transparent kone, safed background nahi), sirf live text
    // code wali jagah par. Sample AUSTRALIA/Head/Bumrah fake
    // score app me nahi — asal CricHeroes data hi aayega.
    private fun drawBlackRedStrip(c: Canvas, rect: RectF, s: ScoreState) {
        val bmp = blackRedStripBitmap ?: return
        c.drawBitmap(bmp, null, rect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        if (!s.scoreStarted) return // saaf khali, fake score nahi
        val x = rect.left; val top = rect.top
        val w = rect.width(); val sh = rect.height()
        fun fx(v: Float) = x + w * v / 2290f
        fun fy(v: Float) = top + sh * v / 169f
        fun fs(v: Float) = sh * v / 169f
        fun fw(v: Float) = w * v / 2290f
        // code dominant-baseline central hai: baseline = y + size*0.35
        fun txt(vx: Float, vy: Float, text: String, size: Float,
                color: Int, maxW: Float, align: Paint.Align) {
            val pp = paint(color, fs(size)).apply {
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
                textAlign = align }
            var sz = fs(size)
            while (pp.measureText(text) > fw(maxW) && sz > 8f) {
                sz -= 1f; pp.textSize = sz }
            c.drawText(text, fx(vx), fy(vy) + sz * 0.35f, pp)
        }
        val grey = Color.rgb(204, 204, 204)
        txt(270f, 62f, s.teamName.trim().uppercase(Locale.ROOT).ifBlank { "-" },
            50f, Color.WHITE, 480f, Paint.Align.CENTER)
        txt(270f, 118f,
            if (s.isChase) "Target ${s.target}" else "1st Innings",
            28f, grey, 420f, Paint.Align.CENTER)
        txt(635f, 65f, "${s.runs}/${s.wickets}", 56f,
            Color.WHITE, 240f, Paint.Align.CENTER)
        txt(622f, 120f, "${s.oversText} ov", 30f,
            Color.WHITE, 220f, Paint.Align.CENTER)
        txt(785f, 62f,
            "${batterDisplayName(s.striker.name)} ${batterFig(s.striker, true)}",
            30f, Color.WHITE, 285f, Paint.Align.LEFT)
        txt(785f, 112f,
            "${batterDisplayName(s.nonStriker.name)} ${batterFig(s.nonStriker)}",
            30f, grey, 285f, Paint.Align.LEFT)
        txt(1090f, 62f, batterDisplayName(s.bowler.name), 32f,
            Color.WHITE, 250f, Paint.Align.LEFT)
        txt(1090f, 112f, s.bowler.figuresText, 30f,
            grey, 250f, Paint.Align.LEFT)
        s.thisOver.takeLast(6).forEachIndexed { i, code ->
            txt(1391f + i * 49f, 111f, code, 26f,
                when (code) {
                    "4", "6" -> Color.rgb(255, 210, 0)
                    "W" -> Color.rgb(255, 64, 48)
                    else -> Color.WHITE },
                46f, Paint.Align.CENTER)
        }
        val need = s.runsNeeded; val left = s.ballsLeft
        val line1: String; val line2: String
        when {
            s.matchResult.isNotBlank() || (s.isChase && left == 0) -> {
                line1 = if (s.matchResult.contains("TIED")) "MATCH TIED" else "RESULT"
                line2 = ""
            }
            s.isChase -> {
                line1 = "Need $need off " + if (s.totalOversKnown) "$left" else "-"
                line2 = if (s.totalOversKnown && left > 0)
                    "RRR " + String.format(Locale.US, "%.2f", need * 6.0 / left) else ""
            }
            else -> {
                line1 = "CRR " + if (s.legalBalls > 0)
                    String.format(Locale.US, "%.2f", s.crr) else "-"
                line2 = if (s.totalOversKnown && s.legalBalls > 0)
                    "Proj. ${s.projected}" else ""
            }
        }
        txt(1870f, 58f, line1, 34f, Color.WHITE, 340f, Paint.Align.CENTER)
        if (line2.isNotBlank())
            txt(1860f, 112f, line2, 34f, Color.WHITE, 340f, Paint.Align.CENTER)
    }

    // v6.87 (Askar code exact, viewBox 1080x80): purple-cyan
    // strip asal image background, safed bilkul nahi, sirf
    // live text code wali jagah par. Dusra batter box striker
    // hai (code me bat nishan wahi hai).




    /** v6.64 (Askar): blue Marudi strip reference jaisi sahi —
     *  baaya kone beech me nukeeela, daaya kone upar nukeeela,
     *  hisse angled, kuch kata nahi, sirf live values badalte hain:
     *  [blue team][white score][navy batters|bowler][blue THIS OVER][orange NEED/OFF] */



    /** v6.67 (Askar ki nayi strip): blue/white/orange, gol kone,
     *  hisse jude hue gap nahi, kuch kata nahi, size 1920x200:
     *  [blue team][white score][navy batters|bowler][blue THIS OVER][orange NEED/OFF] */

    /** v6.18 Emerald Teal strip (Askar approved photo 3, clean HD). */


    /** v6.41 (Askar): sab strips me bat nishan chhota aur bold —
     *  lamba patla nishan nahi. x = nishan ka baaya kinara,
     *  yBottom = naam ki baseline ke paas neeche wala sira. */
    private fun drawBatMark(c: Canvas, x: Float, yBottom: Float, sh: Float, color: Int) {
        val bp = paint(color, 1f).apply {
            strokeWidth = sh * 0.090f; strokeCap = Paint.Cap.ROUND }
        c.drawLine(x, yBottom, x + sh * 0.10f, yBottom - sh * 0.15f, bp)
        c.drawLine(x + sh * 0.10f, yBottom - sh * 0.15f,
            x + sh * 0.135f, yBottom - sh * 0.20f,
            paint(color, 1f).apply {
                strokeWidth = sh * 0.050f; strokeCap = Paint.Cap.ROUND })
    }

    /** v6.35 Neon Purple strip — Askar ki bheji photo jaisi hi,
     *  design change nahi, sirf live values asli aate hain:
     *  [TEAM A][score/ov][batter][batter][bowler][NEED][THIS OVER gole][brand]
     *  TARGET aur TEAM B hata diye (Askar, v6.36) — wahan THIS OVER ke 6 gole. */

    /** Clean blank strip before the first real score arrives (v4.6). */
    private fun drawEmptyStrip(c: Canvas, rect: RectF, pal: Palette) {
        val totalH = rect.height()
        val tabH = totalH * 0.24f
        val top = rect.top + tabH * 0.72f
        val bottom = rect.bottom
        val sh = bottom - top
        val x = rect.left; val totalW = rect.width()
        val slant = sh * 0.22f
        val radius = sh * 0.46f
        c.drawRoundRect(RectF(x, top + sh * 0.06f, rect.right, bottom + sh * 0.06f),
            radius, radius, paint(Color.argb(100, 0, 0, 0), 1f))
        val body = paint(pal.bodyLo, 1f).apply {
            shader = LinearGradient(x, top, x, bottom,
                pal.bodyHi, pal.bodyLo, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(RectF(x, top, rect.right, bottom), radius, radius, body)
        // score block + innings block, both blank (wahi jagah jo live strip me hai)
        segment(c, x + totalW * 0.195f, x + totalW * 0.277f + slant, top, bottom, slant,
            pal.accent, pal.accentDeep)
        segment(c, x + totalW * 0.745f, x + totalW * 0.885f + slant, top, bottom, slant,
            pal.accent, pal.accentDeep)
        // LIVE tab bakse ke beech me
        val tabW = totalW * 0.105f
        val tabCx = x + totalW * 0.50f
        val tab = Path().apply {
            moveTo(tabCx - tabW / 2, top + sh * 0.10f)
            lineTo(tabCx - tabW * 0.38f, rect.top + tabH * 0.10f)
            quadTo(tabCx - tabW * 0.34f, rect.top, tabCx - tabW * 0.24f, rect.top)
            lineTo(tabCx + tabW * 0.24f, rect.top)
            quadTo(tabCx + tabW * 0.34f, rect.top, tabCx + tabW * 0.38f, rect.top + tabH * 0.10f)
            lineTo(tabCx + tabW / 2, top + sh * 0.10f)
            close()
        }
        c.drawPath(tab, paint(pal.accent, 1f).apply {
            shader = LinearGradient(tabCx, rect.top, tabCx, top + sh * 0.10f,
                pal.accent, pal.accentDeep, Shader.TileMode.CLAMP)
        })
        c.drawCircle(tabCx - tabW * 0.20f, rect.top + tabH * 0.36f, tabH * 0.17f,
            paint(Color.rgb(220, 38, 38), 1f))
        fitText(c, "LIVE", tabCx + tabW * 0.10f, rect.top + tabH * 0.54f,
            tabW * 0.52f, pal.accentText, tabH * 0.52f, Paint.Align.CENTER)
        fitText(c, "-", x + totalW * 0.236f + slant / 2, top + sh * 0.68f,
            totalW * 0.10f, pal.accentText, sh * 0.52f, Paint.Align.CENTER)
        fitText(c, "-", x + totalW * 0.815f + slant / 2, top + sh * 0.68f,
            totalW * 0.10f, pal.accentText, sh * 0.52f, Paint.Align.CENTER)
        // daayein CricCast logo
        val logoCx = x + totalW * 0.941f
        val logoBallR = sh * 0.17f
        val logoBallCy = top + sh * 0.32f
        c.drawCircle(logoCx, logoBallCy, logoBallR, paint(Color.WHITE, 1f))
        val seamE = paint(Color.rgb(160, 30, 30), 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = sh * 0.016f
        }
        c.drawArc(RectF(logoCx - logoBallR * 0.55f, logoBallCy - logoBallR,
            logoCx + logoBallR * 1.25f, logoBallCy + logoBallR), 110f, 140f, false, seamE)
        c.drawArc(RectF(logoCx - logoBallR * 1.25f, logoBallCy - logoBallR,
            logoCx + logoBallR * 0.55f, logoBallCy + logoBallR), -70f, 140f, false, seamE)
        val logoSize = sh * 0.34f
        val cricP = paint(Color.WHITE, logoSize)
        val castP = paint(pal.secondary, logoSize)
        val logoW = cricP.measureText("Cric") + castP.measureText("Cast")
        val logoScale = min(1f, totalW * 0.112f / logoW)
        cricP.textSize = logoSize * logoScale; castP.textSize = logoSize * logoScale
        val logoX = logoCx - logoW * logoScale / 2
        c.drawText("Cric", logoX, top + sh * 0.86f, cricP)
        c.drawText("Cast", logoX + cricP.measureText("Cric"), top + sh * 0.86f, castP)
        c.drawRoundRect(RectF(x + sh * 0.008f, top + sh * 0.008f,
            rect.right - sh * 0.008f, bottom - sh * 0.008f),
            radius, radius, lightYellowBorder(sh * 0.014f))
    }

    private fun shortName(name: String, max: Int = 18): String {
        val n = name.trim().uppercase(Locale.ROOT)
        return when {
            n.isEmpty() -> "-"
            n.length > max -> n.take(max - 1).trimEnd() + "…"
            else -> n
        }
    }

    /**
     * Navy Yellow Live strip (v4.4, Askar's design photo 2026-12-16):
     * [CricCast logo] [yellow: score + overs] [navy: bat icon + batters]
     * [divider] [ball icon + bowler] [yellow: THIS OVER circles]
     * [navy: CRR / OVR], yellow LIVE tab on top centre. The tab lives
     * inside [rect] so it is never clipped; live values are text, blank
     * data shows "-".
     */
    private fun drawStripPro(c: Canvas, rect: RectF, s: ScoreState, pal: Palette) {
        // v6.3: rang matching set se — layout/niyam sab jyon ke tyon
        val yellow = pal.accent
        val yellowDeep = pal.accentDeep
        val ink = pal.accentText
        val totalH = rect.height()
        val tabH = totalH * 0.24f
        val top = rect.top + tabH * 0.72f
        val bottom = rect.bottom
        val sh = bottom - top
        val x = rect.left; val totalW = rect.width()
        val slant = sh * 0.22f
        // team | score | batters | bowler | this over | innings | logo
        // v5.9 (Askar photo 2026-12-18): baayein team short box + naam
        // ek line me, peela score, batsman, bowler figures 0-7 (0.5),
        // "This Over" likha upar gole neeche, peeli patti me ek line
        // NEED 22 OFF 31, daayein CricCast logo.
        // v6.1 (Askar): runs (balls) wala hissa thoda sa aage
        // sarakaya (batters/bowler ki seema 0.485 -> 0.465) taaki
        // bowler wali jagah zyada ho jaye — bowler ka naam/figures
        // saaf poore dikhein, katein nahi.
        // Askar aur sudhar (preview, update abhi nahi): run thoda
        // aur sarakaya (seema 0.465 -> 0.445), This Over wale hisse
        // me jagah badhayi (0.115 -> 0.145 chaudi) taaki gole saaf
        // bade dikhein, chipkein nahi. Jagah team/score/innings
        // hisso se halki li, bowler jagah pehle se zyada hi rakhi.
        val b = floatArrayOf(0f, 0.195f, 0.277f, 0.445f, 0.600f, 0.745f, 0.885f, 1.0f)
        fun bx(i: Int) = x + totalW * b[i]
        fun segW(i: Int) = bx(i + 1) - bx(i)
        val radius = sh * 0.46f
        val seam = paint(Color.rgb(160, 30, 30), 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = sh * 0.016f
        }

        // shadow + navy body with yellow rim
        c.drawRoundRect(RectF(x, top + sh * 0.06f, rect.right, bottom + sh * 0.06f),
            radius, radius, paint(Color.argb(100, 0, 0, 0), 1f))
        val body = paint(pal.bodyLo, 1f).apply {
            shader = LinearGradient(x, top, x, bottom,
                pal.bodyHi, pal.bodyLo, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(RectF(x, top, rect.right, bottom), radius, radius, body)

        // yellow angled blocks: score and innings (NEED/FIRST INNINGS)
        segment(c, bx(1), bx(2) + slant, top, bottom, slant, yellow, yellowDeep)
        segment(c, bx(5), bx(6) + slant, top, bottom, slant, yellow, yellowDeep)

        // LIVE tab, top centre, inside rect
        val tabW = totalW * 0.105f
        val tabCx = x + totalW * 0.50f
        val tab = Path().apply {
            moveTo(tabCx - tabW / 2, top + sh * 0.10f)
            lineTo(tabCx - tabW * 0.38f, rect.top + tabH * 0.10f)
            quadTo(tabCx - tabW * 0.34f, rect.top, tabCx - tabW * 0.24f, rect.top)
            lineTo(tabCx + tabW * 0.24f, rect.top)
            quadTo(tabCx + tabW * 0.34f, rect.top, tabCx + tabW * 0.38f, rect.top + tabH * 0.10f)
            lineTo(tabCx + tabW / 2, top + sh * 0.10f)
            close()
        }
        val tabPaint = paint(yellow, 1f).apply {
            shader = LinearGradient(tabCx, rect.top, tabCx, top + sh * 0.10f,
                yellow, yellowDeep, Shader.TileMode.CLAMP)
        }
        c.drawPath(tab, tabPaint)
        c.drawCircle(tabCx - tabW * 0.20f, rect.top + tabH * 0.36f, tabH * 0.17f,
            paint(Color.rgb(220, 38, 38), 1f))
        fitText(c, "LIVE", tabCx + tabW * 0.10f, rect.top + tabH * 0.54f,
            tabW * 0.52f, ink, tabH * 0.52f, Paint.Align.CENTER)

        // 1) Baayein v5.9 photo jaisa: chhota short box (U11) + team
        // naam ek hi line me safed bada (UMRANI 11). Naam lamba ho to
        // akshar apne aap chhote hokar box ke andar rahenge, katenge nahi.
        val teamName = s.teamName.trim().uppercase(Locale.ROOT).ifBlank { "-" }
        val teamWords = teamName.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val shortName = when {
            teamWords.isEmpty() -> "-"
            teamWords.size > 1 && teamWords.last().all { it.isDigit() } ->
                teamWords.first().take(1) + teamWords.last()
            teamWords.size > 1 ->
                teamWords.take(3).joinToString("") { it.take(1) }
            else -> teamWords[0].take(3)
        }
        val boxL = bx(0) + totalW * 0.010f
        val boxW = totalW * 0.052f
        val boxRect = RectF(boxL, top + sh * 0.14f, boxL + boxW, bottom - sh * 0.14f)
        c.drawRoundRect(boxRect, sh * 0.16f, sh * 0.16f,
            paint(pal.bodyLo, 1f))
        val boxRing = paint(pal.accent, 1f).apply { alpha = 170 }.apply {
            style = Paint.Style.STROKE; strokeWidth = sh * 0.016f
        }
        c.drawRoundRect(boxRect, sh * 0.16f, sh * 0.16f, boxRing)
        // v6.0 (Askar): short naam box ke bilkul beechon-beech.
        fitTextCentered(c, shortName, boxRect, boxW * 0.86f, pal.secondary, sh * 0.40f)
        val teamX = boxL + boxW + totalW * 0.010f
        drawTeamName(c, teamName,
            RectF(teamX, top + sh * 0.04f,
                bx(1) - totalW * 0.004f, bottom - sh * 0.04f),
            Color.WHITE, sh * 0.38f, Paint.Align.LEFT)

        // 2) Score block (yellow): big score / (overs Ov)
        val scoreCx = (bx(1) + bx(2)) / 2 + slant / 2
        fitText(c, "${s.runs}/${s.wickets}", scoreCx, top + sh * 0.58f,
            segW(1) * 0.94f, ink, sh * 0.52f, Paint.Align.CENTER)
        fitText(c, "(${s.oversText})", scoreCx, top + sh * 0.88f,
            segW(1) * 0.92f, ink, sh * 0.28f, Paint.Align.CENTER)

        // 3) Batters: bat icon, striker star, name, runs (balls)
        // v5.2 (Askar): bat ka chhota nishan sirf striker (jo khel
        // raha hai) ke naam ke aage, bada bat nahi.
        // v6.0 (Askar): naam usi jagah thode bade, bat nishan halka
        // sa aur chhota. Nishan chhota hone se naam pehle shuru
        // hota hai, jagah bhi zyada milti hai.
        val batX = bx(2) + totalW * 0.028f
        // v6.1 (Askar): bat ka symbol thoda bold aur chauda, saaf
        // dikhe — stroke mota aur blade halki lambi/chaudi, lekin
        // naam (batX) se pehle hi khatm, naam par nahi chadhta.
        val batIconX = batX - totalW * 0.016f
        drawBatMark(c, batIconX, top + sh * 0.49f, sh, pal.secondary)
        val st = s.striker; val ns = s.nonStriker
        // v5.1: naam na mile to sirf "-" — saath me fake 0 (0) nahi
        // v5.9: naam ki jagah runs (balls) wali jagah chhod kar —
        // pehle lamba naam runs ke upar chadh jata tha.
        // v6.0: naam ke akshar bade (0.32/0.30 -> 0.38/0.36), runs
        // ki jagah thodi kam rakhi taaki naam ko chaudi jagah mile;
        // lamba naam batterDisplayName se photo jaisa chhota roop
        // (B. HARPALIYA) leta hai, isliye akshar bade rahte hain.
        val batNameW = bx(3) - totalW * 0.014f - segW(2) * 0.30f - batX
        // v6.14 (Askar): batsman aur bowler thoda niche, design baki
        // pehle jaisa — upar wali line zyada, neeche wali halki niche
        // taaki strip ke neeche kinare se na takraye.
        fitText(c, batterDisplayName(st.name),
            batX, top + sh * 0.50f, batNameW, Color.WHITE, sh * 0.38f)
        fitText(c, batterDisplayName(ns.name),
            batX, top + sh * 0.88f, batNameW, Color.WHITE, sh * 0.36f)
        fitText(c, batterFig(st),
            bx(3) - totalW * 0.008f, top + sh * 0.50f,
            segW(2) * 0.30f, pal.secondary, sh * 0.38f, Paint.Align.RIGHT)
        fitText(c, batterFig(ns),
            bx(3) - totalW * 0.008f, top + sh * 0.88f,
            segW(2) * 0.30f, pal.secondary, sh * 0.36f, Paint.Align.RIGHT)

        // divider between batters and bowler
        c.drawRect(bx(3) - sh * 0.012f, top + sh * 0.18f, bx(3) + sh * 0.012f,
            bottom - sh * 0.18f, paint(pal.accent, 1f))

        // 4) Bowler (v5.9 photo): ball nishan + naam upar, figures
        // neeche 0-7 (0.5) type me safed bade. Figures na milein to "-".
        val bowlIconCx = bx(3) + totalW * 0.020f
        val bowlIconCy = top + sh * 0.35f
        val bowlR = sh * 0.13f
        c.drawCircle(bowlIconCx, bowlIconCy, bowlR, paint(pal.accent, 1f))
        c.drawArc(RectF(bowlIconCx - bowlR * 0.55f, bowlIconCy - bowlR,
            bowlIconCx + bowlR * 1.25f, bowlIconCy + bowlR), 110f, 140f, false, seam)
        val bowlX = bx(3) + totalW * 0.036f
        // v6.1: jagah badhi hai, isliye bowler naam ke akshar bhi
        // halke bade (0.32 -> 0.34) — lamba naam ab bhi fit hokar
        // poora dikhega, katega nahi.
        fitText(c, if (s.bowler.name.isBlank()) "-" else shortName(s.bowler.name, 15),
            bowlX, top + sh * 0.45f, bx(4) - bowlX - totalW * 0.004f,
            Color.WHITE, sh * 0.34f)
        fitText(c, if (s.bowler.name.isBlank()) "-" else s.bowler.figuresDashText,
            bowlX, top + sh * 0.89f, bx(4) - bowlX - totalW * 0.004f,
            pal.secondary, sh * 0.34f)

        // divider between bowler and this over
        c.drawRect(bx(4) - sh * 0.010f, top + sh * 0.18f, bx(4) + sh * 0.010f,
            bottom - sh * 0.18f, paint(Color.argb(140, 140, 180, 240), 1f))

        // 5) This Over (v5.9 photo): upar "This Over" likha, neeche
        // gole — aam gend safed gola kala akshar, 4 hara, 6 peela,
        // W laal. Gend na hui ho to khali gola.
        val overCx = (bx(4) + bx(5)) / 2
        fitText(c, "This Over", overCx, top + sh * 0.34f,
            segW(4) * 0.94f, pal.muted, sh * 0.28f,
            Paint.Align.CENTER)
        // Askar (preview, update abhi nahi): gole chhote mat karo,
        // size wahi bada rakho aur hamesha 6 box hi rakho. Wide/
        // no-ball se gendein 6 se zyada hon to sabse pehle/aage
        // wali gend ka box hat jaye; peeche ki nayi gendein update
        // hoti rahein — matlab hamesha aakhiri 6 gendein dikhein.
        val balls = s.thisOver.takeLast(6)
        val slots = 6
        val goleLeft = bx(4) + totalW * 0.003f
        val goleW = segW(4) - totalW * 0.006f
        val slotW = goleW / slots
        val r = min(slotW * 0.48f, sh * 0.27f)
        val cy = top + sh * 0.69f
        for (i in 0 until slots) {
            val cx = goleLeft + slotW * i + slotW / 2
            val code = balls.getOrNull(i)
            val bg = when (code) {
                null -> Color.rgb(10, 14, 24)
                "4" -> Color.rgb(22, 163, 74)
                "6" -> Color.rgb(255, 196, 0)
                "W" -> Color.rgb(220, 38, 38)
                else -> Color.WHITE
            }
            c.drawCircle(cx, cy, r, paint(bg, 1f))
            val ring = paint(pal.accent, 1f).apply { alpha = 170 }.apply {
                style = Paint.Style.STROKE; strokeWidth = sh * 0.012f
            }
            c.drawCircle(cx, cy, r, ring)
            if (code != null) {
                val label = when (code) { "WD" -> "wd"; "NB" -> "nb"; else -> code }
                fitText(c, label, cx, cy + r * 0.40f, r * 1.9f,
                    if (code == "4" || code == "W") Color.WHITE else Color.rgb(10, 16, 32),
                    r * 1.10f, Paint.Align.CENTER)
            }
        }

        // 6) Peeli patti (v5.9 photo): ek hi line me bade kale akshar —
        // dusri innings me NEED 22 OFF 31, pehli me FIRST INNINGS.
        val innCx = (bx(5) + bx(6)) / 2 + slant / 2
        fitText(c,
            if (s.isChase) "NEED ${s.runsNeeded} OFF ${s.ballsLeft}"
            else "FIRST INNINGS",
            innCx, top + sh * 0.66f, segW(5) * 0.96f, ink, sh * 0.42f,
            Paint.Align.CENTER)

        // 7) Daayein aakhiri hissa: sirf CricCast logo — ball upar,
        // CricCast neeche, bada saaf.
        val logoCx = bx(6) + segW(6) / 2
        val logoBallR = sh * 0.17f
        val logoBallCy = top + sh * 0.32f
        c.drawCircle(logoCx, logoBallCy, logoBallR, paint(Color.WHITE, 1f))
        c.drawArc(RectF(logoCx - logoBallR * 0.55f, logoBallCy - logoBallR,
            logoCx + logoBallR * 1.25f, logoBallCy + logoBallR), 110f, 140f, false, seam)
        c.drawArc(RectF(logoCx - logoBallR * 1.25f, logoBallCy - logoBallR,
            logoCx + logoBallR * 0.55f, logoBallCy + logoBallR), -70f, 140f, false, seam)
        val logoSize = sh * 0.34f
        val cricP = paint(Color.WHITE, logoSize)
        val castP = paint(pal.secondary, logoSize)
        val logoW = cricP.measureText("Cric") + castP.measureText("Cast")
        val logoScale = min(1f, segW(6) * 0.72f / logoW)
        cricP.textSize = logoSize * logoScale; castP.textSize = logoSize * logoScale
        val logoX = logoCx - logoW * logoScale / 2
        c.drawText("Cric", logoX, top + sh * 0.86f, cricP)
        c.drawText("Cast", logoX + cricP.measureText("Cric"), top + sh * 0.86f, castP)

        c.drawRoundRect(RectF(x + sh * 0.008f, top + sh * 0.008f,
            rect.right - sh * 0.008f, bottom - sh * 0.008f),
            radius, radius, lightYellowBorder(sh * 0.014f))
    }



    /**
     * Player cards stacked above the strip: left = NEW BATSMAN over OUT,
     * right = BOWLER RETURN. NEW BOWLER (v4.8) is the wide navy-yellow
     * patti from Askar's ChatGPT design photo, full width above the strip.
     */
    private fun drawPlayerCards(
        c: Canvas, w: Float, h: Float, margin: Float, cardsBottom: Float,
        cards: List<PlayerCard>, theme: StripTheme
    ) {
        // v5.0: batsman/bowler/wicket — sab card Askar ki di hui ek hi
        // navy/peela design patti me; purana Blue card kahin nahi khulta.
        val bh = h * 0.185f
        // v6.15 (Askar photo): batsman card bahut upar tha — ab
        // niche sarka kar Flip/zoom wali jagah ke paas, strip ke
        // upar. Flip upar Mic ke paas chala gaya, Zoom card ke
        // neeche rahega. Card design bilkul pehle jaisa.
        // v6.56 (Askar): ek time par ek hi card saaf dikhega,
        // card ek ke upar ek overlap nahi honge.
        val oneCard = cards.takeLast(1)
        var bottom = min(cardsBottom, h * 0.60f)
        // v5.3 (Askar photo): card poori screen me mat failao — photo
        // jitna hi beech me rakho, aas-paas camera dikhe.
        val cardW = w * 0.68f
        val cardLeft = (w - cardW) / 2f
        for (card in oneCard.asReversed()) {
            drawDesignPatti(c, RectF(cardLeft, bottom - bh, cardLeft + cardW, bottom), card, theme)
            bottom -= bh + h * 0.014f
        }
    }

    /**
     * v4.8/v5.0 design patti (Askar's ChatGPT design) — NEW BATSMAN,
     * NEW BOWLER, WICKET, BOWLER RETURN sab isi ek design me: angled blue
     * CricCast block, yellow NEW BOWLER block, big bowler name on navy
     * with a ball at right; below, a navy stats bar with only the real
     * match figures (Overs / Wickets / Runs / Economy). Blank = "-",
     * career numbers are never invented.
     */
    private fun drawDesignPatti(c: Canvas, rect: RectF, card: PlayerCard, theme: StripTheme) {
        // v5.2 photo card: upar chhota badge (This Match / New Bowler),
        // bada naam, beech shield + team, daayein peela bada number,
        // neeche stats patti. CRIC CAST branding, asal data, blank "-".
        // v6.3: card bhi chuni strip ke colour matching me
        val pal = palette
        val yellow = pal.accent
        val yellowDeep = pal.accentDeep
        val ink = pal.accentText
        val w = rect.width(); val h = rect.height()
        val topH = h * 0.60f
        val top = rect.top; val bottom = rect.top + topH
        val slant = topH * 0.30f
        c.drawRoundRect(RectF(rect.left, top + h * 0.03f, rect.right, rect.bottom + h * 0.03f),
            topH * 0.22f, topH * 0.22f, paint(Color.argb(100, 0, 0, 0), 1f))
        val body = paint(pal.bodyLo, 1f).apply {
            shader = LinearGradient(rect.left, top, rect.left, bottom,
                pal.bodyHi, pal.bodyLo, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(RectF(rect.left, top, rect.right, bottom), topH * 0.22f, topH * 0.22f, body)
        // daayein peela bada number block
        val bigX = rect.left + w * 0.795f
        segment(c, bigX, rect.right, top, bottom, slant, yellow, yellowDeep)
        val bigCx = (bigX + rect.right) / 2 + slant / 2
        fitText(c, card.bigValue.ifBlank { "-" }, bigCx, top + topH * 0.62f,
            w * 0.17f, ink, topH * 0.52f, Paint.Align.CENTER)
        fitText(c, card.bigLabel, bigCx, top + topH * 0.90f,
            w * 0.17f, ink, topH * 0.24f, Paint.Align.CENTER)
        // badge chhota upar, bat/ball nishan ke saath
        val wicket = card.badge.contains("Wicket", true) || card.badge == "OUT"
        val badgeColor = if (wicket) Color.rgb(248, 113, 113) else pal.secondary
        val isBowler = card.side == 1
        val iconCx = rect.left + w * 0.032f
        if (isBowler) {
            c.drawCircle(iconCx, top + topH * 0.27f, topH * 0.10f, paint(pal.secondary, 1f))
        } else {
            val bp = paint(pal.secondary, 1f).apply {
                strokeWidth = topH * 0.07f; strokeCap = Paint.Cap.ROUND
            }
            c.drawLine(iconCx - topH * 0.10f, top + topH * 0.38f,
                iconCx + topH * 0.08f, top + topH * 0.18f, bp)
        }
        fitText(c, card.badge, rect.left + w * 0.052f, top + topH * 0.36f,
            w * 0.34f, badgeColor, topH * 0.24f)
        // bada naam
        fitText(c, card.title.ifBlank { "-" }, rect.left + w * 0.030f,
            top + topH * 0.88f, w * 0.345f, Color.WHITE, topH * 0.46f)
        // divider + shield + team
        val divX = rect.left + w * 0.395f
        c.drawLine(divX, top + topH * 0.16f, divX, bottom - topH * 0.16f,
            paint(pal.muted, 1f).apply { alpha = 140 })
        val team = card.team.ifBlank { card.subBadge }
        if (team.isNotBlank()) {
            drawShield(c, RectF(divX + w * 0.020f, top + topH * 0.20f,
                divX + w * 0.075f, bottom - topH * 0.20f), team)
            drawTeamName(c, team,
                RectF(divX + w * 0.090f, top + topH * 0.06f,
                    bigX - w * 0.015f, bottom - topH * 0.06f),
                Color.WHITE, topH * 0.34f, Paint.Align.LEFT)
        }
        val border = paint(pal.accent, 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = topH * 0.020f
        }
        c.drawRoundRect(RectF(rect.left, top, rect.right, bottom), topH * 0.22f, topH * 0.22f, border)
        // stats patti neeche, poori chaudai
        val bar = RectF(rect.left, bottom, rect.right, rect.bottom)
        val barBody = paint(pal.bodyLo, 1f).apply {
            shader = LinearGradient(bar.left, bar.top, bar.left, bar.bottom,
                pal.bodyHi, pal.bodyLo, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(bar, bar.height() * 0.22f, bar.height() * 0.22f, barBody)
        c.drawRect(bar.left, bar.top, bar.right, bar.top + bar.height() * 0.30f, barBody)
        val cols = card.labels.size.coerceAtLeast(1)
        val colW = bar.width() / cols
        card.labels.forEachIndexed { i, label ->
            val cx = bar.left + colW * i + colW / 2
            if (i > 0) c.drawLine(bar.left + colW * i, bar.top + bar.height() * 0.16f,
                bar.left + colW * i, bar.bottom - bar.height() * 0.16f,
                paint(pal.muted, 1f).apply { alpha = 120 })
            fitText(c, label, cx, bar.top + bar.height() * 0.40f, colW * 0.92f,
                pal.muted, bar.height() * 0.27f, Paint.Align.CENTER)
            fitText(c, card.values.getOrNull(i)?.ifBlank { "-" } ?: "-", cx,
                bar.top + bar.height() * 0.88f, colW * 0.92f,
                Color.WHITE, bar.height() * 0.40f, Paint.Align.CENTER)
        }
        val barBorder = paint(pal.accent, 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = bar.height() * 0.020f
        }
        c.drawRoundRect(bar, bar.height() * 0.22f, bar.height() * 0.22f, barBorder)
    }


    /**
     * v6.42 professional scoreboard (Askar approved design photo):
     * header BATTING SCORECARD + team + score/overs, baayein
     * batting table (Batsman/Dismissal/R/B/4s/6s/SR, Not Out
     * peela), daayein corner me Bowling box (O/R/W), neeche
     * Extras/Total/Run Rate, Yet To Bat, Fall Of Wickets.
     * Font halka chhota. Values asli live/manual hi, blank="-".
     * Rang chuni strip ke matching set se (PNG strip = navy-yellow).
     */
    private fun drawScorecard(c: Canvas, rect: RectF, s: ScoreState, data: ScorecardData,
                              theme: StripTheme = Themes.all[0]) {
        val pal = if (stripDesign == 5) paletteFor(0) else palette
        val yellow = pal.accent; val yellowDeep = pal.accentDeep
        val ink = pal.accentText
        val w = rect.width(); val h = rect.height()
        val pad = w * 0.016f
        val started = s.scoreStarted
        // body
        c.drawRoundRect(RectF(rect.left, rect.top + h * 0.010f, rect.right, rect.bottom + h * 0.010f),
            h * 0.035f, h * 0.035f, paint(Color.argb(120, 0, 0, 0), 1f))
        val frame = paint(pal.bodyLo, 1f).apply {
            shader = LinearGradient(rect.left, rect.top, rect.left, rect.bottom,
                pal.bodyHi, pal.bodyLo, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(rect, h * 0.035f, h * 0.035f, frame)
        // header patti
        val headH = h * 0.115f; val headBottom = rect.top + headH
        val head = paint(pal.bodyHi, 1f).apply {
            shader = LinearGradient(rect.left, rect.top, rect.right, rect.top,
                pal.bodyHi, pal.bodyLo, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(RectF(rect.left, rect.top, rect.right, headBottom),
            h * 0.035f, h * 0.035f, head)
        c.drawRect(rect.left, headBottom - headH * 0.4f, rect.right, headBottom, head)
        fitText(c, "BATTING SCORECARD", rect.left + pad, rect.top + headH * 0.66f,
            w * 0.20f, pal.secondary, headH * 0.34f)
        fitText(c, s.teamName.ifBlank { "-" }.uppercase(Locale.ROOT),
            rect.left + w * 0.235f, rect.top + headH * 0.70f,
            w * 0.42f, Color.WHITE, headH * 0.44f)
        fitText(c, if (started) "${s.runs}/${s.wickets}  •  ${s.oversText} OV" else "-",
            rect.right - pad, rect.top + headH * 0.68f,
            w * 0.28f, pal.secondary, headH * 0.40f, Paint.Align.RIGHT)
        // batted vs yet-to-bat alag (blank status/runs = abhi nahi khela)
        val allBat = data.batters.take(11)
        val batted = allBat.filter {
            it.status.isNotBlank() || it.runs.isNotBlank() || it.balls.isNotBlank()
        }.ifEmpty { allBat.take(2) }
        // v6.53 (Askar): Yet To Bat detail scoreboard me pakki —
        // page se aaye naam pehle, warna list ke bache naam.
        val yetNames = (data.yetToBat + allBat.filter { it !in batted }
            .map { it.name }).filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
        val bowlers = data.bowlers.take(6)
        val fows = data.fallOfWickets.take(10)
        // geometry: batting baayein 66%, bowling daayein corner box
        val tableTop = headBottom + h * 0.012f
        val footLines = 2 + (if (fows.isNotEmpty()) 1 else 0)
        val footH = h * 0.062f * footLines
        val tableBottom = rect.bottom - footH - h * 0.014f
        val colHeadH = h * 0.052f
        val rowH = min(h * 0.082f,
            (tableBottom - tableTop - colHeadH) / maxOf(1, batted.size))
        val batRight = rect.left + w * 0.665f
        val fs = min(rowH * 0.50f, h * 0.038f)
        // batting column header
        val numX = listOf(0.435f, 0.485f, 0.530f, 0.575f, 0.630f)
        fitText(c, "BATSMAN", rect.left + pad, tableTop + colHeadH * 0.70f,
            w * 0.18f, pal.muted, colHeadH * 0.48f)
        fitText(c, "DISMISSAL", rect.left + w * 0.205f, tableTop + colHeadH * 0.70f,
            w * 0.18f, pal.muted, colHeadH * 0.48f)
        listOf("R", "B", "4s", "6s", "SR").forEachIndexed { i, label ->
            fitText(c, label, rect.left + w * numX[i], tableTop + colHeadH * 0.70f,
                w * 0.045f, pal.muted, colHeadH * 0.48f, Paint.Align.CENTER)
        }
        var y = tableTop + colHeadH
        if (batted.isEmpty()) {
            fitText(c, "-", rect.left + pad, y + rowH * 0.68f, w * 0.2f, Color.WHITE, fs)
            y += rowH
        }
        batted.forEachIndexed { i, bt ->
            if (i % 2 == 0) c.drawRect(rect.left + pad * 0.4f, y, batRight, y + rowH,
                paint(pal.rowA, 1f))
            c.drawLine(rect.left + pad * 0.4f, y + rowH, batRight, y + rowH,
                paint(pal.muted, 1f).apply { alpha = 90 })
            val base = y + rowH * 0.68f
            val notOut = bt.status.contains("not out", true)
            fitText(c, bt.name.ifBlank { "-" } + if (notOut) " *" else "",
                rect.left + pad, base, w * 0.180f, Color.WHITE, fs)
            fitText(c, bt.status.ifBlank { "-" }, rect.left + w * 0.205f, base,
                w * 0.195f, if (notOut) pal.secondary else Color.rgb(230, 236, 245),
                fs * 0.94f, bold = notOut)
            val r = bt.runs.toIntOrNull(); val balls = bt.balls.toIntOrNull()
            val sr = if (r != null && balls != null && balls > 0)
                String.format(Locale.US, "%.2f", r * 100.0 / balls) else "-"
            listOf(bt.runs, bt.balls, bt.fours, bt.sixes, sr)
                .forEachIndexed { j, v ->
                    fitText(c, v.ifBlank { "-" }, rect.left + w * numX[j], base,
                        w * 0.045f, Color.WHITE, fs, Paint.Align.CENTER)
                }
            y += rowH
        }
        // bowling box daayein corner me
        val box = RectF(rect.left + w * 0.685f, tableTop,
            rect.right - pad * 0.6f, tableBottom)
        c.drawRoundRect(box, h * 0.025f, h * 0.025f, paint(pal.rowB, 1f))
        c.drawRoundRect(box, h * 0.025f, h * 0.025f,
            paint(pal.muted, 1f).apply {
                style = Paint.Style.STROKE; strokeWidth = h * 0.0028f; alpha = 170 })
        val bPad = box.width() * 0.045f
        val bHeadH = colHeadH
        fitText(c, "BOWLING", box.left + bPad, box.top + bHeadH * 0.70f,
            box.width() * 0.4f, pal.secondary, bHeadH * 0.48f)
        val bNumX = listOf(0.70f, 0.83f, 0.95f)
        listOf("O", "R", "W").forEachIndexed { i, label ->
            fitText(c, label, box.left + box.width() * bNumX[i],
                box.top + bHeadH * 0.70f, box.width() * 0.10f,
                pal.muted, bHeadH * 0.48f, Paint.Align.CENTER)
        }
        var by = box.top + bHeadH
        val bRowH = min(rowH, (box.bottom - by) / maxOf(1, bowlers.size))
        if (bowlers.isEmpty()) {
            fitText(c, "-", box.left + bPad, by + bRowH * 0.68f,
                box.width() * 0.5f, Color.WHITE, fs)
        }
        bowlers.forEach { bw ->
            c.drawLine(box.left + bPad * 0.5f, by + bRowH,
                box.right - bPad * 0.5f, by + bRowH,
                paint(pal.muted, 1f).apply { alpha = 90 })
            val base = by + bRowH * 0.68f
            fitText(c, bw.name.ifBlank { "-" }, box.left + bPad, base,
                box.width() * 0.58f, Color.WHITE, fs)
            listOf(bw.overs, bw.runs, bw.wickets).forEachIndexed { j, v ->
                fitText(c, v.ifBlank { "-" }, box.left + box.width() * bNumX[j],
                    base, box.width() * 0.11f, Color.WHITE, fs, Paint.Align.CENTER)
            }
            by += bRowH
        }
        // neeche: Extras / Total / Run Rate, Yet To Bat, Fall Of Wickets
        var fy = tableBottom + h * 0.014f
        val lineH = h * 0.062f; val fFs = lineH * 0.50f
        fun footLine(label: String, value: String) {
            fitText(c, label, rect.left + pad, fy + lineH * 0.68f,
                w * 0.14f, pal.secondary, fFs)
            fitText(c, value, rect.left + w * 0.165f, fy + lineH * 0.68f,
                w * 0.80f, Color.WHITE, fFs)
            fy += lineH
        }
        val extrasTxt = buildString {
            append(if (started) "${s.extras}" else "-")
            if (data.extrasDetail.isNotBlank()) append(" (${data.extrasDetail})")
            append("      Total ")
            append(if (started) "${s.runs}/${s.wickets}" else "-")
            append("      Run Rate ")
            append(if (started && s.legalBalls > 0)
                String.format(Locale.US, "%.2f", s.crr) else "-")
            if (s.isChase) append("      Need ${s.runsNeeded} off ${s.ballsLeft} balls")
        }
        footLine("Extras", extrasTxt)
        // Naam na mile hon to "-" — fake naam kabhi nahi.
        footLine("Yet To Bat",
            if (yetNames.isNotEmpty()) yetNames.joinToString("  •  ")
            else "-")
        if (fows.isNotEmpty())
            footLine("Fall Of Wickets", fows.joinToString("    ") {
                "${it.score.ifBlank { "-" }} (${it.over.ifBlank { "-" }})" })
        val border = paint(yellow, 1f).apply {
            style = Paint.Style.STROKE; strokeWidth = h * 0.0032f
        }
        c.drawRoundRect(rect, h * 0.035f, h * 0.035f, border)
    }

    /** Small preview thumbnail of a theme's strip for the templates picker. */
    fun renderThumbnail(theme: StripTheme, width: Int = 640, height: Int = 150): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, width.toFloat(), height * 0.55f, paint(Color.rgb(24, 58, 110), 1f))
        c.drawRect(0f, height * 0.55f, width.toFloat(), height.toFloat(), paint(Color.rgb(28, 120, 58), 1f))
        val sample = ScoreState(
            teamName = "JASAI", opponentName = "SIYANI", runs = 87, wickets = 3,
            legalBalls = 32, extras = 5, totalOvers = 10, target = 122,
            batter1 = Batter("Yash Rathore", 8, 3), batter2 = Batter("Vikram Singh", 32, 12),
            bowler = Bowler("Mohit Joshi", 17, 1, 8),
            thisOver = mutableListOf("4", "1"),
            opponentRuns = 121, opponentWickets = 6
        )
        val stripH = height * 0.34f
        drawStrip(c, RectF(width * 0.02f, height - stripH - height * 0.06f,
            width * 0.98f, height - height * 0.06f), sample, theme)
        return bmp
    }
}
