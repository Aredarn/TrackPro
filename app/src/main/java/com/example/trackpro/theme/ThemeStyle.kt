package com.example.trackpro.theme

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * What a world lends a screen besides colour: its type, its corners, how containers and chrome
 * are drawn, and its one signature move, the way the key figure is set. Layout, navigation and
 * controls stay the same in every world; only these change.
 */
data class TrackProStyle(
    val world: ThemeWorld,
    val type: TrackProTypeSet,
    val shapes: TrackProShapeSet,
    val container: ContainerTreatment,
    val topBar: BarTreatment,
    val tabBar: TabTreatment,
    val keyFigure: KeyFigureStyle,
    /** Section titles and captions set in capitals, like a printed form. */
    val capsHeadings: Boolean,
    /** Plots draw the world's grid under their traces. */
    val plotGrid: Boolean,
)

/** How a container separates from the ground. */
enum class ContainerTreatment {
    /** A filled panel with a hairline edge (racing). */
    BORDERED,
    /** No box: a heavy ink rule above, a hairline below (timing sheet). */
    RULED,
    /** A white printout panel edged in grid ink (dyno). */
    PRINTOUT,
    /** A box drawn in heavy ink (manual). */
    FRAMED,
    /** A raised card with a soft shadow (usual). */
    RAISED,
}

/** How the screen's top bar is drawn. */
enum class BarTreatment {
    /** Painted in the world's chrome colour, edge to edge, under the status bar too. */
    PAINTED,
    /** On the ground, closed by a heavy ink rule. */
    RULED,
    /** On the ground, nothing else. */
    PLAIN,
}

/** How the tab bar is drawn. */
enum class TabTreatment {
    /** Docked full width, the selected tab marked by a bar across its top edge. */
    DOCKED_STRIPE,
    /** Docked full width under an ink rule, the selected tab underlined. */
    DOCKED_UNDERLINE,
    /** Docked full width on the card colour, a pill behind the selected icon (Material's own bar). */
    DOCKED_PILL,
}

/** The signature move: how the one number a screen exists for is set. */
enum class KeyFigureStyle {
    /** Black numerals on a racing number plate. */
    PLATE,
    /** Typewriter figures ringed in red pen. */
    RING,
    /** The value boxed like a dyno sheet's peak reading. */
    PEAK_BOX,
    /** A ruled specification row, caption left, value right. */
    CALLOUT,
    /** A large number with its caption. */
    PLAIN,
}

fun styleFor(world: ThemeWorld): TrackProStyle = when (world) {
    ThemeWorld.RACING -> TrackProStyle(
        world, typeSetFor(world), shapeSetFor(world),
        container = ContainerTreatment.BORDERED,
        topBar = BarTreatment.PAINTED,
        tabBar = TabTreatment.DOCKED_STRIPE,
        keyFigure = KeyFigureStyle.PLATE,
        capsHeadings = true,
        plotGrid = false,
    )
    ThemeWorld.SHEET -> TrackProStyle(
        world, typeSetFor(world), shapeSetFor(world),
        container = ContainerTreatment.RULED,
        topBar = BarTreatment.RULED,
        tabBar = TabTreatment.DOCKED_UNDERLINE,
        keyFigure = KeyFigureStyle.RING,
        capsHeadings = true,
        plotGrid = false,
    )
    ThemeWorld.DYNO -> TrackProStyle(
        world, typeSetFor(world), shapeSetFor(world),
        container = ContainerTreatment.PRINTOUT,
        topBar = BarTreatment.PAINTED,
        tabBar = TabTreatment.DOCKED_STRIPE,
        keyFigure = KeyFigureStyle.PEAK_BOX,
        capsHeadings = true,
        plotGrid = true,
    )
    ThemeWorld.MANUAL -> TrackProStyle(
        world, typeSetFor(world), shapeSetFor(world),
        container = ContainerTreatment.FRAMED,
        topBar = BarTreatment.PAINTED,
        tabBar = TabTreatment.DOCKED_UNDERLINE,
        keyFigure = KeyFigureStyle.CALLOUT,
        capsHeadings = true,
        plotGrid = false,
    )
    ThemeWorld.USUAL -> TrackProStyle(
        world, typeSetFor(world), shapeSetFor(world),
        container = ContainerTreatment.RAISED,
        topBar = BarTreatment.PLAIN,
        tabBar = TabTreatment.DOCKED_PILL,
        keyFigure = KeyFigureStyle.PLAIN,
        capsHeadings = false,
        plotGrid = false,
    )
}

val LocalTrackProStyle = staticCompositionLocalOf { styleFor(ThemeId.Default.world) }

/** True while the sunlight switch is on: rules and edges draw heavier as well as darker. */
val LocalSunlight = staticCompositionLocalOf { false }
