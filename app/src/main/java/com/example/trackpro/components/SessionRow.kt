package com.example.trackpro.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.marking
import com.example.trackpro.theme.markingDim
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What a history row records: a day on a circuit, or a run down the strip. */
enum class SessionKind { Track, Drag }

/**
 * One session in a history list: a date tile in place of a bullet, what the session was,
 * when, and where tapping leads. Voided sessions carry their mark instead of the chevron.
 * Hold to delete.
 */
@Composable
fun SessionRow(
    startTime: Long,
    title: String,
    subtitle: String,
    voided: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    kind: SessionKind = SessionKind.Track,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TrackProShapes.control)
            .pressable(onClick = onClick, onLongClick = onLongClick, scale = 0.98f)
            .heightIn(min = 72.dp)
            .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DayTile(startTime, kind)
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(title, style = TrackProType.titleMedium, color = TrackProTheme.colors.marking, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = TrackProType.label, color = TrackProTheme.colors.markingDim, maxLines = 1)
        }
        if (voided) {
            VoidStamp()
        } else {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TrackProTheme.colors.markingDim)
        }
    }
}

/**
 * A torn-off calendar page for the day it happened, so the list reads as days at the track
 * rather than rows in a table. Its top edge says what kind of day: the chequered flag for a
 * circuit, the staging lights of a drag tree for a run.
 */
@Composable
private fun DayTile(startTime: Long, kind: SessionKind) {
    val zoned = Instant.ofEpochMilli(startTime).atZone(ZoneId.systemDefault())
    val colors = TrackProTheme.colors
    Column(
        modifier = Modifier
            .size(width = 52.dp, height = 60.dp)
            .clip(TrackProShapes.chip)
            .background(colors.bgElevated)
            .border(1.dp, colors.accent.copy(alpha = 0.22f), TrackProShapes.chip),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val light = colors.marking
        val dark = colors.bgDeep
        val amber = colors.deltaBad
        val green = colors.deltaGood
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
        ) {
            when (kind) {
                SessionKind.Track -> {
                    // Two rows of squares, offset by one: a chequered flag.
                    val cell = size.height / 2f
                    val cols = (size.width / cell).toInt() + 1
                    for (row in 0..1) for (col in 0 until cols) {
                        drawRect(
                            color = if ((row + col) % 2 == 0) light else dark,
                            topLeft = Offset(col * cell, row * cell),
                            size = Size(cell, cell)
                        )
                    }
                }
                SessionKind.Drag -> {
                    // The tree's last three bulbs: amber, amber, green.
                    drawRect(colors.accent.copy(alpha = 0.18f))
                    val r = size.height * 0.3f
                    val step = size.width / 4f
                    listOf(amber, amber, green).forEachIndexed { i, c ->
                        drawCircle(c, radius = r, center = Offset(step * (i + 1), size.height / 2f))
                    }
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                zoned.dayOfMonth.toString(),
                style = TrackProType.titleLarge,
                color = colors.marking
            )
            Text(
                zoned.format(DateTimeFormatter.ofPattern("MMM", Locale.getDefault())),
                style = TrackProType.label.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent
            )
        }
    }
}
