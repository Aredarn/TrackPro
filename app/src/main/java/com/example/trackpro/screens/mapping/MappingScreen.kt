package com.example.trackpro.screens.mapping

import android.annotation.SuppressLint
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trackpro.R
import com.example.trackpro.TrackProApp
import com.example.trackpro.components.Bezel
import com.example.trackpro.components.ConfirmDeleteDialog
import com.example.trackpro.components.DashAction
import com.example.trackpro.components.Haptic
import com.example.trackpro.components.Instrument
import com.example.trackpro.components.KeepScreenOn
import com.example.trackpro.components.PaddockCard
import com.example.trackpro.components.Readout
import com.example.trackpro.components.ScreenScaffold
import com.example.trackpro.components.ToggleChip
import com.example.trackpro.components.pressable
import com.example.trackpro.components.SegmentBar
import com.example.trackpro.dataClasses.MappingSessionData
import com.example.trackpro.dataClasses.toFix
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.mapping.MappingExport
import com.example.trackpro.mapping.MappingLinkHealth
import com.example.trackpro.mapping.MappingProgress
import com.example.trackpro.mapping.MappingStartError
import com.example.trackpro.mapping.MappingState
import com.example.trackpro.mapping.FixVerdict
import com.example.trackpro.mapping.processing.ImportFailure
import com.example.trackpro.mapping.processing.ImportResult
import com.example.trackpro.mapping.processing.PassRole
import com.example.trackpro.mapping.processing.ProcessedTrackExport
import com.example.trackpro.mapping.processing.ReferenceImport
import com.example.trackpro.mapping.processing.ReferenceInfo
import com.example.trackpro.mapping.processing.ReferenceStore
import com.example.trackpro.mapping.processing.ProcessingConfig
import com.example.trackpro.mapping.processing.TrackProcessor
import com.example.trackpro.mapping.processing.looksLikeLoop
import com.example.trackpro.online.MessageText
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.bezel
import com.example.trackpro.theme.marking
import com.example.trackpro.theme.markingDim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class MappingExportFormat { GPX, CSV, MAP_CSV, MAP_GEOJSON }

/** Everything the content draws, so it can be rendered (and tested) without a live recording. */
data class MappingUiState(
    val state: MappingState = MappingState.Idle,
    val startError: MappingStartError? = null,
    /** The paired ESP32's name, or null while none is selected. */
    val deviceName: String? = null,
    val progress: MappingProgress = MappingProgress(),
    val health: MappingLinkHealth = MappingLinkHealth(),
    val connected: Boolean = false,
    val linkFailure: String? = null,
    val overflowed: Long = 0,
    val elapsedMs: Long = 0,
    val sessions: List<MappingSessionData> = emptyList(),
    /** Recordings ticked for a combined map. */
    val selectedIds: Set<Long> = emptySet(),
    /** Imported lidar references, newest first. */
    val references: List<ReferenceInfo> = emptyList(),
    /** What the next recording is for. */
    val role: PassRole = PassRole.CENTER,
    /** Used to turn the path an edge pass drove into the edge line itself. */
    val carWidthM: Double = 1.8
)

/**
 * Track mapping: record the M10Q logger's raw epochs for building a map, and export them.
 *
 * Recording belongs to the application ([TrackProApp.mappingController]), not to this screen:
 * going back, or to another app, leaves the session running. Reopening shows it as it is.
 */
