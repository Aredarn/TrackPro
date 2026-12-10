package com.example.trackpro.mapping.processing

import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** One height sample from an outside source: a lidar point, a DEM sample, a point of a surveyed profile. */
data class ReferencePoint(val latitude: Double, val longitude: Double, val elevationM: Double)

/**
 * Ground height along a road, from points given in order (as a track or a lidar profile is):
 * the height at any place near the road is interpolated along the line the points make.
 *
 * Nearest-point lookup would be wrong on a slope: points 10 m apart on a 10 % grade are a metre
 * apart in height, so the height is taken from the nearest spot on the *segment* between points.
 * Points more than [MAX_LINK_M] apart are not joined (a gap, or a cloud not given in order), and
 * stand alone. Beyond [maxDistanceM] from the line the answer is null, so a reference for one
 * road never lends its heights to another.
 */
class ReferenceProfile(
    points: List<ReferencePoint>,
    private val maxDistanceM: Double = 30.0
) : ElevationReference {

    private val frame = LocalFrame(points[0].latitude, points[0].longitude)
    private val x = DoubleArray(points.size) { frame.x(points[it].longitude) }
    private val y = DoubleArray(points.size) { frame.y(points[it].latitude) }
    private val z = DoubleArray(points.size) { points[it].elevationM }

    /** Segment i runs from point i to point i + 1 when linked, and is just point i otherwise. */
    private val linked = BooleanArray(points.size) { i -> i + 1 < points.size && hypot(x[i + 1] - x[i], y[i + 1] - y[i]) <= MAX_LINK_M }
    private val grid = HashMap<Long, MutableList<Int>>()

    val pointCount: Int = points.size
    val minElevationM: Double = z.min()
    val maxElevationM: Double = z.max()
    val minLatitude: Double = points.minOf { it.latitude }
    val maxLatitude: Double = points.maxOf { it.latitude }
    val minLongitude: Double = points.minOf { it.longitude }
    val maxLongitude: Double = points.maxOf { it.longitude }

    /** Length of the joined line, metres. */
    val lengthM: Double = (0 until points.size - 1).filter { linked[it] }.sumOf { hypot(x[it + 1] - x[it], y[it + 1] - y[it]) }

    init {
        require(points.isNotEmpty()) { "A reference needs at least one point" }
        for (i in points.indices) {
            val j = if (linked[i]) i + 1 else i
            val x0 = floor(min(x[i], x[j]) / CELL_M).toLong(); val x1 = floor(max(x[i], x[j]) / CELL_M).toLong()
            val y0 = floor(min(y[i], y[j]) / CELL_M).toLong(); val y1 = floor(max(y[i], y[j]) / CELL_M).toLong()
            for (cx in x0..x1) for (cy in y0..y1) grid.getOrPut(key(cx, cy)) { ArrayList(4) }.add(i)
        }
    }

    override fun heightM(latitude: Double, longitude: Double): Double? {
        val px = frame.x(longitude)
        val py = frame.y(latitude)
        val reach = Math.ceil(maxDistanceM / CELL_M).toLong()
        val cx = floor(px / CELL_M).toLong()
        val cy = floor(py / CELL_M).toLong()
        var bestDist = Double.MAX_VALUE
        var bestZ = Double.NaN
        for (gx in cx - reach..cx + reach) for (gy in cy - reach..cy + reach) {
            val bucket = grid[key(gx, gy)] ?: continue
            for (i in bucket) {
                if (!linked[i]) {
                    val d = hypot(px - x[i], py - y[i])
                    if (d < bestDist) { bestDist = d; bestZ = z[i] }
                    continue
                }
                val dx = x[i + 1] - x[i]; val dy = y[i + 1] - y[i]
                val len2 = dx * dx + dy * dy
                val t = if (len2 == 0.0) 0.0 else (((px - x[i]) * dx + (py - y[i]) * dy) / len2).coerceIn(0.0, 1.0)
                val d = hypot(px - (x[i] + t * dx), py - (y[i] + t * dy))
                if (d < bestDist) { bestDist = d; bestZ = z[i] + t * (z[i + 1] - z[i]) }
            }
        }
        return if (bestDist <= maxDistanceM) bestZ else null
    }

    private fun key(cx: Long, cy: Long): Long = cx * 1_000_003L + cy

    private companion object {
        const val CELL_M = 40.0
        const val MAX_LINK_M = 150.0
    }
}
