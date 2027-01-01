package com.example.trackpro.screens.livemap

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trackpro.R
import com.example.trackpro.components.FitText
import com.example.trackpro.components.pressable
import com.example.trackpro.components.rememberReducedMotion
import com.example.trackpro.components.worldCaps
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.managerClasses.calculationClasses.LiveTripState
import com.example.trackpro.managerClasses.utilities.UnitFormatter
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.atSize
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The live map as a racing game lays it out: the map is the whole screen and the instruments float
 * over it. [map] is given the width the gauges cover, so it can keep the car clear of them, and
 * where its credit may start. With a [miniMap] the HUD is the tuner one: that map in a ring at the
 * bottom left, carbon plates, and a charge meter round the big gauge.
 */
@Composable
internal fun LiveMapHud(
    state: LiveTripState,
    live: Boolean,
    metric: Boolean,
    quality: String?,
    skinName: String,
    onClose: () -> Unit,
    onNextSkin: () -> Unit,
    miniMap: (@Composable () -> Unit)? = null,
    map: @Composable (hudWidth: Dp, creditStart: Dp) -> Unit,
) {
    val colors = TrackProTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.bgDeep).windowInsetsPadding(WindowInsets.safeDrawing)) {
        // Never so tall that it reaches the buttons along the top.
        val dial = minOf(maxHeight * 0.80f, maxHeight - 76.dp, maxWidth * 0.42f)
        val hudWidth = dial + Spacing.md
        val tuner = miniMap != null
        val mini = if (tuner) minOf(maxHeight * 0.38f, 156.dp) else 0.dp
        val plateStart = if (tuner) mini + Spacing.xl else Spacing.md
        map(hudWidth, plateStart + Spacing.sm)
        Shade(Modifier.fillMaxSize())

        Row(
            Modifier.fillMaxWidth().padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundButton(onClose) {
                Icon(Icons.Default.Close, stringResource(R.string.live_map_close), tint = colors.textPrimary)
            }
            Box(Modifier.weight(1f)) {
                Plate(Modifier.widthIn(max = 420.dp), carbon = tuner) {
                    Figure(
                        stringResource(R.string.live_map_heading),
                        state.headingDeg?.let { "${compassPoint(it)} ${it.roundToInt() % 360}°" } ?: NONE,
                        Modifier.weight(1f)
                    )
                    Figure(
                        stringResource(R.string.rig_altitude),
                        state.altitudeM?.let { if (metric) "${it.roundToInt()} m" else "${(it * 3.28084).roundToInt()} ft" } ?: NONE,
                        Modifier.weight(1f)
                    )
                    Figure(
                        state.updateHz?.takeIf { live }?.let { String.format(Locale.US, "GPS · %.0f Hz", it) } ?: "GPS",
                        if (live) quality ?: NONE else stringResource(R.string.drive_no_signal),
                        Modifier.weight(1.3f),
                        color = if (live) colors.textPrimary else colors.danger
                    )
                }
            }
            RoundButton(onNextSkin) {
                Icon(Icons.Default.Palette, stringResource(R.string.map_skin_change), tint = colors.accent)
                Text(
                    worldCaps(skinName),
                    style = TrackProType.titleMedium.slanted(),
                    color = colors.textPrimary,
                    modifier = Modifier.padding(start = Spacing.sm, end = Spacing.xs)
                )
            }
        }

        Plate(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = plateStart, bottom = Spacing.md)
                .width(minOf(maxWidth - hudWidth - plateStart - Spacing.md, 480.dp)),
            carbon = tuner
        ) {
            Figure(stringResource(R.string.live_map_distance), UnitFormatter.formatDistance(state.distanceM, metric), Modifier.weight(1.3f))
            Figure(stringResource(R.string.live_map_time), tripTime(state.movingMs), Modifier.weight(1.1f))
            Figure(stringResource(R.string.live_map_average), UnitFormatter.formatSpeed(state.averageSpeedKmh, metric), Modifier.weight(0.8f))
            Figure(stringResource(R.string.live_map_top), UnitFormatter.formatSpeed(state.topSpeedKmh, metric), Modifier.weight(0.8f))
        }

        miniMap?.let {
            MiniRing(state.headingDeg ?: 0.0, Modifier.align(Alignment.BottomStart).padding(Spacing.sm).size(mini), it)
        }

        Box(Modifier.align(Alignment.BottomEnd).padding(Spacing.sm).size(dial)) {
            if (tuner) {
                ChargeMeter(if (live) state.longitudinalG else 0.0, Modifier.fillMaxSize())
                SpeedGauge(state.speedKmh.takeIf { live }, metric, Modifier.align(Alignment.BottomEnd).size(dial * 0.92f))
            } else {
                SpeedGauge(state.speedKmh.takeIf { live }, metric, Modifier.fillMaxSize())
            }
            // In the quarter the speed scale leaves free.
            GGauge(
                lateral = if (live) state.lateralG else 0.0,
                longitudinal = if (live) state.longitudinalG else 0.0,
                live = live,
                modifier = Modifier.align(Alignment.BottomStart).size(dial * 0.37f)
            )
        }

        if (!live) {
            Text(
                text = stringResource(R.string.live_map_no_gps),
                style = TrackProType.titleMedium,
                color = colors.textPrimary,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = Spacing.md)
                    .widthIn(max = maxWidth - hudWidth - Spacing.xl)
                    .clip(TrackProShapes.card)
                    .background(colors.bgCard.copy(alpha = 0.94f))
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md)
            )
        }
    }
}

