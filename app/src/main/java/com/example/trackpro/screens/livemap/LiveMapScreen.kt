package com.example.trackpro.screens.livemap

import android.content.pm.ActivityInfo
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.trackpro.R
import com.example.trackpro.TrackProApp
import com.example.trackpro.components.FitText
import com.example.trackpro.components.KeepScreenOn
import com.example.trackpro.components.StatCell
import com.example.trackpro.components.StatCellSize
import com.example.trackpro.components.pressable
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.managerClasses.calculationClasses.LiveTripState
import com.example.trackpro.managerClasses.utilities.UnitFormatter
import com.example.trackpro.managerClasses.utilities.findActivity
import com.example.trackpro.models.GpsProviderType
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.atSize
import com.example.trackpro.viewModels.LiveMapViewModel
import com.example.trackpro.viewModels.LiveMapViewModelFactory
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val NONE = "–"

/**
 * Prototype: a heading-up street map with a small dashboard beside it, for driving on any road.
 * Needs no track or car and records nothing.
 */
@Composable
fun LiveMapScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as TrackProApp
    val vm: LiveMapViewModel = viewModel(factory = LiveMapViewModelFactory(context))

    val state by vm.state.collectAsState()
    val live by vm.live.collectAsState()
    val trail by vm.trail.collectAsState()
    val metric by app.useMetricUnits.collectAsState()
    val skin by app.mapSkin.collectAsState()
    val source by app.gpsSource.collectAsState()
    val fix by app.gpsManager.activeGpsFlow.collectAsState(initial = null)
    val phoneAccuracy by app.phoneGpsProvider.accuracyM.collectAsState()

    KeepScreenOn()
    DashboardWindow()

    val quality = when (source) {
        GpsProviderType.PHONE_GPS -> phoneAccuracy?.let {
            "±" + if (metric) "${it.roundToInt()} m" else "${(it * 3.28084f).roundToInt()} ft"
        }
        // The receiver sends how many satellites it is using in this field.
        else -> fix?.fixQuality?.let { stringResource(R.string.live_map_satellites, it) }
    }

    Row(
        Modifier
            .fillMaxSize()
            .background(TrackProTheme.colors.bgDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Box(Modifier.weight(1.35f).fillMaxHeight()) {
            FollowMap(state = state, trail = trail, skin = skin, modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .padding(Spacing.sm)
                    .size(56.dp)
                    .pressable(onClick = onBack, scale = 0.94f)
                    .clip(TrackProShapes.control)
                    .background(TrackProTheme.colors.bgCard.copy(alpha = 0.9f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.live_map_close),
                    tint = TrackProTheme.colors.textPrimary
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(Spacing.sm)
                    .height(56.dp)
                    .pressable(onClick = { app.setMapSkin(skin.next()) }, scale = 0.94f)
                    .clip(TrackProShapes.control)
                    .background(TrackProTheme.colors.bgCard.copy(alpha = 0.9f))
                    .padding(horizontal = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Palette,
                    contentDescription = stringResource(R.string.map_skin_change),
                    tint = TrackProTheme.colors.textPrimary
                )
                Text(stringResource(skin.title), style = TrackProType.titleMedium, color = TrackProTheme.colors.textPrimary)
            }
            if (!live) {
                Text(
                    text = stringResource(R.string.live_map_no_gps),
                    style = TrackProType.titleMedium,
                    color = TrackProTheme.colors.textPrimary,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(start = 72.dp, top = Spacing.sm, end = Spacing.sm)
                        .clip(TrackProShapes.control)
                        .background(TrackProTheme.colors.bgCard.copy(alpha = 0.9f))
                        .padding(Spacing.md)
                )
            }
        }
        Dashboard(
            state = state,
            live = live,
            metric = metric,
            quality = quality,
            modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = Spacing.lg, vertical = Spacing.sm)
        )
    }
}

