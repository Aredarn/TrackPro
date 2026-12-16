package com.example.trackpro.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TabTreatment
import com.example.trackpro.theme.ThemeWorld
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.accentSoft
import com.example.trackpro.theme.fieldLive
import com.example.trackpro.theme.marking
import com.example.trackpro.theme.markingDim
import com.example.trackpro.theme.panel

/** One destination on the [DashTabBar]. */
data class DashTab(val route: String, @androidx.annotation.StringRes val label: Int, val icon: ImageVector)

/** Height of the bar itself, excluding its margin and the system inset. */
val DashTabBarHeight = 68.dp

/**
 * The tabs, in the thumb zone, docked full width in every world and drawn the world's way: a bar
 * across the selected tab's top edge (racing, dyno), an ink rule with the selected label
 * underlined in the world's pen (timing sheet, manual), or a pill behind the icon (the usual).
 * Hidden on the two HUDs: nothing on a driving surface may be one mis-tap from leaving it.
 */
@Composable
fun DashTabBar(
    tabs: List<DashTab>,
    selectedRoute: String?,
    onSelect: (DashTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TrackProTheme.colors
    when (TrackProTheme.style.tabBar) {
        TabTreatment.DOCKED_PILL -> Row(
            modifier = modifier
                .fillMaxWidth()
                .background(colors.bgCard)
                .drawBehind { drawRect(colors.sectorLine, size = Size(size.width, 1.dp.toPx())) }
                .navigationBarsPadding()
                .height(DashTabBarHeight + 8.dp)
                .padding(horizontal = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                PillTabCell(tab, tab.route == selectedRoute, { onSelect(tab) }, Modifier.weight(1f))
            }
        }

        TabTreatment.DOCKED_STRIPE -> Row(
            modifier = modifier
                .fillMaxWidth()
                .background(colors.bgCard)
                .drawBehind { drawRect(colors.sectorLine, size = Size(size.width, 1.dp.toPx())) }
                .navigationBarsPadding()
                .height(DashTabBarHeight - 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                DockedTabCell(tab, tab.route == selectedRoute, underline = false, onClick = { onSelect(tab) }, modifier = Modifier.weight(1f))
            }
        }

        TabTreatment.DOCKED_UNDERLINE -> Row(
            modifier = modifier
                .fillMaxWidth()
                .background(colors.bgDeep)
                .drawBehind { drawRect(colors.textPrimary, size = Size(size.width, 2.dp.toPx())) }
                .navigationBarsPadding()
                .height(DashTabBarHeight - 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                DockedTabCell(tab, tab.route == selectedRoute, underline = true, onClick = { onSelect(tab) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PillTabCell(tab: DashTab, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = TrackProTheme.colors
    val ink by animateColorAsState(
        if (isSelected) colors.accent else colors.markingDim,
        animationSpec = tween(160),
        label = "tabInk"
    )
    val pill by animateColorAsState(
        if (isSelected) colors.accentSoft else colors.accentSoft.copy(alpha = 0f),
        animationSpec = tween(160),
        label = "tabPill"
    )
    Column(
        modifier = modifier
            .fillMaxHeight()
            .pressable(onClick = onClick, haptic = if (isSelected) null else Haptic.Selection, role = Role.Tab, scale = 0.94f)
            .semantics { selected = isSelected },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 30.dp)
                .clip(TrackProShapes.pill)
                .background(pill),
            contentAlignment = Alignment.Center
        ) {
            Icon(tab.icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(2.dp))
        Text(
            stringResource(tab.label),
            style = TrackProType.label.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (isSelected) colors.marking else colors.markingDim,
            maxLines = 1
        )
    }
}

@Composable
private fun DockedTabCell(
    tab: DashTab,
    isSelected: Boolean,
    underline: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TrackProTheme.colors
    val markColor = if (underline) colors.signature else colors.accent
    val iconInk = when {
        !isSelected -> colors.textMuted
        underline -> colors.textPrimary
        else -> colors.accentOnCard()
    }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .pressable(onClick = onClick, haptic = if (isSelected) null else Haptic.Selection, role = Role.Tab, scale = 0.94f)
            .semantics { selected = isSelected }
            .then(
                if (isSelected && !underline) Modifier.drawBehind {
                    val bar = 3.dp.toPx()
                    val inset = size.width * 0.18f
                    drawRect(markColor, topLeft = Offset(inset, 0f), size = Size(size.width - inset * 2, bar))
                } else Modifier
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(tab.icon, contentDescription = null, tint = iconInk, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        Text(
            stringResource(tab.label),
            style = TrackProType.label.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
            color = if (isSelected) colors.textPrimary else colors.textMuted,
            maxLines = 1,
            modifier = if (isSelected && underline) Modifier.drawBehind {
                val line = 3.dp.toPx()
                drawRect(markColor, topLeft = Offset(0f, size.height + 1.dp.toPx()), size = Size(size.width, line))
            } else Modifier
        )
    }
}

/**
 * The accent where it sits on a container rather than filling a control. Light worlds whose accent
 * is a pale fill (Belgian yellow on a dark card is fine; a silver chrome is not an accent) keep it;
 * this only guards the case where the accent would vanish against the card.
 */
@Composable
fun com.example.trackpro.theme.TrackProColorScheme.accentOnCard(): Color {
    val world = TrackProTheme.style.world
    return if (world == ThemeWorld.SHEET || world == ThemeWorld.MANUAL) textPrimary else accent
}

/** Height of a [SectionSwitch] including its margin. */
val SectionSwitchHeight = 64.dp

/**
 * Splits one tab into sections - Track | Drag, Cars | Tracks - as a segmented control. The
 * selected segment is raised (racing, the usual), boxed in the action ink (dyno), filled with ink
 * like a stamped tab (manual), or underlined in pen (timing sheet).
 */
@Composable
fun <T> SectionSwitch(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TrackProTheme.colors
    val world = TrackProTheme.style.world
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.panel)
            .padding(horizontal = Spacing.gutter, vertical = Spacing.sm)
    ) {
        val track = when (world) {
            ThemeWorld.SHEET -> Modifier.drawBehind {
                drawRect(colors.sectorLine, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx()))
            }
            ThemeWorld.MANUAL -> Modifier.border(2.dp, colors.textPrimary, TrackProShapes.control)
            ThemeWorld.DYNO -> Modifier.clip(TrackProShapes.control).background(colors.bgCard).border(1.dp, colors.gridMajor, TrackProShapes.control)
            else -> Modifier.paddockCard(shape = TrackProShapes.control, elevation = 0.dp)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .then(track)
                .padding(if (world == ThemeWorld.SHEET || world == ThemeWorld.MANUAL) 0.dp else 4.dp)
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val fill = when {
                    !isSelected -> Color.Transparent
                    world == ThemeWorld.MANUAL -> colors.textPrimary
                    world == ThemeWorld.SHEET -> Color.Transparent
                    world == ThemeWorld.DYNO -> colors.accent.copy(alpha = 0.10f)
                    else -> colors.fieldLive
                }
                val bg by animateColorAsState(fill, animationSpec = tween(160), label = "segment")
                val ink = when {
                    isSelected && world == ThemeWorld.MANUAL -> colors.bgDeep
                    isSelected && world == ThemeWorld.DYNO -> colors.accent
                    isSelected -> colors.marking
                    else -> colors.markingDim
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(TrackProShapes.chip)
                        .background(bg)
                        .pressable(
                            onClick = { onSelect(value) },
                            haptic = if (isSelected) null else Haptic.Selection,
                            role = Role.Tab,
                            scale = 0.97f
                        )
                        .semantics { this.selected = isSelected },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = worldCaps(label),
                        style = TrackProType.titleMedium,
                        color = ink,
                        modifier = if (isSelected && world == ThemeWorld.SHEET) Modifier.drawBehind {
                            drawRect(colors.signature, topLeft = Offset(0f, size.height + 2.dp.toPx()), size = Size(size.width, 3.dp.toPx()))
                        } else Modifier
                    )
                }
            }
        }
    }
}

/** "1 car", "7 tracks": a count with its noun, by the language's own plural rule. */
@Composable
fun countLabel(count: Int, @androidx.annotation.PluralsRes noun: Int): String =
    pluralResource(noun, count)
