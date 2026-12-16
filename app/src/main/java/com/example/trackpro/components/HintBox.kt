package com.example.trackpro.components

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.trackpro.R
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.ContainerTreatment
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.atSize
import androidx.compose.ui.unit.sp

/**
 * Explanations live here instead of in caption lines under every control: a small box in the
 * world's own manner (a raised note, a pen-ringed note on the sheet, a printout slip, a manual's
 * note box, a soft card) that the driver opens when they want it.
 */
@Composable
fun HintBox(
    text: String,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    val colors = TrackProTheme.colors
    val style = TrackProTheme.style
    val shape = TrackProShapes.control
    val frame = when (style.container) {
        ContainerTreatment.RULED -> Modifier.border(1.5.dp, colors.signature, shape)
        ContainerTreatment.FRAMED -> Modifier.border(2.dp, colors.textPrimary, shape)
        ContainerTreatment.PRINTOUT -> Modifier.border(1.dp, colors.gridMajor, shape)
        else -> Modifier
    }
    val fill = when (style.container) {
        ContainerTreatment.RULED, ContainerTreatment.FRAMED -> colors.bgCard
        ContainerTreatment.PRINTOUT -> colors.bgCard
        else -> colors.bgElevated
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill)
            .then(frame)
            .padding(start = Spacing.md, top = Spacing.md, bottom = Spacing.md, end = if (onDismiss != null) Spacing.xs else Spacing.md),
        verticalAlignment = Alignment.Top
    ) {
        IconCircle(Icons.Outlined.Info, size = 28.dp, tint = colors.accentOnCard())
        Spacer(Modifier.width(Spacing.md))
        Text(
            text,
            style = TrackProType.body.atSize(14.sp),
            color = colors.textPrimary,
            modifier = Modifier
                .weight(1f)
                .padding(top = 4.dp)
        )
        if (onDismiss != null) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .pressable(onClick = onDismiss, scale = 0.92f),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.hint_dismiss),
                    tint = colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * The info button that opens a [HintBox]. Place it beside a label; put the returned box where the
 * explanation should appear with [InfoHintBox].
 */
@Composable
fun InfoButton(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = TrackProTheme.colors.textMuted,
) {
    val label = stringResource(if (expanded) R.string.hint_hide else R.string.hint_show)
    Box(
        modifier = modifier
            .size(48.dp)
            .pressable(onClick = onToggle, scale = 0.9f, role = Role.Button)
            .semantics { contentDescription = label; stateDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = null,
            tint = if (expanded) TrackProTheme.colors.textPrimary else tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** The box an [InfoButton] opens, sliding in under the row it explains. */
@Composable
fun InfoHintBox(visible: Boolean, text: String, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        HintBox(text = text, modifier = Modifier.padding(top = Spacing.sm))
    }
}

/**
 * A row label with its explanation behind an info button: the label stays alone on the line and
 * the explanation opens beneath it on request.
 */
@Composable
fun LabelWithHint(
    label: String,
    hint: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    var open by rememberSaveable(label) { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = TrackProType.titleMedium, color = TrackProTheme.colors.textPrimary, modifier = Modifier.weight(1f, fill = false))
                InfoButton(expanded = open, onToggle = { open = !open })
            }
            trailing?.invoke()
        }
        InfoHintBox(visible = open, text = hint)
    }
}

/**
 * A tip shown once at the top of a screen until the driver closes it. [id] names it in the
 * stored set of dismissed tips, so a closed tip stays closed across launches.
 */
@Composable
fun ScreenTip(id: String, text: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("hint_prefs", Context.MODE_PRIVATE) }
    var dismissed by remember(id) { mutableStateOf(prefs.getBoolean("dismissed_$id", false)) }
    AnimatedVisibility(
        visible = !dismissed,
        enter = fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        HintBox(
            text = text,
            onDismiss = {
                prefs.edit().putBoolean("dismissed_$id", true).apply()
                dismissed = true
            }
        )
    }
}
