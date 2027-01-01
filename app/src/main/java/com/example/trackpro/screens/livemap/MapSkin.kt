package com.example.trackpro.screens.livemap

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.example.trackpro.R
import com.example.trackpro.extrasForUI.ProvideLook
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.LocalSunlight
import com.example.trackpro.theme.ThemeWorld
import com.example.trackpro.theme.TrackProColorScheme
import com.example.trackpro.theme.readableOn
import com.example.trackpro.theme.shapeSetFor
import com.example.trackpro.theme.sunlit
import com.example.trackpro.theme.typeSetFor

/**
 * The colours of one skin, all "#RRGGBB" so the map style and the HUD read the same values.
 *
 * The rule that keeps a skin from turning into a paint box: everything is a near-black neutral,
 * the roads are one light tone, and there is a single hot [accent].
 */
data class SkinColors(
    val ground: String,
    val water: String,
    val park: String,
    val building: String,
    /** Side streets, main roads and motorways, quietest first. */
    val street: String,
    val road: String,
    val motorway: String,
    /** The light spilling off main roads, and how strong it is, 0 to 1. */
    val glow: String,
    val glowStrength: Double,
    val label: String,
    /** The rim of the gauges. */
    val rim: String,
    /** The needle, the car and the driven line, and nothing else. */
    val accent: String,
    /**
     * Set for a tuner night city: roads are this dark and lit along their edges, buildings have lit
     * windows, and the screen gets a chase camera, a car with underglow and a round minimap.
     */
    val asphalt: String? = null,
) {
    val tuner: Boolean get() = asphalt != null
}

/**
 * How the live map is drawn. [THEME] takes the app theme's colours; the others are street-racing
 * game looks with our own names and colours, and carry nothing taken from a game.
 */
enum class MapSkin(@StringRes val title: Int, private val own: SkinColors?) {
    THEME(R.string.map_skin_theme, null),

    /** Early-2000s tuner nights: a wet city under amber street lights, and electric blue underglow. */
    NEON(
        R.string.map_skin_neon,
        SkinColors(
            ground = "#05070A", water = "#07131C", park = "#070B0B", building = "#12161C",
            street = "#5A4630", road = "#FFA02E", motorway = "#FFD08A",
            glow = "#FF8A14", glowStrength = 0.75,
            label = "#FFF3E2", rim = "#C9D3DC", accent = "#19C8FF",
            asphalt = "#16130F",
        )
    ),

    /** The police-chase look: bleached concrete and amber. */
    PURSUIT(
        R.string.map_skin_pursuit,
        SkinColors(
            ground = "#0F0E0C", water = "#171A1B", park = "#13130F", building = "#23211C",
            street = "#4A463D", road = "#A89E88", motorway = "#EDE2C8",
            glow = "#FFB300", glowStrength = 0.14,
            label = "#F5EFE2", rim = "#CFC4AA", accent = "#FFB300",
        )
    ),

    /** Mountain duels after dark: gunmetal, silver and red. */
    CANYON(
        R.string.map_skin_canyon,
        SkinColors(
            ground = "#07090B", water = "#0C151B", park = "#0A0E0E", building = "#181D22",
            street = "#38404A", road = "#929EAB", motorway = "#E8EEF4",
            glow = "#B8C8DA", glowStrength = 0.14,
            label = "#F0F4F8", rim = "#AEB9C5", accent = "#FF3131",
        )
    ),

    /** The modern coastal-city look: cyan light, hot pink on black. */
    SUNSET(
        R.string.map_skin_sunset,
        SkinColors(
            ground = "#07060D", water = "#0A1120", park = "#0A0A14", building = "#171428",
            street = "#2F2D50", road = "#1FBDD0", motorway = "#B5F5FB",
            glow = "#00C8E0", glowStrength = 0.42,
            label = "#EAFAFF", rim = "#1FBDD0", accent = "#FF2E88",
        )
    );

    /** This skin's colours; for [THEME], the roles of the app theme arranged the same way. */
    internal fun colorsIn(theme: TrackProColorScheme): SkinColors = own ?: with(theme) {
        SkinColors(
            ground = bgDeep.hex(),
            water = lerp(bgDeep, textFaint, 0.18f).hex(),
            park = lerp(bgDeep, bgCard, 0.5f).hex(),
            building = bgCard.hex(),
            street = lerp(bgDeep, textPrimary, 0.24f).hex(),
            road = lerp(bgDeep, textPrimary, 0.58f).hex(),
            motorway = textPrimary.hex(),
            glow = bgDeep.hex(), glowStrength = 0.0,
            label = textPrimary.hex(),
            rim = textMuted.hex(),
            accent = seriesPrimary.readableOn(bgDeep, 3f).hex(),
        )
    }