/** Darkens the edges, most under the gauges, so figures stand clear of the roads behind them. */
@Composable
private fun Shade(modifier: Modifier) {
    val ground = TrackProTheme.colors.bgDeep
    Canvas(modifier) {
        drawRect(Brush.horizontalGradient(0f to ground.copy(alpha = 0.35f), 0.12f to ground.copy(alpha = 0f), 0.5f to ground.copy(alpha = 0f), 1f to ground.copy(alpha = 0.85f)))
        drawRect(Brush.verticalGradient(0f to ground.copy(alpha = 0.8f), 0.28f to ground.copy(alpha = 0f), 0.72f to ground.copy(alpha = 0f), 1f to ground.copy(alpha = 0.75f)))
    }
}

@Composable
private fun RoundButton(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val colors = TrackProTheme.colors
    Row(
        modifier = Modifier
            .heightIn(min = 52.dp)
            .widthIn(min = 52.dp)
            .pressable(onClick = onClick, scale = 0.94f)
            .clip(CircleShape)
            .background(colors.bgCard.copy(alpha = 0.9f))
            .border(1.5.dp, colors.sectorLine.copy(alpha = 0.6f), CircleShape)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** A rounded plate leaning the way the figures do, with an accent bar at its leading edge. */
@Composable
private fun Plate(modifier: Modifier, carbon: Boolean, content: @Composable RowScope.() -> Unit) {
    val colors = TrackProTheme.colors
    val weave = remember { carbonWeave() }
    Row(
        modifier
            .drawBehind {
                withTransform({ transform(Matrix().apply { this[1, 0] = SLANT }); translate(left = -SLANT * size.height / 2) }) {
                    val round = CornerRadius(14.dp.toPx())
                    drawRoundRect(colors.bgCard.copy(alpha = 0.88f), cornerRadius = round)
                    if (carbon) {
                        drawRoundRect(weave, cornerRadius = round)
                        drawRoundRect(colors.sectorLine.copy(alpha = 0.45f), cornerRadius = round, style = Stroke(1.dp.toPx()))
                    }
                    drawRoundRect(
                        colors.accent,
                        topLeft = Offset(7.dp.toPx(), 10.dp.toPx()),
                        size = Size(4.dp.toPx(), size.height - 20.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx())
                    )
                }
            }
            .padding(start = 22.dp, end = Spacing.lg, top = 7.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        content = content
    )
}

@Composable
private fun Figure(label: String, value: String, modifier: Modifier, color: Color = TrackProTheme.colors.textPrimary) {
    Column(modifier) {
        FitText(worldCaps(label), TrackProType.label.slanted(), TrackProTheme.colors.textMuted, minSize = 7.sp)
        FitText(value, TrackProType.statValue.slanted(), color, minSize = 8.sp)
    }
}

/** Carbon fibre as a repeating tile: a two-by-two twill, just visible on a dark plate. */
private fun carbonWeave(): Brush {
    val cell = 6
    val tile = ImageBitmap(cell * 4, cell * 4)
    val canvas = Canvas(tile)
    val paint = Paint()
    for (row in 0 until 4) for (column in 0 until 4) {
        val over = (row + column) % 4 < 2
        paint.color = if (over) Color(0x1FFFFFFF) else Color(0x52000000)
        canvas.drawRect(
            (column * cell).toFloat(), (row * cell).toFloat(),
            ((column + 1) * cell).toFloat(), ((row + 1) * cell).toFloat(), paint
        )
    }
    return ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}

/** The minimap's bezel: a chrome ring, the car in the middle, and an N that stays on north. */
@Composable
private fun MiniRing(headingDeg: Double, modifier: Modifier, map: @Composable () -> Unit) {
    val colors = TrackProTheme.colors
    val measurer = rememberTextMeasurer()
    val north = measurer.measure(stringResource(R.string.compass_n), TrackProType.label.atSize(11.sp).copy(fontWeight = FontWeight.Black))
    Box(modifier) {
        Box(Modifier.fillMaxSize().padding(5.dp).clip(CircleShape).background(colors.bgDeep)) { map() }
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Brush.radialGradient(0.7f to Color.Transparent, 1f to colors.bgDeep.copy(alpha = 0.8f)), r - 5.dp.toPx())
            drawCircle(Color.Black, r - 4.dp.toPx(), style = Stroke(8.dp.toPx()))
            drawCircle(chrome(colors.sectorLine), r - 2.dp.toPx(), style = Stroke(3.dp.toPx()))

            val s = 1.dp.toPx()
            drawCircle(colors.accent.copy(alpha = 0.35f), 13 * s)
            val arrow = Path().apply {
                moveTo(center.x, center.y - 9 * s); lineTo(center.x + 7 * s, center.y + 8 * s)
                lineTo(center.x, center.y + 4 * s); lineTo(center.x - 7 * s, center.y + 8 * s); close()
            }
            drawPath(arrow, Color.Black, style = Stroke(3 * s))
            drawPath(arrow, colors.accent)

            val angle = Math.toRadians(-headingDeg - 90.0)
            val n = center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (r - 11.dp.toPx())
            drawCircle(colors.textPrimary, 9 * s, n)
            drawText(north, Color.Black, Offset(n.x - north.size.width / 2f, n.y - north.size.height / 2f))
        }
    }
}

/** Light and dark bands down a ring, the way polished metal catches a street. */
private fun chrome(tone: Color) = Brush.verticalGradient(
    0f to Color.White, 0.35f to tone, 0.5f to tone.copy(alpha = 0.35f), 0.62f to Color.White, 1f to tone.copy(alpha = 0.5f)
)

/** Full at this much acceleration, which is a hard launch on street tyres. */
private const val FULL_CHARGE_G = 0.6

/** Segments round the big gauge that light with acceleration, like a nitrous meter being used. */
@Composable
private fun ChargeMeter(longitudinalG: Double, modifier: Modifier) {
    val colors = TrackProTheme.colors
    val lit by animateFloatAsState((longitudinalG / FULL_CHARGE_G).toFloat().coerceIn(0f, 1f), tween(200), label = "charge")
    val measurer = rememberTextMeasurer()
    val style = TrackProType.titleMedium.slanted()
    Canvas(modifier) {
        // Sized by the gauge, not the text setting: it has to fit beside the dial.
        val label = measurer.measure("+G", style.atSize((size.minDimension * 0.036f).toSp()))
        val gauge = size.minDimension * 0.92f / 2
        val middle = Offset(size.width - gauge, size.height - gauge)
        val radius = gauge + size.minDimension * 0.045f
        val segments = 16
        val sweep = 90f / segments
        for (i in 0 until segments) {
            val on = i < (lit * segments).roundToInt()
            val at = Offset(middle.x - radius, middle.y - radius)
            val box = Size(radius * 2, radius * 2)
            if (on) drawArc(colors.accent.copy(alpha = 0.35f), 180f + i * sweep, sweep, false, at, box, style = Stroke(16.dp.toPx()))
            drawArc(
                if (on) colors.accent else colors.sectorLine.copy(alpha = 0.28f), 180f + i * sweep + 0.6f, sweep - 1.2f, false, at, box,
                style = Stroke(9.dp.toPx())
            )
        }
        drawText(label, colors.textPrimary, Offset(0f, middle.y + 2.dp.toPx()))
    }
}

private const val SCALE_START = 180f
private const val SCALE_SWEEP = 225f

/**
 * The big dial: a rim, a numbered scale with a red end, and a needle that drags a sweep of light
 * behind it. The needle stops short of the middle, which belongs to the figure a driver reads.
 */
@Composable
private fun SpeedGauge(speedKmh: Double?, metric: Boolean, modifier: Modifier) {
    val colors = TrackProTheme.colors
    val full = if (metric) 240 else 160
    val major = if (metric) 40 else 20
    val minor = major / 4
    val red = full * 5 / 6

    val target = (UnitFormatter.convertSpeed(speedKmh ?: 0.0, metric).toFloat() / full).coerceIn(0f, 1f)
    val reduced = rememberReducedMotion()
    val at by animateFloatAsState(target, if (reduced) snap() else tween(300), label = "needle")

    val measurer = rememberTextMeasurer()
    val numberStyle = TrackProType.titleMedium.slanted()

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val radiusDp = maxWidth / 2
        val numbers = remember(full, numberStyle, radiusDp) {
            (0..full step major).map { measurer.measure(it.toString(), numberStyle.atSize((radiusDp.value * 0.105f).sp)) }
        }
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            fun point(fraction: Float, distance: Float): Offset {
                val angle = Math.toRadians((SCALE_START + SCALE_SWEEP * fraction).toDouble())
                return center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (distance * r)
            }

            drawCircle(Brush.radialGradient(0f to colors.bgDeep, 0.62f to colors.bgDeep, 1f to colors.bgCard), r)
            // Rim: bright at the top like a lit bezel, fading round to the bottom.
            drawCircle(
                Brush.verticalGradient(listOf(colors.sectorLine, colors.sectorLine.copy(alpha = 0.25f))),
                r - 2.dp.toPx(), style = Stroke(3.dp.toPx())
            )

            val band = 0.17f * r
            val inset = Offset(center.x - 0.86f * r, center.y - 0.86f * r)
            val box = Size(1.72f * r, 1.72f * r)
            if (at > 0.005f) {
                rotate(SCALE_START) {
                    val end = SCALE_SWEEP * at / 360f
                    drawArc(
                        Brush.sweepGradient(0f to colors.accent.copy(alpha = 0.05f), end to colors.accent.copy(alpha = 0.8f), 1f to Color.Transparent),
                        0f, SCALE_SWEEP * at, false, inset, box, style = Stroke(band)
                    )
                }
            }
            drawArc(
                RedLine, SCALE_START + SCALE_SWEEP * red / full, SCALE_SWEEP * (full - red) / full, false,
                Offset(center.x - 0.935f * r, center.y - 0.935f * r), Size(1.87f * r, 1.87f * r), style = Stroke(0.03f * r)
            )

            for (value in 0..full step minor) {
                val f = value.toFloat() / full
                val big = value % major == 0
                drawLine(
                    if (value >= red) RedLine else if (big) colors.textPrimary else colors.textMuted,
                    point(f, 0.95f), point(f, if (big) 0.83f else 0.89f),
                    (if (big) 3.dp else 1.5.dp).toPx()
                )
            }
            if (speedKmh != null) {
                for ((width, alpha) in listOf(0.085f to 0.18f, 0.055f to 0.3f)) {
                    drawLine(colors.accent.copy(alpha = alpha), point(at, 0.60f), point(at, 0.93f), width * r, StrokeCap.Round)
                }
                drawLine(colors.accent, point(at, 0.60f), point(at, 0.94f), 0.028f * r, StrokeCap.Round)
            }
            // After the needle, so the number it is passing stays readable.
            numbers.forEachIndexed { i, text ->
                val value = i * major
                val p = point(value.toFloat() / full, 0.70f)
                drawText(
                    text, if (value >= red) RedLine else colors.textPrimary,
                    Offset(p.x - text.size.width / 2f, p.y - text.size.height / 2f)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(
                text = speedKmh?.let { UnitFormatter.formatSpeed(it, metric) } ?: NONE,
                style = TrackProType.displayNumeric.atSize(78.sp).slanted()
                    .copy(shadow = Shadow(colors.sectorLine.copy(alpha = 0.7f), blurRadius = 36f)),
                color = colors.textPrimary,
                modifier = Modifier.widthIn(max = radiusDp * 1.08f)
            )
            Text(
                UnitFormatter.speedUnitLabel(metric).uppercase(),
                style = TrackProType.titleMedium.slanted(),
                color = colors.textMuted
            )
        }
    }
}

private val RedLine = Color(0xFFFF3B3B)

/**
 * The small gauge. The dot goes where a loose object in the car would: back under acceleration,
 * forward under braking, to the outside of the bend. Rings at half a g and one g.
 */
@Composable
private fun GGauge(lateral: Double, longitudinal: Double, live: Boolean, modifier: Modifier) {
    val colors = TrackProTheme.colors
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val scale = r * 0.86f
            val hair = 1.dp.toPx()
            drawCircle(colors.bgDeep, r)
            drawCircle(Brush.verticalGradient(listOf(colors.sectorLine, colors.sectorLine.copy(alpha = 0.3f))), r - 1.5.dp.toPx(), style = Stroke(2.5.dp.toPx()))
            drawCircle(colors.textFaint.copy(alpha = 0.5f), scale / 2, style = Stroke(hair))
            drawLine(colors.textFaint.copy(alpha = 0.5f), Offset(center.x - scale, center.y), Offset(center.x + scale, center.y), hair)
            drawLine(colors.textFaint.copy(alpha = 0.5f), Offset(center.x, center.y - scale), Offset(center.x, center.y + scale), hair)

            val beyond = hypot(lateral, longitudinal).coerceAtLeast(1.0)
            val dot = Offset(center.x - (lateral / beyond).toFloat() * scale, center.y + (longitudinal / beyond).toFloat() * scale)
            drawLine(colors.accent.copy(alpha = 0.6f), center, dot, 3.dp.toPx(), StrokeCap.Round)
            drawCircle(Brush.radialGradient(listOf(colors.accent.copy(alpha = 0.6f), colors.accent.copy(alpha = 0f)), dot, 14.dp.toPx()), 14.dp.toPx(), dot)
            drawCircle(colors.accent, 5.5.dp.toPx(), dot)
        }
        Text(
            text = if (live) String.format(Locale.US, "%.2f G", hypot(lateral, longitudinal)) else "$NONE G",
            style = TrackProType.titleMedium.slanted(),
            color = colors.textPrimary,
            maxLines = 1,
            modifier = Modifier
                .padding(bottom = 6.dp)
                .clip(CircleShape)
                .background(colors.bgDeep.copy(alpha = 0.85f))
                .padding(horizontal = 6.dp)
        )
    }
}

private const val NONE = "–"

/** How far the HUD leans, as horizontal shift per unit of height. Negative leans forward. */
private const val SLANT = -0.18f

private fun TextStyle.slanted() = copy(textGeometricTransform = TextGeometricTransform(skewX = SLANT))

@Composable
private fun compassPoint(degrees: Double): String = stringResource(
    when (((degrees + 22.5) / 45.0).toInt() % 8) {
        0 -> R.string.compass_n
        1 -> R.string.compass_ne
        2 -> R.string.compass_e
        3 -> R.string.compass_se
        4 -> R.string.compass_s
        5 -> R.string.compass_sw
        6 -> R.string.compass_w
        else -> R.string.compass_nw
    }
)

private fun tripTime(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}