@SuppressLint("MissingPermission")
@Composable
fun MappingScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestBluetoothPermission: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as TrackProApp
    val controller = app.mappingController
    val scope = rememberCoroutineScope()

    val state by controller.state.collectAsState()
    val startError by controller.startError.collectAsState()
    val progress by controller.progress.collectAsState()
    val health by controller.health.collectAsState()
    val connected by controller.connected.collectAsState()
    val linkFailure by controller.lastFailure.collectAsState()
    val overflowed by controller.overflowed.collectAsState()
    val sessions by remember { app.database.mappingDao().observeSessions() }.collectAsState(initial = emptyList())
    val mac by app.selectedBtDeviceMac.collectAsState()

    val deviceName = remember(mac) {
        mac?.let { address ->
            app.bluetoothClassicClient.getBondedDevices().find { it.address == address }?.name ?: address
        }
    }

    // A ticking clock only while recording; the screen is otherwise static.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state) {
        while (state is MappingState.Recording) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val elapsed = (state as? MappingState.Recording)?.let { (now - it.startedAt).coerceAtLeast(0) } ?: 0L

    val currentSessionId = (state as? MappingState.Recording)?.sessionId
    KeepScreenOn(enabled = state is MappingState.Recording)

    val defaultName = stringResource(
        R.string.mapping_default_name,
        remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date()) }
    )

    // -- Lidar references: plain files in the app's own folder, no storage permission needed.
    val store = remember { ReferenceStore(File(context.filesDir, "mapping_references")) }
    var references by remember { mutableStateOf<List<ReferenceInfo>>(emptyList()) }
    LaunchedEffect(Unit) { references = withContext(Dispatchers.IO) { store.list() } }
    var refToDelete by remember { mutableStateOf<ReferenceInfo?>(null) }
    val refImported = stringResource(R.string.mapping_ref_imported)
    val refErrors = mapOf(
        ImportFailure.UNSUPPORTED_FORMAT to stringResource(R.string.mapping_ref_err_unsupported),
        ImportFailure.NO_ELEVATION to stringResource(R.string.mapping_ref_err_no_elevation),
        ImportFailure.TOO_FEW_POINTS to stringResource(R.string.mapping_ref_err_few),
        ImportFailure.BAD_COORDINATES to stringResource(R.string.mapping_ref_err_coords)
    )
    val refTooBig = stringResource(R.string.mapping_ref_err_big)
    val refUnreadable = stringResource(R.string.mapping_ref_err_read)
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    var displayName = "lidar"
                    var size = -1L
                    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { displayName = c.getString(it) ?: displayName }
                            c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
                        }
                    }
                    if (size > MAX_REFERENCE_BYTES) return@runCatching refTooBig
                    val text = context.contentResolver.openInputStream(uri)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    when (val result = ReferenceImport.parse(text)) {
                        is ImportResult.Failed -> refErrors.getValue(result.reason)
                        is ImportResult.Ok -> {
                            val info = store.save(displayName.substringBeforeLast('.'), result.points)
                            references = store.list()
                            String.format(refImported, info.name, info.pointCount)
                        }
                    }
                }.getOrDefault(refUnreadable)
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    // -- Export: the system's own save dialog, so no storage permission and no FileProvider.
    var pending by remember { mutableStateOf<List<MappingSessionData>>(emptyList()) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var role by remember { mutableStateOf(PassRole.CENTER) }
    val mappingPrefs = remember { context.getSharedPreferences("mapping_prefs", android.content.Context.MODE_PRIVATE) }
    var carWidth by remember { mutableStateOf(mappingPrefs.getFloat("car_width_m", 1.8f).toDouble()) }
    val combinedName = stringResource(R.string.mapping_combined_name, selected.size)
    val saved = stringResource(R.string.mapping_exported)
    val failed = stringResource(R.string.mapping_export_failed)

    val processing = stringResource(R.string.mapping_processing)
    val mapEmpty = stringResource(R.string.mapping_map_empty)
    val mapSaved = stringResource(R.string.mapping_map_saved)
    val mapWidth = stringResource(R.string.mapping_map_width)
    val mapWidthOneSide = stringResource(R.string.mapping_map_width_one_side)
    val mapRefUsed = stringResource(R.string.mapping_map_ref_used)
    val mapRefDatum = stringResource(R.string.mapping_map_ref_datum)
    val mapRefPartial = stringResource(R.string.mapping_map_ref_partial)

    fun export(uri: android.net.Uri?, format: MappingExportFormat) {
        val sessionsToExport = pending
        pending = emptyList()
        if (uri == null || sessionsToExport.isEmpty()) return
        val isMap = format == MappingExportFormat.MAP_CSV || format == MappingExportFormat.MAP_GEOJSON
        if (isMap) Toast.makeText(context, processing, Toast.LENGTH_SHORT).show()
        scope.launch {
            // Heavy work (a session is tens of thousands of fixes) and file IO: never on the main thread.
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    val sets = sessionsToExport.map { s -> app.database.mappingDao().getFixes(s.id).map { it.toFix() } }
                    val body = if (isMap) {
                        // Several recordings go in as separate recordings: every lap and run of every
                        // day is one pass, so each day's receiver error averages out against the others.
                        val loops = sets.count { looksLikeLoop(it) }
                        // The newest imported lidar profile that actually covers where this road starts.
                        val start = sets.firstNotNullOfOrNull { fixes -> fixes.firstOrNull { ProcessingConfig().gate.judge(it) == FixVerdict.OK } }
                        val reference = start?.let { store.bestFor(it.latitude, it.longitude) }
                        val roles = sessionsToExport.map { runCatching { PassRole.valueOf(it.role) }.getOrDefault(PassRole.CENTER) }
                        val track = TrackProcessor.process(
                            sets, ProcessingConfig(closed = loops * 2 > sets.size, reference = reference?.second, vehicleWidthM = carWidth), roles
                        ) ?: return@runCatching mapEmpty
                        val name = if (sessionsToExport.size == 1) sessionsToExport[0].name else combinedName
                        val text = if (format == MappingExportFormat.MAP_CSV) ProcessedTrackExport.toCsv(track)
                        else ProcessedTrackExport.toGeoJson(name, track)
                        context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
                        val summary = String.format(
                            mapSaved, track.passCount, String.format(Locale.US, "%.2f", track.lengthM / 1000), track.weakSpans.size
                        )
                        val offset = track.referenceOffsetM
                        val lidar = when {
                            reference == null -> ""
                            offset == null -> "\n" + String.format(mapRefPartial, reference.first.name)
                            else -> "\n" + String.format(mapRefUsed, reference.first.name, String.format(Locale.US, "%+.1f", offset)) +
                                if (kotlin.math.abs(offset) > LARGE_DATUM_OFFSET_M) " " + mapRefDatum else ""
                        }
                        val width = when {
                            track.leftEdgePasses > 0 && track.rightEdgePasses > 0 ->
                                "\n" + String.format(mapWidth, track.leftEdgePasses, track.rightEdgePasses)
                            track.leftEdgePasses + track.rightEdgePasses > 0 -> "\n" + mapWidthOneSide
                            else -> ""
                        }
                        return@runCatching summary + width + lidar
                    } else {
                        val first = sessionsToExport[0]
                        if (format == MappingExportFormat.GPX) MappingExport.toGpx(first.name, sets[0]) else MappingExport.toCsv(sets[0])
                    }
                    context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
                    saved
                }.getOrDefault(failed)
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    val gpxLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) {
        export(it, MappingExportFormat.GPX)
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        export(it, MappingExportFormat.CSV)
    }
    val mapCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        export(it, MappingExportFormat.MAP_CSV)
    }
    val mapJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/geo+json")) {
        export(it, MappingExportFormat.MAP_GEOJSON)
    }
    var toDelete by remember { mutableStateOf<MappingSessionData?>(null) }

    MappingContent(
        ui = MappingUiState(
            state = state, startError = startError, deviceName = deviceName, progress = progress,
            health = health, connected = connected, linkFailure = linkFailure, overflowed = overflowed,
            elapsedMs = elapsed, sessions = sessions,
            // Only finished recordings can be combined; the one still running is not offered.
            references = references,
            role = role,
            carWidthM = carWidth,
            selectedIds = selected.intersect(sessions.filter { it.id != currentSessionId }.map { it.id }.toSet())
        ),
        onBack = onBack,
        onStart = {
            scope.launch {
                val started = controller.start(defaultName, role.name)
                if (!started && controller.startError.value == MappingStartError.NO_PERMISSION) {
                    onRequestBluetoothPermission()
                }
            }
        },
        onStop = { scope.launch { controller.stop() } },
        onOpenSettings = onOpenSettings,
        onRoleChange = { role = it },
        onCarWidthChange = { width ->
            // 0.1 m steps, within what a road car is.
            val clean = (Math.round(width.coerceIn(1.0, 3.0) * 10) / 10.0)
            carWidth = clean
            mappingPrefs.edit().putFloat("car_width_m", clean.toFloat()).apply()
        },
        onCycleRole = { session ->
            val next = PassRole.entries[(PassRole.entries.indexOf(runCatching { PassRole.valueOf(session.role) }.getOrDefault(PassRole.CENTER)) + 1) % PassRole.entries.size]
            scope.launch(Dispatchers.IO) { app.database.mappingDao().updateRole(session.id, next.name) }
        },
        onImportReference = { importer.launch(arrayOf("*/*")) },
        onDeleteReference = { refToDelete = it },
        onToggleSelect = { id -> selected = if (id in selected) selected - id else selected + id },
        onClearSelection = { selected = emptySet() },
        onExportSelected = { format ->
            val chosen = sessions.filter { it.id in selected && it.id != currentSessionId }
            if (chosen.isNotEmpty()) {
                pending = chosen
                when (format) {
                    MappingExportFormat.MAP_CSV -> mapCsvLauncher.launch("mapping-combined-map.csv")
                    MappingExportFormat.MAP_GEOJSON -> mapJsonLauncher.launch("mapping-combined-map.geojson")
                    else -> {}
                }
            }
        },
        onExport = { session, format ->
            pending = listOf(session)
            val file = session.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            when (format) {
                MappingExportFormat.GPX -> gpxLauncher.launch("$file.gpx")
                MappingExportFormat.CSV -> csvLauncher.launch("$file.csv")
                MappingExportFormat.MAP_CSV -> mapCsvLauncher.launch("$file-map.csv")
                MappingExportFormat.MAP_GEOJSON -> mapJsonLauncher.launch("$file-map.geojson")
            }
        },
        onDelete = { toDelete = it }
    )

    refToDelete?.let { ref ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.mapping_ref_delete_title),
            message = stringResource(R.string.mapping_ref_delete_message, ref.name, ref.pointCount),
            onConfirm = {
                refToDelete = null
                scope.launch { references = withContext(Dispatchers.IO) { store.delete(ref.name); store.list() } }
            },
            onDismiss = { refToDelete = null }
        )
    }

    toDelete?.let { session ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.mapping_delete_title),
            message = stringResource(R.string.mapping_delete_message, session.name, session.fixCount.toString()),
            onConfirm = {
                toDelete = null
                scope.launch { withContext(Dispatchers.IO) { app.database.mappingDao().deleteSession(session.id) } }
            },
            onDismiss = { toDelete = null }
        )
    }
}

