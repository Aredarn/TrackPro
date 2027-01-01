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
)

/**
 * How the live map is drawn. [THEME] takes the app theme's colours; the others are street-racing
 * game looks with our own names and colours, and carry nothing taken from a game.
 */
enum class MapSkin(@StringRes val title: Int, private val own: SkinColors?) {
    THEME(R.string.map_skin_theme, null),

    /** Early-2000s tuner nights: ice-blue light on black, orange needle. */
    NEON(
        R.string.map_skin_neon,
        SkinColors(
            ground = "#05070B", water = "#08182A", park = "#070C10", building = "#131B26",
            street = "#2A3D50", road = "#45B4F2", motorway = "#D6F1FF",
            glow = "#0A84FF", glowStrength = 0.50,
            label = "#E8F5FD", rim = "#45B4F2", accent = "#FF8A00",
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

    val layers = listOf(
        """{"id":"ground","type":"background","paint":{"background-color":"$ground"}}""",
        fill("wood", "landcover", park, classes("wood", "grass")),
        fill("park", "park", park),
        fill("water", "water", water),
        """{"id":"river","type":"line","source":"omt","source-layer":"waterway",
            "paint":{"line-color":"$water","line-width":${width(1.0, 3.0, 10.0)}}}""",
        // Low blocks: full height would hide the road ahead once the map is tilted.
        """{"id":"building","type":"fill-extrusion","source":"omt","source-layer":"building","minzoom":14,
            "paint":{"fill-extrusion-color":"$building","fill-extrusion-opacity":0.85,
            "fill-extrusion-height":["min",12,["coalesce",["get","render_height"],6]]}}""",
        line("road-glow", roads, glow, width(5.0, 18.0, 56.0), glowPaint(12)),
        line("motorway-glow", motorways, glow, width(8.0, 26.0, 72.0), glowPaint(16)),
        line("street", streets, street, width(0.5, 3.0, 14.0)),
        line("road-edge", roads, ground, width(2.5, 9.0, 30.0)),
        line("road", roads, road, width(1.5, 6.0, 23.0)),
        line("motorway-edge", motorways, ground, width(3.5, 11.0, 36.0)),
        line("motorway", motorways, motorway, width(2.5, 8.0, 28.0)),
        """{"id":"road-name","type":"symbol","source":"omt","source-layer":"transportation_name","minzoom":13,
            "layout":{"symbol-placement":"line","symbol-spacing":350,
            "text-field":["coalesce",["get","name"],["get","ref"],""],
            "text-font":["Noto Sans Bold"],"text-size":14},
            "paint":{"text-color":"$label","text-halo-color":"$ground","text-halo-width":2}}""",
    )

    return """{"version":8,"name":"TrackPro live map",
        "sources":{"omt":{"type":"vector","url":"https://tiles.openfreemap.org/planet"}},
        "glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
        "layers":[${layers.joinToString(",")}]}"""
}
