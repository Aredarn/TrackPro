package com.example.trackpro.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** WCAG contrast ratio between two colours. */
fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return if (la > lb) la / lb else lb / la
}

/**
 * The same hue moved toward black (on a light background) or white (on a dark one) until it
 * reaches [min] contrast. A green or amber delta keeps its meaning on a white racing plate
 * without turning into a pale smear in the sun.
 */
fun Color.readableOn(background: Color, min: Float = 4.5f): Color {
    if (contrastRatio(this, background) >= min) return this
    val toward = if (background.luminance() > 0.5f) Color.Black else Color.White
    var t = 0.1f
    while (t < 1f) {
        val c = lerp(this, toward, t)
        if (contrastRatio(c, background) >= min) return c
        t += 0.1f
    }
    return toward
}
