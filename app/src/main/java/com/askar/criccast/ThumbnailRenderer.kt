package com.askar.criccast

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface

/**
 * v9.7 (Askar ki criccast_thumbnails_6_xltm.html exact):
 * 0 Helmet, 1 Batsman, 2 Trophy — teeno generated photo par
 * HTML canvas wala hi design: upar LIVE + CRIC CAST panel,
 * LIVE CRICKET, overs, neeche team banner aur VS.
 * Sirf asal team naam / overs badalte hain.
 */
object ThumbnailRenderer {

    val DESIGN_NAMES = listOf("Helmet VS", "Batsman VS", "Trophy VS")

    @Volatile var backgrounds: List<Bitmap?> = listOf(null, null, null)
    @Volatile var nameTypeface: Typeface? = null

    private val SILVER = intArrayOf(Color.WHITE, Color.WHITE, Color.rgb(180, 192, 212))
    private val GOLD = intArrayOf(Color.rgb(255, 247, 185), Color.rgb(230, 160, 10), Color.rgb(255, 214, 80))

    fun render(design: Int, teamA: String, teamB: String, tournament: String, overs: Int = 0): Bitmap {
        val a = teamA.trim().ifBlank { "Team One" }.uppercase()
        val b = teamB.trim().ifBlank { "Team Two" }.uppercase()
        val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = backgrounds.getOrNull(design) ?: backgrounds.firstOrNull { it != null }
        if (bg != null) c.drawBitmap(bg, Rect(0, 0, bg.width, bg.height), Rect(0, 0, 1280, 720), null)
        else c.drawColor(Color.rgb(7, 24, 47))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, 260f, Color.argb(204, 2, 6, 20), Color.argb(0, 2, 6, 20), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 1280f, 260f, p); p.shader = null
        panel(c, p, floatArrayOf(46f,32f,212f,32f,190f,88f,24f,88f), Color.rgb(245,40,50), Color.rgb(170,5,20))
        p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawCircle(64f, 60f, 10f, p)
        word(c, p, "LIVE", 36f, 134f, 60f, SILVER)
        panel(c, p, floatArrayOf(1056f,32f,1256f,32f,1232f,88f,1032f,88f), Color.rgb(20,40,90), Color.rgb(6,14,40))
        word(c, p, "CRIC", 34f, 1108f, 60f, SILVER)
        word(c, p, "CAST", 34f, 1188f, 60f, GOLD)
        word(c, p, "LIVE CRICKET", 104f, 640f, 78f, SILVER, 700f)
        p.style = Paint.Style.FILL; p.color = Color.rgb(255,196,40)
        c.drawRect(380f,158f,515f,163f,p); c.drawRect(765f,158f,900f,163f,p)
        val mid = when {
            overs in 1..50 -> "$overs OVERS"
            tournament.isNotBlank() -> tournament.trim().uppercase()
            else -> "LIVE MATCH"
        }
        word(c, p, mid, 44f, 640f, 160f, GOLD, 230f)
        val y = if (design == 2) 620f else 590f
        val batsman = design == 1
        panel(c, p, floatArrayOf(0f,y,590f,y,548f,y+100f,0f,y+100f),
            if (batsman) Color.rgb(140,40,210) else Color.rgb(30,100,235),
            if (batsman) Color.rgb(55,6,100) else Color.rgb(6,30,110))
        panel(c, p, floatArrayOf(690f,y,1280f,y,1280f,y+100f,648f,y+100f),
            if (batsman) Color.rgb(225,160,0) else Color.rgb(235,35,45),
            if (batsman) Color.rgb(120,75,0) else Color.rgb(110,4,16))
        word(c, p, a, 70f, 275f, y+50f, SILVER, 470f)
        word(c, p, b, 70f, 1000f, y+50f, SILVER, 470f)
        when (design) {
            2 -> word(c, p, "VS", 72f, 640f, 675f, GOLD)
            1 -> word(c, p, "VS", 170f, 640f, 420f, GOLD)
            else -> word(c, p, "VS", 170f, 640f, 450f, GOLD)
        }
        return bmp
    }

    private fun typeface(): Typeface = nameTypeface ?: Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)

    private fun word(c: Canvas, p: Paint, s: String, startSize: Float, x: Float, y: Float, cols: IntArray, max: Float = 1200f) {
        var size = startSize
        p.typeface = typeface(); p.textAlign = Paint.Align.CENTER; p.textSize = size
        while (p.measureText(s) > max && size > 20f) { size -= 2f; p.textSize = size }
        c.save(); c.translate(x, y); c.skew(-0.18f, 0f)
        val baseline = size * 0.36f
        p.style = Paint.Style.STROKE; p.strokeWidth = 8f; p.strokeJoin = Paint.Join.ROUND
        p.color = if (cols === GOLD) Color.rgb(60,25,0) else Color.rgb(8,12,30)
        p.setShadowLayer(10f, 0f, 7f, Color.argb(204,0,0,0))
        c.drawText(s, 0f, baseline, p)
        p.clearShadowLayer(); p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, -size/2, 0f, size/2, cols, null, Shader.TileMode.CLAMP)
        c.drawText(s, 0f, baseline, p); p.shader = null
        c.restore()
    }

    private fun panel(c: Canvas, p: Paint, pts: FloatArray, top: Int, bottom: Int) {
        val path = Path().apply { moveTo(pts[0], pts[1]); var i = 2; while (i < 8) { lineTo(pts[i], pts[i+1]); i += 2 }; close() }
        p.shader = LinearGradient(0f, pts[1], 0f, pts[5], top, bottom, Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL; c.drawPath(path, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = Color.rgb(255,210,70)
        c.drawLine(pts[0], pts[1], pts[2], pts[3], p); p.style = Paint.Style.FILL
    }
}
