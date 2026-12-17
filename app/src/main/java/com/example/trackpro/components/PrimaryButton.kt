package com.example.trackpro.components

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.ContainerTreatment
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.cardShadow
import com.example.trackpro.theme.fieldLive
import com.example.trackpro.theme.marking

/**
 * The filled button in the world's action colour: one per screen. Pass [accent] and
 * [contentColor] for a neutral or destructive variant. Only the usual world lifts it on a soft
 * shadow; the other worlds draw it flat, as paint or ink.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = TrackProTheme.colors.accent,
    contentColor: Color? = null,
    enabled: Boolean = true,
    /** Only for genuine commits - starting a session, saving, marking a sector. */
    haptic: Haptic? = null
) {
    val colors = TrackProTheme.colors
    val isAccent = accent == colors.accent
    val raised = TrackProTheme.style.container == ContainerTreatment.RAISED && enabled && isAccent
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.4f)
            .pressable(onClick = onClick, enabled = enabled, scale = 0.96f, haptic = haptic, role = Role.Button)
            .shadow(if (raised) 8.dp else 0.dp, TrackProShapes.control, clip = false, ambientColor = colors.cardShadow, spotColor = colors.cardShadow)
            .clip(TrackProShapes.control)
            .background(accent)
            .heightIn(min = 52.dp)
            .padding(horizontal = Spacing.xl, vertical = Spacing.md),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = worldCaps(text),
            style = TrackProType.titleMedium,
            color = contentColor ?: if (isAccent) colors.onAccent else colors.marking
        )
    }
}

/** A selectable option: mode, unit and count pickers. Selected fills with the action colour. */
@Composable
fun ToggleChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = TrackProTheme.colors.accent
) {
    val colors = TrackProTheme.colors
    val container = TrackProTheme.style.container
    val shape = TrackProShapes.chip
    // Aliased: inside the semantics block the bare name `selected` is the property.
    val isSelected = selected
    val idle = when (container) {
        ContainerTreatment.RULED -> Modifier.border(1.5.dp, colors.textPrimary, shape)
        ContainerTreatment.FRAMED -> Modifier.border(2.dp, colors.textPrimary, shape)
        ContainerTreatment.PRINTOUT -> Modifier.background(colors.bgCard).border(1.dp, colors.gridMajor, shape)
        else -> Modifier.background(colors.fieldLive)
    }
    Box(
        modifier = modifier
            .pressable(onClick = onClick, scale = 0.96f, haptic = Haptic.Selection, role = Role.RadioButton)
            .semantics { this.selected = isSelected }
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(accent) else idle)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        contentAlignment = Alignment.Center
    ) {
        // One line that shrinks before it breaks: at large font scales a label split mid-word
        // ("Bluetoot / h") is worse than a slightly smaller one.
        FitText(
            text = text,
            style = TrackProType.titleMedium,
            color = if (selected) colors.onAccent else colors.marking,
            minSize = 11.sp,
        )
    }
}
