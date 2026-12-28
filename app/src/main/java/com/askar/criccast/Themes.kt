package com.askar.criccast

import android.graphics.Color

/** A score-strip colour theme. Original CRIC CAST designs. */
data class StripTheme(
    val name: String,
    val accent: Int,      // score segment / highlights
    val accentText: Int,  // text on accent
    val dark: Int,        // centre segment / dark panels
    val light: Int,       // light segment background
    val lightText: Int    // text on light
)

object Themes {
    // v5.4: Askar ke kehne par sirf Navy Yellow Live strip rakhi,
    // baaki saari strip/template hata di.
    val all: List<StripTheme> = listOf(
        StripTheme("Navy Yellow Live", Color.rgb(255, 196, 0), Color.rgb(10, 16, 32),
            Color.rgb(4, 24, 64), Color.rgb(4, 24, 64), Color.WHITE)
    )
}
