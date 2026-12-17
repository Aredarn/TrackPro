package com.example.trackpro.screens.vehicleScreens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.TwoWheeler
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.trackpro.R
import com.example.trackpro.components.AppCard
import com.example.trackpro.components.SectionLabel
import com.example.trackpro.components.ToggleChip
import com.example.trackpro.components.pressableRow
import com.example.trackpro.components.specLabel
import com.example.trackpro.extrasForUI.CustomTextField
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.managerClasses.CatalogMake
import com.example.trackpro.managerClasses.CatalogModel
import com.example.trackpro.managerClasses.VehicleCatalog
import com.example.trackpro.managerClasses.VehicleSpecVariant
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.accentSoft
import com.example.trackpro.theme.fieldLive
import java.time.Year

/** Suggestions shown under a make or model field at once; typing narrows them. */
private const val MaxSuggestions = 8

/**
 * The top of the car form: pick the vehicle from the catalogue built into the app and pre-fill
 * the form from it. Works signed out and offline. Optional in every way - with no match the form
 * below is filled in by hand as before, and every pre-filled value stays editable.
 */
@Composable
fun VehicleLookupCard(
    catalog: VehicleCatalog,
    onPicked: (variant: VehicleSpecVariant, motorcycle: Boolean, year: Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    var motorcycle by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<VehicleSpecVariant?>(null) }
    var pickedYear by remember { mutableStateOf<Int?>(null) }

    AppCard(modifier = modifier.fillMaxWidth(), padding = 20.dp) {
        Column(Modifier.animateContentSize()) {
            SectionLabel(stringResource(R.string.lookup_title))
            Spacer(Modifier.height(Spacing.xs))
            Text(
                stringResource(R.string.lookup_hint),
                style = TrackProType.body,
                color = TrackProTheme.colors.textMuted
            )
            Spacer(Modifier.height(Spacing.md))

            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                ToggleChip(stringResource(R.string.lookup_kind_car), !motorcycle, { motorcycle = false; picked = null })
                ToggleChip(stringResource(R.string.lookup_kind_bike), motorcycle, { motorcycle = true; picked = null })
            }
            Spacer(Modifier.height(Spacing.md))

            val current = picked
            if (current != null) {
                PickedSummary(current, pickedYear) { picked = null }
            } else {
                // Keyed on the kind, so switching between car and bike starts the search over.
                androidx.compose.runtime.key(motorcycle) {
                    CatalogLookup(catalog.makes(motorcycle), motorcycle) { variant, year ->
                        picked = variant; pickedYear = year; onPicked(variant, motorcycle, year)
                    }
                }
            }

            Spacer(Modifier.height(Spacing.sm))
            Text(
                stringResource(R.string.lookup_source),
                style = TrackProType.label,
                color = TrackProTheme.colors.textFaint
            )
        }
    }
}

/** Make, then model, then the version, then its model year. Each step narrows the next. */
@Composable
private fun CatalogLookup(
    makes: List<CatalogMake>,
    motorcycle: Boolean,
    onPicked: (VehicleSpecVariant, Int?) -> Unit
) {
    var make by remember { mutableStateOf<CatalogMake?>(null) }
    var makeQuery by remember { mutableStateOf("") }
    var model by remember { mutableStateOf<CatalogModel?>(null) }
    var modelQuery by remember { mutableStateOf("") }
    var version by remember { mutableStateOf<VehicleSpecVariant?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SuggestField(
            label = stringResource(R.string.lookup_make),
            icon = Icons.Default.Business,
            query = makeQuery,
            selected = make?.name,
            options = makes.map { it.name },
            onQuery = { makeQuery = it; make = null; model = null; modelQuery = ""; version = null },
            onSelect = { name ->
                make = makes.first { it.name == name }; makeQuery = name
                model = null; modelQuery = ""; version = null
            }
        )
        val chosenMake = make
        if (chosenMake != null) {
            SuggestField(
                label = stringResource(R.string.lookup_model),
                icon = if (motorcycle) Icons.Default.TwoWheeler else Icons.Default.DirectionsCar,
                query = modelQuery,
                selected = model?.name,
                options = chosenMake.models.map { it.name },
                onQuery = { modelQuery = it; model = null; version = null },
                onSelect = { name ->
                    model = chosenMake.models.first { it.name == name }; modelQuery = name; version = null
                }
            )
        }
        val chosenModel = model
        if (chosenModel != null) {
            VariantList(chosenModel.versions, selected = version) { picked ->
                val years = picked.years(Year.now().value)
                // One possible year needs no question.
                if (years.size <= 1) onPicked(picked, years.firstOrNull()) else version = picked
            }
        }
        val chosenVersion = version
        if (chosenVersion != null) {
            Text(stringResource(R.string.lookup_year), style = TrackProType.label, color = TrackProTheme.colors.textMuted)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                chosenVersion.years(Year.now().value).forEach { y ->
                    ToggleChip(y.toString(), false, { onPicked(chosenVersion, y) })
                }
            }
        }
    }
}