    fun next(): MapSkin = entries[(ordinal + 1) % entries.size]

    companion object {
        fun parse(name: String?): MapSkin = entries.firstOrNull { it.name == name } ?: THEME
    }
}

/** Puts everything on the live map screen in the skin: ground, gauges, plates and buttons. */
@Composable
fun SkinnedScreen(skin: MapSkin, content: @Composable (SkinColors) -> Unit) {
    val theme = TrackProTheme.colors
    val style = TrackProTheme.style
    val sunlight = LocalSunlight.current
    val skinColors = remember(skin, theme) { skin.colorsIn(theme) }
    val colors = remember(skinColors, theme, sunlight) {
        skinColors.screenColors(theme).let { if (sunlight) it.sunlit() else it }
    }
    val round = remember(style) {
        // One wide, heavy face for every skin: a typewriter or a manual's type is no race HUD.
        style.copy(type = typeSetFor(ThemeWorld.RACING), shapes = shapeSetFor(ThemeWorld.USUAL), capsHeadings = true)
    }
    ProvideLook(colors, round) { content(skinColors) }
}

/** The app's roles refilled from the skin. Tones a driver has to read are held to contrast. */
internal fun SkinColors.screenColors(theme: TrackProColorScheme): TrackProColorScheme {
    val ground = ground.toColor()
    val card = building.toColor()
    val ink = label.toColor()
    return theme.copy(
        bgDeep = ground,
        bgCard = card,
        bgElevated = street.toColor(),
        accent = accent.toColor(),
        onAccent = ground,
        textPrimary = ink,
        textMuted = lerp(ink, card, 0.25f).readableOn(card),
        textFaint = lerp(ink, card, 0.45f).readableOn(card, 3f),
        danger = Color(0xFFFF4D4D).readableOn(card),
        sectorLine = rim.toColor(),
        seriesPrimary = accent.toColor(),
        mapMarkerOutline = ground,
    )
}

private fun Color.hex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

/** "#RRGGBB" without android.graphics, so plain JVM tests can read a skin too. */
private fun String.toColor() = Color(0xFF000000 or removePrefix("#").toLong(16))

/**
 * A full MapLibre style in these colours, over the same OpenFreeMap tiles the app's other maps use.
 * It draws only what a driver needs in a glance: roads by importance, road names, water, parks and
 * low buildings.
 */
