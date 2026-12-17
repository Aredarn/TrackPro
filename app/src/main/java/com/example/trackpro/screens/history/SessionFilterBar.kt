package com.example.trackpro.screens.history

import com.example.trackpro.theme.accentSoft
import com.example.trackpro.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.trackpro.components.Haptic
import com.example.trackpro.components.pressable
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.fieldLive
import com.example.trackpro.theme.marking
import com.example.trackpro.theme.markingDim
import com.example.trackpro.theme.panel

/** Height of a [SessionFilterBar] including its margin: two rows of chips. */
val SessionFilterBarHeight = 104.dp

/** One choice in a filter menu: an id to filter on and what to call it. */
data class FilterOption(val id: Long, val label: String)

/**
 * The History list's filters, as a two-by-two grid of dropdown chips under the section
 * switch: car and track on top, period and order beneath (drag runs, which have no track,
 * put the period beside the car).
 *
 * A grid rather than one sideways-scrolling row: four chips in a row ran off the edge of a
 * phone, and a filter you have to scroll to find is one you do not know is on. Every chip
 * takes an equal share of its row and ellipsises a long name, so the bar always fits and
 * keeps one fixed height, and the list under it never jumps.
 *
 * A chip that is hiding something is lit in the accent, so a list that looks short always
 * says why. A clear button joins the second row only then.
 *
 * [cars] and [tracks] should be only those the sessions actually use, so no choice leads to an
 * empty list. [tracks] is null where a track filter makes no sense (drag runs).
 */
@Composable
fun SessionFilterBar(
    filter: SessionFilter,
    onChange: (SessionFilter) -> Unit,
    cars: List<FilterOption>,
    tracks: List<FilterOption>?,
    sorts: List<SessionSort>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(SessionFilterBarHeight)
            .background(TrackProTheme.colors.panel)
            .padding(horizontal = Spacing.gutter, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            CarChip(filter, cars, onChange)
            if (tracks != null) {
                FilterMenuChip(
                    label = labelFor(filter.trackId, tracks, all = stringResource(R.string.filter_all_tracks), missing = stringResource(R.string.filter_removed_track)),
                    active = filter.trackId != null,
                    description = stringResource(R.string.filter_by_track),
                    options = listOf<Pair<Long?, String>>(null to stringResource(R.string.filter_all_tracks)) + tracks.map { it.id to it.label },
                    selected = filter.trackId,
                    onSelect = { onChange(filter.copy(trackId = it)) },
                    modifier = Modifier.weight(1f)
                )
            } else {
                PeriodChip(filter, onChange)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            if (tracks != null) PeriodChip(filter, onChange)
            // Order hides nothing, so it is never lit - only the filters are.
            FilterMenuChip(
                label = stringResource(filter.sort.label),
                active = false,
                description = stringResource(R.string.filter_sort),
                options = sorts.map { it to stringResource(it.label) },
                selected = filter.sort,
                onSelect = { onChange(filter.copy(sort = it)) },
                modifier = Modifier.weight(1f)
            )
            if (filter.narrows) {
                ClearFiltersChip(onClick = { onChange(filter.cleared()) })
            }
        }
    }
}

@Composable
private fun RowScope.CarChip(filter: SessionFilter, cars: List<FilterOption>, onChange: (SessionFilter) -> Unit) {
    FilterMenuChip(
        label = labelFor(filter.vehicleId, cars, all = stringResource(R.string.filter_all_cars), missing = stringResource(R.string.filter_removed_car)),
        active = filter.vehicleId != null,
        description = stringResource(R.string.filter_by_car),
        options = listOf<Pair<Long?, String>>(null to stringResource(R.string.filter_all_cars)) + cars.map { it.id to it.label },
        selected = filter.vehicleId,
        onSelect = { onChange(filter.copy(vehicleId = it)) },
        modifier = Modifier.weight(1f)
    )
}

@Composable
private fun RowScope.PeriodChip(filter: SessionFilter, onChange: (SessionFilter) -> Unit) {
    FilterMenuChip(
        label = stringResource(filter.period.label),
        active = filter.period != SessionPeriod.ALL,
        description = stringResource(R.string.filter_by_date),
        options = SessionPeriod.entries.map { it to stringResource(it.label) },
        selected = filter.period,
        onSelect = { onChange(filter.copy(period = it)) },
        modifier = Modifier.weight(1f)
    )
}

/** The chip's text: the chosen option's label, or a stand-in for "any" or a vanished id. */
private fun labelFor(id: Long?, options: List<FilterOption>, all: String, missing: String): String =
    if (id == null) all else options.firstOrNull { it.id == id }?.label ?: missing

/**
 * A chip that opens a menu of choices. Lit in the accent while it is narrowing the list.
 */
@Composable
private fun <T> FilterMenuChip(
    label: String,
    active: Boolean,
    description: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    val ink = if (active) TrackProTheme.colors.onAccent else TrackProTheme.colors.marking

    Box(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .clip(TrackProShapes.chip)
                .background(if (active) TrackProTheme.colors.accent else TrackProTheme.colors.fieldLive)
                .pressable(onClick = { open = true }, scale = 0.96f, role = Role.Button)
                .semantics { contentDescription = "$description: $label" }
                .padding(start = Spacing.md, end = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = TrackProType.titleMedium,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(18.dp)
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.background(TrackProTheme.colors.fieldLive)
        ) {
            options.forEach { (value, text) ->
                val isSelected = value == selected
                DropdownMenuItem(
                    text = {
                        Text(
                            text = text,
                            style = TrackProType.titleMedium,
                            color = if (isSelected) TrackProTheme.colors.accent else TrackProTheme.colors.marking
                        )
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = stringResource(R.string.common_selected),
                                tint = TrackProTheme.colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onSelect(value)
                    }
                )
            }
        }
    }
}

/** Resets every filter, keeping the order. */
@Composable
private fun ClearFiltersChip(onClick: () -> Unit) {
    val clear = stringResource(R.string.filter_clear)
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(TrackProShapes.chip)
            .background(TrackProTheme.colors.accentSoft)
            .pressable(onClick = onClick, scale = 0.96f, role = Role.Button, haptic = Haptic.Selection)
            .semantics { contentDescription = clear },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Default.Close,
            contentDescription = null,
            tint = TrackProTheme.colors.accent,
            modifier = Modifier.size(18.dp)
        )
    }
}
