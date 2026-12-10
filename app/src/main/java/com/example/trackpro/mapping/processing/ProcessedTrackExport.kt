package com.example.trackpro.mapping.processing

import com.example.trackpro.mapping.FixVerdict
import com.example.trackpro.mapping.MappingFix
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The finished centreline as text for the tools that come next (Blender, QGIS, a script that
 * builds the Assetto Corsa mesh). Dot decimals always: the app runs in Hungarian.
 */
object ProcessedTrackExport {

    const val CSV_HEADER =
        "s_m,lat,lon,elevation_m,heading_deg,curvature_per_m,radius_m,passes," +
            "lateral_spread_m,elevation_spread_m,left_extent_m,right_extent_m,left_width_m,right_width_m," +
            "x_m,y_m,left_edge_x_m,left_edge_y_m,right_edge_x_m,right_edge_y_m"

    /**
     * The last six columns are metres east and north of the first station (x_m, y_m), for tools that
     * want a flat scene (Blender, the Assetto Corsa mesh) rather than degrees, and the two track edges
     * in the same frame, empty where no edge pass was driven.
     */
    fun toCsv(track: ProcessedTrack): String {
        val sb = StringBuilder(CSV_HEADER).append('\n')
        val stations = track.stations
        val edges = edgeGeometry(stations)
        val x0 = stations.firstOrNull()?.x ?: 0.0
        val y0 = stations.firstOrNull()?.y ?: 0.0
        for ((i, s) in stations.withIndex()) {
            sb.append(num(s.sM, 2)).append(',')
                .append(num(s.latitude, 8)).append(',')
                .append(num(s.longitude, 8)).append(',')
                .append(num(s.elevationM, 3)).append(',')
                .append(num(s.headingDeg, 2)).append(',')
                .append(num(s.curvaturePerM, 6)).append(',')
                // A straight has no meaningful radius: left empty rather than a huge number.
                .append(if (abs(s.curvaturePerM) >= MIN_CURVATURE_FOR_RADIUS) num(1.0 / abs(s.curvaturePerM), 1) else "").append(',')
                .append(s.passes).append(',')
                .append(num(s.lateralSpreadM, 3)).append(',')
                .append(num(s.elevationSpreadM, 3)).append(',')
                .append(num(s.leftExtentM, 3)).append(',')
                .append(num(s.rightExtentM, 3)).append(',')
                .append(num(s.leftWidthM, 2)).append(',')
                .append(num(s.rightWidthM, 2)).append(',')
                .append(num(s.x - x0, 3)).append(',')
                .append(num(s.y - y0, 3)).append(',')
                .append(num(edges.leftX[i] - x0, 3)).append(',')
                .append(num(edges.leftY[i] - y0, 3)).append(',')
                .append(num(edges.rightX[i] - x0, 3)).append(',')
                .append(num(edges.rightY[i] - y0, 3)).append('\n')
        }
        return sb.toString()
    }

    /**
     * A FeatureCollection: the centreline as one LineString with `[lon, lat, elevation]`, and each
     * thin stretch as its own LineString tagged with why, so it shows up where it is when the file
     * is opened in a GIS.
     */
    fun toGeoJson(name: String, track: ProcessedTrack): String {
        val sb = StringBuilder()
        sb.append("{\"type\":\"FeatureCollection\",\"features\":[")
        sb.append("{\"type\":\"Feature\",\"properties\":{")
            .append("\"kind\":\"centerline\",\"name\":").append(jsonString(name))
            .append(",\"length_m\":").append(num(track.lengthM, 1, "null"))
            .append(",\"passes\":").append(track.passCount)
            .append(",\"closed\":").append(track.closed)
            .append(",\"reference_offset_m\":").append(track.referenceOffsetM?.let { num(it, 2, "null") } ?: "null")
            .append(",\"origin_lat\":").append(num(track.stations.firstOrNull()?.latitude ?: Double.NaN, 8, "null"))
            .append(",\"origin_lon\":").append(num(track.stations.firstOrNull()?.longitude ?: Double.NaN, 8, "null"))
            .append("},\"geometry\":{\"type\":\"LineString\",\"coordinates\":")
        appendCoordinates(sb, track.stations)
        sb.append("}}")
        appendEdges(sb, track.stations)
        for (span in track.weakSpans) {
            val part = track.stations.filter { it.sM in span.fromM..span.toM }
            if (part.size < 2) continue
            sb.append(",{\"type\":\"Feature\",\"properties\":{\"kind\":\"weak\",\"from_m\":").append(num(span.fromM, 1, "null"))
                .append(",\"to_m\":").append(num(span.toM, 1, "null"))
                .append(",\"reasons\":[").append(span.reasons.joinToString(",") { "\"${it.name}\"" })
                .append("]},\"geometry\":{\"type\":\"LineString\",\"coordinates\":")
            appendCoordinates(sb, part)
            sb.append("}}")
        }
        sb.append("]}\n")
        return sb.toString()
    }

