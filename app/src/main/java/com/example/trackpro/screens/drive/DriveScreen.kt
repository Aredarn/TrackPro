package com.example.trackpro.screens.drive

import com.example.trackpro.theme.readableOn
import com.example.trackpro.theme.KeyFigureStyle
import com.example.trackpro.components.penRing
import com.example.trackpro.components.FitText
import com.example.trackpro.components.Bezel
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.border
import androidx.compose.runtime.CompositionLocalProvider
import com.example.trackpro.components.LocalOnChrome
import com.example.trackpro.components.StatusPill
import com.example.trackpro.components.pluralResource
import com.example.trackpro.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.trackpro.TrackProApp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.sp
import com.example.trackpro.components.CountBadge
import com.example.trackpro.components.InfoButton
import com.example.trackpro.components.InfoHintBox
import com.example.trackpro.components.KeyFigure
import com.example.trackpro.components.Trend
import com.example.trackpro.components.TrendMark
import com.example.trackpro.components.secondarySurface
import com.example.trackpro.components.worldCaps
import com.example.trackpro.extrasForUI.ProvideShellColors
import com.example.trackpro.theme.BarTreatment
import com.example.trackpro.theme.atSize
import com.example.trackpro.components.IconCircle
import com.example.trackpro.components.PaddockCard
import com.example.trackpro.components.PhotoFrame
import com.example.trackpro.components.paddockCard
import com.example.trackpro.components.pressable
import com.example.trackpro.dao.VehicleUsage
import com.example.trackpro.dataClasses.VehicleInformationData
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.managerClasses.utilities.timed
import com.example.trackpro.managerClasses.utilities.toLapTimeString
import com.example.trackpro.online.AccountState
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.accentGlow
import com.example.trackpro.theme.marking
import com.example.trackpro.theme.markingDim
import com.example.trackpro.theme.panel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.Calendar

/** What the last session did, resolved off the main thread. */
private data class LastSession(
    val trackName: String?,
    val bestLapMs: Long?,
    val laps: Int,
    /** Against your previous session on the same track; negative is faster. */
    val deltaToPreviousMs: Long?,
    /** Every timed lap of the session, in lap order. */
    val lapTimes: List<Long> = emptyList(),
)

/**
 * The Drive tab: the app's home.
 *
 * Read parked, before a session: who you are, whether the rig is talking, which car you are
 * in, and the two ways to start. The last session sits below as the thing you are trying to
 * beat. Track is the one orange element - it is what most visits are for.
 */
