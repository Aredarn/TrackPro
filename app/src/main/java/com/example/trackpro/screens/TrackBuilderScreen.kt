package com.example.trackpro.screens
import com.example.trackpro.R
import androidx.compose.ui.res.stringResource
import com.example.trackpro.components.KeepScreenOn
import android.content.Context
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.example.trackpro.components.trackTypeLabel
import com.example.trackpro.components.localizedCountry
import com.example.trackpro.components.pressable
import com.example.trackpro.components.paddockCard
import com.example.trackpro.components.SectionSwitch
import com.example.trackpro.components.IconCircle
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toColorInt
import androidx.room.Room
import com.example.trackpro.TrackProApp
import com.example.trackpro.managerClasses.calculationClasses.DragTimeCalculation
import com.example.trackpro.managerClasses.calculationClasses.PostProcessing
import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.dataClasses.TrackMainData
import com.example.trackpro.dataClasses.LatLonOffset
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.components.Haptic
import com.example.trackpro.components.AppTopBar
import com.example.trackpro.components.DashAction
import com.example.trackpro.components.DashGroup
import com.example.trackpro.theme.marking
import com.example.trackpro.theme.markingDim
import com.example.trackpro.components.PrimaryButton
import com.example.trackpro.components.ToggleChip
import com.example.trackpro.theme.atSize
import com.example.trackpro.theme.DataVizColors
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.managerClasses.ESPDatabase
import com.example.trackpro.managerClasses.utilities.RoadRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

