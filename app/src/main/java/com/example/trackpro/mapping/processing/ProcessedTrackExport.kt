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
            "lateral_spread_m,elevation_spread_m,left_extent_m,right_extent_m,left_width_m,right_width_m"

    fun toCsv(track: ProcessedTrack): String {
        val sb = StringBuilder(CSV_HEADER).append('\n')
        for (s in track.stations) {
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
                .append(num(s.rightWidthM, 2)).append('\n')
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
            .append("},\"geometry\":{\"type\":\"LineString\",\"coordinates\":")
        appendCoordinates(sb, track.stations)
        sb.append("}}")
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
