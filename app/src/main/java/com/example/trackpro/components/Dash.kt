package com.example.trackpro.components

import com.example.trackpro.theme.LocalSunlight
import com.example.trackpro.theme.contrastRatio
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.ContainerTreatment
import com.example.trackpro.theme.Motion
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.ThemeWorld
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.atSize
import com.example.trackpro.theme.bezel
import com.example.trackpro.theme.cardShadow
import com.example.trackpro.theme.field
import com.example.trackpro.theme.highlight
import com.example.trackpro.theme.marking
import com.example.trackpro.theme.markingDim
import com.example.trackpro.theme.segmentOff
import kotlin.math.abs

// ── Surfaces ──────────────────────────────────────────────────

/**
 * The container every screen is built from, drawn the active world's way: a bordered steel panel
 * (racing), a ruled block on the sheet (timing sheet), a white printout panel (dyno), an ink box
 * (manual), or a raised card (the usual). [elevation] only matters in the usual world.
 */
fun Modifier.paddockCard(
    shape: Shape? = null,
    color: Color? = null,
    elevation: Dp = 10.dp,
): Modifier = composed {
    val colors = TrackProTheme.colors
    val style = TrackProTheme.style
    val s = shape ?: style.shapes.card
    val fill = color ?: colors.field
    val heavy = LocalSunlight.current
    val hair = if (heavy) 1.5.dp else 1.dp
    when (style.container) {
        ContainerTreatment.BORDERED -> Modifier
            .clip(s)
            .background(fill)
            .border(hair, colors.sectorLine, s)
        ContainerTreatment.RULED -> Modifier
            .background(fill)
            .drawBehind {
                val top = (if (heavy) 3.dp else 2.dp).toPx()
                drawRect(colors.textPrimary, size = Size(size.width, top))
                drawRect(
                    colors.sectorLine,
                    topLeft = Offset(0f, size.height - hair.toPx()),
                    size = Size(size.width, hair.toPx())
                )
            }
        ContainerTreatment.PRINTOUT -> Modifier
            .clip(s)
            .background(fill)
            .border(hair, colors.gridMajor, s)
        ContainerTreatment.FRAMED -> Modifier
            .clip(s)
            .background(fill)
            .border(2.dp, colors.sectorLine, s)
        ContainerTreatment.RAISED -> Modifier
            .shadow(elevation, s, clip = false, ambientColor = colors.cardShadow, spotColor = colors.cardShadow)
            .clip(s)
            .background(fill)
            .border(1.dp, Brush.verticalGradient(listOf(colors.highlight, Color.Transparent)), s)
    }
}

/**
 * The secondary control surface: what a button that is not the screen's one filled action
 * looks like in each world. Paper worlds outline in ink rather than drawing a panel.
 */
fun Modifier.secondarySurface(shape: Shape? = null, elevation: Dp = 4.dp): Modifier = composed {
    val colors = TrackProTheme.colors
    val style = TrackProTheme.style
    val s = shape ?: style.shapes.control
    when (style.container) {
        ContainerTreatment.RULED -> Modifier.clip(s).background(colors.bgCard).border(2.dp, colors.textPrimary, s)
        ContainerTreatment.PRINTOUT -> Modifier.clip(s).background(colors.bgCard).border(1.5.dp, colors.accent, s)
        else -> Modifier.paddockCard(s, elevation = elevation)
    }
}

/** A caption as the world sets it: capitals with a little tracking on printed forms, as written elsewhere. */
@Composable
fun worldCaps(text: String): String = if (TrackProTheme.style.capsHeadings) text.uppercase() else text

/** A container with default padding. */
@Composable
fun PaddockCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    padding: Dp = Spacing.lg,
    color: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(onClick = onClick, onLongClick = onLongClick, scale = 0.98f) else Modifier)
            .paddockCard(color = color)
            .padding(padding),
        content = content
    )
}

/**
 * A section's own title with an optional action on the right. Printed-form worlds set it in
 * small capitals; the usual world keeps sentence case.
 */
