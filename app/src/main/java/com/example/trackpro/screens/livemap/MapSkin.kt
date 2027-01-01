package com.example.trackpro.screens.livemap

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.example.trackpro.R
import com.example.trackpro.extrasForUI.ProvideLook
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.LocalSunlight
import com.example.trackpro.theme.MapStyle
import com.example.trackpro.theme.ThemeWorld
import com.example.trackpro.theme.TrackProColorScheme
import com.example.trackpro.theme.TrackProStyle
import com.example.trackpro.theme.readableOn
import com.example.trackpro.theme.shapeSetFor
import com.example.trackpro.theme.sunlit
import com.example.trackpro.theme.typeSetFor

/** The colours of one skin, all "#RRGGBB" so the map style and the Compose arrow read the same values. */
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
    /** The driven line and the car. */
    val trail: String,
    val car: String,
    val carEdge: String,
)

/**
 * How the live map is drawn. [THEME] is the app theme's own map; the others are street-racing
 * game looks with our own names and colours, and carry nothing taken from a game.
 */
enum class MapSkin(@StringRes val title: Int, val colors: SkinColors?) {
    THEME(R.string.map_skin_theme, null),

    /** Early-2000s tuner nights: blue-black city, electric blue streets, acid green car. */
    NEON(
        R.string.map_skin_neon,
        SkinColors(
            ground = "#050914", water = "#0A1B3D", park = "#07161A", building = "#111C38",
            street = "#1F4B8F", road = "#1E9BFF", motorway = "#8FE3FF",
            glow = "#0A6CFF", glowStrength = 0.55,
            label = "#CFEFFF", trail = "#B6FF2E", car = "#B6FF2E", carEdge = "#050914",
        )
    ),

    /** The police-chase look: a bleached, sepia industrial city with amber roads. */
    PURSUIT(
        R.string.map_skin_pursuit,
        SkinColors(
            ground = "#17150F", water = "#262A25", park = "#1E2015", building = "#2C281D",
            street = "#6B6350", road = "#C9B88A", motorway = "#FFB21A",
            glow = "#FF9A00", glowStrength = 0.20,
            label = "#F4E9CC", trail = "#FF4B1F", car = "#FFFFFF", carEdge = "#17150F",
        )
    ),

    /** Mountain passes after dark: charcoal and teal with ember-orange roads. */
    CANYON(
        R.string.map_skin_canyon,
        SkinColors(
            ground = "#0B1314", water = "#0D2F36", park = "#10201C", building = "#1B2728",
            street = "#3E5A5C", road = "#E2722B", motorway = "#FFC07A",
            glow = "#FF5A00", glowStrength = 0.40,
            label = "#FFE3CB", trail = "#2FE6D0", car = "#2FE6D0", carEdge = "#0B1314",
        )
    ),

    /** The modern coastal-city look: violet night, hot pink roads, cyan highlights. */
    SUNSET(
        R.string.map_skin_sunset,
        SkinColors(
            ground = "#120A24", water = "#1B1650", park = "#171434", building = "#25174A",
            street = "#5B3C96", road = "#FF3D9A", motorway = "#FFB3DC",
            glow = "#FF1F8F", glowStrength = 0.50,
            label = "#FFE0F2", trail = "#33E6FF", car = "#33E6FF", carEdge = "#120A24",
        )
    );

    fun next(): MapSkin = entries[(ordinal + 1) % entries.size]

    companion object {
        fun parse(name: String?): MapSkin = entries.firstOrNull { it.name == name } ?: THEME
    }
}

/**
 * Puts the whole live map screen in the skin, not only its map: ground, cards, buttons and figures.
 * [MapSkin.THEME] keeps the app theme's colours and type. Every skin, that one too, gets the soft
 * corners that go with the round dials.
 */
@Composable
fun SkinnedScreen(skin: MapSkin, content: @Composable () -> Unit) {
    val theme = TrackProTheme.colors
    val style = TrackProTheme.style
    val sunlight = LocalSunlight.current
    val round = shapeSetFor(ThemeWorld.USUAL)
    val look = remember(skin, theme, style, sunlight) {
        val own = skin.colors
        if (own == null) theme to style.copy(shapes = round)
        else own.screenColors(theme).let { if (sunlight) it.sunlit() else it } to own.screenStyle(style)
    }
    ProvideLook(look.first, look.second, content)
}

private fun SkinColors.screenStyle(theme: TrackProStyle) = theme.copy(
    // One sporty face for every skin, whatever the app's theme: a typewriter under neon is neither.
    type = typeSetFor(ThemeWorld.DYNO),
    shapes = shapeSetFor(ThemeWorld.USUAL),
    capsHeadings = true,
)

/** The theme's roles refilled from the skin. Tones a driver has to read are held to contrast. */
internal fun SkinColors.screenColors(theme: TrackProColorScheme): TrackProColorScheme {
    val ground = ground.toColor()
    val card = building.toColor()
    val ink = label.toColor()
    return theme.copy(
        bgDeep = ground,
        bgCard = card,
        bgElevated = lerp(card, street.toColor(), 0.45f),
        accent = car.toColor(),
        onAccent = carEdge.toColor(),
        textPrimary = ink,
        textMuted = lerp(ink, card, 0.25f).readableOn(card),
        textFaint = lerp(ink, card, 0.45f).readableOn(card, 3f),
        deltaGood = Color(0xFF3DDC84).readableOn(card),
        deltaBad = Color(0xFFFFB020).readableOn(card),
        danger = Color(0xFFFF5C5C).readableOn(card),
        sectorLine = road.toColor(),
        seriesPrimary = trail.toColor().readableOn(card, 3f),
        mapMarkerOutline = carEdge.toColor(),
        isLight = false,
        mapStyle = MapStyle.DARK,
    )
}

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
