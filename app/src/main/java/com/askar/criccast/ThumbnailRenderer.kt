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
import kotlin.math.min

/**
 * Professional photo thumbnail design (v6.2, Askar ne ok kiye):
 * 0 Helmet VS, 1 Trophy VS, 2 Player VS — 1280x720 photo background
 * jaisi hai waisi, sirf banner par connected match ki dono team ke
 * naam apne aap bharte hain. Naam na ho to Team One / Team Two.
 * Cartoon wale code-drawn design hata diye.
 */
object ThumbnailRenderer {

    val DESIGN_NAMES = listOf("Helmet VS", "Player VS", "Shield VS")

    /** Photo background, MainActivity onCreate me load karta hai. */
    @Volatile var backgrounds: List<Bitmap?> = listOf(null, null, null)

    // Purani trophy photo (backup, ab istemal nahi)
    @Volatile var trophyBitmap: Bitmap? = null

    /** v6.24 (Askar): team naam thumbnail ke apne font se matching —
     *  condensed extra-bold italic, jaisa photo par LIVE CRICKET
     *  likha hai. MainActivity onCreate me brand_display font deta
     *  hai; na mile to sans-serif-condensed bold italic. */
    @Volatile var nameTypeface: Typeface? = null

    fun render(design: Int, teamA: String, teamB: String, tournament: String): Bitmap {
        val a = teamA.trim().ifBlank { "Team One" }.uppercase()
        val b = teamB.trim().ifBlank { "Team Two" }.uppercase()
        val tour = tournament.trim().uppercase()
        val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = backgrounds.getOrNull(design) ?: backgrounds.firstOrNull { it != null }
        if (bg != null) {
            c.drawBitmap(bg, Rect(0, 0, bg.width, bg.height), Rect(0, 0, 1280, 720), null)
        } else {
            c.drawColor(Color.rgb(7, 22, 41))
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (design) {
            1 -> playerNames(c, p, a, b)
            2 -> shieldNames(c, p, a, b)
            else -> helmetNames(c, p, a, b)
        }
        if (tour.isNotBlank()) tournamentPill(c, p, tour)
        return bmp
    }

    private fun boldItalic(): Typeface = nameTypeface
        ?: Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)
    private fun bold(): Typeface = nameTypeface
        ?: Typeface.create("sans-serif-condensed", Typeface.BOLD)

    private fun fit(p: Paint, text: String, maxWidth: Float, start: Float, minSize: Float = 26f): Float {
        var size = start
        p.textSize = size
        while (p.measureText(text) > maxWidth && size > minSize) {
            size -= 3f; p.textSize = size
        }
        return size
    }

    private fun wrap2(name: String): List<String> {
        if (name.length <= 14) return listOf(name)
        val words = name.split(" ")
        if (words.size < 2) return listOf(name)
        var best = 1; var bestDiff = Int.MAX_VALUE
        for (i in 1 until words.size) {
            val l = words.take(i).joinToString(" ").length
            val r = words.drop(i).joinToString(" ").length
            val d = kotlin.math.abs(l - r)
            if (d < bestDiff) { bestDiff = d; best = i }
        }
        return listOf(words.take(best).joinToString(" "), words.drop(best).joinToString(" "))
    }

