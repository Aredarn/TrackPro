package com.example.trackpro.screens.listViewScreens.lapDetail

import com.example.trackpro.R
import androidx.compose.ui.res.stringResource
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toColorInt
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import com.example.trackpro.dataClasses.LapInfoData
import com.example.trackpro.dataClasses.LapTimeData
import com.example.trackpro.dataClasses.SectorTimeData
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.components.Haptic
import com.example.trackpro.theme.markingDim
import com.example.trackpro.components.pressable
import com.example.trackpro.components.AppTopBar
import com.example.trackpro.components.DraggableSheet
import com.example.trackpro.components.paddockCard
import androidx.compose.foundation.layout.navigationBarsPadding
import com.example.trackpro.theme.atSize
import com.example.trackpro.theme.DataVizColors
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.TrackProApp
import com.example.trackpro.managerClasses.ESPDatabase
import com.example.trackpro.managerClasses.utilities.SpeedColorUtils
import com.example.trackpro.managerClasses.utilities.UnitFormatter
import com.example.trackpro.managerClasses.utilities.timed
import com.example.trackpro.managerClasses.utilities.toLapDeltaString
import com.example.trackpro.managerClasses.utilities.toLapTimeMillisOrNull
import com.example.trackpro.managerClasses.utilities.toLapTimeString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import android.graphics.Color as AndroidColor
import java.util.Locale
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected

// ── Heatmap mode ───────────────────────────────────────────

enum class HeatmapMode(@androidx.annotation.StringRes val label: Int, val icon: String) {
    SPEED(R.string.lap_mode_speed, "⚡"),
    UNIFORM(R.string.lap_mode_line, "—")
}

// ── Activity ───────────────────────────────────────────────

class LapDetailActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sessionId = intent.getLongExtra("sessionId", -1L)
        val lapId     = intent.getLongExtra("lapId", -1L)

        setContent {
            TrackProTheme {
                LapDetailScreen(
                    navController = rememberNavController(),
                    database      = Room.inMemoryDatabaseBuilder(
                        LocalContext.current, ESPDatabase::class.java
                    ).build(),
                    sessionId = sessionId,
                    primaryLapId = lapId
                )
            }
        }
    }
}

// ── Main Screen ────────────────────────────────────────────

