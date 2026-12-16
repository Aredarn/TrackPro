package com.example.trackpro.components

import com.example.trackpro.theme.contrastRatio
import com.example.trackpro.theme.readableOn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.KeyFigureStyle
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.atSize

/**
 * The world's signature move: the one number a screen exists for, set the active world's way.
 *
 * - Racing: black numerals on the racing number plate, a keyline inset from its edge.
 * - Timing sheet: typewriter figures ringed in red pen, the way a timekeeper marks the best lap.
 * - Dyno: the value boxed with its caption inside, like a printout's peak reading.
 * - Manual: a specification row between two heavy rules, caption left, value right.
 * - The usual: a large number under its caption.
 *
 * [valueColor] tints the number with its state (a delta going green or amber). On a plate or a
 * peak box the state colour is moved toward the plate's ink until it reads at 4.5:1, so the
 * delta keeps its meaning without turning pale against a white plate in the sun.
 */
@Composable
fun KeyFigure(
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    valueSize: TextUnit = 40.sp,
    trend: Trend? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = TrackProTheme.colors
    val display = TrackProType.displayNumeric.atSize(valueSize)
    val captionText = worldCaps(caption)
    val captionStyle = TrackProType.label.copy(fontWeight = FontWeight.SemiBold, letterSpacing = if (TrackProTheme.style.capsHeadings) 1.0.sp else TrackProType.label.letterSpacing)

    when (TrackProTheme.style.keyFigure) {
        KeyFigureStyle.PLATE -> Column(modifier) {
            Text(captionText, style = captionStyle, color = colors.textMuted)
            Spacer(Modifier.height(6.dp))
            // A white plate on a white card would vanish; on paper grounds it gets a dark frame,
            // the way a number board is edged on a pale car.
            val onPaper = contrastRatio(colors.plate, colors.bgCard) < 1.6f
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .then(if (onPaper) Modifier.border(3.dp, colors.textPrimary, RoundedCornerShape(8.dp)) else Modifier)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.plate)
                        .padding(if (onPaper) 5.dp else 3.dp)
                        .border(1.5.dp, colors.plateEdge, RoundedCornerShape(6.dp))
                        .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (trend != null) {
                            TrendMark(trend, valueColor ?: colors.onPlate, Modifier.padding(end = 8.dp))
                        }
                        FitText(value, style = display, color = valueColor?.readableOn(colors.plate) ?: colors.onPlate, modifier = Modifier.weight(1f, fill = false))
                    }
                }
                if (trailing != null) {
                    Spacer(Modifier.width(Spacing.md))
                    trailing()
                }
            }
        }

        KeyFigureStyle.RING -> Column(modifier) {
            Text(captionText, style = captionStyle, color = colors.textMuted)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (trend != null) {
                    TrendMark(trend, valueColor ?: colors.textPrimary, Modifier.padding(end = 10.dp))
                }
                FitText(
                    value,
                    style = display,
                    color = valueColor ?: colors.textPrimary,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .penRing(colors.signature)
                )
                if (trailing != null) {
                    Spacer(Modifier.width(Spacing.md))
                    trailing()
                }
            }
        }

        KeyFigureStyle.PEAK_BOX -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.plate)
                    .border(2.dp, colors.plateEdge, RoundedCornerShape(2.dp))
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm)
            ) {
                Text(captionText, style = captionStyle, color = colors.textMuted)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (trend != null) {
                        TrendMark(trend, valueColor ?: colors.onPlate, Modifier.padding(end = 8.dp))
                    }
                    FitText(value, style = display, color = valueColor?.readableOn(colors.plate) ?: colors.onPlate, modifier = Modifier.weight(1f, fill = false))
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(Spacing.md))
                trailing()
            }
        }

        KeyFigureStyle.CALLOUT -> Row(
            modifier = modifier
                .fillMaxWidth()
                .drawBehind {
                    val rule = 2.dp.toPx()
                    drawRect(colors.textPrimary, size = Size(size.width, rule))
                    drawRect(colors.textPrimary, topLeft = Offset(0f, size.height - rule), size = Size(size.width, rule))
                }
                .padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                calloutCaption(captionText),
                style = TrackProType.titleMedium,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (trend != null) {
                    TrendMark(trend, valueColor ?: colors.textPrimary, Modifier.padding(end = 8.dp))
                }
                FitText(value, style = display, color = valueColor ?: colors.textPrimary, modifier = Modifier.weight(1f, fill = false))
                if (trailing != null) {
                    Spacer(Modifier.width(Spacing.md))
                    trailing()
                }
            }
        }

        KeyFigureStyle.PLAIN -> Column(modifier) {
            Text(caption, style = TrackProType.label, color = colors.textMuted)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                if (trend != null) {
                    TrendMark(trend, valueColor ?: colors.textPrimary, Modifier.padding(end = 8.dp, bottom = 12.dp))
                }
                FitText(value, style = display, color = valueColor ?: colors.textPrimary, modifier = Modifier.weight(1f, fill = false))
                if (trailing != null) {
                    Spacer(Modifier.width(10.dp))
                    trailing()
                }
            }
        }
    }
}