@Composable
fun MappingContent(
    ui: MappingUiState,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenSettings: () -> Unit,
    onExport: (MappingSessionData, MappingExportFormat) -> Unit,
    onDelete: (MappingSessionData) -> Unit,
    onToggleSelect: (Long) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onExportSelected: (MappingExportFormat) -> Unit = {},
    onImportReference: () -> Unit = {},
    onDeleteReference: (ReferenceInfo) -> Unit = {},
    onRoleChange: (PassRole) -> Unit = {},
    onCycleRole: (MappingSessionData) -> Unit = {},
    onCarWidthChange: (Double) -> Unit = {}
) {
    val recording = ui.state is MappingState.Recording || ui.state is MappingState.Stopping
    val currentId = (ui.state as? MappingState.Recording)?.sessionId

    ScreenScaffold(
        title = stringResource(R.string.mapping_title),
        onBack = onBack,
        accent = when {
            !recording -> TrackProTheme.colors.accent
            ui.connected -> TrackProTheme.colors.deltaGood
            else -> TrackProTheme.colors.danger
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = Spacing.gutter)
        ) {
            Spacer(Modifier.height(Spacing.md))
            if (recording) RecordingPanel(ui, onStop) else IdlePanel(ui, onStart, onOpenSettings, onRoleChange, onCarWidthChange)

            Text(
                stringResource(R.string.mapping_recordings),
                style = TrackProType.titleMedium,
                color = TrackProTheme.colors.marking,
                modifier = Modifier.padding(top = Spacing.xl, bottom = Spacing.sm)
            )
            if (ui.sessions.isEmpty()) {
                Text(
                    stringResource(R.string.mapping_recordings_empty),
                    style = TrackProType.body,
                    color = TrackProTheme.colors.markingDim
                )
            } else {
                Text(
                    stringResource(R.string.mapping_export_hint),
                    style = TrackProType.label,
                    color = TrackProTheme.colors.markingDim
                )
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    stringResource(R.string.mapping_select_hint),
                    style = TrackProType.label,
                    color = TrackProTheme.colors.markingDim
                )
                Spacer(Modifier.height(Spacing.sm))
                if (ui.selectedIds.size >= 2) {
                    CombineBar(ui.selectedIds.size, onExportSelected, onClearSelection)
                    Spacer(Modifier.height(Spacing.md))
                }
                ui.sessions.forEach { session ->
                    SessionRow(
                        session, busy = session.id == currentId,
                        selected = session.id in ui.selectedIds,
                        onToggleSelect = { onToggleSelect(session.id) },
                        onCycleRole = { onCycleRole(session) },
                        onExport = onExport, onDelete = onDelete
                    )
                    Spacer(Modifier.height(Spacing.md))
                }
            }
            ReferenceSection(ui.references, onImportReference, onDeleteReference)
            Spacer(Modifier.height(Spacing.xl))
        }
    }
}