    /** Each track edge as LineStrings, one per stretch where an edge pass was driven. */
    private fun appendEdges(sb: StringBuilder, stations: List<TrackStation>) {
        val edges = edgeGeometry(stations)
        for ((kind, xs, ys) in listOf(
            Triple("left_edge", edges.leftX, edges.leftY),
            Triple("right_edge", edges.rightX, edges.rightY)
        )) {
            var i = 0
            while (i < stations.size) {
                if (xs[i].isNaN()) { i++; continue }
                var j = i
                while (j < stations.size && !xs[j].isNaN()) j++
                if (j - i >= 2) {
                    sb.append(",{\"type\":\"Feature\",\"properties\":{\"kind\":\"").append(kind)
                        .append("\",\"from_m\":").append(num(stations[i].sM, 1, "null"))
                        .append(",\"to_m\":").append(num(stations[j - 1].sM, 1, "null"))
                        .append("},\"geometry\":{\"type\":\"LineString\",\"coordinates\":[")
                    for (k in i until j) {
                        if (k > i) sb.append(',')
                        val (lat, lon) = offsetLatLon(stations[k], xs[k] - stations[k].x, ys[k] - stations[k].y)
                        sb.append('[').append(num(lon, 8, "null")).append(',').append(num(lat, 8, "null")).append(',')
                            .append(num(stations[k].elevationM, 3, "null")).append(']')
                    }
                    sb.append("]}}")
                }
                i = j
            }
        }
    }

    private fun appendCoordinates(sb: StringBuilder, stations: List<TrackStation>) {
        sb.append('[')
        for ((i, s) in stations.withIndex()) {
            if (i > 0) sb.append(',')
            sb.append('[').append(num(s.longitude, 8, "null")).append(',').append(num(s.latitude, 8, "null")).append(',')
                .append(num(s.elevationM, 3, "null")).append(']')
        }
        sb.append(']')
    }

    /** [missing] is what a NaN becomes: empty in a CSV cell, null in JSON. */
    private fun num(value: Double, decimals: Int, missing: String = ""): String =
        if (value.isNaN() || value.isInfinite()) missing else String.format(Locale.ROOT, "%.${decimals}f", value)

    private fun jsonString(text: String): String =
        "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    /** The two track edges in the local frame, NaN where the width is not known. */
    internal class EdgeGeometry(val leftX: DoubleArray, val leftY: DoubleArray, val rightX: DoubleArray, val rightY: DoubleArray)

    /**
     * Edge points are the centreline moved sideways by the width, along the line's own normal (taken
     * over a few stations either side, so a station's noise does not tilt it). Left is the left of
     * the direction of the stations.
     */
    internal fun edgeGeometry(stations: List<TrackStation>): EdgeGeometry {
        val n = stations.size
        val nan = { DoubleArray(n) { Double.NaN } }
        val g = EdgeGeometry(nan(), nan(), nan(), nan())
        for (i in 0 until n) {
            val a = stations[maxOf(0, i - EDGE_NORMAL_REACH)]
            val b = stations[minOf(n - 1, i + EDGE_NORMAL_REACH)]
            val len = hypot(b.x - a.x, b.y - a.y)
            if (len == 0.0) continue
            val nx = -(b.y - a.y) / len
            val ny = (b.x - a.x) / len
            val s = stations[i]
            if (!s.leftWidthM.isNaN()) { g.leftX[i] = s.x + nx * s.leftWidthM; g.leftY[i] = s.y + ny * s.leftWidthM }
            if (!s.rightWidthM.isNaN()) { g.rightX[i] = s.x - nx * s.rightWidthM; g.rightY[i] = s.y - ny * s.rightWidthM }
        }
        return g
    }

    /** Latitude and longitude of a point [dx] east and [dy] north of [station], good over the few metres of a width. */
    internal fun offsetLatLon(station: TrackStation, dx: Double, dy: Double): Pair<Double, Double> {
        val lat = station.latitude + Math.toDegrees(dy / EARTH_RADIUS_M)
        val lon = station.longitude + Math.toDegrees(dx / (EARTH_RADIUS_M * Math.cos(Math.toRadians(station.latitude))))
        return lat to lon
    }

    private const val EDGE_NORMAL_REACH = 3
    private const val EARTH_RADIUS_M = 6_371_000.0

    // Below 1/1000 m the curvature is within the estimate's own noise (about 3e-4 rms on a straight
    // with four passes, peaks twice that): a radius there would be a made-up number, so the cell
    // stays empty. A bend gentler than 1 km radius is a straight for any track built from this.
    private const val MIN_CURVATURE_FOR_RADIUS = 1e-3
}

/**
 * Whether a recording looks like laps of a circuit rather than runs along a road: it ends within
 * 60 m of where it began, after a path much longer than that. A guess for the default; the user
 * can still tell the processing which it is.
 */
fun looksLikeLoop(fixes: List<MappingFix>, config: ProcessingConfig = ProcessingConfig()): Boolean {
    val good = fixes.filter { config.gate.judge(it) == FixVerdict.OK }
    if (good.size < 100) return false
    val frame = LocalFrame(good.first().latitude, good.first().longitude)
    val endGap = hypot(frame.x(good.last().longitude), frame.y(good.last().latitude))
    if (endGap > 60.0) return false
    var path = 0.0
    for (i in 1 until good.size) {
        path += hypot(
            frame.x(good[i].longitude) - frame.x(good[i - 1].longitude),
            frame.y(good[i].latitude) - frame.y(good[i - 1].latitude)
        )
    }
    return path > 400.0
}