@Composable
fun LapDetailScreen(
    navController: NavController,
    database: ESPDatabase,
    sessionId: Long,
    primaryLapId: Long
) {
    val app = LocalContext.current.applicationContext as TrackProApp
    val useMetric by app.useMetricUnits.collectAsState()

    // ── State ──────────────────────────────────────────────
    var allSessionLaps  by remember { mutableStateOf<List<LapTimeData>>(emptyList()) }
    var primaryLap      by remember { mutableStateOf<LapTimeData?>(null) }
    var primaryGps      by remember { mutableStateOf<List<LapInfoData>>(emptyList()) }
    var primarySectors  by remember { mutableStateOf<List<SectorTimeData>>(emptyList()) }
    var compareLap      by remember { mutableStateOf<LapTimeData?>(null) }
    var compareGps      by remember { mutableStateOf<List<LapInfoData>>(emptyList()) }
    var compareSectors  by remember { mutableStateOf<List<SectorTimeData>>(emptyList()) }
    var isLoading       by remember { mutableStateOf(true) }
    var heatmapMode     by remember { mutableStateOf(HeatmapMode.SPEED) }
    var showLapPicker   by remember { mutableStateOf(false) }
    var showStatsPanel  by remember { mutableStateOf(false) }

    // ── Load ───────────────────────────────────────────────
    LaunchedEffect(primaryLapId) {
        withContext(Dispatchers.IO) {
            // Only laps that were actually timed: this screen exists to compare times, and
            // an in-progress row has none (it used to parse as a 00:00.00 lap and win every
            // comparison on the screen).
            allSessionLaps = database.lapTimeDataDAO().getLapsForSession(sessionId)
                .timed().map { it.lap }
            primaryLap     = allSessionLaps.find { it.id == primaryLapId }
            primaryGps     = primaryLap?.let {
                database.lapInfoDataDAO().getLapData(it.id)
            } ?: emptyList()
            primarySectors = primaryLap?.let {
                database.sectorTimeDataDAO().getSectorTimesForLap(it.id)
            } ?: emptyList()
            withContext(Dispatchers.Main) { isLoading = false }
        }
    }

    // ── Load compare lap gps when compareLap changes ───────
    LaunchedEffect(compareLap) {
        compareLap?.let { cl ->
            withContext(Dispatchers.IO) {
                compareGps = database.lapInfoDataDAO().getLapData(cl.id)
                compareSectors = database.sectorTimeDataDAO().getSectorTimesForLap(cl.id)
            }
        } ?: run { compareGps = emptyList(); compareSectors = emptyList() }
    }

    // ── Derived stats ──────────────────────────────────────
    val primaryTopSpeed = primaryGps.mapNotNull { it.spd }.maxOrNull() ?: 0f
    val compareTopSpeed = compareGps.mapNotNull { it.spd }.maxOrNull() ?: 0f
    val primaryMs       = primaryLap?.laptime?.toLapTimeMillisOrNull() ?: 0L
    val compareMs       = compareLap?.laptime?.toLapTimeMillisOrNull() ?: 0L
    val deltaMs         = compareMs - primaryMs

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TrackProTheme.colors.bgDeep)
    ) {
        if (isLoading) {
            LoadingView()
        } else if (primaryLap == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.lap_not_found), style = TrackProType.label, color = TrackProTheme.colors.markingDim)
            }
        } else {
            val lap = primaryLap!!

            // ── Full-screen Map ────────────────────────────
            LapHeatmapMapView(
                primaryGps  = primaryGps,
                compareGps  = compareGps,
                heatmapMode = heatmapMode,
                modifier    = Modifier.fillMaxSize()
            )

            // ── Top HUD ───────────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            ) {
                AppTopBar(
                    title = stringResource(R.string.lap_title, lap.lapnumber, lap.laptime),
                    accent = TrackProTheme.colors.accent,
                    onBack = { navController.popBackStack() },
                    trailing = {
                        Text(
                            "${UnitFormatter.formatSpeed(primaryTopSpeed, useMetric)} ${UnitFormatter.speedUnitLabel(useMetric)}",
                            style = TrackProType.label,
                            color = TrackProTheme.colors.textMuted
                        )
                    }
                )

                // Heatmap mode switcher
                Row(
                    modifier = Modifier
                        .padding(horizontal = Spacing.gutter, vertical = Spacing.sm)
                        .paddockCard(shape = TrackProShapes.pill, color = TrackProTheme.colors.bgCard.copy(alpha = 0.94f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HeatmapMode.values().forEach { mode ->
                        // isSelected, not selected: inside the semantics block the bare name
                        // resolves to the semantics property being assigned, not the local.
                        val isSelected = mode == heatmapMode
                        Box(
                            modifier = Modifier
                                .pressable(
                                    onClick = { heatmapMode = mode },
                                    scale = 0.96f,
                                    haptic = Haptic.Selection
                                )
                                // Was 26dp tall with 2dp between chips. This is the control
                                // that decides what the map is showing, and it gets used
                                // one-thumbed with the other hand holding the phone.
                                .heightIn(min = 48.dp)
                                .clip(TrackProShapes.pill)
                                .background(
                                    if (isSelected) TrackProTheme.colors.accent
                                    else Color.Transparent
                                )
                                .semantics { selected = isSelected }
                                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                stringResource(mode.label),
                                style = TrackProType.titleMedium,
                                color = if (isSelected) TrackProTheme.colors.onAccent else TrackProTheme.colors.textMuted
                            )
                        }
                    }
                }
            }

            // ── Compare lap indicator (if active) ─────────
            compareLap?.let { cl ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 136.dp, end = Spacing.gutter)
                        .paddockCard(shape = TrackProShapes.control, color = TrackProTheme.colors.bgCard.copy(alpha = 0.94f))
                        .border(1.dp, COMPARE_COLOR.copy(alpha = 0.5f), TrackProShapes.control)
                        .padding(start = Spacing.md, top = Spacing.sm, bottom = Spacing.sm)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(COMPARE_COLOR, CircleShape)
                        )
                        Column {
                            Text(stringResource(R.string.lap_compare_with_n, cl.lapnumber), style = TrackProType.label, color = COMPARE_COLOR)
                            Text(cl.laptime, style = TrackProType.titleMedium, color = TrackProTheme.colors.textPrimary)
                            if (compareMs > 0) {
                                Text(
                                    text = deltaMs.toLapDeltaString(),
                                    style = TrackProType.label,
                                    color = deltaColor(deltaMs)
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.lap_remove_compare),
                            tint = TrackProTheme.colors.textMuted,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .pressable(
                                    onClick = {
                                        compareLap = null
                                        compareGps = emptyList()
                                    },
                                    scale = 0.90f
                                )
                                .size(20.dp)
                        )
                    }
                }
            }

            // ── Bottom action bar ──────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            ) {
                // Stats panel - draggable, so its grab handle means something.
                DraggableSheet(
                    visible = showStatsPanel,
                    onDismiss = { showStatsPanel = false }
                ) {
                    StatsPanel(
                        primaryLap      = lap,
                        primaryGps      = primaryGps,
                        primarySectors  = primarySectors,
                        compareLap      = compareLap,
                        compareGps      = compareGps,
                        compareSectors  = compareSectors,
                        primaryTopSpeed = primaryTopSpeed,
                        compareTopSpeed = compareTopSpeed,
                        deltaMs         = deltaMs,
                        useMetric       = useMetric,
                        onDismiss       = { showStatsPanel = false }
                    )
                }

                // Action buttons row
                // An opaque dock, not floating buttons: a dismissed sheet parks directly
                // behind this row, so the row has to cover it. Square on top while the
                // stats sheet is open, so the two read as one surface.
                val dockCorner = if (showStatsPanel) 0.dp else 28.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            TrackProTheme.colors.bgCard,
                            RoundedCornerShape(topStart = dockCorner, topEnd = dockCorner)
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = Spacing.gutter, vertical = Spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    // Stats toggle
                    ActionButton(
                        label = if (showStatsPanel) stringResource(R.string.lap_hide_stats) else stringResource(R.string.lap_stats),
                        color = TrackProTheme.colors.accent,
                        filled = true,
                        modifier = Modifier.weight(1f)
                    ) { showStatsPanel = !showStatsPanel }

                    // Compare toggle
                    ActionButton(
                        label    = if (compareLap != null) stringResource(R.string.lap_comparing) else stringResource(R.string.lap_compare),
                        color    = if (compareLap != null) COMPARE_COLOR else TrackProTheme.colors.accent,
                        modifier = Modifier.weight(1f)
                    ) { showLapPicker = true }
                }
            }

            // ── Lap picker bottom sheet ────────────────────
            DraggableSheet(
                visible = showLapPicker,
                onDismiss = { showLapPicker = false },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                LapPickerSheet(
                    laps         = allSessionLaps.filter { it.id != primaryLapId },
                    selectedLap  = compareLap,
                    primaryLapMs = primaryMs,
                    onSelect     = { selected ->
                        compareLap    = if (compareLap?.id == selected.id) null else selected
                        showLapPicker = false
                    },
                    onDismiss    = { showLapPicker = false }
                )
            }
        }
    }
}