/**
 * A callout caption set on at most two deliberate lines: split at a " · " when it has one, else
 * at the word break that leaves the two lines closest in length, so no word is left alone.
 */
internal fun calloutCaption(text: String): String {
    if (" · " in text) return text.replace(" · ", "\n")
    val words = text.split(' ').filter { it.isNotEmpty() }
    if (words.size < 2 || text.length <= 14) return text
    var bestSplit = 1
    var bestGap = Int.MAX_VALUE
    for (i in 1 until words.size) {
        val gap = kotlin.math.abs(words.take(i).joinToString(" ").length - words.drop(i).joinToString(" ").length)
        if (gap < bestGap) { bestGap = gap; bestSplit = i }
    }
    return words.take(bestSplit).joinToString(" ") + "\n" + words.drop(bestSplit).joinToString(" ")
}

/**
 * A timekeeper's ring around a figure: an ellipse in pen, tilted a few degrees and drawn a little
 * past the text, as a hand would.
 */
fun Modifier.penRing(color: Color, stroke: Dp = 2.dp): Modifier = drawBehind {
    val padX = 8.dp.toPx()
    val padY = 4.dp.toPx()
    val cx = size.width / 2f
    val cy = size.height / 2f
    val rx = size.width / 2f + padX
    val ry = size.height / 2f + padY
    // One stroke that starts low on the left, goes round once and runs on past its start,
    // opening slightly as a hand does, instead of a machine-perfect ellipse.
    val path = androidx.compose.ui.graphics.Path()
    val steps = 72
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        val a = Math.toRadians((200.0 + 385.0 * t)).toFloat()
        val grow = 1f + 0.07f * t
        val x = cx + rx * grow * kotlin.math.cos(a)
        val y = cy + ry * grow * kotlin.math.sin(a) - 1.5.dp.toPx() * t
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    rotate(-4f) {
        drawPath(
            path,
            color = color,
            style = Stroke(width = stroke.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        )
    }
}

/**
 * A small count in the world's badge: a black disc with plate-white figures (racing), an ink ring
 * (timing sheet, manual), a printout box (dyno), or a soft pill (the usual).
 */
@Composable
fun CountBadge(count: String, caption: String, modifier: Modifier = Modifier, size: Dp = 56.dp) {
    val colors = TrackProTheme.colors
    val style = TrackProTheme.style
    val (fill, ink, edge) = when (style.keyFigure) {
        KeyFigureStyle.PLATE -> Triple(colors.onPlate, colors.plate, null)
        KeyFigureStyle.RING, KeyFigureStyle.CALLOUT -> Triple(Color.Transparent, colors.textPrimary, colors.textPrimary)
        KeyFigureStyle.PEAK_BOX -> Triple(colors.plate, colors.onPlate, colors.plateEdge)
        KeyFigureStyle.PLAIN -> Triple(colors.bgElevated, colors.textPrimary, null)
    }
    val shape = if (style.keyFigure == KeyFigureStyle.PEAK_BOX) RoundedCornerShape(2.dp) else CircleShape
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(fill)
            .then(if (edge != null) Modifier.border(1.5.dp, edge, shape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(count, style = TrackProType.statValue.atSize(22.sp), color = ink, maxLines = 1)
            Text(worldCaps(caption), style = TrackProType.label.atSize(9.sp).copy(fontWeight = FontWeight.SemiBold), color = ink, maxLines = 1)
        }
    }
}
