package com.example.trackpro.screens.livemap

import android.content.pm.ActivityInfo
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.trackpro.R
import com.example.trackpro.TrackProApp
import com.example.trackpro.components.KeepScreenOn
import com.example.trackpro.components.pressable
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.managerClasses.calculationClasses.LiveTripState
import com.example.trackpro.managerClasses.utilities.findActivity
import com.example.trackpro.models.GpsProviderType
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProShapes
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.viewModels.LiveMapViewModel
import com.example.trackpro.viewModels.LiveMapViewModelFactory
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

    SkinnedScreen(skin) {
        LiveMapLayout(
            state = state,
            live = live,
            metric = metric,
            quality = quality,
            skin = skin,
            onClose = onBack,
            onNextSkin = { app.setMapSkin(skin.next()) },
            map = { FollowMap(state = state, trail = trail, skin = skin, modifier = Modifier.fillMaxSize()) }
        )
    }
}

/** The screen without its data sources. [map] fills the left side and is framed here. */
@Composable
internal fun LiveMapLayout(
    state: LiveTripState,
    live: Boolean,
    metric: Boolean,
    quality: String?,
    skin: MapSkin,
    onClose: () -> Unit,
    onNextSkin: () -> Unit,
    map: @Composable () -> Unit,
) {
    val colors = TrackProTheme.colors
    Row(
        Modifier
            .fillMaxSize()
            .background(colors.bgDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        Box(Modifier.weight(1.2f).fillMaxHeight()) {
            map()
            RoundFrame(ground = colors.bgDeep, edge = colors.sectorLine, modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .padding(Spacing.md)
                    .size(56.dp)
                    .pressable(onClick = onClose, scale = 0.94f)
                    .clip(CircleShape)
                    .background(colors.bgCard.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.live_map_close),
                    tint = colors.textPrimary
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(Spacing.md)
                    .height(56.dp)
                    .pressable(onClick = onNextSkin, scale = 0.94f)
                    .clip(CircleShape)
                    .background(colors.bgCard.copy(alpha = 0.92f))
                    .padding(horizontal = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Palette,
                    contentDescription = stringResource(R.string.map_skin_change),
                    tint = colors.accent
                )
                Text(stringResource(skin.title), style = TrackProType.titleMedium, color = colors.textPrimary)
            }
            if (!live) {
                Text(
                    text = stringResource(R.string.live_map_no_gps),
                    style = TrackProType.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = Spacing.lg)
                        .clip(TrackProShapes.card)
                        .background(colors.bgCard.copy(alpha = 0.92f))
                        .padding(horizontal = Spacing.lg, vertical = Spacing.md)
                )
            }
        }
        Dashboard(
            state = state,
            live = live,
            metric = metric,
            quality = quality,
            modifier = Modifier.weight(1f).fillMaxHeight()
        )
    }
}

/**
 * Rounds the map's corners by painting the ground over them. The map draws on a surface of its
 * own behind the window, which an ordinary clip does not reach.
 */
@Composable
private fun RoundFrame(ground: Color, edge: Color, modifier: Modifier) {
    Canvas(modifier) {
        val radius = CornerRadius(28.dp.toPx())
        val line = 2.dp.toPx()
        val corners = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRoundRect(RoundRect(Rect(Offset.Zero, size), radius))
        }
        drawPath(corners, ground)
        drawRoundRect(
            edge,
            topLeft = Offset(line / 2, line / 2),
            size = Size(size.width - line, size.height - line),
            cornerRadius = radius,
            style = Stroke(line)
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