// ── Heatmap Map View ───────────────────────────────────────

// These draw MapLibre GPS traces from plain Kotlin functions, which run outside any
// @Composable context and so can't read TrackProTheme.colors. Sourced from
// DataVizColors so the two series stay in step with the rest of the palette - this is
// the one sanctioned place in the app with two distinguishable hues, because telling
// two overlaid lap traces apart is a real data problem.
private val PRIMARY_COLOR  = Color(DataVizColors.seriesPrimary.toColorInt())
private val COMPARE_COLOR  = Color(DataVizColors.seriesCompare.toColorInt())

@Composable
fun LapHeatmapMapView(
    primaryGps: List<LapInfoData>,
    compareGps: List<LapInfoData>,
    heatmapMode: HeatmapMode,
    modifier: Modifier = Modifier
) {
    val mapViewRef = remember { mutableStateOf<org.maplibre.android.maps.MapLibreMap?>(null) }
    val styleRef   = remember { mutableStateOf<Style?>(null) }

    // Redraw whenever data or mode changes
    LaunchedEffect(primaryGps, compareGps, heatmapMode) {
        val map   = mapViewRef.value ?: return@LaunchedEffect
        val style = styleRef.value   ?: return@LaunchedEffect
        drawAllLayers(style, primaryGps, compareGps, heatmapMode)
        if (primaryGps.isNotEmpty()) {
            fitCameraToGps(map, primaryGps + compareGps)
        }
    }

    AndroidView(
        factory = { ctx ->
            MapLibre.getInstance(ctx)
            MapView(ctx).also { mv ->
                mv.onCreate(null)
                mv.getMapAsync { map ->
                    mapViewRef.value = map
                    // Gestures ENABLED for research/zoom
                    map.uiSettings.setAllGesturesEnabled(true)
                    map.uiSettings.setAttributionTintColor(DataVizColors.attributionTint)
                    map.setStyle(DataVizColors.mapStyleUrl) { style ->
                        styleRef.value = style
                        drawAllLayers(style, primaryGps, compareGps, heatmapMode)
                        if (primaryGps.isNotEmpty()) {
                            fitCameraToGps(map, primaryGps + compareGps)
                        }
                    }
                }
            }
        },
        modifier = modifier
    )
}

