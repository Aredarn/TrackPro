package com.example.trackpro.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * TrackPro's colour worlds: five automotive themes the driver picks in Settings › Theme.
 *
 * - [ThemeWorld.RACING] Versenyszínek: a nation's international racing colour paints the chrome,
 *   the key number sits on a racing number plate. One variant per nation.
 * - [ThemeWorld.SHEET] Időmérő lap: the club timekeeper's printout, paper and ink, the best time
 *   ringed in red pen. Variants are the paper stocks.
 * - [ThemeWorld.DYNO] Fékpadlap: the dyno run printout, a grid under every plot and the peak value
 *   boxed. Variants are the grid inks.
 * - [ThemeWorld.MANUAL] Szerelési kézikönyv: the workshop manual, heavy ink rules and numbered
 *   callouts, a coloured cover band.
 * - [ThemeWorld.USUAL] A megszokott: graphite cards and one accent, played straight.
 *
 * Every world fills the same roles, so screens read roles, never a world. The palettes themselves
 * live in [ThemePalettes], generated from `shared/themes/palettes.py`, which checks every pair a
 * screen relies on for contrast before it writes anything.
 */
enum class ThemeWorld { RACING, SHEET, DYNO, MANUAL, USUAL }

/** The OpenFreeMap base style that suits a ground: dark tiles under dark worlds, positron under paper. */
enum class MapStyle(val url: String) {
    DARK("https://tiles.openfreemap.org/styles/dark"),
    POSITRON("https://tiles.openfreemap.org/styles/positron")
}

/** One theme: a world and one of its variants. Stored as "world/variant", e.g. "racing/hu". */
data class ThemeId(val world: ThemeWorld, val variant: String) {
    val key: String get() = "${world.name.lowercase()}/$variant"

    companion object {
        val Default = ThemeId(ThemeWorld.RACING, "it")

        /** Parses a stored key; anything unknown falls back to null so the caller can pick a default. */
        fun parse(key: String?): ThemeId? {
            val parts = key?.split('/') ?: return null
            if (parts.size != 2) return null
            val world = ThemeWorld.entries.firstOrNull { it.name.equals(parts[0], ignoreCase = true) } ?: return null
            return ThemeId(world, parts[1]).takeIf { it in ThemePalettes }
        }
    }
}

/** The variants of each world, in the order the picker shows them. */
val ThemeCatalogue: Map<ThemeWorld, List<ThemeId>> =
    ThemeWorld.entries.associateWith { world -> ThemePalettes.keys.filter { it.world == world } }

fun paletteFor(id: ThemeId): TrackProColorScheme = ThemePalettes[id] ?: ThemePalettes.getValue(ThemeId.Default)

data class TrackProColorScheme(
    /** Page ground. */
    val bgDeep: Color,
    /** A container on the ground. */
    val bgCard: Color,
    /** Raised off a container: selected, pressed, an input, a chip. */
    val bgElevated: Color,

    /** The world's chrome: the top bar, the Drive header band. */
    val shell: Color,
    val onShell: Color,
    val onShellMuted: Color,

    /** Only what can be pressed: filled buttons, the selected tab, toggles. */
    val accent: Color,
    val onAccent: Color,
    /** Quiet icon and structure tone. */
    val accentMuted: Color,

    val textPrimary: Color,
    val textMuted: Color,
    val textFaint: Color,

    /** The key figure's plate (racing number plate, peak box, paper). */
    val plate: Color,
    val onPlate: Color,
    val plateEdge: Color,
    /** The world's own mark: red pen, the dyno trace, the cover colour, a nation's second colour. */
    val signature: Color,

    /** Up on your time, healthy link, backed up. */
    val deltaGood: Color,
    /** Down on your time, pending. Amber, never red. */
    val deltaBad: Color,
    /** Genuine fault and destructive actions only. */
    val danger: Color,

    /** Rules and dividers. */
    val sectorLine: Color,
    val gridMinor: Color,
    val gridMajor: Color,
    /** The lap or run under inspection. */
    val seriesPrimary: Color,
    /** The lap or run it is compared with. */
    val seriesCompare: Color,

    /** Drawn over map tiles. */
    val mapTrack: Color,
    val mapBoundary: Color,
    val mapMarkerOutline: Color,

    /** True when the ground is paper rather than dark: Material and the system bars follow it. */
    val isLight: Boolean,
    val mapStyle: MapStyle,
)

/**
 * The same world pushed for direct sun: dark grounds drop to black, paper goes to white, and
 * every text tone moves toward the primary ink. Keys, accents and plates keep their colour so the
 * world stays recognisable.
 */
fun TrackProColorScheme.sunlit(): TrackProColorScheme {
    val toward = if (isLight) Color.White else Color.Black
    val ink = if (isLight) Color.Black else Color.White
    return copy(
        bgDeep = toward,
        bgCard = lerp(bgCard, toward, 0.45f),
        bgElevated = lerp(bgElevated, toward, 0.25f),
        textPrimary = ink,
        // Captions and units are read in glare too: they step almost all the way to ink.
        textMuted = lerp(textMuted, ink, 0.75f),
        textFaint = lerp(textFaint, ink, 0.6f),
        sectorLine = lerp(sectorLine, ink, 0.35f),
        gridMajor = lerp(gridMajor, ink, 0.25f),
        mapMarkerOutline = toward,
    )
}

// ── Role aliases ───────────────────────────────────────────
// Earlier code reads the colours by these names; they mean the same roles in every world.

/** The page ground. */
val TrackProColorScheme.panel: Color get() = bgDeep

/** A container. */
val TrackProColorScheme.field: Color get() = bgCard

/** A raised or selected surface on a container. */
val TrackProColorScheme.fieldLive: Color get() = bgElevated

/** Primary text. */
val TrackProColorScheme.marking: Color get() = textPrimary

/** Secondary text. */
val TrackProColorScheme.markingDim: Color get() = textMuted

/** An unfilled segment of a progress bar. */
val TrackProColorScheme.segmentOff: Color get() = bgElevated

/** Hairline divider. */
val TrackProColorScheme.bezel: Color get() = sectorLine

/** The accent at 14%: selected rows, soft highlights. */
val TrackProColorScheme.accentSoft: Color get() = accent.copy(alpha = 0.14f)

/** Kept for older call sites: worlds no longer draw coloured glows, so this is the plain shadow. */
val TrackProColorScheme.accentGlow: Color get() = cardShadow

/** Shadow colour for raised containers in the worlds that have them. */
val TrackProColorScheme.cardShadow: Color get() = Color.Black.copy(alpha = if (isLight) 0.18f else 0.55f)

/** A 1dp top highlight on raised elements in dark worlds. */
val TrackProColorScheme.highlight: Color get() = if (isLight) Color.Transparent else Color.White.copy(alpha = 0.06f)
