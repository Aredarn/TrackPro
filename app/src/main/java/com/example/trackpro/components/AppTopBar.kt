package com.example.trackpro.components

import com.example.trackpro.theme.readableOn
import com.example.trackpro.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.trackpro.extrasForUI.ProvideShellColors
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.BarTreatment
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.ThemeWorld
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType

/** Height of the bar, exported so [ScreenScaffold] can inset content by it. */
val AppTopBarHeight = 64.dp

/**
 * Ink for content placed in the top bar's trailing slot. On a painted bar it is the chrome's own
 * ink; elsewhere the page's. Trailing content reads it instead of assuming the ground.
 */
val LocalBarInk = staticCompositionLocalOf { Color.Unspecified }

/** True for content drawn on painted chrome (a painted top bar, the Drive header band). */
val LocalOnChrome = staticCompositionLocalOf { false }

/**
 * The screen's header: a back button, the title, and room for one trailing element.
 *
 * Drawn the world's way: painted in the chrome colour (racing, dyno, manual), closed by a heavy
 * ink rule like the head of a results sheet (timing sheet), or plain on the ground (the usual).
 * [containerColor] overrides the fill when a caller needs a specific ground behind the bar.
 * [accent] and [showDivider] are accepted for older call sites and no longer drawn.
 */
@Composable
fun AppTopBar(
    title: String,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") accent: Color = TrackProTheme.colors.textMuted,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    containerColor: Color? = null,
    @Suppress("UNUSED_PARAMETER") showDivider: Boolean = true,
    trailing: @Composable (() -> Unit)? = null
) {
    val colors = TrackProTheme.colors
    val style = TrackProTheme.style
    val painted = style.topBar == BarTreatment.PAINTED && containerColor == null
    val fill = containerColor ?: if (painted) colors.shell else colors.bgDeep
    val ink = if (painted) colors.onShell else colors.textPrimary
    val inkDim = if (painted) colors.onShellMuted else colors.textMuted
    val ruled = style.topBar == BarTreatment.RULED

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(fill)
            .then(
                if (ruled) Modifier.drawBehind {
                    val rule = 3.dp.toPx()
                    drawRect(colors.textPrimary, topLeft = Offset(0f, size.height - rule), size = Size(size.width, rule))
                } else Modifier
            )
            .height(AppTopBarHeight)
            .padding(start = if (onBack != null) Spacing.sm else Spacing.gutter, end = Spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            val tileShape = if (style.world == ThemeWorld.RACING || style.world == ThemeWorld.USUAL) CircleShape else TrackProShapes.control
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .pressable(onClick = onBack, scale = 0.92f),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(tileShape)
                        .background(if (painted) colors.onShell.copy(alpha = 0.14f) else colors.bgElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                        tint = ink,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(Spacing.sm))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = TrackProType.titleLarge,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = TrackProType.label,
                    color = inkDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (trailing != null) {
            CompositionLocalProvider(LocalBarInk provides ink, LocalOnChrome provides painted) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                    if (painted) ProvideShellColors { trailing() } else trailing()
                }
            }
        }
    }
}

/** The ink trailing content should use in the current top bar, or [fallback] outside one. */
@Composable
fun barInk(fallback: Color = TrackProTheme.colors.textPrimary): Color =
    LocalBarInk.current.takeIf { it != Color.Unspecified } ?: fallback

/**
 * A live status: healthy in the gain colour, a fault in the fault colour and never dimmer. On
 * painted chrome it becomes a white plate with a coloured lamp, so it reads on any nation's paint.
 */
@Composable
fun StatusPill(text: String, healthy: Boolean, modifier: Modifier = Modifier) {
    val colors = TrackProTheme.colors
    val onChrome = LocalOnChrome.current
    val tone = if (healthy) colors.deltaGood else colors.danger
    val fill = if (onChrome) colors.plate else tone.copy(alpha = 0.14f)
    val ink = if (onChrome) colors.onPlate else tone
    val lamp = if (onChrome) tone.readableOn(colors.plate, 3f) else tone
    Row(
        modifier = modifier
            .clip(TrackProShapes.pill)
            .background(fill)
            .padding(horizontal = Spacing.md, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(lamp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = TrackProType.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = ink, maxLines = 1)
    }
}