@Composable
fun DriveScreen(
    onStartTrack: () -> Unit,
    onStartDrag: () -> Unit,
    onOpenLiveMap: () -> Unit,
    onOpenRig: () -> Unit,
    onOpenHistory: (section: String) -> Unit,
    onOpenCar: (Long) -> Unit,
    onAddCar: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as TrackProApp

    val isConnected by app.gpsManager.connectionStatus.collectAsState(initial = false)
    val vehicles by app.database.vehicleInformationDAO().getAllVehicles().collectAsState(initial = emptyList())
    val usage by remember { app.database.vehicleInformationDAO().observeUsage() }.collectAsState(initial = emptyList())
    val sessions by app.database.sessionDataDao().getAllSessions().collectAsState(initial = emptyList())
    val account by app.online.auth.state.collectAsState()

    var last by remember { mutableStateOf<LastSession?>(null) }
    // Until the first read lands the card holds its place quietly; "no laps yet" is a claim that
    // must not flash up on every cold start.
    var lastLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(sessions) {
        // The card shows a best lap, so it follows the latest track session that timed one: a
        // drag run after it, or a session started and left without a lap, used to blank it.
        val counted = sessions.filter { !it.voided }
        last = withContext(Dispatchers.IO) {
            val dao = app.database.lapTimeDataDAO()
            val trackSessions = counted
                .filter { it.trackId != null && it.trackId != -1L }
                .sortedByDescending { it.startTime }
            var recent: com.example.trackpro.dataClasses.SessionData? = null
            var laps = emptyList<com.example.trackpro.managerClasses.utilities.TimedLap>()
            for (candidate in trackSessions) {
                val timed = dao.getLapsForSession(candidate.id).timed()
                if (timed.isNotEmpty()) { recent = candidate; laps = timed; break }
            }
            val found = recent ?: return@withContext null
            val best = laps.minOfOrNull { it.millis }
            val previousBest = trackSessions
                .filter { it.trackId == found.trackId && it.startTime < found.startTime }
                .firstNotNullOfOrNull { p -> dao.getLapsForSession(p.id).timed().minOfOrNull { it.millis } }
            LastSession(
                trackName = found.trackId?.takeIf { it != -1L }?.let { id ->
                    runCatching { app.database.trackMainDao().getTrack(id).first().trackName }.getOrNull()
                },
                bestLapMs = best,
                laps = laps.size,
                deltaToPreviousMs = if (best != null && previousBest != null) best - previousBest else null,
                lapTimes = laps.map { it.millis },
            )
        }
        lastLoaded = true
    }

    // The car you drive most, not whichever row happens to be first in the table.
    val mainId = usage.maxWithOrNull(compareBy<VehicleUsage>({ it.sessions }, { it.lastUsed ?: 0L }))?.vehicleId
    val vehicle = vehicles.firstOrNull { it.vehicleId == mainId } ?: vehicles.firstOrNull()
    val name = (account as? AccountState.SignedIn)?.displayName ?: stringResource(R.string.drive_driver)

    // The start buttons grow with the screen, so a tall phone gets bigger targets instead of an
    // empty band under the counts; a short one keeps them at a comfortable minimum.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(TrackProTheme.colors.panel)
            .statusBarsPadding()
    ) {
    val tileHeight = (maxHeight * 0.22f).coerceIn(124.dp, 200.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        DriveHeader(
            isConnected = isConnected,
            onOpenRig = onOpenRig,
            vehicle = vehicle,
            photo = { app.online.photos.file(it) },
            onOpenCar = onOpenCar,
            onAddCar = onAddCar,
        )

        Column(Modifier.padding(horizontal = Spacing.gutter)) {
            Spacer(Modifier.height(Spacing.lg))
            LastSessionCard(last = last, loaded = lastLoaded, onOpen = { onOpenHistory("track") })

            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                ModeTile(
                    title = stringResource(R.string.mode_track),
                    icon = Icons.Default.Flag,
                    primary = true,
                    onClick = onStartTrack,
                    modifier = Modifier.weight(1f).height(tileHeight)
                )
                ModeTile(
                    title = stringResource(R.string.mode_drag),
                    icon = Icons.Default.Bolt,
                    primary = false,
                    onClick = onStartDrag,
                    modifier = Modifier.weight(1f).height(tileHeight)
                )
            }
            Spacer(Modifier.height(Spacing.md))
            ModeTile(
                title = stringResource(R.string.mode_live_map),
                icon = Icons.Default.Map,
                primary = false,
                onClick = onOpenLiveMap,
                modifier = Modifier.fillMaxWidth().height(112.dp)
            )

            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                CountCard(
                    label = stringResource(R.string.drive_track_sessions),
                    value = sessions.count { it.trackId != null && it.trackId != -1L && !it.voided },
                    onClick = { onOpenHistory("track") },
                    modifier = Modifier.weight(1f)
                )
                CountCard(
                    label = stringResource(R.string.drive_drag_runs),
                    value = sessions.count { (it.trackId == null || it.trackId == -1L) && !it.voided },
                    onClick = { onOpenHistory("drag") },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(Spacing.xl))
        }
    }
    }
}

/**
 * The top of the home screen in the world's chrome: painted in the chrome colour where the world
 * paints its bars, closed by an ink rule on the timing sheet, plain in the usual world. It carries
 * the screen's name, the rig's state, and the car every session will be timed against.
 */