@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    /** The section's explanation, opened from an info button instead of a paragraph under the title. */
    hint: String? = null,
) {
    val caps = TrackProTheme.style.capsHeadings
    var hintOpen by androidx.compose.runtime.saveable.rememberSaveable(text) { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.gutter, end = Spacing.sm, top = if (hint != null) Spacing.lg else Spacing.xl, bottom = if (hint != null) 0.dp else Spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            worldCaps(text),
            style = if (caps) TrackProType.label.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp) else TrackProType.titleMedium,
            color = if (caps) TrackProTheme.colors.textMuted else TrackProTheme.colors.marking,
            modifier = Modifier.weight(1f, fill = hint == null)
        )
        if (hint != null) {
            InfoButton(expanded = hintOpen, onToggle = { hintOpen = !hintOpen })
            Spacer(Modifier.weight(1f))
        }
        if (action != null && onAction != null) {
            Text(
                action,
                style = TrackProType.label.copy(fontWeight = FontWeight.SemiBold),
                color = TrackProTheme.colors.accentLink(),
                modifier = Modifier
                    .pressable(onClick = onAction, scale = 0.96f)
                    .heightIn(min = 44.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .padding(horizontal = Spacing.sm)
            )
        }
    }
    if (hint != null) {
        InfoHintBox(visible = hintOpen, text = hint, modifier = Modifier.padding(horizontal = Spacing.gutter))
        Spacer(Modifier.height(Spacing.sm))
    }
    }
}

/**
 * The accent as text on the ground. Where the accent is a fill colour too dark or too light to
 * read as a link on the ground (paper worlds fill buttons with ink), the primary ink is used.
 */
@Composable
fun com.example.trackpro.theme.TrackProColorScheme.accentLink(): Color =
    if (TrackProTheme.style.world == ThemeWorld.SHEET || TrackProTheme.style.world == ThemeWorld.MANUAL) textPrimary else accent

/**
 * An icon in its category mark: a soft tinted disc (racing, the usual), an ink-ringed disc like a
 * manual's callout (timing sheet, manual), or a square printout box (dyno).
 */
@Composable
fun IconCircle(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = TrackProTheme.colors.accent,
    size: Dp = 40.dp,
    filled: Boolean = false,
) {
    val colors = TrackProTheme.colors
    val world = TrackProTheme.style.world
    val ink = when {
        filled -> colors.onAccent
        world == ThemeWorld.SHEET || world == ThemeWorld.MANUAL -> colors.textPrimary
        world == ThemeWorld.RACING -> colors.onPlate
        else -> tint
    }
    val mark = when (world) {
        ThemeWorld.SHEET, ThemeWorld.MANUAL ->
            if (filled) Modifier.clip(CircleShape).background(colors.accent)
            else Modifier.clip(CircleShape).border(1.5.dp, colors.textPrimary, CircleShape)
        ThemeWorld.DYNO ->
            if (filled) Modifier.clip(TrackProShapes.badge).background(colors.accent)
            else Modifier.clip(TrackProShapes.badge).background(colors.bgCard).border(1.dp, colors.gridMajor, TrackProShapes.badge)
        // The racing number roundel: the plate's white disc, edged where the card is pale too.
        ThemeWorld.RACING ->
            if (filled) Modifier.clip(CircleShape).background(tint)
            else Modifier
                .then(if (contrastRatio(colors.plate, colors.bgCard) < 1.6f) Modifier.border(1.5.dp, colors.textPrimary, CircleShape) else Modifier)
                .clip(CircleShape)
                .background(colors.plate)
        else -> Modifier.clip(CircleShape).background(if (filled) tint else tint.copy(alpha = 0.14f))
    }
    Box(
        modifier = modifier.size(size).then(mark),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.5f))
    }
}

// ── Bars ──────────────────────────────────────────────────────