/**
 * A text field that offers matching options beneath it while nothing is selected. The first few
 * show before anything is typed, so a list can be browsed as well as searched.
 */
@Composable
private fun SuggestField(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    query: String,
    selected: String?,
    options: List<String>,
    onQuery: (String) -> Unit,
    onSelect: (String) -> Unit,
) {
    CustomTextField(label, query, leadingIcon = icon, onValueChange = onQuery)
    if (selected != null) return

    val needle = query.trim()
    val matches = remember(options, needle) {
        options
            .filter { it.contains(needle, ignoreCase = true) }
            // Names that start with what was typed come first: for "a", Audi before Lancia.
            .sortedBy { !it.startsWith(needle, ignoreCase = true) }
            .take(MaxSuggestions)
    }
    if (matches.isEmpty()) {
        Notice(stringResource(R.string.lookup_no_results))
        return
    }
    OptionList {
        matches.forEach { option -> OptionRow(title = option, onClick = { onSelect(option) }) }
    }
}

/** The versions of the chosen model, each with what tells it apart. */
@Composable
private fun VariantList(
    variants: List<VehicleSpecVariant>,
    selected: VehicleSpecVariant?,
    onPick: (VehicleSpecVariant) -> Unit
) {
    if (variants.isEmpty()) {
        Notice(stringResource(R.string.lookup_no_results))
        return
    }
    Text(stringResource(R.string.lookup_variants), style = TrackProType.label, color = TrackProTheme.colors.textMuted)
    OptionList {
        variants.forEach { variant ->
            OptionRow(
                title = variantTitle(variant),
                detail = variantDetail(variant),
                highlighted = variant == selected,
                onClick = { onPick(variant) }
            )
        }
    }
}

private fun variantTitle(v: VehicleSpecVariant): String =
    listOfNotNull(v.generation, v.name).joinToString(" · ")

@Composable
private fun variantDetail(v: VehicleSpecVariant): String? = listOfNotNull(
    yearRange(v),
    v.powerHp?.let { stringResource(R.string.lookup_hp, it) },
    v.fuel?.let { specLabel(it) },
    v.transmission?.let { specLabel(it) },
    v.drivetrain,
).joinToString(" · ").ifEmpty { null }

private fun yearRange(v: VehicleSpecVariant): String? {
    val from = v.yearFrom ?: return null
    return when (v.yearTo) {
        null -> "$from–"
        from -> "$from"
        else -> "$from–${v.yearTo}"
    }
}

/** What was filled in, with a way back to the catalogue. */
@Composable
private fun PickedSummary(variant: VehicleSpecVariant, year: Int?, onChange: () -> Unit) {
    val name = listOfNotNull(variant.make, variant.model, variant.name, year?.let { "($it)" }).joinToString(" ")
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .clip(TrackProShapes.chip)
            .background(TrackProTheme.colors.accentSoft)
            .padding(Spacing.md)
    ) {
        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = TrackProTheme.colors.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Spacing.sm))
        Text(
            stringResource(R.string.lookup_filled, name),
            style = TrackProType.body,
            color = TrackProTheme.colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(Spacing.sm))
    Text(
        stringResource(R.string.lookup_change),
        style = TrackProType.titleMedium,
        color = TrackProTheme.colors.accent,
        modifier = Modifier
            .clip(TrackProShapes.chip)
            .pressableRow(onClick = onChange)
            .padding(vertical = Spacing.sm, horizontal = Spacing.xs)
    )
}

@Composable
private fun OptionList(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TrackProShapes.chip)
            .background(TrackProTheme.colors.fieldLive)
    ) { content() }
}

@Composable
private fun OptionRow(title: String, onClick: () -> Unit, detail: String? = null, highlighted: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (highlighted) Modifier.background(TrackProTheme.colors.accentSoft) else Modifier)
            .pressableRow(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
    ) {
        Text(title, style = TrackProType.titleMedium, color = TrackProTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) {
            Text(detail, style = TrackProType.body, color = TrackProTheme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A one-line explanation in place of a step. */
@Composable
private fun Notice(text: String) {
    Text(text, style = TrackProType.body, color = TrackProTheme.colors.textMuted, modifier = Modifier.padding(vertical = Spacing.xs))
}
