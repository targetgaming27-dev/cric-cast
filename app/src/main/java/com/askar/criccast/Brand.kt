package com.askar.criccast

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.widget.TextView

/** Professional clean typography (v3.1): plain sans-serif, solid colours.
 *  The logo itself stays as the PNG header image. */
object Brand {
    fun typeface(ctx: Context): Typeface =
        Typeface.create("sans-serif-medium", Typeface.BOLD)

    fun wordmark(ctx: Context, sizeSp: Float): TextView = TextView(ctx).apply {
        text = "CRIC CAST"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        typeface = typeface(ctx)
        setTextColor(Color.WHITE)
        letterSpacing = 0.02f
    }

    fun heading(ctx: Context, text: String, sizeSp: Float): TextView =
        TextView(ctx).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            typeface = typeface(ctx)
            setTextColor(Color.rgb(247, 201, 72))
            letterSpacing = 0.01f
        }
}
