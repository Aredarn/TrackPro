package com.example.trackpro.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.trackpro.theme.atSize

/**
 * One line of figures that shrinks to fit its width instead of clipping. Worlds draw numerals at
 * very different widths (a wide racing face, a typewriter, a condensed manual face), so a value
 * that fits in one world must not lose its last digits in another.
 */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    minSize: TextUnit = 10.sp,
    textAlign: TextAlign? = null,
) {
    BoxWithConstraints(modifier) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val maxPx = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val fitted = remember(text, style, maxPx, density) {
            var s = style
            val floor = minSize.value
            while (s.fontSize.value > floor) {
                val w = measurer.measure(text, s, maxLines = 1, softWrap = false, constraints = Constraints()).size.width
                if (w <= maxPx) break
                s = s.atSize((s.fontSize.value - 1f).coerceAtLeast(floor).sp)
            }
            s
        }
        Text(text = text, style = fitted, color = color, maxLines = 1, softWrap = false, textAlign = textAlign)
    }
}