private fun drawAllLayers(
    style: Style,
    primaryGps: List<LapInfoData>,
    compareGps: List<LapInfoData>,
    mode: HeatmapMode
) {
    // Remove old layers
    listOf(
        "primary-heat-layer", "compare-heat-layer",
        "primary-uniform-layer", "compare-uniform-layer",
        "start-dot-layer", "end-dot-layer"
    ).forEach { style.getLayer(it)?.let { l -> style.removeLayer(l) } }
    listOf(
        "primary-heat-src", "compare-heat-src",
        "primary-uniform-src", "compare-uniform-src",
        "start-dot-src", "end-dot-src"
    ).forEach { style.getSource(it)?.let { s -> style.removeSource(s) } }

    if (primaryGps.size < 2) return

    when (mode) {
        HeatmapMode.SPEED   -> {
            drawSpeedHeatmap(style, primaryGps, "primary", androidColorFrom(PRIMARY_COLOR))
            if (compareGps.size >= 2) {
                drawSpeedHeatmap(style, compareGps, "compare", androidColorFrom(COMPARE_COLOR))
            }
        }
        HeatmapMode.UNIFORM -> {
            drawUniformLine(style, primaryGps, "primary", androidColorFrom(PRIMARY_COLOR))
            if (compareGps.size >= 2) {
                drawUniformLine(style, compareGps, "compare", androidColorFrom(COMPARE_COLOR))
            }
        }
    }

    // Draw start/end dots
    drawEndpointDot(style, primaryGps.first(), "start", DataVizColors.startMarker)
    drawEndpointDot(style, primaryGps.last(),  "end",   DataVizColors.endMarker)
}

