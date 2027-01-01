package com.example.trackpro.screens.livemap

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trackpro.R
import com.example.trackpro.components.FitText
import com.example.trackpro.components.StatCell
import com.example.trackpro.components.rememberReducedMotion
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

private const val NONE = "–"

/** Speed and g-force as round dials over two rounded cards of figures. */
@Composable
internal fun Dashboard(state: LiveTripState, live: Boolean, metric: Boolean, quality: String?, modifier: Modifier) {
    val colors = TrackProTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        // The speed takes all the height there is, as long as the g-meter keeps a readable width.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val dial = minOf(maxHeight, maxWidth - Spacing.sm - 92.dp)
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpeedDial(state.speedKmh.takeIf { live }, metric, Modifier.size(dial))
                Column(
                    Modifier.padding(start = Spacing.sm).weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    GMeter(
                        lateral = if (live) state.lateralG else 0.0,
                        longitudinal = if (live) state.longitudinalG else 0.0,
                        modifier = Modifier.weight(1f, fill = false).aspectRatio(1f)
                    )
                    Text(
                        text = if (live) String.format(Locale.US, "%.2f g", hypot(state.lateralG, state.longitudinalG)) else "$NONE g",
                        style = TrackProType.statValue,
                        color = colors.textPrimary,
                        maxLines = 1
                    )
                }
            }
        }

        Figures {
            StatCell(
                label = stringResource(R.string.live_map_heading),
                value = state.headingDeg?.let { "${compassPoint(it)} ${it.roundToInt() % 360}°" } ?: NONE,
                modifier = Modifier.weight(1f)
            )
            StatCell(
                label = stringResource(R.string.rig_altitude),
                value = state.altitudeM?.let { (if (metric) it else it * 3.28084).roundToInt().toString() } ?: NONE,
                unit = if (metric) "m" else "ft",
                modifier = Modifier.weight(1f)
            )
            StatCell(
                label = "GPS",
                value = when {
                    !live -> stringResource(R.string.drive_no_signal)
                    else -> listOfNotNull(quality, state.updateHz?.let { String.format(Locale.US, "%.0f Hz", it) })
                        .joinToString(" · ").ifEmpty { NONE }
                },
                valueColor = if (live) colors.deltaGood else colors.danger,
                modifier = Modifier.weight(1.3f)
            )
        }
        Figures {
            StatCell(
                stringResource(R.string.live_map_distance),
                UnitFormatter.formatDistance(state.distanceM, metric),
                Modifier.weight(1.3f)
            )
            StatCell(stringResource(R.string.live_map_time), tripTime(state.movingMs), Modifier.weight(1.1f))
            StatCell(
                stringResource(R.string.live_map_average),
                UnitFormatter.formatSpeed(state.averageSpeedKmh, metric),
                Modifier.weight(0.8f)
            )
            StatCell(
                stringResource(R.string.live_map_top),
                UnitFormatter.formatSpeed(state.topSpeedKmh, metric),
                Modifier.weight(0.8f)
            )
        }
    }
}

@Composable
private fun Figures(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(TrackProShapes.card)
            .background(TrackProTheme.colors.bgCard)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        content = content
    )
}

/** A rev-counter style dial: the ring fills with speed, the figure inside is what gets read. */
@Composable
private fun SpeedDial(speedKmh: Double?, metric: Boolean, modifier: Modifier) {
    val colors = TrackProTheme.colors
    val full = if (metric) 240f else 160f
    val target = (UnitFormatter.convertSpeed(speedKmh ?: 0.0, metric).toFloat() / full).coerceIn(0f, 1f)
    val reduced = rememberReducedMotion()
    val filled by animateFloatAsState(target, if (reduced) snap() else tween(300), label = "speed")

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val ring = 11.dp.toPx()
            val inset = Offset(ring / 2, ring / 2)
            val arc = Size(size.width - ring, size.height - ring)
            val stroke = Stroke(ring, cap = StrokeCap.Round)
            drawCircle(colors.bgCard, size.minDimension / 2)
            drawArc(colors.bgElevated, DIAL_START, DIAL_SWEEP, false, inset, arc, style = stroke)
            if (filled > 0.002f) {
                drawArc(colors.seriesPrimary, DIAL_START, DIAL_SWEEP * filled, false, inset, arc, style = stroke)
            }
            // A tick every 20 km/h or mph.
            val ticks = (full / 20).toInt()
            val outer = size.minDimension / 2 - ring - 4.dp.toPx()
            for (i in 0..ticks) {
                val angle = Math.toRadians((DIAL_START + DIAL_SWEEP * i / ticks).toDouble())
                val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                drawLine(colors.textFaint, center + direction * outer, center + direction * (outer - 6.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
            }
        }
        FitText(
            text = speedKmh?.let { UnitFormatter.formatSpeed(it, metric) } ?: NONE,
            style = TrackProType.displayNumeric.atSize(76.sp),
            color = colors.textPrimary,
            modifier = Modifier.padding(horizontal = 26.dp)
        )
        Text(
            UnitFormatter.speedUnitLabel(metric),
            style = TrackProType.titleMedium,
            color = colors.textMuted,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.md)
        )
    }
}

private const val DIAL_START = 135f
private const val DIAL_SWEEP = 270f

/**
 * The dot goes where a loose object in the car would: back under acceleration, forward under
 * braking, to the outside of the bend. Rings at half a g and one g.
 */
@Composable
private fun GMeter(lateral: Double, longitudinal: Double, modifier: Modifier) {
    val colors = TrackProTheme.colors
    Canvas(modifier) {
        val edge = 3.dp.toPx()
        val radius = size.minDimension / 2 - edge / 2
        val hair = 1.dp.toPx()
        drawCircle(colors.bgCard, radius)
        drawCircle(colors.sectorLine, radius, style = Stroke(edge))
        drawCircle(colors.textFaint, radius / 2, style = Stroke(hair))
        drawLine(colors.textFaint, Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), hair)
        drawLine(colors.textFaint, Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), hair)

        val beyond = hypot(lateral, longitudinal).coerceAtLeast(1.0)
        drawCircle(
            color = colors.seriesPrimary,
            radius = 7.dp.toPx(),
            center = Offset(
                center.x - (lateral / beyond).toFloat() * radius,
                center.y + (longitudinal / beyond).toFloat() * radius
            )
        )
    }
}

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
