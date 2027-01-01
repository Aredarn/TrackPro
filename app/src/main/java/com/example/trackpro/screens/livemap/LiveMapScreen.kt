package com.example.trackpro.screens.livemap

import android.content.pm.ActivityInfo
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.trackpro.R
import com.example.trackpro.TrackProApp
import com.example.trackpro.components.KeepScreenOn
import com.example.trackpro.managerClasses.utilities.findActivity
import com.example.trackpro.models.GpsProviderType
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

    SkinnedScreen(skin) { colors ->
        LiveMapHud(
            state = state,
            live = live,
            metric = metric,
            quality = quality,
            skinName = stringResource(skin.title),
            onClose = onBack,
            onNextSkin = { app.setMapSkin(skin.next()) },
            miniMap = if (colors.tuner) { { MiniMap(state, colors, Modifier.fillMaxSize()) } } else null,
            map = { hudWidth, creditStart ->
                FollowMap(state, trail, colors, hudWidth, creditStart, Modifier.fillMaxSize())
            }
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