@Composable
private fun DriveHeader(
    isConnected: Boolean,
    onOpenRig: () -> Unit,
    vehicle: VehicleInformationData?,
    photo: (String?) -> java.io.File?,
    onOpenCar: (Long) -> Unit,
    onAddCar: () -> Unit,
) {
    val colors = TrackProTheme.colors
    val style = TrackProTheme.style
    val painted = style.topBar == BarTreatment.PAINTED
    val content: @Composable () -> Unit = {
        Column(Modifier.padding(start = Spacing.gutter, end = Spacing.gutter, bottom = Spacing.lg)) {
            Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.tab_drive),
                    style = TrackProType.titleLarge.atSize(26.sp),
                    color = TrackProTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    text = if (isConnected) stringResource(R.string.drive_rig_linked) else stringResource(R.string.drive_no_signal),
                    healthy = isConnected,
                    modifier = Modifier
                        .pressable(onClick = onOpenRig, scale = 0.95f)
                        .heightIn(min = 40.dp)
                )
            }
            CarStrip(vehicle = vehicle, photo = photo, onOpenCar = onOpenCar, onAddCar = onAddCar)
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (painted) colors.shell else colors.bgDeep)
            .then(
                if (style.topBar == BarTreatment.RULED) Modifier.drawBehind {
                    drawRect(colors.textPrimary, topLeft = Offset(0f, size.height - 3.dp.toPx()), size = Size(size.width, 3.dp.toPx()))
                } else Modifier
            )
    ) {
        if (painted) ProvideShellColors { CompositionLocalProvider(LocalOnChrome provides true, content = content) } else content()
    }
}

@Composable
private fun CarStrip(
    vehicle: VehicleInformationData?,
    photo: (String?) -> java.io.File?,
    onOpenCar: (Long) -> Unit,
    onAddCar: () -> Unit,
) {
    val colors = TrackProTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressable(onClick = { if (vehicle != null) onOpenCar(vehicle.vehicleId) else onAddCar() }, scale = 0.98f)
            .clip(TrackProShapes.control)
            .background(colors.bgElevated)
            .padding(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (vehicle != null) {
            PhotoFrame(
                file = photo(vehicle.photoFile),
                contentDescription = "${vehicle.manufacturer} ${vehicle.model}",
                modifier = Modifier.size(width = 64.dp, height = 48.dp)
            )
        } else {
            IconCircle(Icons.Default.Add, size = 48.dp)
        }
        Spacer(Modifier.width(Spacing.md))
        Text(
            text = vehicle?.let { "${it.manufacturer} ${it.model}" } ?: stringResource(R.string.drive_add_car),
            style = TrackProType.titleMedium,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textMuted
        )
    }
}

/** A way to start: the primary is filled with the world's action colour, the other is its secondary surface. */
@Composable
private fun ModeTile(
    title: String,
    icon: ImageVector,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = TrackProTheme.colors
    val ink = if (primary) colors.onAccent else colors.textPrimary
    Column(
        modifier = modifier
            .pressable(onClick = onClick, scale = 0.96f)
            .then(
                if (primary) Modifier.clip(TrackProShapes.card).background(colors.accent)
                else Modifier.secondarySurface(TrackProShapes.card, elevation = 10.dp)
            )
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        if (primary) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(colors.onAccent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(22.dp))
            }
        } else {
            IconCircle(icon = icon, size = 40.dp)
        }
        // Shrinks rather than truncates: "GYORSULÁS" in the racing face is wider than a half-width tile.
        FitText(worldCaps(title), style = TrackProType.titleLarge, color = ink, minSize = 14.sp)
    }
}

@Composable
private fun LastSessionCard(last: LastSession?, loaded: Boolean, onOpen: () -> Unit) {
    PaddockCard(onClick = onOpen) {
        if (!loaded) {
            Spacer(Modifier.fillMaxWidth().height(96.dp))
        } else if (last?.bestLapMs == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconCircle(Icons.Default.EmojiEvents, size = 44.dp)
                Spacer(Modifier.width(Spacing.lg))
                Text(stringResource(R.string.drive_no_laps), style = TrackProType.titleMedium, color = TrackProTheme.colors.marking)
            }
        } else {
            KeyFigure(
                value = last.bestLapMs.toLapTimeString(),
                caption = stringResource(R.string.drive_best_lap_at, last.trackName ?: stringResource(R.string.drive_last_session_fallback)),
                valueSize = 38.sp,
                trailing = { CountBadge(count = "${last.laps}", caption = stringResource(R.string.drive_laps_short)) }
            )
            last.deltaToPreviousMs?.let { delta ->
                var open by rememberSaveable { mutableStateOf(false) }
                val better = delta < 0
                val tone: Color = if (better) TrackProTheme.colors.deltaGood else TrackProTheme.colors.deltaBad
                Spacer(Modifier.height(Spacing.xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrendMark(if (better) Trend.Falling else Trend.Rising, tone)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.drive_delta_short, String.format(java.util.Locale.US, "%+.2f", delta / 1000.0)),
                        style = TrackProType.titleMedium,
                        color = tone
                    )
                    InfoButton(expanded = open, onToggle = { open = !open })
                }
                InfoHintBox(visible = open, text = stringResource(R.string.drive_delta_hint))
            }
            if (last.lapTimes.size > 1) {
                Spacer(Modifier.height(Spacing.md))
                Bezel()
                Spacer(Modifier.height(Spacing.sm))
                LapStrip(last.lapTimes)
            }
        }
    }
}