/** Draws a thin segmented line where each segment is colored by speed interpolation */
private fun drawSpeedHeatmap(
    style: Style,
    gps: List<LapInfoData>,
    prefix: String,
    baseColor: Int
) {
    val speeds = gps.mapNotNull { it.spd }
    val minSpd = speeds.minOrNull() ?: 0f
    val maxSpd = speeds.maxOrNull() ?: 1f

    // Build a FeatureCollection where each segment is a Feature with a speed-based color
    val features = mutableListOf<String>()
    for (i in 0 until gps.size - 1) {
        val pt0 = gps[i];  val pt1 = gps[i + 1]
        if (pt0.lat == null || pt0.lon == null ||
            pt1.lat == null || pt1.lon == null) continue

        val spd = ((pt0.spd ?: minSpd) + (pt1.spd ?: minSpd)) / 2f
        val t   = if (maxSpd > minSpd) (spd - minSpd) / (maxSpd - minSpd) else 0f
        val hex = SpeedColorUtils.speedToHex(t)

        features.add("""
            {
              "type":"Feature",
              "geometry":{"type":"LineString","coordinates":[[${pt0.lon},${pt0.lat}],[${pt1.lon},${pt1.lat}]]},
              "properties":{"color":"$hex"}
            }
        """.trimIndent())
    }

    val geojson = """{"type":"FeatureCollection","features":[${features.joinToString(",")}]}"""
    val srcId   = "$prefix-heat-src"
    val layerId = "$prefix-heat-layer"

    style.addSource(GeoJsonSource(srcId, geojson))
    style.addLayer(LineLayer(layerId, srcId).apply {
        setProperties(
            PropertyFactory.lineColor(Expression.get("color")),
            PropertyFactory.lineWidth(2.5f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(0.92f)
        )
    })
}

/** Draws a plain thin uniform-color line */
private fun drawUniformLine(
    style: Style,
    gps: List<LapInfoData>,
    prefix: String,
    color: Int
) {
    val coords = gps
        .filter { it.lat != null && it.lon != null }
        .joinToString(",") { "[${it.lon},${it.lat}]" }

    if (coords.isEmpty()) return

    val geojson = """{"type":"Feature","geometry":{"type":"LineString","coordinates":[$coords]},"properties":{}}"""
    val srcId   = "$prefix-uniform-src"
    val layerId = "$prefix-uniform-layer"
    val hex     = String.format(Locale.US, "#%06X", 0xFFFFFF and color)

    style.addSource(GeoJsonSource(srcId, geojson))
    style.addLayer(LineLayer(layerId, srcId).apply {
        setProperties(
            PropertyFactory.lineColor(hex),
            PropertyFactory.lineWidth(2f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(0.9f)
        )
    })
}

private fun drawEndpointDot(style: Style, pt: LapInfoData, id: String, color: String) {
    if (pt.lat == null || pt.lon == null) return
    val geojson = """{"type":"Feature","geometry":{"type":"Point","coordinates":[${pt.lon},${pt.lat}]}}"""
    val srcId   = "$id-dot-src";  val layerId = "$id-dot-layer"
    style.getSource(srcId)?.let { style.removeSource(it) }
    style.getLayer(layerId)?.let { style.removeLayer(it) }
    style.addSource(GeoJsonSource(srcId, geojson))
    style.addLayer(CircleLayer(layerId, srcId).apply {
        setProperties(
            PropertyFactory.circleColor(color),
            PropertyFactory.circleRadius(5f),
            PropertyFactory.circleStrokeColor(DataVizColors.darkOutline),
            PropertyFactory.circleStrokeWidth(1.5f)
        )
    })
}

private fun fitCameraToGps(map: org.maplibre.android.maps.MapLibreMap, gps: List<LapInfoData>) {
    val valid = gps.filter { it.lat != null && it.lon != null }
    if (valid.isEmpty()) return
    val bb = LatLngBounds.Builder()
    valid.forEach { bb.include(LatLng(it.lat!!, it.lon!!)) }
    map.easeCamera(CameraUpdateFactory.newLatLngBounds(bb.build(), 80), 800)
}

private fun androidColorFrom(color: Color): Int =
    AndroidColor.argb(
        (color.alpha * 255).toInt(),
        (color.red   * 255).toInt(),
        (color.green * 255).toInt(),
        (color.blue  * 255).toInt()
    )

// ── Stats Panel ────────────────────────────────────────────

@Composable
private fun StatsPanel(
    primaryLap: LapTimeData,
    primaryGps: List<LapInfoData>,
    primarySectors: List<SectorTimeData>,
    compareLap: LapTimeData?,
    compareGps: List<LapInfoData>,
    compareSectors: List<SectorTimeData>,
    primaryTopSpeed: Float,
    compareTopSpeed: Float,
    deltaMs: Long,
    useMetric: Boolean,
    onDismiss: () -> Unit
) {
    val primaryAvgSpd = primaryGps.mapNotNull { it.spd }.let {
        if (it.isEmpty()) 0f else it.average().toFloat()
    }
    val compareAvgSpd = compareGps.mapNotNull { it.spd }.let {
        if (it.isEmpty()) 0f else it.average().toFloat()
    }

    // Surface, corner radius and grab handle all come from DraggableSheet now.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.lap_stats), style = TrackProType.titleLarge, color = TrackProTheme.colors.textPrimary)
            Icon(
                Icons.Default.Close, stringResource(R.string.common_close),
                tint = TrackProTheme.colors.textMuted,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .pressable(onClick = onDismiss, scale = 0.90f)
                    .size(20.dp)
            )
        }

        // Header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("", style = TrackProType.label, color = TrackProTheme.colors.textMuted,
                modifier = Modifier.weight(1.4f))
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(Modifier.size(8.dp).background(PRIMARY_COLOR, CircleShape))
                Text(stringResource(R.string.lap_number, primaryLap.lapnumber), style = TrackProType.label, color = PRIMARY_COLOR)
            }
            if (compareLap != null) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(Modifier.size(8.dp).background(COMPARE_COLOR, CircleShape))
                    Text(stringResource(R.string.lap_number, compareLap.lapnumber), style = TrackProType.label, color = COMPARE_COLOR)
                }
            }
        }

        HorizontalDivider(
            color = TrackProTheme.colors.sectorLine,
            modifier = Modifier.padding(horizontal = Spacing.lg)
        )

        val speedUnit = UnitFormatter.speedUnitLabel(useMetric)
        // Resolved here rather than inside buildList: that lambda is inline with builder
        // inference, which is a poor place to read a CompositionLocal from.
        val deltaRowColor = deltaColor(deltaMs)
        val res = LocalContext.current.resources
        val rows = buildList {
            add(StatRow(res.getString(R.string.lap_time),    primaryLap.laptime, compareLap?.laptime ?: "—"))
            add(StatRow(res.getString(R.string.car_top_speed),   "${UnitFormatter.formatSpeed(primaryTopSpeed, useMetric)} $speedUnit",
                if (compareLap != null) "${UnitFormatter.formatSpeed(compareTopSpeed, useMetric)} $speedUnit" else "—"))
            add(StatRow(res.getString(R.string.lap_avg_speed),   "${UnitFormatter.formatSpeedPrecise(primaryAvgSpd.toDouble(), useMetric)} $speedUnit",
                if (compareLap != null) "${UnitFormatter.formatSpeedPrecise(compareAvgSpd.toDouble(), useMetric)} $speedUnit" else "—"))
            add(StatRow(res.getString(R.string.lap_gps_points),  "${primaryGps.size}",
                if (compareLap != null) "${compareGps.size}" else "—"))
            primarySectors.sortedBy { it.sectorIndex }.forEach { sector ->
                val compareSplit = compareSectors.find { it.sectorIndex == sector.sectorIndex }
                add(StatRow(
                    res.getString(R.string.lap_sector_n, sector.sectorIndex + 1),
                    String.format(Locale.US, "%.2f s", sector.splitTimeMs / 1000.0),
                    if (compareLap != null) compareSplit?.let { String.format(Locale.US, "%.2f s", it.splitTimeMs / 1000.0) } ?: "—" else "—"
                ))
            }
            if (compareLap != null) {
                // deltaMs describes the compare lap, so it belongs in the compare column -
                // in the primary column it read as the delta of the lap being viewed, which
                // inverted its meaning and coloured a slower lap green.
                add(StatRow(res.getString(R.string.lap_delta), "—", deltaMs.toLapDeltaString(), compareColor = deltaRowColor))
            }
        }

        rows.forEachIndexed { i, row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(row.label, style = TrackProType.body, color = TrackProTheme.colors.textMuted,
                    modifier = Modifier.weight(1.4f))
                Text(row.primary, style = TrackProType.titleMedium,
                    color = TrackProTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f))
                if (compareLap != null && row.compare.isNotEmpty()) {
                    Text(row.compare, style = TrackProType.titleMedium,
                        color = row.compareColor ?: TrackProTheme.colors.textPrimary,
                        modifier = Modifier.weight(1f))
                }
            }
            if (i < rows.lastIndex) {
                HorizontalDivider(
                    color = TrackProTheme.colors.sectorLine,
                    modifier = Modifier.padding(horizontal = Spacing.lg)
                )
            }
        }

        Spacer(Modifier.height(Spacing.sm))
    }
}

