package com.example.trackpro.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** The 8-point grid, with 4 and 12 for the tight end. Shared by every world: layout never changes with the theme. */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Screen side margin. */
    val gutter = 16.dp
}

/** One world's corner language. */
data class TrackProShapeSet(
    val badge: CornerBasedShape,
    val chip: CornerBasedShape,
    val control: CornerBasedShape,
    val card: CornerBasedShape,
    val sheet: CornerBasedShape,
    /** Status pills and bar tracks: a capsule where the world allows one, a stamp where it doesn't. */
    val pill: Shape,
)

private fun corners(badge: Int, chip: Int, control: Int, card: Int, sheet: Int, pill: Shape) = TrackProShapeSet(
    badge = RoundedCornerShape(badge.dp),
    chip = RoundedCornerShape(chip.dp),
    control = RoundedCornerShape(control.dp),
    card = RoundedCornerShape(card.dp),
    sheet = RoundedCornerShape(sheet.dp),
    pill = pill,
)

internal fun shapeSetFor(world: ThemeWorld): TrackProShapeSet = when (world) {
    // Pressed steel panels: small radii, a capsule for status.
    ThemeWorld.RACING -> corners(4, 6, 6, 8, 12, CircleShape)
    // Paper is cut square; a status is a rubber stamp.
    ThemeWorld.SHEET -> corners(0, 0, 0, 0, 0, RoundedCornerShape(0.dp))
    // A printout: square with the slightest edge finish.
    ThemeWorld.DYNO -> corners(2, 2, 2, 2, 4, RoundedCornerShape(2.dp))
    // Ruled boxes in a manual.
    ThemeWorld.MANUAL -> corners(0, 0, 0, 0, 0, RoundedCornerShape(0.dp))
    // The category standard: soft, generous radii.
    ThemeWorld.USUAL -> corners(8, 12, 16, 24, 28, CircleShape)
}

/** The active world's shapes, read inside composition. */
object TrackProShapes {
    val badge: CornerBasedShape @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.shapes.badge
    val chip: CornerBasedShape @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.shapes.chip
    val control: CornerBasedShape @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.shapes.control
    val card: CornerBasedShape @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.shapes.card
    val sheet: CornerBasedShape @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.shapes.sheet
    val pill: Shape @Composable @ReadOnlyComposable get() = LocalTrackProStyle.current.shapes.pill
}