/**
 * The session's laps as one bar each: the bar is how far the lap was off the session's best, so
 * the best lap is the empty one and carries the world's own mark instead (plate, pen ring, box).
 * Long sessions show their last eight laps, always including the best.
 */
@Composable
private fun LapStrip(lapTimes: List<Long>) {
    val colors = TrackProTheme.colors
    val best = lapTimes.min()
    val bestIndex = lapTimes.indexOf(best)
    val shown = lapTimes.indices.toList().takeLast(8).let { tail ->
        if (bestIndex in tail) tail else (listOf(bestIndex) + tail.drop(1)).sorted()
    }
    val worst = shown.maxOf { lapTimes[it] }
    val span = (worst - best).coerceAtLeast(1L)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shown.forEach { i ->
            val t = lapTimes[i]
            val isBest = i == bestIndex
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 30.dp)) {
                Text(
                    "${i + 1}",
                    style = TrackProType.label.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textMuted,
                    modifier = Modifier.width(24.dp)
                )
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(TrackProShapes.pill)
                        .background(colors.bgElevated)
                ) {
                    if (!isBest) {
                        Box(
                            Modifier
                                .width(maxWidth * ((t - best).toFloat() / span).coerceIn(0.06f, 1f))
                                .fillMaxHeight()
                                .clip(TrackProShapes.pill)
                                .background(colors.deltaBad)
                        )
                    } else {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(colors.deltaGood))
                    }
                }
                Spacer(Modifier.width(Spacing.md))
                LapTime(t.toLapTimeString(), isBest, Modifier.width(96.dp))
            }
        }
    }
}

/** A lap time in the list; the best one wears the world's signature mark. */
@Composable
private fun LapTime(text: String, isBest: Boolean, modifier: Modifier = Modifier) {
    val colors = TrackProTheme.colors
    val style = TrackProType.statValue.atSize(16.sp)
    if (!isBest) {
        Box(modifier, contentAlignment = Alignment.CenterEnd) {
            FitText(text, style = style, color = colors.textPrimary)
        }
        return
    }
    Box(modifier, contentAlignment = Alignment.CenterEnd) {
        when (TrackProTheme.style.keyFigure) {
            KeyFigureStyle.PLATE -> Box(
                Modifier
                    .then(
                        if (com.example.trackpro.theme.contrastRatio(colors.plate, colors.bgCard) < 1.6f)
                            Modifier.border(1.5.dp, colors.textPrimary, RoundedCornerShape(5.dp))
                        else Modifier
                    )
                    .clip(RoundedCornerShape(5.dp))
                    .background(colors.plate)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) { FitText(text, style = style, color = colors.onPlate) }
            KeyFigureStyle.RING -> FitText(
                text, style = style, color = colors.textPrimary,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp).penRing(colors.signature, 1.5.dp)
            )
            KeyFigureStyle.PEAK_BOX -> Box(
                Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.plate)
                    .border(1.5.dp, colors.plateEdge, RoundedCornerShape(2.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) { FitText(text, style = style, color = colors.onPlate) }
            KeyFigureStyle.CALLOUT -> FitText(text, style = style.copy(fontWeight = FontWeight.ExtraBold), color = colors.textPrimary,
                modifier = Modifier.border(2.dp, colors.textPrimary).padding(horizontal = 6.dp, vertical = 2.dp))
            KeyFigureStyle.PLAIN -> Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.bgElevated)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) { FitText(text, style = style.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary) }
        }
    }
}

@Composable
private fun CountCard(label: String, value: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    PaddockCard(onClick = onClick, modifier = modifier, padding = Spacing.lg) {
        Text("$value", style = TrackProType.statValue.atSize(28.sp), color = TrackProTheme.colors.marking)
        Text(worldCaps(label), style = TrackProType.label, color = TrackProTheme.colors.markingDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