fun SkinColors.styleJson(): String {
    fun classes(vararg names: String) =
        """["match",["get","class"],[${names.joinToString(",") { "\"$it\"" }}],true,false]"""

    val motorways = classes("motorway")
    val roads = classes("trunk", "primary", "secondary", "tertiary")
    val streets = classes("minor", "service")

    /** Line width in dp at zoom 12, 15 and 18. */
    fun width(far: Double, mid: Double, near: Double) =
        """["interpolate",["exponential",1.5],["zoom"],12,$far,15,$mid,18,$near]"""

    fun line(id: String, filter: String, color: String, width: String, extra: String = "") =
        """{"id":"$id","type":"line","source":"omt","source-layer":"transportation","filter":$filter,
            "layout":{"line-cap":"round","line-join":"round"},
            "paint":{"line-color":"$color","line-width":$width$extra}}"""

    fun glowPaint(blur: Int) = ""","line-blur":$blur,"line-opacity":$glowStrength"""

    fun fill(id: String, layer: String, color: String, filter: String = """["match",["geometry-type"],["MultiPolygon","Polygon"],true,false]""") =
        """{"id":"$id","type":"fill","source":"omt","source-layer":"$layer","filter":$filter,
            "paint":{"fill-color":"$color"}}"""

    fun roadSurfaces(): List<String> = if (asphalt != null) listOf(
        // Lit kerbs with wet tarmac between them.
        line("street-edge", streets, street, width(0.6, 4.5, 20.0)),
        line("street", streets, asphalt, width(0.0, 2.5, 16.0)),
        line("road-edge", roads, road, width(2.0, 9.0, 36.0)),
        line("road", roads, asphalt, width(0.0, 5.0, 29.0)),
        line("motorway-edge", motorways, motorway, width(3.0, 11.0, 42.0)),
        line("motorway", motorways, asphalt, width(0.0, 6.5, 34.0)),
        // The street lights' reflection down the middle.
        line("wet", classes("motorway", "trunk", "primary", "secondary", "tertiary"), glow, width(0.5, 4.0, 24.0),
            ""","line-blur":7,"line-opacity":0.75"""),
    ) else listOf(
        line("street", streets, street, width(0.5, 3.0, 14.0)),
        line("road-edge", roads, ground, width(2.5, 9.0, 30.0)),
        line("road", roads, road, width(1.5, 6.0, 23.0)),
        line("motorway-edge", motorways, ground, width(3.5, 11.0, 36.0)),
        line("motorway", motorways, motorway, width(2.5, 8.0, 28.0)),
    )

    /** Low blocks: at full height they would hide the road ahead once the map is tilted. */
    fun block(id: String, paint: String, base: String, height: String) =
        """{"id":"$id","type":"fill-extrusion","source":"omt","source-layer":"building","minzoom":14,
            "paint":{$paint,"fill-extrusion-base":$base,"fill-extrusion-height":$height}}"""

    fun buildings(): List<String> {
        fun height(cap: Int) = """["min",$cap,["coalesce",["get","render_height"],6]]"""
        return if (tuner) listOf(
            block("building", """"fill-extrusion-pattern":"$WINDOWS"""", "0", height(18)),
            // A pattern covers the roof too, and a roof has no windows: a thin dark lid hides it.
            block("roof", """"fill-extrusion-color":"$building"""", height(18), """["+",0.4,${height(18)}]"""),
        ) else listOf(
            block("building", """"fill-extrusion-color":"$building","fill-extrusion-opacity":0.85""", "0", height(12)),
        )
    }

    val layers = listOf(
        """{"id":"ground","type":"background","paint":{"background-color":"$ground"}}""",
        fill("wood", "landcover", park, classes("wood", "grass")),
        fill("park", "park", park),
        fill("water", "water", water),
        """{"id":"river","type":"line","source":"omt","source-layer":"waterway",
            "paint":{"line-color":"$water","line-width":${width(1.0, 3.0, 10.0)}}}""",
        *buildings().toTypedArray(),
        line("road-glow", roads, glow, width(5.0, 18.0, 56.0), glowPaint(12)),
        line("motorway-glow", motorways, glow, width(8.0, 26.0, 72.0), glowPaint(16)),
        *roadSurfaces().toTypedArray(),
        """{"id":"road-name","type":"symbol","source":"omt","source-layer":"transportation_name","minzoom":13,
            "layout":{"symbol-placement":"line","symbol-spacing":350,
            "text-field":["coalesce",["get","name"],["get","ref"],""],
            "text-font":["Noto Sans Bold"],"text-size":14},
            "paint":{"text-color":"$label","text-halo-color":"$ground","text-halo-width":2}}""",
    )

    return style(layers)
}

/** The minimap's style: water and bold roads, no names, no buildings. */
fun SkinColors.miniStyleJson(): String {
    fun roads(id: String, color: String, near: Int, vararg classes: String) =
        """{"id":"$id","type":"line","source":"omt","source-layer":"transportation",
            "filter":["match",["get","class"],[${classes.joinToString(",") { "\"$it\"" }}],true,false],
            "layout":{"line-cap":"round","line-join":"round"},
            "paint":{"line-color":"$color","line-width":["interpolate",["linear"],["zoom"],12,1,16,$near]}}"""
    return style(
        listOf(
            """{"id":"ground","type":"background","paint":{"background-color":"$ground"}}""",
            """{"id":"water","type":"fill","source":"omt","source-layer":"water","paint":{"fill-color":"$water"}}""",
            roads("street", street, 4, "minor", "service"),
            roads("road", road, 8, "motorway", "trunk", "primary", "secondary", "tertiary"),
        )
    )
}

private fun style(layers: List<String>) = """{"version":8,"name":"TrackPro live map",
        "sources":{"omt":{"type":"vector","url":"https://tiles.openfreemap.org/planet"}},
        "glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
        "layers":[${layers.joinToString(",")}]}"""

/** The image name the tuner city's walls are drawn with, and its side in pixels. */
const val WINDOWS = "windows"
const val WINDOWS_SIZE = 64

/** A tile of wall, four windows by four, a few of them lit. ARGB, row by row. */
fun SkinColors.windowPixels(): IntArray {
    fun argb(hex: String) = (0xFF000000 or hex.removePrefix("#").toLong(16)).toInt()
    val wall = argb(building)
    val dark = argb("#1B222B")
    // One letter a window: Amber, Cool white, or dark.
    val lights = listOf("A.AA", ".CA.", "AA.C", ".A.A")
    return IntArray(WINDOWS_SIZE * WINDOWS_SIZE) { i ->
        val x = i % WINDOWS_SIZE
        val y = i / WINDOWS_SIZE
        if (x % 16 !in 4..11 || y % 16 !in 3..11) wall
        else when (lights[y / 16][x / 16]) {
            'A' -> argb("#E89A3C")
            'C' -> argb("#9FC4D6")
            else -> dark
        }
    }
}