@Composable
fun TrackBuilderScreen(
    database: ESPDatabase,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as TrackProApp
    val coroutineScope = rememberCoroutineScope()

    val gpsData by app.gpsManager.activeGpsFlow.collectAsState(initial = null)

    // State
    var isLiveRecording by remember { mutableStateOf(false) }
    // Recording a circuit by driving or walking it is exactly when nobody touches the phone.
    KeepScreenOn(isLiveRecording)
    var trackID by remember { mutableLongStateOf(-1) }
    var trackMode by remember { mutableStateOf("Circuit") }
    var trackName by remember { mutableStateOf("") }
    var countryName by remember { mutableStateOf("") }

    // Track Points - the full, dense path that gets rendered and saved.
    val gpsPointsList = remember { mutableStateListOf<TrackCoordinatesData>() }
    var sectorCount by remember { mutableIntStateOf(0) }

    // UI State
    var showInfoDialog by remember { mutableStateOf(false) }
    var builderType by remember { mutableIntStateOf(0) } // 0: Live GPS, 1: Manual Map

    // --- Manual-mode routing state ---
    // waypoints are the points the user actually tapped; routedLegs[i] is the road-following
    // polyline from waypoints[i] to waypoints[i+1], excluding its start point so the legs
    // concatenate without duplicating shared points. gpsPointsList is derived from these.
    val waypoints = remember { mutableStateListOf<LatLonOffset>() }
    val routedLegs = remember { mutableStateListOf<List<LatLonOffset>>() }
    // Waypoint indices marked as sector boundaries. Stored against waypoints rather than
    // against gpsPointsList because the latter is rebuilt from scratch on every new leg.
    val sectorWaypoints = remember { mutableStateListOf<Int>() }
    var isRouting by remember { mutableStateOf(false) }
    var lastLegFellBack by remember { mutableStateOf(false) }

    fun rebuildManualPath() {
        gpsPointsList.clear()
        if (waypoints.isEmpty()) return

        fun sectorIdxFor(waypointIdx: Int): Int? =
            sectorWaypoints.indexOf(waypointIdx).takeIf { it >= 0 }

        val first = waypoints[0]
        val firstSector = sectorIdxFor(0)
        gpsPointsList.add(
            TrackCoordinatesData(
                trackId = 0L,
                latitude = first.lat,
                longitude = first.lon,
                altitude = null,
                isSectorPoint = firstSector != null,
                sectorIndex = firstSector
            )
        )

        routedLegs.forEachIndexed { legIdx, leg ->
            val endWaypointIdx = legIdx + 1
            leg.forEachIndexed { i, point ->
                val sector = if (i == leg.lastIndex) sectorIdxFor(endWaypointIdx) else null
                gpsPointsList.add(
                    TrackCoordinatesData(
                        trackId = 0L,
                        latitude = point.lat,
                        longitude = point.lon,
                        altitude = null,
                        isSectorPoint = sector != null,
                        sectorIndex = sector
                    )
                )
            }
        }
    }

    fun markSector() {
        if (builderType == 1) {
            val idx = waypoints.lastIndex
            if (idx < 0 || idx in sectorWaypoints) return
            sectorWaypoints.add(idx)
            rebuildManualPath()
        } else {
            if (gpsPointsList.isEmpty()) return
            val lastIndex = gpsPointsList.size - 1
            gpsPointsList[lastIndex] =
                gpsPointsList[lastIndex].copy(isSectorPoint = true, sectorIndex = sectorCount)
            sectorCount += 1
        }
    }

    LaunchedEffect(gpsData, isLiveRecording) {
        if (isLiveRecording && builderType == 0) {
            gpsData?.let { data ->
                gpsPointsList.add(
                    TrackCoordinatesData(
                        trackId = trackID,
                        latitude = data.latitude,
                        longitude = data.longitude,
                        altitude = data.altitude
                    )
                )
            }
        }
    }

    // What to do once the driver has named the track: a save or a recording that was asked
    // for before there was a name. Naming is a step on the way, not a dead end.
    var afterNaming by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun resetPath() {
        gpsPointsList.clear()
        waypoints.clear()
        routedLegs.clear()
        sectorWaypoints.clear()
        sectorCount = 0
        lastLegFellBack = false
    }

    fun startLiveRecording() {
        coroutineScope.launch {
            resetPath()
            trackID = startTrackBuilder(database, trackName, countryName, trackMode)
            isLiveRecording = true
        }
    }

    fun stopAndSaveLive() {
        // Stop recording immediately (synchronously, before the save coroutine even launches)
        // so the GPS-update effect above stops appending to gpsPointsList while it is read and
        // persisted below - otherwise Room can be iterating the list to build the insert at
        // the same moment new points are still being added to it, which aborts the whole
        // transaction and saves nothing.
        isLiveRecording = false
        val pointsToSave = gpsPointsList.toList()
        coroutineScope.launch {
            database.trackCoordinatesDao().insertTrackPart(pointsToSave)
            endTrackBuilder(context, trackID, trackMode == "Circuit")
            onBack()
        }
    }

    fun saveManual() {
        coroutineScope.launch {
            val id = startTrackBuilder(database, trackName, countryName, trackMode)
            database.trackCoordinatesDao().insertTrackPart(gpsPointsList.map { it.copy(trackId = id) })
            endTrackBuilder(context, id, trackMode == "Circuit")
            onBack()
        }
    }

    /** Runs [action] now if the track has a name, or after the driver gives it one. */
    fun withName(action: () -> Unit) {
        if (trackName.isNotBlank()) action() else {
            afterNaming = action
            showInfoDialog = true
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(TrackProTheme.colors.bgDeep)) {
        AppTopBar(title = stringResource(R.string.builder_title), accent = TrackProTheme.colors.accent, onBack = onBack)

        // How the track is made belongs with the title, not in the middle of the work: it is
        // chosen once, and the map below needs the room.
        SectionSwitch(
            options = listOf(0 to stringResource(R.string.builder_live_gps), 1 to stringResource(R.string.builder_mode_draw)),
            selected = builderType,
            onSelect = { newMode ->
                if (newMode != builderType && !isLiveRecording) {
                    // The two modes build gpsPointsList in incompatible ways (live appends raw
                    // GPS fixes; manual derives it from waypoints + routed legs), so carrying
                    // either one's state across a switch would produce a mangled path - reset
                    // the in-progress track instead.
                    builderType = newMode
                    resetPath()
                }
            },
        )

        TrackNameCard(
            name = trackName,
            country = countryName,
            mode = trackMode,
            onClick = { if (!isLiveRecording) showInfoDialog = true },
            modifier = Modifier.padding(horizontal = Spacing.gutter)
        )

        // The map takes everything left over: it is the work surface.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = Spacing.gutter, vertical = Spacing.md)
                .clip(TrackProShapes.card)
                .background(TrackProTheme.colors.bgCard)
                .border(1.dp, TrackProTheme.colors.sectorLine, TrackProShapes.card)
        ) {
            MapLibreBuilderView(
                trackMode,
                points = gpsPointsList,
                waypoints = waypoints,
                onMapTap = { latLng ->
                    // Only the manual builder places points by tapping; in live mode the map
                    // is a read-only preview of the recorded trace. Ignoring taps while a leg
                    // is in flight keeps routedLegs ordered: two overlapping requests could
                    // otherwise resolve out of order and append the later leg first,
                    // scrambling the path.
                    if (builderType == 1 && !isRouting) {
                        val tapped = LatLonOffset(lat = latLng.latitude, lon = latLng.longitude)
                        val previous = waypoints.lastOrNull()
                        waypoints.add(tapped)
                        if (previous == null) {
                            rebuildManualPath()
                        } else {
                            isRouting = true
                            coroutineScope.launch {
                                val result = RoadRouter.routeLeg(previous, tapped)
                                routedLegs.add(result.points)
                                lastLegFellBack = !result.isRouted
                                rebuildManualPath()
                                isRouting = false
                            }
                        }
                    }
                }
            )

            // The next thing to do, on the surface it is done on.
            val hint = when {
                isRouting || lastLegFellBack -> null
                builderType == 1 && waypoints.isEmpty() -> stringResource(R.string.builder_hint_tap_start)
                builderType == 1 -> stringResource(R.string.builder_hint_tap_next)
                !isLiveRecording -> stringResource(R.string.builder_hint_live)
                else -> null
            }
            if (hint != null) MapHint(hint, Modifier.align(Alignment.TopCenter))
            if (isRouting || lastLegFellBack) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(Spacing.sm)
                        .paddockCard(TrackProShapes.pill)
                        .padding(horizontal = Spacing.md, vertical = Spacing.sm)
                ) {
                    RoutingStatusRow(isRouting = isRouting)
                }
            }
        }

        // Every action in the thumb zone, the commit last and widest.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.gutter, end = Spacing.gutter, bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            val sectors = if (builderType == 1) sectorWaypoints.size else sectorCount
            val canMarkSector = gpsPointsList.isNotEmpty() && !isRouting && (builderType == 1 || isLiveRecording)
            if (builderType == 0) {
                if (isLiveRecording) {
                    MarkSectorButton(count = sectors, enabled = canMarkSector, onClick = { markSector() })
                }
                DashAction(
                    label = if (isLiveRecording) stringResource(R.string.builder_stop_save) else stringResource(R.string.builder_start_recording),
                    onClick = { if (isLiveRecording) stopAndSaveLive() else withName { startLiveRecording() } },
                    compact = true,
                    primary = true,
                    haptic = Haptic.Confirm,
                    // Recording is the one state on this screen that must be unmistakable while
                    // you are walking a circuit, so it takes the danger colour.
                    accent = if (isLiveRecording) TrackProTheme.colors.danger else null,
                    icon = if (isLiveRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord
                )
                ActionNote(
                    if (isLiveRecording) stringResource(R.string.builder_recording_walk)
                    else if (trackName.isBlank()) stringResource(R.string.builder_save_name_next)
                    else stringResource(R.string.builder_save_ready)
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    DashAction(
                        label = stringResource(R.string.builder_undo),
                        onClick = {
                            // Undo removes the last *tapped waypoint* and the routed leg that
                            // reached it, not a single point of the dense routed polyline.
                            if (waypoints.isNotEmpty()) {
                                val removedIdx = waypoints.lastIndex
                                waypoints.removeAt(removedIdx)
                                if (routedLegs.isNotEmpty()) routedLegs.removeAt(routedLegs.lastIndex)
                                sectorWaypoints.remove(removedIdx)
                                lastLegFellBack = false
                                rebuildManualPath()
                            }
                        },
                        enabled = waypoints.isNotEmpty() && !isRouting,
                        compact = true,
                        icon = Icons.AutoMirrored.Filled.Undo,
                        modifier = Modifier.weight(1f)
                    )
                    MarkSectorButton(count = sectors, enabled = canMarkSector, onClick = { markSector() }, modifier = Modifier.weight(1f))
                }
                val canSave = gpsPointsList.size > 1 && !isRouting
                DashAction(
                    label = stringResource(R.string.builder_save),
                    onClick = { withName { saveManual() } },
                    enabled = canSave,
                    compact = true,
                    primary = true,
                    haptic = Haptic.Confirm,
                    icon = Icons.Default.Check
                )
                // Says what is missing rather than greying out without a reason.
                ActionNote(
                    when {
                        !canSave -> stringResource(R.string.builder_save_needs_points)
                        trackName.isBlank() -> stringResource(R.string.builder_save_name_next)
                        else -> stringResource(R.string.builder_save_ready)
                    }
                )
            }
        }
    }

    if (showInfoDialog) {
        TrackInfoAlert(
            initialName = trackName,
            initialCountry = countryName,
            initialMode = trackMode,
            confirmLabel = if (afterNaming != null) stringResource(R.string.builder_name_and_continue) else stringResource(R.string.common_done),
            onDismiss = {
                showInfoDialog = false
                afterNaming = null
            },
            onConfirm = { name, country, mode ->
                trackName = name
                countryName = country
                trackMode = mode
                showInfoDialog = false
                val next = afterNaming
                afterNaming = null
                next?.invoke()
            }
        )
    }
}