    private fun drawTeamName(c: Canvas, p: Paint, name: String, cx: Float, cy: Float,
                             maxWidth: Float, startSize: Float, color: Int) {
        val lines = wrap2(name)
        p.shader = null
        p.typeface = boldItalic(); p.textAlign = Paint.Align.CENTER
        p.letterSpacing = 0.01f
        var size = startSize
        for (line in lines) size = min(size, fit(p, line, maxWidth, startSize))
        p.textSize = size
        val lineH = size * 1.02f
        val startY = cy - (lines.size - 1) * lineH / 2 + size * 0.36f
        // v6.24: photo ke LIVE CRICKET jaisi gehri outline + shadow,
        // taaki naam design ka hissa lage, upar chipka na lage.
        p.style = Paint.Style.STROKE
        p.strokeWidth = size * 0.09f
        p.strokeJoin = Paint.Join.ROUND
        p.color = Color.argb(220, 4, 14, 30)
        p.setShadowLayer(6f, 0f, 4f, Color.argb(170, 0, 0, 0))
        lines.forEachIndexed { i, line -> c.drawText(line, cx, startY + i * lineH, p) }
        p.clearShadowLayer()
        p.style = Paint.Style.FILL
        // v6.24 (Askar): naam ka colour thumbnail se matching —
        // photo ke TEAM ONE / LIVE CRICKET jaisa safed-se-silver
        // gradient, flat safed nahi. Peeli banner par gehra naam
        // waisa hi (photo me bhi kala hai).
        if (color == Color.WHITE) {
            val top = startY - size * 0.85f
            val bottom = startY + (lines.size - 1) * lineH + size * 0.25f
            p.shader = LinearGradient(0f, top, 0f, bottom,
                intArrayOf(Color.WHITE, Color.rgb(232, 238, 245),
                    Color.rgb(168, 182, 198)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        } else {
            p.shader = null; p.color = color
        }
        lines.forEachIndexed { i, line -> c.drawText(line, cx, startY + i * lineH, p) }
        p.shader = null
        p.letterSpacing = 0f
    }

    private fun banner(c: Canvas, p: Paint, points: List<Pair<Float, Float>>,
                       top: Int, bottom: Int) {
        val minY = points.minOf { it.second }; val maxY = points.maxOf { it.second }
        p.shader = LinearGradient(0f, minY, 0f, maxY, top, bottom, Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL
        c.drawPath(Path().apply {
            moveTo(points[0].first, points[0].second)
            points.drop(1).forEach { lineTo(it.first, it.second) }
            close()
        }, p)
        p.shader = null
    }

    /** Design 1 Helmet VS: neela banner baayein, laal daayein. */
    private fun helmetNames(c: Canvas, p: Paint, a: String, b: String) {
        banner(c, p, listOf(0f to 538f, 528f to 538f, 472f to 632f, 0f to 632f),
            Color.rgb(24, 90, 230), Color.rgb(8, 40, 130))
        banner(c, p, listOf(1280f to 538f, 752f to 538f, 808f to 632f, 1280f to 632f),
            Color.rgb(235, 40, 50), Color.rgb(140, 10, 24))
        drawTeamName(c, p, a, 248f, 585f, 440f, 70f, Color.WHITE)
        drawTeamName(c, p, b, 1032f, 585f, 440f, 70f, Color.WHITE)
    }


    /** Design 3 Player VS: baingani banner baayein, peela daayein. */
    private fun playerNames(c: Canvas, p: Paint, a: String, b: String) {
        banner(c, p, listOf(18f to 668f, 92f to 600f, 452f to 600f, 388f to 668f),
            Color.rgb(124, 40, 210), Color.rgb(66, 12, 130))
        banner(c, p, listOf(742f to 668f, 820f to 600f, 1268f to 600f, 1196f to 668f),
            Color.rgb(255, 200, 20), Color.rgb(240, 150, 0))
        drawTeamName(c, p, a, 232f, 634f, 350f, 60f, Color.WHITE)
        drawTeamName(c, p, b, 1006f, 634f, 400f, 60f, Color.rgb(30, 22, 4))
    }

    /** Design 4 Shield VS (v6.35, Askar ki bheji photo): neela shield
     *  baayein, laal daayein, beech me sunehra VS. Photo par TEAM A /
     *  TEAM B likha hai — uske upar matching panel me connected match
     *  ki asli team ke naam bharte hain, naam badalta rehta hai. */
    private fun shieldNames(c: Canvas, p: Paint, a: String, b: String) {
        shieldPanel(c, p, 52f, Color.rgb(0, 140, 255), Color.rgb(0, 40, 150))
        shieldPanel(c, p, 780f, Color.rgb(255, 60, 60), Color.rgb(150, 0, 20))
        drawTeamName(c, p, a, 274f, 398f, 396f, 94f, Color.WHITE)
        drawTeamName(c, p, b, 1002f, 398f, 396f, 94f, Color.WHITE)
    }

    private fun shieldPanel(c: Canvas, p: Paint, x: Float, top: Int, bottom: Int) {
        val rect = RectF(x, 248f, x + 448f, 548f)
        p.shader = LinearGradient(0f, rect.top, 0f, rect.bottom,
            intArrayOf(Color.rgb(6, 18, 48), top, bottom),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL
        c.drawRoundRect(rect, 34f, 34f, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f
        p.color = top
        c.drawRoundRect(rect, 34f, 34f, p)
        p.style = Paint.Style.FILL
    }

    private fun tournamentPill(c: Canvas, p: Paint, tour: String) {
        p.shader = null; p.style = Paint.Style.FILL
        p.typeface = bold(); p.textAlign = Paint.Align.CENTER
        fit(p, tour, 520f, 38f)
        val w = p.measureText(tour) + 56f
        p.color = Color.argb(215, 7, 22, 41)
        c.drawRoundRect(RectF(640f - w / 2, 146f, 640f + w / 2, 198f), 26f, 26f, p)
        p.color = Color.rgb(255, 198, 25)
        c.drawText(tour, 640f, 183f, p)
    }
}
