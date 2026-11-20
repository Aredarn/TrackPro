package com.example.trackpro.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.trackpro.R
import com.example.trackpro.ai.coach.CoachCourse
import com.example.trackpro.ai.coach.CoachState
import com.example.trackpro.dataClasses.LatLonOffset
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.managerClasses.utilities.SpeedColorUtils
import com.example.trackpro.managerClasses.utilities.UnitFormatter
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.marking
import com.example.trackpro.theme.panel
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The coach on top of the map: what to do next, and a small picture of the line being followed.
 *
 * The chip is the thing to glance at. The picture is the reference lap's line coloured by how
 * fast it was driven there, with the braking zones picked out in white and the car as a dot,
 * so where the car is relative to where the best lap braked reads at a look.
 */
@Composable
fun BoxScope.CoachOverlay(
    state: CoachState,
    course: CoachCourse?,
    ready: Boolean,
    driver: LatLonOffset,
    metric: Boolean,
) {
    val colors = TrackProTheme.colors
    val toBrake = state.metersToNextBrake
    val braking = state.locked && toBrake != null && toBrake <= CHIP_BRAKE_RANGE_M
    val text = when {
        !ready -> stringResource(R.string.coach_chip_waiting)
        !state.locked -> stringResource(R.string.coach_chip_searching)
        braking -> stringResource(
            R.string.coach_chip_brake,
            UnitFormatter.formatDistance((toBrake!! / 10).roundToInt() * 10.0, metric)
        )
        state.referenceKmh != null -> stringResource(
            R.string.coach_chip_ref,
            UnitFormatter.formatSpeed(state.referenceKmh, metric) + " " + UnitFormatter.speedUnitLabel(metric).lowercase()
        )
        else -> return
    }
    val urgent = braking && toBrake!! <= URGENT_BRAKE_M
    Text(
        text = text,
        style = TrackProType.titleMedium,
        color = if (urgent) colors.panel else if (braking) colors.accent else colors.marking,
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(8.dp)
            .background(
                if (urgent) colors.danger else colors.panel.copy(alpha = 0.82f),
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )

    if (course != null && state.locked) {
        CoachMiniMap(course, driver, Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
}

@Composable
private fun CoachMiniMap(course: CoachCourse, driver: LatLonOffset, modifier: Modifier) {
    val colors = TrackProTheme.colors
    // The line and its colours are fixed for as long as this lap is followed.
    val shape = remember(course) { ProjectedLine.of(course) }

    Canvas(
        modifier = modifier
            .size(MAP_SIZE)
            .background(colors.panel.copy(alpha = 0.82f), RoundedCornerShape(8.dp))
    ) {
        val pad = 10.dp.toPx()
        val w = size.width - 2 * pad
        val h = size.height - 2 * pad
        val scale = min(w / shape.spanX, h / shape.spanY)
        val offX = pad + (w - shape.spanX * scale) / 2
        val offY = pad + (h - shape.spanY * scale) / 2
        fun at(x: Double, y: Double) =
            Offset((offX + (x - shape.minX) * scale).toFloat(), (offY + (shape.maxY - y) * scale).toFloat())

        val points = List(shape.x.size) { at(shape.x[it], shape.y[it]) }
        for (i in 0 until points.lastIndex) {
            drawLine(shape.colors[i], points[i], points[i + 1], strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
        // Where the best lap braked, over the colours so it cannot be missed.
        for ((from, to) in shape.zoneSpans) {
            for (i in from until to) {
                drawLine(Color.White, points[i], points[i + 1], strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        val (dx, dy) = shape.project(driver)
        val car = at(dx, dy)
        drawCircle(Color.Black, radius = 6.dp.toPx(), center = car)
        drawCircle(colors.accent, radius = 4.5.dp.toPx(), center = car)
    }
}

/** A course flattened to metres around its start, with its colours and brake spans worked out. */
private class ProjectedLine private constructor(
    val x: DoubleArray,
    val y: DoubleArray,
    val colors: List<Color>,
    val zoneSpans: List<Pair<Int, Int>>,
    private val lat0: Double,
    private val lon0: Double,
    private val metersPerDegreeLon: Double,
) {
    val minX = x.min()
    val maxY = y.max()
    val spanX = max(x.max() - minX, 1.0)
    val spanY = max(maxY - y.min(), 1.0)

    fun project(p: LatLonOffset) =
        (p.lon - lon0) * metersPerDegreeLon to (p.lat - lat0) * METERS_PER_DEGREE

    companion object {
        private const val METERS_PER_DEGREE = 111_320.0

        fun of(course: CoachCourse): ProjectedLine {
            val first = course.line.first()
            val perLon = METERS_PER_DEGREE * cos(Math.toRadians(first.lat))
            val xs = DoubleArray(course.line.size) { (course.line[it].lon - first.lon) * perLon }
            val ys = DoubleArray(course.line.size) { (course.line[it].lat - first.lat) * METERS_PER_DEGREE }

            val slow = course.speedKmh.minOrNull() ?: 0.0
            val fast = course.speedKmh.maxOrNull() ?: 1.0
            val range = max(fast - slow, 1.0)
            val colours = List(max(course.line.size - 1, 0)) { i ->
                val t = ((course.speedKmh[i] - slow) / range).toFloat()
                Color(android.graphics.Color.parseColor(SpeedColorUtils.speedToHex(t)))
            }
            val spans = course.zones.map { zone ->
                val from = course.distances.indexOfLast { it <= zone.startM }.coerceAtLeast(0)
                val to = course.distances.indexOfFirst { it >= zone.apexM }
                    .let { if (it < 0) course.line.lastIndex else it }
                    .coerceAtMost(course.line.lastIndex)
                from to max(to, from)
            }
            return ProjectedLine(xs, ys, colours, spans, first.lat, first.lon, perLon)
        }
    }
}

private val MAP_SIZE = 132.dp
private const val CHIP_BRAKE_RANGE_M = 500.0
private const val URGENT_BRAKE_M = 120.0
