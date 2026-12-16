package com.example.trackpro.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.example.trackpro.R

/**
 * The faces the worlds draw from, all bundled so a theme looks the same offline.
 *
 * Archivo is one variable file with a width axis, so the racing plate's wide numerals, the
 * manual's condensed headings and every world's body text come from the same face at different
 * widths. Courier Prime is the timing sheet's typewriter. The usual world keeps the platform sans.
 */
@OptIn(ExperimentalTextApi::class)
object TrackProFonts {
    private fun archivo(weight: Int, width: Float) = Font(
        R.font.archivo,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width))
    )

    val Archivo = FontFamily((400..900 step 100).map { archivo(it, 100f) })
    val ArchivoCondensed = FontFamily((500..900 step 100).map { archivo(it, 75f) })
    val ArchivoExpanded = FontFamily((600..900 step 100).map { archivo(it, 125f) })
    val CourierPrime = FontFamily(
        Font(R.font.courier_prime_regular, FontWeight.Normal),
        Font(R.font.courier_prime_bold, FontWeight.Bold),
    )
    val System: FontFamily = FontFamily.SansSerif
}

/**
 * Tabular, lining figures: the monospaced variant of the numerals. A running lap timer with
 * proportional digits physically shifts as it counts; fixed advances hold it still.
 */
private const val TabularFigures = "tnum, lnum"

/**
 * Resize a style, scaling leading and tracking with it, so a style keeps the spacing it was
 * drawn with at any size.
 */
fun TextStyle.atSize(size: TextUnit): TextStyle {
    if (!fontSize.isSpecified || fontSize.value <= 0f) return copy(fontSize = size)
    val k = size.value / fontSize.value
    return copy(
        fontSize = size,
        lineHeight = if (lineHeight.isSpecified && lineHeight.value > 0f)
            (lineHeight.value * k).sp else lineHeight,
        letterSpacing = if (letterSpacing.isSpecified)
            (letterSpacing.value * k).sp else letterSpacing
    )
}

/** One world's six roles. Every world keeps the same sizes, so layouts hold when the theme changes. */
data class TrackProTypeSet(
    /** The one number a screen exists to show. */
    val displayNumeric: TextStyle,
    /** A stat value: best, last, split, speed, count. */
    val statValue: TextStyle,
    /** Card titles, a car's name, a screen's own heading. */
    val titleLarge: TextStyle,
    /** Row labels and emphasised body. */
    val titleMedium: TextStyle,
    /** Captions, metadata, the name under a stat. */
    val label: TextStyle,
    /** Running text. */
    val body: TextStyle,
)

private fun style(
    family: FontFamily,
    size: Float,
    line: Float,
    weight: Int,
    tracking: Float = 0f,
) = TextStyle(
    fontFamily = family,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = FontWeight(weight),
    letterSpacing = tracking.sp,
    fontFeatureSettings = TabularFigures,
)

internal fun typeSetFor(world: ThemeWorld): TrackProTypeSet = when (world) {
    // Painted racing numbers: wide and heavy for figures, plain Archivo for the rest.
    ThemeWorld.RACING -> TrackProTypeSet(
        displayNumeric = style(TrackProFonts.ArchivoExpanded, 38f, 44f, 900, -0.8f),
        statValue = style(TrackProFonts.Archivo, 20f, 25f, 800, -0.3f),
        titleLarge = style(TrackProFonts.Archivo, 21f, 26f, 800, -0.2f),
        titleMedium = style(TrackProFonts.Archivo, 15f, 22f, 700),
        label = style(TrackProFonts.Archivo, 12f, 16f, 500, 0.2f),
        body = style(TrackProFonts.Archivo, 15f, 22f, 400),
    )
    // The printout: typewriter figures, condensed headings like a results-sheet head.
    ThemeWorld.SHEET -> TrackProTypeSet(
        displayNumeric = style(TrackProFonts.CourierPrime, 40f, 46f, 700, -1.2f),
        statValue = style(TrackProFonts.CourierPrime, 20f, 26f, 700, -0.4f),
        titleLarge = style(TrackProFonts.ArchivoCondensed, 23f, 28f, 700),
        titleMedium = style(TrackProFonts.Archivo, 15f, 22f, 600),
        label = style(TrackProFonts.Archivo, 12f, 16f, 500, 0.2f),
        body = style(TrackProFonts.Archivo, 15f, 22f, 400),
    )
    // The dyno printout: engineering grotesque, condensed captions.
    ThemeWorld.DYNO -> TrackProTypeSet(
        displayNumeric = style(TrackProFonts.Archivo, 40f, 46f, 800, -1.0f),
        statValue = style(TrackProFonts.Archivo, 20f, 26f, 700, -0.3f),
        titleLarge = style(TrackProFonts.Archivo, 21f, 26f, 800, -0.2f),
        titleMedium = style(TrackProFonts.Archivo, 15f, 22f, 600),
        label = style(TrackProFonts.ArchivoCondensed, 13f, 16f, 600, 0.3f),
        body = style(TrackProFonts.Archivo, 15f, 22f, 400),
    )
    // The manual: condensed bold headings and figures, plain text for instructions.
    ThemeWorld.MANUAL -> TrackProTypeSet(
        displayNumeric = style(TrackProFonts.ArchivoCondensed, 44f, 48f, 800, -0.6f),
        statValue = style(TrackProFonts.ArchivoCondensed, 21f, 26f, 800),
        titleLarge = style(TrackProFonts.ArchivoCondensed, 24f, 28f, 800),
        titleMedium = style(TrackProFonts.Archivo, 15f, 22f, 700),
        label = style(TrackProFonts.ArchivoCondensed, 13f, 16f, 600, 0.3f),
        body = style(TrackProFonts.Archivo, 15f, 22f, 400),
    )
    // The category standard: the platform sans at its usual scale.
    ThemeWorld.USUAL -> TrackProTypeSet(
        displayNumeric = style(TrackProFonts.System, 40f, 46f, 600, -0.8f),
        statValue = style(TrackProFonts.System, 20f, 26f, 600, -0.2f),
        titleLarge = style(TrackProFonts.System, 20f, 26f, 600, -0.1f),
        titleMedium = style(TrackProFonts.System, 15f, 22f, 600),
        label = style(TrackProFonts.System, 12f, 16f, 400, 0.1f),
        body = style(TrackProFonts.System, 15f, 22f, 400),
    )
}

/**
 * The active world's type roles. Read inside composition, so a theme change restyles every
 * screen without touching it.
 */
object TrackProType {
    val displayNumeric: TextStyle @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.type.displayNumeric
    val statValue: TextStyle @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.type.statValue
    val titleLarge: TextStyle @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.type.titleLarge
    val titleMedium: TextStyle @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.type.titleMedium
    val label: TextStyle @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.type.label
    val body: TextStyle @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.type.body
}