@Composable
private fun IdlePanel(
    ui: MappingUiState,
    onStart: () -> Unit,
    onOpenSettings: () -> Unit,
    onRoleChange: (PassRole) -> Unit,
    onCarWidthChange: (Double) -> Unit
) {
    PaddockCard {
        Text(
            stringResource(R.string.mapping_intro),
            style = TrackProType.body,
            color = TrackProTheme.colors.markingDim
        )
        Spacer(Modifier.height(Spacing.md))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.mapping_device), style = TrackProType.body, color = TrackProTheme.colors.markingDim)
            Text(
                ui.deviceName ?: stringResource(R.string.mapping_device_none),
                style = TrackProType.titleMedium,
                color = if (ui.deviceName != null) TrackProTheme.colors.marking else TrackProTheme.colors.deltaBad,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (ui.deviceName == null) {
            Spacer(Modifier.height(Spacing.md))
            DashAction(
                label = stringResource(R.string.mapping_choose_device),
                onClick = onOpenSettings,
                compact = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    Spacer(Modifier.height(Spacing.md))
    Text(stringResource(R.string.mapping_role_title), style = TrackProType.label, color = TrackProTheme.colors.markingDim)
    Spacer(Modifier.height(Spacing.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        PassRole.entries.forEach { r ->
            ToggleChip(
                text = roleLabel(r),
                selected = ui.role == r,
                onClick = { onRoleChange(r) },
                modifier = Modifier.weight(1f)
            )
        }
    }
    Spacer(Modifier.height(Spacing.xs))
    Text(stringResource(R.string.mapping_role_hint), style = TrackProType.label, color = TrackProTheme.colors.markingDim)

    // The car's width turns the path the antenna drove at an edge into the edge line (half a car width out).
    Spacer(Modifier.height(Spacing.md))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.mapping_car_width),
            style = TrackProType.body,
            color = TrackProTheme.colors.markingDim,
            modifier = Modifier.weight(1f)
        )
        DashAction(label = "\u2212", onClick = { onCarWidthChange(ui.carWidthM - 0.1) }, compact = true, modifier = Modifier.width(64.dp))
        Text(
            stringResource(R.string.mapping_car_width_value, String.format(Locale.US, "%.1f", ui.carWidthM)),
            style = TrackProType.titleMedium,
            color = TrackProTheme.colors.marking,
            modifier = Modifier.width(72.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        DashAction(label = "+", onClick = { onCarWidthChange(ui.carWidthM + 0.1) }, compact = true, modifier = Modifier.width(64.dp))
    }

    ui.startError?.let { error ->
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = when (error) {
                MappingStartError.NO_DEVICE -> stringResource(R.string.mapping_err_no_device)
                MappingStartError.NO_PERMISSION -> stringResource(R.string.mapping_err_no_permission)
                MappingStartError.DATABASE -> stringResource(R.string.mapping_err_database)
            },
            style = TrackProType.titleMedium,
            color = TrackProTheme.colors.danger
        )
    }

    Spacer(Modifier.height(Spacing.lg))
    DashAction(
        label = stringResource(R.string.mapping_start),
        detail = stringResource(R.string.mapping_start_detail),
        onClick = onStart,
        enabled = ui.state == MappingState.Idle,
        primary = true,
        icon = Icons.Default.PlayArrow,
        haptic = Haptic.Confirm
    )
}

@Composable
private fun RecordingPanel(ui: MappingUiState, onStop: () -> Unit) {
    val p = ui.progress
    val h = ui.health
    val total = p.accepted + p.rejected
    val goodShare = if (total == 0L) 0f else p.accepted.toFloat() / total
    val last = p.lastFix
    val stopping = ui.state is MappingState.Stopping

    PaddockCard {
        Readout(
            value = p.stored.toString(),
            caption = stringResource(R.string.mapping_fixes_stored),
            valueSize = 56.sp,
            valueColor = if (ui.connected) TrackProTheme.colors.marking else TrackProTheme.colors.markingDim
        )
        Spacer(Modifier.height(Spacing.md))
        SegmentBar(
            signedFraction = goodShare,
            activeColor = if (goodShare >= 0.9f) TrackProTheme.colors.deltaGood else TrackProTheme.colors.deltaBad,
            bidirectional = false,
            height = 14.dp
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            stringResource(R.string.mapping_good_share, String.format(Locale.US, "%.0f", goodShare * 100)),
            style = TrackProType.label,
            color = TrackProTheme.colors.markingDim
        )
    }

    Spacer(Modifier.height(Spacing.md))
    PaddockCard(padding = Spacing.xs) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Instrument(
                label = stringResource(R.string.mapping_link),
                value = if (ui.connected) stringResource(R.string.hud_live) else stringResource(R.string.rig_offline),
                valueColor = if (ui.connected) TrackProTheme.colors.deltaGood else TrackProTheme.colors.danger,
                valueSize = 16.sp,
                modifier = Modifier.weight(1f)
            )
            Bezel(vertical = true)
            Instrument(
                label = stringResource(R.string.mapping_elapsed),
                value = formatElapsed(ui.elapsedMs),
                valueSize = 16.sp,
                modifier = Modifier.weight(1f)
            )
            Bezel(vertical = true)
            Instrument(
                label = stringResource(R.string.mapping_loss),
                value = String.format(Locale.US, "%.1f%%", h.lossRatio * 100),
                valueColor = if (h.lossRatio > 0.05) TrackProTheme.colors.deltaBad else null,
                valueSize = 16.sp,
                modifier = Modifier.weight(1f)
            )
        }
        Bezel()
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Instrument(
                label = stringResource(R.string.mapping_hacc),
                value = last?.let { String.format(Locale.US, "%.2f m", it.hAccM) } ?: "—",
                valueSize = 16.sp,
                modifier = Modifier.weight(1f)
            )
            Bezel(vertical = true)
            Instrument(
                label = stringResource(R.string.mapping_vacc),
                value = last?.let { String.format(Locale.US, "%.2f m", it.vAccM) } ?: "—",
                valueSize = 16.sp,
                modifier = Modifier.weight(1f)
            )
            Bezel(vertical = true)
            Instrument(
                label = stringResource(R.string.mapping_pdop),
                value = last?.let { String.format(Locale.US, "%.2f", it.pDop) } ?: "—",
                valueSize = 16.sp,
                modifier = Modifier.weight(1f)
            )
        }
    }

    // Faults are drawn at least as bright as health, never dimmer.
    val warnings = buildList<String> {
        if (h.wrongProtocol) add(stringResource(R.string.mapping_warn_protocol))
        if (!ui.connected) {
            val reason = MessageText.localize(ui.linkFailure)
            add(if (reason.isNullOrBlank()) stringResource(R.string.mapping_warn_link) else stringResource(R.string.mapping_warn_link_reason, reason))
        } else if (last != null && (!last.gnssFixOk || last.fixType < 3)) {
            add(stringResource(R.string.mapping_warn_nofix))
        }
        p.writeError?.let { add(stringResource(R.string.mapping_warn_storage, it)) }
        if (p.droppedByStorage > 0) add(stringResource(R.string.mapping_warn_dropped, p.droppedByStorage.toString()))
        if (ui.overflowed > 0) add(stringResource(R.string.mapping_warn_overflow, ui.overflowed.toString()))
    }
    warnings.forEach {
        Spacer(Modifier.height(Spacing.md))
        Text(it, style = TrackProType.titleMedium, color = TrackProTheme.colors.danger)
    }

    Spacer(Modifier.height(Spacing.lg))
    DashAction(
        label = stringResource(R.string.mapping_stop),
        onClick = onStop,
        enabled = !stopping,
        primary = true,
        accent = TrackProTheme.colors.danger,
        icon = Icons.Default.Stop,
        haptic = Haptic.Confirm
    )
}

