package com.example.trackpro.mapping

import java.util.Locale

/**
 * Plain-text exports for the desktop side of the map pipeline (Blender, GIS tools, scripts).
 * Numbers always use a dot and fixed decimals: the app runs in Hungarian, whose default locale
 * would otherwise write commas and break every importer.
 */
object MappingExport {

    const val CSV_HEADER =
        "itow_ms,utc,lat,lon,height_ellipsoid_m,height_msl_m,hacc_m,vacc_m," +
            "vel_n_mps,vel_e_mps,vel_d_mps,gspeed_mps,heading_deg,sacc_mps,headacc_deg," +
            "pdop,fix_type,num_sv,verdict"

    fun toCsv(fixes: List<MappingFix>, gate: FixQualityGate = FixQualityGate()): String {
        val sb = StringBuilder(CSV_HEADER).append('\n')
        for (f in fixes) {
            sb.append(f.iTowMs).append(',')
                .append(f.utcMillis?.let(::isoUtc) ?: "").append(',')
                .append(num(f.latitude, 8)).append(',')
                .append(num(f.longitude, 8)).append(',')
                .append(num(f.ellipsoidHeightM, 3)).append(',')
                .append(num(f.mslHeightM, 3)).append(',')
                .append(num(f.hAccM, 3)).append(',')
                .append(num(f.vAccM, 3)).append(',')
                .append(num(f.velNorthMps, 3)).append(',')
                .append(num(f.velEastMps, 3)).append(',')
                .append(num(f.velDownMps, 3)).append(',')
                .append(num(f.groundSpeedMps, 3)).append(',')
                .append(num(f.headingDeg, 5)).append(',')
                .append(num(f.speedAccMps, 3)).append(',')
                .append(num(f.headingAccDeg, 5)).append(',')
                .append(num(f.pDop, 2)).append(',')
                .append(f.fixType).append(',')
                .append(f.numSv).append(',')
                .append(gate.judge(f).name).append('\n')
        }
        return sb.toString()
    }

    /**
     * GPX 1.1 track. Only fixes the [gate] accepts are written, and a new segment starts wherever
     * more than [maxGapMs] passed between two kept fixes, so a tunnel or a dropped link is not
     * drawn as a straight line. `<ele>` is height above mean sea level; the ellipsoid height and
     * the accuracy estimates travel as extension elements.
     */
    fun toGpx(
        name: String,
        fixes: List<MappingFix>,
        gate: FixQualityGate = FixQualityGate(),
        maxGapMs: Long = 1_000
    ): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"TrackPro\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("  <trk>\n    <name>").append(escapeXml(name)).append("</name>\n")

        var open = false
        var lastTow = -1L
        for (f in fixes) {
            if (gate.judge(f) != FixVerdict.OK) continue
            val gap = if (lastTow < 0) 0L else Math.floorMod(f.iTowMs - lastTow, 604_800_000L)
            if (open && gap > maxGapMs) {
                sb.append("    </trkseg>\n")
                open = false
            }
            if (!open) {
                sb.append("    <trkseg>\n")
                open = true
            }
            lastTow = f.iTowMs
            sb.append("      <trkpt lat=\"").append(num(f.latitude, 8))
                .append("\" lon=\"").append(num(f.longitude, 8)).append("\">\n")
                .append("        <ele>").append(num(f.mslHeightM, 3)).append("</ele>\n")
            f.utcMillis?.let { sb.append("        <time>").append(isoUtc(it)).append("</time>\n") }
            sb.append("        <extensions>")
                .append("<ellipsoid>").append(num(f.ellipsoidHeightM, 3)).append("</ellipsoid>")
                .append("<hacc>").append(num(f.hAccM, 3)).append("</hacc>")
                .append("<vacc>").append(num(f.vAccM, 3)).append("</vacc>")
                .append("<speed>").append(num(f.groundSpeedMps, 3)).append("</speed>")
                .append("<heading>").append(num(f.headingDeg, 3)).append("</heading>")
                .append("<pdop>").append(num(f.pDop, 2)).append("</pdop>")
                .append("</extensions>\n")
                .append("      </trkpt>\n")
        }
        if (open) sb.append("    </trkseg>\n")
        sb.append("  </trk>\n</gpx>\n")
        return sb.toString()
    }

    private fun num(value: Double, decimals: Int): String =
        String.format(Locale.ROOT, "%.${decimals}f", value)

    private fun escapeXml(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