/**
 * A bar for a live value: a capsule where the world has capsules, a square track on paper.
 *
 * [signedFraction] runs -1..1 in bidirectional mode. **Positive fills right and means
 * better** - faster, gaining - so callers with a lower-is-better value (a lap delta) pass its
 * negation. In unidirectional mode the range is 0..1 from the left. The fill is
 * spring-damped: live GPS is noisy enough that an undamped bar strobes. [segments] is kept
 * for older call sites and no longer changes the drawing.
 */
@Composable
fun SegmentBar(
    signedFraction: Float,
    activeColor: Color,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") segments: Int = 21,
    bidirectional: Boolean = true,
    height: Dp = 12.dp,
    showDatum: Boolean = true
) {
    val reducedMotion = rememberReducedMotion()
    val target = signedFraction.coerceIn(if (bidirectional) -1f else 0f, 1f)
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = if (reducedMotion) snap() else Motion.standard(),
        label = "barFill"
    )
    val track = TrackProTheme.colors.segmentOff
    val datum = TrackProTheme.colors.marking
    val pill = TrackProShapes.pill

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(pill)
            .background(track)
    ) {
        val full = maxWidth
        if (bidirectional) {
            val half = full / 2
            val fill = half * abs(animated)
            Box(
                Modifier
                    .offset(x = if (animated >= 0f) half else half - fill)
                    .width(fill)
                    .fillMaxHeight()
                    .clip(pill)
                    .background(activeColor)
            )
            if (showDatum) {
                Box(
                    Modifier
                        .offset(x = half - 1.5.dp)
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(datum)
                )
            }
        } else {
            Box(
                Modifier
                    .width(full * animated)
                    .fillMaxHeight()
                    .clip(pill)
                    .background(activeColor)
            )
        }
    }
}

// ── Trend ─────────────────────────────────────────────────────

/**
 * Which way a value is moving, with hysteresis: [threshold] is how far it must travel from
 * the last committed reading before the direction may change, so millisecond jitter holds
 * Steady while a real gain flips it.
 */
@Composable
fun rememberTrend(value: Float, threshold: Float): Trend {
    var anchor by remember { mutableFloatStateOf(value) }
    var trend by remember { mutableStateOf(Trend.Steady) }
    if (value - anchor > threshold) {
        trend = Trend.Rising
        anchor = value
    } else if (anchor - value > threshold) {
        trend = Trend.Falling
        anchor = value
    }
    return trend
}

enum class Trend { Rising, Falling, Steady }

@Composable
internal fun TrendMark(trend: Trend, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(width = 10.dp, height = 8.dp)) {
        // Steady draws nothing: a bar beside a signed figure reads as a minus sign. The slot
        // keeps its width so the number does not shift when a trend appears.
        if (trend == Trend.Steady) return@Canvas
        val p = Path().apply {
            if (trend == Trend.Rising) {
                moveTo(size.width / 2f, 0f); lineTo(size.width, size.height); lineTo(0f, size.height)
            } else {
                moveTo(size.width / 2f, size.height); lineTo(size.width, 0f); lineTo(0f, 0f)
            }
            close()
        }
        drawPath(p, color)
    }
}

// ── Stats ─────────────────────────────────────────────────────

/**
 * A stat: a small caption and its value. The value leads visually - it is the larger, brighter
 * of the two - so a screen never makes "Laps" louder than "342".
 */