@Composable
private fun Dashboard(state: LiveTripState, live: Boolean, metric: Boolean, quality: String?, modifier: Modifier) {
    val colors = TrackProTheme.colors
    val speedUnit = UnitFormatter.speedUnitLabel(metric)

    Column(modifier, verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            FitText(
                text = if (live) UnitFormatter.formatSpeed(state.speedKmh, metric) else NONE,
                style = TrackProType.displayNumeric.atSize(88.sp),
                color = colors.textPrimary,
                modifier = Modifier.weight(1f, fill = false)
            )
            Text(
                speedUnit,
                style = TrackProType.titleMedium,
                color = colors.textMuted,
                modifier = Modifier.padding(start = Spacing.sm, bottom = Spacing.lg)
            )
        }

        Row(
            Modifier.fillMaxWidth().weight(1f).padding(vertical = Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GMeter(
                lateral = if (live) state.lateralG else 0.0,
                longitudinal = if (live) state.longitudinalG else 0.0,
                modifier = Modifier.weight(1f, fill = false).aspectRatio(1f, matchHeightConstraintsFirst = true)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                StatCell(
                    label = stringResource(R.string.live_map_g),
                    value = if (live) String.format(Locale.US, "%.2f", hypot(state.lateralG, state.longitudinalG)) else NONE,
                    unit = "g"
                )
                StatCell(
                    label = stringResource(R.string.live_map_heading),
                    value = state.headingDeg?.let { "${compassPoint(it)} ${it.roundToInt() % 360}°" } ?: NONE
                )
                StatCell(
                    label = stringResource(R.string.rig_altitude),
                    value = state.altitudeM?.let { (if (metric) it else it * 3.28084).roundToInt().toString() } ?: NONE,
                    unit = if (metric) "m" else "ft"
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            StatCell(
                stringResource(R.string.live_map_distance),
                UnitFormatter.formatDistance(state.distanceM, metric),
                Modifier.weight(1.3f)
            )
            StatCell(stringResource(R.string.live_map_time), tripTime(state.movingMs), Modifier.weight(1.1f))
            StatCell(
                stringResource(R.string.live_map_average),
                UnitFormatter.formatSpeed(state.averageSpeedKmh, metric),
                Modifier.weight(0.8f)
            )
            StatCell(
                stringResource(R.string.live_map_top),
                UnitFormatter.formatSpeed(state.topSpeedKmh, metric),
                Modifier.weight(0.8f)
            )
        }

        val details = listOfNotNull(
            "GPS",
            quality,
            state.updateHz?.let { String.format(Locale.US, "%.0f Hz", it) },
        )
        Text(
            text = if (live) details.joinToString(" · ") else stringResource(R.string.drive_no_signal),
            style = TrackProType.label,
            color = if (live) colors.deltaGood else colors.danger,
            maxLines = 1,
            modifier = Modifier.padding(top = Spacing.xs)
        )
    }
}

/**
 * The dot goes where a loose object in the car would: back under acceleration, forward under
 * braking, to the outside of the bend. Rings at half a g and one g.
 */
@Composable
private fun GMeter(lateral: Double, longitudinal: Double, modifier: Modifier) {
    val colors = TrackProTheme.colors
    val line: Color = colors.textFaint
    Canvas(modifier) {
        val radius = size.minDimension / 2 - 6.dp.toPx()
        val stroke = Stroke(1.5.dp.toPx())
        drawCircle(colors.bgCard, radius)
        drawCircle(line, radius, style = stroke)
        drawCircle(line, radius / 2, style = stroke)
        drawLine(line, Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), 1.dp.toPx())
        drawLine(line, Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), 1.dp.toPx())

        val beyond = hypot(lateral, longitudinal).coerceAtLeast(1.0)
        drawCircle(
            color = colors.seriesPrimary,
            radius = 8.dp.toPx(),
            center = Offset(
                center.x - (lateral / beyond).toFloat() * radius,
                center.y + (longitudinal / beyond).toFloat() * radius
            )
        )
    }
}

/** Landscape and no system bars while the dashboard is up; both put back on the way out. */
@Composable
private fun DashboardWindow() {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            bars.show(WindowInsetsCompat.Type.systemBars())
            // Turning to landscape recreates the activity and lands here too. Letting go of the
            // orientation then would turn the phone back and start a loop.
            if (!activity.isChangingConfigurations) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}

@Composable
private fun compassPoint(degrees: Double): String = stringResource(
    when (((degrees + 22.5) / 45.0).toInt() % 8) {
        0 -> R.string.compass_n
        1 -> R.string.compass_ne
        2 -> R.string.compass_e
        3 -> R.string.compass_se
        4 -> R.string.compass_s
        5 -> R.string.compass_sw
        6 -> R.string.compass_w
        else -> R.string.compass_nw
    }
)

private fun tripTime(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}
