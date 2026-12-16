package com.example.trackpro.screens.settings

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trackpro.R
import com.example.trackpro.TrackProApp
import com.example.trackpro.components.InfoButton
import com.example.trackpro.components.InfoHintBox
import com.example.trackpro.components.KeyFigure
import com.example.trackpro.components.ScreenScaffold
import com.example.trackpro.components.SectionTitle
import com.example.trackpro.components.isScrolledUnderChrome
import com.example.trackpro.components.pressable
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.screens.trackProSwitchColors
import com.example.trackpro.theme.BarTreatment
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.ThemeCatalogue
import com.example.trackpro.theme.ThemeId
import com.example.trackpro.theme.ThemeWorld
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.paletteFor
import com.example.trackpro.extrasForUI.TrackProTheme as ThemeProvider

/**
 * Settings › Theme. The five worlds as live miniatures, each drawn by the real components in its
 * own palette; under them the active world's variants as swatches; the sunlight switch last.
 * Choosing anything repaints the whole app at once, this screen included.
 */
@Composable
fun ThemeScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as TrackProApp
    val current by app.themeId.collectAsState()
    val sunlight by app.useSunlightContrast.collectAsState()
    val scroll = rememberScrollState()
    val scrolled by scroll.isScrolledUnderChrome()

    ScreenScaffold(
        title = stringResource(R.string.theme_title),
        onBack = onBack,
        contentScrolled = scrolled
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(top = padding.calculateTopPadding(), bottom = Spacing.xl)
        ) {
            SectionTitle(stringResource(R.string.theme_world_section))
            WorldGrid(
                current = current,
                onPick = { world ->
                    app.setTheme(if (current.world == world) current else ThemeCatalogue.getValue(world).first())
                }
            )

            SectionTitle(variantSectionName(current.world))
            VariantSwatches(
                world = current.world,
                current = current,
                onPick = { app.setTheme(it) }
            )

            Spacer(Modifier.height(Spacing.lg))
            SunlightRow(
                checked = sunlight,
                onCheckedChange = { app.setSunlightContrast(it) },
                modifier = Modifier.padding(horizontal = Spacing.gutter)
            )
        }
    }
}

@Composable
private fun WorldGrid(current: ThemeId, onPick: (ThemeWorld) -> Unit) {
    val worlds = ThemeWorld.entries
    Column(
        modifier = Modifier.padding(horizontal = Spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        worlds.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                row.forEach { world ->
                    val preview = if (current.world == world) current else ThemeCatalogue.getValue(world).first()
                    WorldTile(
                        world = world,
                        preview = preview,
                        selected = current.world == world,
                        onClick = { onPick(world) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun WorldTile(
    world: ThemeWorld,
    preview: ThemeId,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = TrackProTheme.colors
    val shape = TrackProShapes.card
    val name = themeWorldName(world)
    val description = themeWorldDescription(world)
    Column(
        modifier = modifier
            .pressable(onClick = onClick, scale = 0.97f, role = Role.RadioButton)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                contentDescription = "$name. $description"
            }
            .clip(shape)
            .background(colors.bgCard)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.textPrimary else colors.sectorLine, shape)
    ) {
        Box {
            ThemeProvider(theme = preview, applySystemBars = false) {
                MiniPreview(Modifier.fillMaxWidth().height(104.dp))
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(colors.textPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = colors.bgDeep, modifier = Modifier.size(16.dp))
                }
            }
        }
        Text(
            name,
            style = TrackProType.titleMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = 10.dp)
        )
    }
}

/**
 * A world in miniature: its chrome band and its key figure, drawn by the real components so the
 * preview cannot drift from what the screens look like.
 */
@Composable
private fun MiniPreview(modifier: Modifier = Modifier) {
    val colors = TrackProTheme.colors
    val style = TrackProTheme.style
    Column(modifier = modifier.background(colors.bgDeep).clearAndSetSemantics { }) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .background(if (style.topBar == BarTreatment.PAINTED) colors.shell else colors.bgDeep)
                .then(
                    if (style.topBar == BarTreatment.RULED) Modifier.drawBehind {
                        drawRect(colors.textPrimary, topLeft = Offset(0f, size.height - 2.dp.toPx()), size = Size(size.width, 2.dp.toPx()))
                    } else Modifier
                )
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f, fill = !style.plotGrid)) {
                KeyFigure(value = "00:43.59", caption = stringResource(R.string.theme_preview_lap), valueSize = 19.sp)
            }
            if (style.plotGrid) {
                // The dyno world's grid belongs under a trace, so its miniature shows one.
                Spacer(Modifier.width(8.dp))
                androidx.compose.foundation.Canvas(
                    Modifier
                        .weight(0.6f)
                        .fillMaxHeight()
                        .plotGrid(colors.gridMinor, colors.gridMajor)
                ) {
                    val pts = listOf(0.85f, 0.55f, 0.35f, 0.62f, 0.3f, 0.48f)
                    val path = androidx.compose.ui.graphics.Path()
                    pts.forEachIndexed { i, y ->
                        val x = size.width * i / (pts.size - 1)
                        if (i == 0) path.moveTo(x, size.height * y) else path.lineTo(x, size.height * y)
                    }
                    drawPath(path, colors.seriesPrimary, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                }
            }
        }
    }
}