@Composable
fun MapLibreBuilderView(
    trackMode: String,
    points: List<TrackCoordinatesData>,
    waypoints: List<LatLonOffset> = emptyList(),
    onMapTap: (LatLng) -> Unit
) {
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    val startTitle = stringResource(R.string.builder_marker_start)
    val finishTitle = stringResource(if (trackMode == "Circuit") R.string.builder_marker_start_finish else R.string.builder_marker_finish)
    val waypointTitle = stringResource(R.string.builder_marker_waypoint)
    val sectorMarkCount = points.count { it.isSectorPoint }

    LaunchedEffect(points.size, sectorMarkCount, waypoints.size) {
        mapLibreMap?.let { map ->
            map.clear()

            // 1. Add the Path Line
            if (points.size >= 2) {
                val latLngs = points.map { LatLng(it.latitude, it.longitude) }
                map.addPolyline(
                    PolylineOptions() // Corrected reference
                        .addAll(latLngs)
                        .color(DataVizColors.trackLine.toColorInt())
                        .width(3f)
                )
            }

            // 2. Add Markers
            // Inside MapLibreBuilderView, when adding markers:
            if (points.isNotEmpty()) {
                // Start Marker is always there
                map.addMarker(MarkerOptions()
                    .position(LatLng(points.first().latitude, points.first().longitude))
                    .title(startTitle)
                )

                if (points.size > 1) {
                    val lastPoint = points.last()
                    map.addMarker(MarkerOptions()
                        .position(LatLng(lastPoint.latitude, lastPoint.longitude))
                        // Change title based on intent
                        .title(finishTitle)
                    )
                }

                // Sector markers
                points.filter { it.isSectorPoint }
                    .sortedBy { it.sectorIndex ?: Int.MAX_VALUE }
                    .forEach { sectorPoint ->
                        map.addMarker(MarkerOptions()
                            .position(LatLng(sectorPoint.latitude, sectorPoint.longitude))
                            .title("S${(sectorPoint.sectorIndex ?: 0) + 1}")
                        )
                    }

                // Tapped waypoints (manual mode). The drawn line follows the road network
                // between these, so showing them separately makes it clear which points the
                // user actually placed versus what the router filled in.
                waypoints.forEachIndexed { index, wp ->
                    map.addMarker(
                        MarkerOptions()
                            .position(LatLng(wp.lat, wp.lon))
                            .title(String.format(waypointTitle, index + 1))
                    )
                }

                // Follow the most recent point - without this the camera stays wherever
                // it started (a default world view), so a live recording never visibly
                // moves even though points are being collected correctly.
                val last = points.last()
                map.easeCamera(
                    CameraUpdateFactory.newLatLngZoom(LatLng(last.latitude, last.longitude), 17.0),
                    500
                )
            }
        }
    }

    AndroidView(
        factory = { ctx ->
            org.maplibre.android.MapLibre.getInstance(ctx)
            MapView(ctx).apply {
                getMapAsync { map ->
                    mapLibreMap = map
                    map.setStyle("https://tiles.openfreemap.org/styles/dark")

                    map.addOnMapClickListener { latLng ->
                        onMapTap(latLng)
                        true
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

/**
 * The track's name, country and timing mode. Before it has a name it is the first thing to
 * do, so it is drawn as a call to action in the accent; afterwards it is a quiet summary
 * that still opens the same editor.
 */
@Composable
private fun TrackNameCard(name: String, country: String, mode: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val named = name.isNotBlank()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .paddockCard(TrackProShapes.control)
            .then(if (named) Modifier else Modifier.border(1.dp, TrackProTheme.colors.accent.copy(alpha = 0.6f), TrackProShapes.control))
            .pressable(onClick = onClick, scale = 0.98f)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconCircle(if (named) Icons.Default.Flag else Icons.Default.Edit, size = 40.dp, filled = !named)
        Spacer(Modifier.width(Spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                if (named) name else stringResource(R.string.builder_name_prompt),
                style = TrackProType.titleMedium,
                color = if (named) TrackProTheme.colors.marking else TrackProTheme.colors.accent,
                maxLines = 1
            )
            Text(
                if (named) listOf(localizedCountry(country), trackTypeLabel(mode)).filter { it.isNotBlank() }.joinToString(" · ")
                else stringResource(R.string.builder_name_prompt_hint),
                style = TrackProType.label,
                color = TrackProTheme.colors.markingDim,
                maxLines = 2
            )
        }
        Spacer(Modifier.width(Spacing.sm))
        Icon(
            if (named) Icons.Default.Edit else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = stringResource(R.string.builder_edit),
            tint = if (named) TrackProTheme.colors.markingDim else TrackProTheme.colors.accent,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** What the action above it will do, or what it is still waiting for. */
@Composable
private fun ActionNote(text: String) {
    Text(
        text,
        style = TrackProType.label,
        color = TrackProTheme.colors.markingDim,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

/** A one-line instruction floating at the top of the map. */
@Composable
private fun MapHint(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .padding(Spacing.sm)
            .paddockCard(TrackProShapes.pill, color = TrackProTheme.colors.bgCard.copy(alpha = 0.94f))
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.TouchApp, contentDescription = null, tint = TrackProTheme.colors.accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(Spacing.sm))
        Text(text, style = TrackProType.label, color = TrackProTheme.colors.marking)
    }
}


@Composable
private fun MarkSectorButton(count: Int, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    DashAction(
        label = stringResource(R.string.builder_mark_sector, count + 1),
        onClick = onClick,
        enabled = enabled,
        compact = true,
        haptic = Haptic.Confirm,
        icon = Icons.Default.Flag,
        modifier = modifier
    )
}


/**
 * Surfaces routing state in the manual builder: either a leg is being fetched, or the last
 * one couldn't be routed and fell back to a straight line - which the user needs to know,
 * since an unrouted leg silently looks the same as the old straight-line behaviour.
 */
@Composable
private fun RoutingStatusRow(isRouting: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        if (isRouting) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = TrackProTheme.colors.accent
            )
            Text(
                text = stringResource(R.string.builder_snapping),
                color = TrackProTheme.colors.textMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        } else {
            Text(
                text = stringResource(R.string.builder_route_failed),
                color = TrackProTheme.colors.deltaBad,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }
    }
}

suspend fun startTrackBuilder(database: ESPDatabase, trackName: String, countryname: String, trackType: String):Long
{
    val track = TrackMainData(trackName = trackName, country = countryname, type = trackType)
    val id = database.trackMainDao().insertTrackMainDataDAO(track)
    return id
}

suspend fun endTrackBuilder(context: Context, trackId: Long, isLapTrack: Boolean) {
    Log.d("endTrackBuilder", "Inside")
    val database = ESPDatabase.getInstance(context)
    val postProcess = PostProcessing(database)

    // The dedup/lap-detection/distance loops below are CPU-bound and can take a
    // noticeable amount of time for a longer recording (thousands of points) - run them
    // off the caller's dispatcher so they don't block the UI thread.
    withContext(Dispatchers.Default) {
        // Explicitly wait and ensure the processed track data is retrieved
        val track: List<TrackCoordinatesData> = postProcess.processTrackPoints(trackId, isLapTrack)

        if (track.isEmpty()) {
            Log.w("endTrackBuilder", "No track points found for trackId=$trackId! Aborting.")
            return@withContext
        }

        // Map to lat/lon offsets (synchronously after suspend)
        val latlon: List<LatLonOffset> = track.map { point ->
            LatLonOffset(lat = point.latitude, lon = point.longitude)
        }
        Log.d("latlon:", latlon.toString())

        // Explicitly calculate total distance (blocking inside suspend)
        val helper = DragTimeCalculation(database = database)
        val totalLengthMeters = helper.totalDistance(latlon)
        // TrackMainData.totalLength is stored in kilometers - matches the bundled seed tracks
        // (see res/raw/tracks.json), which are authored in km.
        val totalLengthKm = totalLengthMeters / 1000.0
        Log.d("Total length (km):", totalLengthKm.toString())

        // Perform database update on IO dispatcher (ensure proper thread)
        withContext(Dispatchers.IO) {
            val affectedRows = database.trackMainDao().updateTotalLength(trackId, totalLengthKm)
            Log.d("DB Update", "Updated totalLength on trackId=$trackId, affected rows: $affectedRows")
        }
    }
}


/**
 * Names the track. Opens with whatever the track already has, so editing never starts from
 * blank, and will not finish without a name - a track without one cannot be found again.
 */
@Composable
fun TrackInfoAlert(
    initialName: String,
    initialCountry: String,
    initialMode: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var country by remember { mutableStateOf(initialCountry) }
    var mode by remember { mutableStateOf(initialMode) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = TrackProTheme.colors.textPrimary,
        unfocusedTextColor = TrackProTheme.colors.textPrimary,
        focusedBorderColor = TrackProTheme.colors.accent,
        unfocusedBorderColor = TrackProTheme.colors.sectorLine,
        focusedLabelColor = TrackProTheme.colors.accent,
        cursorColor = TrackProTheme.colors.accent
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TrackProTheme.colors.bgCard,
        shape = TrackProShapes.sheet,
        title = { Text(stringResource(R.string.builder_name_prompt), style = TrackProType.titleLarge, color = TrackProTheme.colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(100) },
                    label = { Text(stringResource(R.string.builder_track_name)) },
                    singleLine = true,
                    shape = TrackProShapes.control,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = country,
                    onValueChange = { country = it.take(60) },
                    label = { Text(stringResource(R.string.builder_country)) },
                    singleLine = true,
                    shape = TrackProShapes.control,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.builder_timing_mode), style = TrackProType.label, color = TrackProTheme.colors.textMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    ToggleChip(text = stringResource(R.string.track_type_circuit), selected = mode == "Circuit", onClick = { mode = "Circuit" }, modifier = Modifier.weight(1f))
                    ToggleChip(text = stringResource(R.string.track_type_sprint), selected = mode == "Sprint", onClick = { mode = "Sprint" }, modifier = Modifier.weight(1f))
                }
                Text(
                    if (mode == "Circuit") stringResource(R.string.builder_mode_circuit_hint) else stringResource(R.string.builder_mode_sprint_hint),
                    style = TrackProType.label,
                    color = TrackProTheme.colors.markingDim
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim(), country.trim(), mode) }, enabled = name.isNotBlank()) {
                Text(
                    confirmLabel,
                    color = if (name.isNotBlank()) TrackProTheme.colors.accent else TrackProTheme.colors.markingDim,
                    style = TrackProType.titleMedium
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel), color = TrackProTheme.colors.textMuted, style = TrackProType.titleMedium)
            }
        }
    )
}


@Preview(showBackground = true)
@Composable
fun TrackBuilderScreenPreview() {

    val fakeDatabase = Room.inMemoryDatabaseBuilder(
        LocalContext.current,
        ESPDatabase::class.java
    ).build()


    TrackProTheme {
        TrackBuilderScreen(
            database = fakeDatabase,
            onBack = {}
        )
    }
}