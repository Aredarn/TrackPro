package com.example.trackpro.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * Hex colours for MapLibre, chart and Canvas draw calls, which run outside composition and take
 * strings. Derived from the active palette, so maps and charts follow the theme: read it once in
 * the composable (`val viz = TrackProTheme.viz`) and hand the values to the draw callbacks.
 *
 * Start, finish and the gauge keep the timing convention in every world: green start, red finish,
 * green-amber-red sweep. The speed heatmap lives in `SpeedColorUtils` and runs green to red.
 */
data class VizColors(
    // ── Map ────────────────────────────────────────────────
    /** The track itself. */
    val trackLine: String,
    /** Track edges. */
    val boundaryLine: String,
    /** Sector gates. */
    val sectorMarker: String,
    /** Start. */
    val startMarker: String,
    /** Finish. */
    val endMarker: String,
    /** Ring behind markers so they read on any tile. */
    val darkOutline: String,
    /** The base map style for this ground. */
    val mapStyleUrl: String,
    /** The map's attribution button, in the world's quiet ink rather than MapLibre's blue. */
    val attributionTint: String,

    // ── Two overlaid laps ──────────────────────────────────
    val seriesPrimary: String,
    val seriesCompare: String,

    // ── Chart canvas ───────────────────────────────────────
    val chartBackground: String,
    val chartGrid: String,
    val chartAxisText: String,
    val chartLine: String,

    // ── Gauge sweep ────────────────────────────────────────
    val gaugeTrack: String,
    val gaugeLow: String,
    val gaugeMid: String,
    val gaugeHigh: String,
    val gaugeTick: String,
)

private fun Color.hex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

fun TrackProColorScheme.toViz(): VizColors = VizColors(
    trackLine = mapTrack.hex(),
    boundaryLine = mapBoundary.hex(),
    sectorMarker = accent.hex(),
    startMarker = (if (isLight) Color(0xFF1B7A3E) else Color(0xFF3DDC84)).hex(),
    endMarker = (if (isLight) Color(0xFFB3141E) else Color(0xFFFF4D4F)).hex(),
    darkOutline = mapMarkerOutline.hex(),
    mapStyleUrl = mapStyle.url,
    attributionTint = textFaint.hex(),
    seriesPrimary = seriesPrimary.hex(),
    seriesCompare = seriesCompare.hex(),
    chartBackground = bgCard.hex(),
    chartGrid = gridMajor.hex(),
    chartAxisText = textFaint.hex(),
    chartLine = seriesPrimary.hex(),
    gaugeTrack = bgElevated.hex(),
    gaugeLow = deltaGood.hex(),
    gaugeMid = deltaBad.hex(),
    gaugeHigh = danger.hex(),
    gaugeTick = textFaint.hex(),
)

/**
 * The active theme's [VizColors] for draw code that runs outside composition (MapLibre layer
 * builders, MPAndroidChart styling). [TrackProTheme] keeps [current] in step with the theme, so
 * every map and chart drawn after a switch takes the new world's inks.
 */
object DataVizColors {
    @Volatile
    var current: VizColors = paletteFor(ThemeId.Default).toViz()
        internal set

    /** The active world draws grid paper under its plots (the dyno sheet). */
    @Volatile
    var plotGrid: Boolean = false
        internal set

    val trackLine: String get() = current.trackLine
    val boundaryLine: String get() = current.boundaryLine
    val sectorMarker: String get() = current.sectorMarker
    val startMarker: String get() = current.startMarker
    val endMarker: String get() = current.endMarker
    val darkOutline: String get() = current.darkOutline
    val mapStyleUrl: String get() = current.mapStyleUrl
    val attributionTint: Int get() = android.graphics.Color.parseColor(current.attributionTint)
    /** True when traces are drawn over the pale positron tiles rather than the dark ones. */
    val mapIsLight: Boolean get() = current.mapStyleUrl == MapStyle.POSITRON.url
    val seriesPrimary: String get() = current.seriesPrimary
    val seriesCompare: String get() = current.seriesCompare
    val chartBackground: String get() = current.chartBackground
    val chartGrid: String get() = current.chartGrid
    val chartAxisText: String get() = current.chartAxisText
    val chartLine: String get() = current.chartLine
    val gaugeTrack: String get() = current.gaugeTrack
    val gaugeLow: String get() = current.gaugeLow
    val gaugeMid: String get() = current.gaugeMid
    val gaugeHigh: String get() = current.gaugeHigh
    val gaugeTick: String get() = current.gaugeTick
}