/** The dyno world's grid paper: minor lines every 8dp, major every 40dp. */
fun Modifier.plotGrid(minor: androidx.compose.ui.graphics.Color, major: androidx.compose.ui.graphics.Color): Modifier = drawBehind {
    val step = 8.dp.toPx()
    var x = 0f
    var i = 0
    while (x <= size.width) {
        drawRect(if (i % 5 == 0) major else minor, topLeft = Offset(x, 0f), size = Size(1f, size.height))
        x += step; i++
    }
    var y = 0f
    i = 0
    while (y <= size.height) {
        drawRect(if (i % 5 == 0) major else minor, topLeft = Offset(0f, y), size = Size(size.width, 1f))
        y += step; i++
    }
}

@Composable
private fun VariantSwatches(world: ThemeWorld, current: ThemeId, onPick: (ThemeId) -> Unit) {
    val variants = ThemeCatalogue.getValue(world)
    BoxWithConstraints(Modifier.padding(horizontal = Spacing.gutter)) {
        val perRow = 4
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            variants.chunked(perRow).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    row.forEach { id ->
                        Swatch(id = id, selected = id == current, onClick = { onPick(id) }, modifier = Modifier.weight(1f))
                    }
                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A variant as a coin: its ground as the rim, its chrome as the face, its action colour at the centre. */
@Composable
private fun Swatch(id: ThemeId, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = TrackProTheme.colors
    val p = paletteFor(id)
    val name = themeVariantName(id)
    Column(
        modifier = modifier
            .pressable(onClick = onClick, scale = 0.95f, role = Role.RadioButton)
            .semantics(mergeDescendants = true) { this.selected = selected }
            .heightIn(min = 76.dp)
            .padding(vertical = Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .border(if (selected) 2.dp else 0.dp, if (selected) colors.textPrimary else colors.bgDeep, CircleShape)
                .padding(4.dp)
                .clip(CircleShape)
                .background(p.bgDeep)
                .border(1.dp, colors.sectorLine, CircleShape)
                .padding(5.dp)
                .clip(CircleShape)
                .background(p.shell),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(p.accent))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            name,
            style = TrackProType.label.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) colors.textPrimary else colors.textMuted,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

@Composable
private fun SunlightRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.settings_sunlight),
                    style = TrackProType.titleMedium,
                    color = TrackProTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f, fill = false)
                )
                InfoButton(expanded = open, onToggle = { open = !open })
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange, colors = trackProSwitchColors())
        }
        InfoHintBox(visible = open, text = stringResource(R.string.settings_sunlight_hint))
    }
}

// ── Names ─────────────────────────────────────────────────────

@Composable
fun themeWorldName(world: ThemeWorld): String = stringResource(
    when (world) {
        ThemeWorld.RACING -> R.string.theme_world_racing
        ThemeWorld.SHEET -> R.string.theme_world_sheet
        ThemeWorld.DYNO -> R.string.theme_world_dyno
        ThemeWorld.MANUAL -> R.string.theme_world_manual
        ThemeWorld.USUAL -> R.string.theme_world_usual
    }
)

@Composable
fun themeWorldDescription(world: ThemeWorld): String = stringResource(
    when (world) {
        ThemeWorld.RACING -> R.string.theme_world_racing_desc
        ThemeWorld.SHEET -> R.string.theme_world_sheet_desc
        ThemeWorld.DYNO -> R.string.theme_world_dyno_desc
        ThemeWorld.MANUAL -> R.string.theme_world_manual_desc
        ThemeWorld.USUAL -> R.string.theme_world_usual_desc
    }
)

@Composable
private fun variantSectionName(world: ThemeWorld): String = stringResource(
    when (world) {
        ThemeWorld.RACING -> R.string.theme_variant_section_racing
        ThemeWorld.SHEET -> R.string.theme_variant_section_sheet
        ThemeWorld.DYNO -> R.string.theme_variant_section_dyno
        ThemeWorld.MANUAL -> R.string.theme_variant_section_manual
        ThemeWorld.USUAL -> R.string.theme_variant_section_usual
    }
)

private val VariantNames: Map<String, Int> = mapOf(
    "racing/it" to R.string.theme_variant_racing_it,
    "racing/gb" to R.string.theme_variant_racing_gb,
    "racing/fr" to R.string.theme_variant_racing_fr,
    "racing/de" to R.string.theme_variant_racing_de,
    "racing/be" to R.string.theme_variant_racing_be,
    "racing/nl" to R.string.theme_variant_racing_nl,
    "racing/jp" to R.string.theme_variant_racing_jp,
    "racing/hu" to R.string.theme_variant_racing_hu,
    "sheet/white" to R.string.theme_variant_sheet_white,
    "sheet/yellow" to R.string.theme_variant_sheet_yellow,
    "sheet/pink" to R.string.theme_variant_sheet_pink,
    "sheet/night" to R.string.theme_variant_sheet_night,
    "dyno/green" to R.string.theme_variant_dyno_green,
    "dyno/blue" to R.string.theme_variant_dyno_blue,
    "dyno/thermal" to R.string.theme_variant_dyno_thermal,
    "dyno/cell" to R.string.theme_variant_dyno_cell,
    "manual/orange" to R.string.theme_variant_manual_orange,
    "manual/blue" to R.string.theme_variant_manual_blue,
    "manual/workshop" to R.string.theme_variant_manual_workshop,
    "usual/orange" to R.string.theme_variant_usual_orange,
    "usual/blue" to R.string.theme_variant_usual_blue,
    "usual/purple" to R.string.theme_variant_usual_purple,
    "usual/teal" to R.string.theme_variant_usual_teal,
)

@Composable
fun themeVariantName(id: ThemeId): String = VariantNames[id.key]?.let { stringResource(it) } ?: id.variant