@Composable
fun Instrument(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    valueSize: TextUnit = 20.sp,
    trend: Trend? = null,
    alignEnd: Boolean = false
) {
    Column(
        modifier = modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start
    ) {
        Text(text = worldCaps(label), style = TrackProType.label, color = TrackProTheme.colors.markingDim, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (trend != null && alignEnd) {
                TrendMark(trend, valueColor ?: TrackProTheme.colors.marking)
                Spacer(Modifier.width(6.dp))
            }
            FitText(
                text = value,
                style = TrackProType.statValue.atSize(valueSize),
                color = valueColor ?: TrackProTheme.colors.marking,
                textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (trend != null && !alignEnd) {
                Spacer(Modifier.width(6.dp))
                TrendMark(trend, valueColor ?: TrackProTheme.colors.marking)
            }
        }
    }
}

/** A divider inside a container: a hairline, or a full ink rule in the manual. */
@Composable
fun Bezel(modifier: Modifier = Modifier, vertical: Boolean = false) {
    Box(
        modifier = modifier
            .then(
                if (vertical) Modifier.width(if (LocalSunlight.current) 1.5.dp else 1.dp).fillMaxHeight().padding(vertical = 10.dp)
                else Modifier.fillMaxWidth().height(if (LocalSunlight.current) 1.5.dp else 1.dp)
            )
            .background(TrackProTheme.colors.bezel)
    )
}

/**
 * The screen's one headline number, with its caption: set as the active world's key figure
 * (racing plate, red-pen ring, peak box, ruled callout row, or a plain large number).
 */
@Composable
fun Readout(
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    valueSize: TextUnit = 40.sp,
    trend: Trend? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    KeyFigure(
        value = value,
        caption = caption,
        modifier = modifier,
        valueColor = valueColor,
        valueSize = valueSize,
        trend = trend,
        trailing = trailing,
    )
}

// ── Actions ───────────────────────────────────────────────────

/**
 * An action tile.
 *
 * [primary] is the screen's one filled block in the world's action colour - at most one per
 * screen. Everything else is secondary, drawn as the world's secondary surface. [accent]
 * overrides the fill, e.g. red for a stop. [compact] is a 52dp button for toolbars and pairs;
 * the full tile is 96dp with room for an icon and a detail line.
 */
@Composable
fun DashAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") labelSize: TextUnit = 20.sp,
    accent: Color? = null,
    compact: Boolean = false,
    haptic: Haptic? = null,
    primary: Boolean = false,
    icon: ImageVector? = null,
) {
    val colors = TrackProTheme.colors
    val tint = accent ?: colors.accent
    val onTint = if (accent == null) colors.onAccent else Color.White
    val shape = if (compact) TrackProShapes.control else TrackProShapes.card
    val ink = if (primary) onTint else colors.marking
    val sub = if (primary) onTint.copy(alpha = 0.78f) else colors.markingDim
    val iconInk = if (primary) onTint else colors.accentLink()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f)
            .pressable(onClick = onClick, enabled = enabled, haptic = haptic, scale = 0.97f)
            .then(
                if (primary) Modifier.clip(shape).background(tint)
                else Modifier.secondarySurface(shape, elevation = if (compact) 4.dp else 10.dp)
            )
            .heightIn(min = if (compact) 52.dp else 96.dp)
            .padding(horizontal = if (compact) Spacing.lg else Spacing.xl, vertical = if (compact) Spacing.md else Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (compact) Arrangement.Center else Arrangement.Start
    ) {
        if (icon != null) {
            if (compact) {
                Icon(icon, contentDescription = null, tint = iconInk, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Spacing.sm))
            } else {
                if (primary) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(onTint.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = onTint, modifier = Modifier.size(24.dp))
                    }
                } else {
                    IconCircle(icon = icon, tint = tint, size = 48.dp)
                }
                Spacer(Modifier.width(Spacing.lg))
            }
        }
        Column(modifier = if (compact) Modifier else Modifier.weight(1f)) {
            Text(
                text = label,
                style = if (compact) TrackProType.titleMedium else TrackProType.titleLarge,
                color = ink,
                textAlign = if (compact) TextAlign.Center else TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (detail != null && !compact) {
                Spacer(Modifier.height(2.dp))
                Text(text = detail, style = TrackProType.label, color = sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!compact) {
            Spacer(Modifier.width(Spacing.sm))
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = if (primary) onTint else colors.markingDim,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * A titled section: the title in the page margin, the contents in one container.
 */
@Composable
fun DashGroup(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(title)
        PaddockCard(modifier = Modifier.padding(horizontal = Spacing.gutter), content = content)
    }
}