/**
 * One row of the comparison table. Replaces a Triple so the delta row can colour its own
 * cell instead of the renderer matching on the label text.
 */
private data class StatRow(
    val label: String,
    val primary: String,
    val compare: String,
    val compareColor: Color? = null
)

/**
 * The colour for a delta, under the one convention on this screen: every delta describes some
 * other lap measured against the lap being viewed, so negative means that other lap was
 * quicker. A dead heat is neither, and is drawn as neither.
 */
@Composable
@ReadOnlyComposable
private fun deltaColor(deltaMs: Long): Color = when {
    deltaMs < 0L -> TrackProTheme.colors.deltaGood
    deltaMs > 0L -> TrackProTheme.colors.deltaBad
    else -> TrackProTheme.colors.textMuted
}

// ── Lap Picker Sheet ───────────────────────────────────────

@Composable
private fun LapPickerSheet(
    laps: List<LapTimeData>,
    selectedLap: LapTimeData?,
    primaryLapMs: Long,
    onSelect: (LapTimeData) -> Unit,
    onDismiss: () -> Unit
) {
    val timedLaps = laps.timed()
    val bestMs = timedLaps.minOfOrNull { it.millis } ?: 0L

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.lap_compare_with), style = TrackProType.titleLarge, color = TrackProTheme.colors.textPrimary)
            Icon(Icons.Default.Close, stringResource(R.string.common_close), tint = TrackProTheme.colors.textMuted,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .pressable(onClick = onDismiss, scale = 0.90f)
                    .size(20.dp))
        }

        LazyColumn(contentPadding = PaddingValues(vertical = 4.dp, horizontal = Spacing.md)) {
            items(timedLaps) { (lap, lapMs) ->
                val deltaMs  = lapMs - primaryLapMs
                val isSelected = lap.id == selectedLap?.id
                val isBest   = lapMs == bestMs

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(TrackProShapes.control)
                        .pressable(onClick = { onSelect(lap) }, haptic = Haptic.Selection)
                        .heightIn(min = 56.dp)
                        .background(
                            when {
                                isSelected -> COMPARE_COLOR.copy(alpha = 0.15f)
                                else       -> TrackProTheme.colors.bgElevated
                            }
                        )
                        .border(
                            width = 1.dp,
                            color = when {
                                isSelected -> COMPARE_COLOR.copy(alpha = 0.5f)
                                else       -> Color.Transparent
                            },
                            shape = TrackProShapes.control
                        )
                        .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Text(
                            stringResource(R.string.lap_number, lap.lapnumber),
                            style = TrackProType.titleMedium,
                            color = TrackProTheme.colors.textPrimary
                        )
                        if (isBest) {
                            Box(
                                Modifier
                                    .background(TrackProTheme.colors.deltaGood.copy(alpha = 0.14f), TrackProShapes.badge)
                                    .padding(horizontal = Spacing.sm, vertical = 2.dp)
                            ) {
                                Text(stringResource(R.string.lap_badge_best), style = TrackProType.label, color = TrackProTheme.colors.deltaGood)
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        // Delta vs primary
                        Text(
                            deltaMs.toLapDeltaString(),
                            style = TrackProType.label,
                            color = deltaColor(deltaMs)
                        )
                        Text(lap.laptime, style = TrackProType.titleMedium, color = TrackProTheme.colors.textPrimary)
                        if (isSelected) {
                            Box(Modifier.size(8.dp).background(COMPARE_COLOR, CircleShape))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(Spacing.sm))
    }
}

// ── Loading ────────────────────────────────────────────────

@Composable
private fun LoadingView() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                color = TrackProTheme.colors.accent,
                modifier = Modifier.size(32.dp),
                strokeWidth = 2.dp
            )
            Spacer(Modifier.height(Spacing.md))
            Text(stringResource(R.string.lap_loading), style = TrackProType.label, color = TrackProTheme.colors.markingDim)
        }
    }
}