@Composable
private fun SessionRow(
    session: MappingSessionData,
    busy: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onCycleRole: () -> Unit,
    onExport: (MappingSessionData, MappingExportFormat) -> Unit,
    onDelete: (MappingSessionData) -> Unit
) {
    val lossShare = if (session.fixCount + session.missingEpochs == 0L) 0.0
    else session.missingEpochs.toDouble() / (session.fixCount + session.missingEpochs)
    val closed = session.endTime != null || busy
    PaddockCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    session.name,
                    style = TrackProType.titleMedium,
                    color = TrackProTheme.colors.marking,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    stringResource(
                        R.string.mapping_row_detail,
                        session.fixCount.toString(),
                        String.format(Locale.US, "%.1f%%", lossShare * 100)
                    ) + if (session.endTime == null && !busy) " \u00b7 " + stringResource(R.string.mapping_unclosed) else "",
                    style = TrackProType.label,
                    color = if (closed) TrackProTheme.colors.markingDim else TrackProTheme.colors.deltaBad
                )
                // Tap to change what this recording is for (a recording often turns out to be the other kind).
                val sessionRole = runCatching { PassRole.valueOf(session.role) }.getOrDefault(PassRole.CENTER)
                Text(
                    text = roleLabel(sessionRole).uppercase(),
                    style = TrackProType.label,
                    color = if (sessionRole == PassRole.CENTER) TrackProTheme.colors.markingDim else TrackProTheme.colors.accent,
                    modifier = Modifier
                        .pressable(onClick = { if (!busy) onCycleRole() }, scale = 0.94f)
                        .heightIn(min = 40.dp)
                        .wrapContentHeight(Alignment.CenterVertically)
                )
            }
            // A full-size target; the recording that is still running cannot be combined.
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .pressable(onClick = { if (!busy) onToggleSelect() }, scale = 0.9f),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (selected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                    contentDescription = stringResource(R.string.mapping_select),
                    tint = when {
                        busy -> TrackProTheme.colors.bezel
                        selected -> TrackProTheme.colors.accent
                        else -> TrackProTheme.colors.markingDim
                    }
                )
            }
        }
        Spacer(Modifier.height(Spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            DashAction(
                label = stringResource(R.string.mapping_export_gpx),
                onClick = { onExport(session, MappingExportFormat.GPX) },
                enabled = !busy,
                compact = true,
                modifier = Modifier.weight(1f)
            )
            DashAction(
                label = stringResource(R.string.mapping_export_csv),
                onClick = { onExport(session, MappingExportFormat.CSV) },
                enabled = !busy,
                compact = true,
                modifier = Modifier.weight(1f)
            )
            DashAction(
                label = stringResource(R.string.common_delete),
                onClick = { onDelete(session) },
                enabled = !busy,
                compact = true,
                accent = TrackProTheme.colors.danger,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(Spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            DashAction(
                label = stringResource(R.string.mapping_export_map_csv),
                onClick = { onExport(session, MappingExportFormat.MAP_CSV) },
                enabled = !busy,
                compact = true,
                primary = false,
                modifier = Modifier.weight(1f)
            )
            DashAction(
                label = stringResource(R.string.mapping_export_map_geojson),
                onClick = { onExport(session, MappingExportFormat.MAP_GEOJSON) },
                enabled = !busy,
                compact = true,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ReferenceSection(
    references: List<ReferenceInfo>,
    onImport: () -> Unit,
    onDelete: (ReferenceInfo) -> Unit
) {
    Text(
        stringResource(R.string.mapping_ref_title),
        style = TrackProType.titleMedium,
        color = TrackProTheme.colors.marking,
        modifier = Modifier.padding(top = Spacing.xl, bottom = Spacing.sm)
    )
    Text(
        stringResource(R.string.mapping_ref_hint),
        style = TrackProType.label,
        color = TrackProTheme.colors.markingDim
    )
    Spacer(Modifier.height(Spacing.sm))
    if (references.isEmpty()) {
        Text(
            stringResource(R.string.mapping_ref_empty),
            style = TrackProType.body,
            color = TrackProTheme.colors.markingDim
        )
        Spacer(Modifier.height(Spacing.md))
    }
    references.forEach { ref ->
        PaddockCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        ref.name,
                        style = TrackProType.titleMedium,
                        color = TrackProTheme.colors.marking,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        stringResource(
                            R.string.mapping_ref_detail,
                            ref.pointCount,
                            String.format(Locale.US, "%.1f", ref.lengthM / 1000),
                            String.format(Locale.US, "%.0f", ref.minElevationM),
                            String.format(Locale.US, "%.0f", ref.maxElevationM)
                        ),
                        style = TrackProType.label,
                        color = TrackProTheme.colors.markingDim
                    )
                }
                DashAction(
                    label = stringResource(R.string.common_delete),
                    onClick = { onDelete(ref) },
                    compact = true,
                    accent = TrackProTheme.colors.danger,
                    modifier = Modifier.width(112.dp)
                )
            }
        }
        Spacer(Modifier.height(Spacing.md))
    }
    DashAction(
        label = stringResource(R.string.mapping_ref_import),
        onClick = onImport,
        compact = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun roleLabel(role: PassRole): String = when (role) {
    PassRole.CENTER -> stringResource(R.string.mapping_role_center)
    PassRole.LEFT_EDGE -> stringResource(R.string.mapping_role_left)
    PassRole.RIGHT_EDGE -> stringResource(R.string.mapping_role_right)
}

@Composable
private fun CombineBar(count: Int, onExport: (MappingExportFormat) -> Unit, onClear: () -> Unit) {
    PaddockCard {
        Text(
            stringResource(R.string.mapping_selected_count, count),
            style = TrackProType.titleMedium,
            color = TrackProTheme.colors.marking
        )
        Spacer(Modifier.height(Spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            DashAction(
                label = stringResource(R.string.mapping_export_map_csv),
                onClick = { onExport(MappingExportFormat.MAP_CSV) },
                compact = true,
                primary = true,
                modifier = Modifier.weight(1f)
            )
            DashAction(
                label = stringResource(R.string.mapping_export_map_geojson),
                onClick = { onExport(MappingExportFormat.MAP_GEOJSON) },
                compact = true,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(Spacing.md))
        DashAction(
            label = stringResource(R.string.mapping_selection_clear),
            onClick = onClear,
            compact = true,
            accent = TrackProTheme.colors.markingDim,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** A file bigger than this is not a profile along a road; reading it whole would also strain the phone. */
private const val MAX_REFERENCE_BYTES = 40_000_000L

/** Lidar and receiver heights this far apart are two height datums, not a bias. */
private const val LARGE_DATUM_OFFSET_M = 5.0

private fun formatElapsed(ms: Long): String {
    val total = ms / 1000
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
