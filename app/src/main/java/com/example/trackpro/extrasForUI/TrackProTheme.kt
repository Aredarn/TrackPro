package com.example.trackpro.extrasForUI

import com.example.trackpro.theme.LocalSunlight
import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.trackpro.components.rememberReducedMotion
import com.example.trackpro.theme.BarTreatment
import com.example.trackpro.theme.DataVizColors
import com.example.trackpro.theme.LocalTrackProStyle
import com.example.trackpro.theme.TabTreatment
import com.example.trackpro.theme.ThemeId
import com.example.trackpro.theme.TrackProColorScheme
import com.example.trackpro.theme.TrackProStyle
import com.example.trackpro.theme.VizColors
import com.example.trackpro.theme.paletteFor
import com.example.trackpro.theme.styleFor
import com.example.trackpro.theme.sunlit
import com.example.trackpro.theme.toViz

private val LocalTrackProColors = staticCompositionLocalOf { paletteFor(ThemeId.Default) }
private val LocalVizColors = staticCompositionLocalOf { paletteFor(ThemeId.Default).toViz() }
private val LocalThemeId = staticCompositionLocalOf { ThemeId.Default }

object TrackProTheme {
    val colors: TrackProColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalTrackProColors.current

    /** The world's type, shapes, chrome and key-figure style. */
    val style: TrackProStyle
        @Composable
        @ReadOnlyComposable
        get() = LocalTrackProStyle.current

    /** Hex colours for maps and charts drawn outside composition. */
    val viz: VizColors
        @Composable
        @ReadOnlyComposable
        get() = LocalVizColors.current

    /** Which theme is showing, for the picker. */
    val id: ThemeId
        @Composable
        @ReadOnlyComposable
        get() = LocalThemeId.current
}

/**
 * Content drawn on the painted chrome (a top bar's trailing slot, the Drive header band) reads
 * the chrome's inks through the ordinary roles, so a "muted" caption written for the ground stays
 * readable on a red, green or silver bar without every call site knowing which world is active.
 */
@Composable
fun ProvideShellColors(content: @Composable () -> Unit) {
    val c = LocalTrackProColors.current
    CompositionLocalProvider(
        LocalTrackProColors provides c.copy(
            textPrimary = c.onShell,
            textMuted = c.onShellMuted,
            textFaint = c.onShellMuted,
            bgElevated = c.onShell.copy(alpha = 0.14f),
            sectorLine = c.onShellMuted.copy(alpha = 0.45f),
            // An accent-coloured link or icon on the chrome would be paint on paint (orange on
            // orange, yellow on yellow): on the chrome the chrome's own ink is the accent.
            accent = c.onShell,
            onAccent = c.shell,
            accentMuted = c.onShellMuted,
        ),
        content = content
    )
}

/** Redraws [content] in a look of its own inside the active theme: the live map's skins. */
@Composable
fun ProvideLook(colors: TrackProColorScheme, style: TrackProStyle, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalTrackProColors provides colors,
        LocalTrackProStyle provides style,
        content = content
    )
}

/**
 * Stock Material components (text fields, dialogs, menus, switches) read these, so they land in
 * the active world without per-call overrides.
 */
private fun TrackProColorScheme.toMaterialColorScheme(): ColorScheme {
    val roles: ColorScheme = if (isLight) lightColorScheme() else darkColorScheme()
    return roles.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accent.copy(alpha = 0.16f),
        onPrimaryContainer = textPrimary,
        secondary = accent,
        onSecondary = onAccent,
        tertiary = deltaGood,
        onTertiary = onAccent,
        background = bgDeep,
        onBackground = textPrimary,
        surface = bgCard,
        onSurface = textPrimary,
        surfaceVariant = bgElevated,
        onSurfaceVariant = textMuted,
        surfaceContainer = bgCard,
        surfaceContainerLow = bgCard,
        surfaceContainerHigh = bgCard,
        surfaceContainerHighest = bgElevated,
        inverseSurface = textPrimary,
        inverseOnSurface = bgDeep,
        outline = sectorLine,
        outlineVariant = sectorLine,
        error = danger,
        onError = if (isLight) Color.White else Color.Black,
        scrim = Color.Black,
    )
}

/**
 * The active theme. [theme] picks the world and its variant; [sunlight] pushes that same world for
 * direct sun. A change of theme fades the ground and chrome over a quarter of a second, instantly
 * under reduced motion, so the switch reads as one repaint rather than a flicker.
 */
@Composable
fun TrackProTheme(
    theme: ThemeId = ThemeId.Default,
    sunlight: Boolean = false,
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = isSystemInDarkTheme(),
    /** False for a theme drawn inside another (the picker's previews): it must not repaint the system bars. */
    applySystemBars: Boolean = true,
    content: @Composable () -> Unit
) {
    val base = remember(theme, sunlight) { paletteFor(theme).let { if (sunlight) it.sunlit() else it } }
    val style = remember(theme.world) { styleFor(theme.world) }

    // The large fields fade; every other role swaps on the same frame.
    val reduced = rememberReducedMotion()
    val spec = if (reduced) snap<Color>() else tween(250)
    val ground by animateColorAsState(base.bgDeep, spec, label = "ground")
    val card by animateColorAsState(base.bgCard, spec, label = "card")
    val shell by animateColorAsState(base.shell, spec, label = "shell")
    val colors = base.copy(bgDeep = ground, bgCard = card, shell = shell)
    val viz = remember(base) { base.toViz() }
    if (applySystemBars) {
        // Map and chart builders run outside composition and read the active inks from here.
        DataVizColors.current = viz
        DataVizColors.plotGrid = style.plotGrid
        SystemBars(colors = base, style = style)
    }

    CompositionLocalProvider(
        LocalTrackProColors provides colors,
        LocalTrackProStyle provides style,
        LocalVizColors provides viz,
        LocalThemeId provides theme,
        LocalSunlight provides sunlight,
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterialColorScheme(),
            shapes = Shapes(
                extraSmall = style.shapes.badge,
                small = style.shapes.chip,
                medium = style.shapes.control,
                large = style.shapes.card,
                extraLarge = style.shapes.sheet,
            ),
            content = content
        )
    }
}

/**
 * The status bar takes the colour of what sits under it: the painted chrome in worlds that paint
 * their top bar, the ground elsewhere. The navigation bar matches the tab bar. Icons flip to dark on
 * light colours so the clock and battery stay readable on paper and yellow.
 */
@Composable
private fun SystemBars(colors: TrackProColorScheme, style: TrackProStyle) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val top = if (style.topBar == BarTreatment.PAINTED) colors.shell else colors.bgDeep
    val bottom = when (style.tabBar) {
        TabTreatment.DOCKED_STRIPE, TabTreatment.DOCKED_PILL -> colors.bgCard
        TabTreatment.DOCKED_UNDERLINE -> colors.bgDeep
    }
    SideEffect {
        val activity = view.context.findActivity() ?: return@SideEffect
        val window = activity.window
        @Suppress("DEPRECATION")
        window.statusBarColor = top.toArgb()
        @Suppress("DEPRECATION")
        window.navigationBarColor = bottom.toArgb()
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = top.luminance() > 0.5f
        controller.isAppearanceLightNavigationBars = bottom.luminance() > 0.5f
    }
}

private tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