// ── Action button ──────────────────────────────────────────

@Composable
private fun ActionButton(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .paddockCard(
                shape = TrackProShapes.control,
                color = if (filled) color else TrackProTheme.colors.bgElevated
            )
            .pressable(onClick = onClick, scale = 0.96f)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = TrackProType.titleMedium,
            color = if (filled) TrackProTheme.colors.onAccent else color
        )
    }
}

// ── Navigation helper ──────────────────────────────────────
// Add to your NavGraph like:
//   composable("lap_detail/{sessionId}/{lapId}") { backStackEntry ->
//       LapDetailScreen(
//           navController = navController,
//           database      = database,
//           sessionId     = backStackEntry.arguments?.getString("sessionId")?.toLong() ?: -1,
//           primaryLapId  = backStackEntry.arguments?.getString("lapId")?.toLong() ?: -1
//       )
//   }
//
// Navigate from TimeAttackListItem lap row click:
//   navController.navigate("lap_detail/$sessionId/${lap.id}")

// ── Helpers ────────────────────────────────────────────────



// ── Preview ────────────────────────────────────────────────

@Preview
@Composable
fun LapDetailScreenPreview() {
    val fakeDb = Room.inMemoryDatabaseBuilder(
        LocalContext.current, ESPDatabase::class.java
    ).build()
    LapDetailScreen(
        navController = rememberNavController(),
        database      = fakeDb,
        sessionId     = 1L,
        primaryLapId  = 1L
    )
}
