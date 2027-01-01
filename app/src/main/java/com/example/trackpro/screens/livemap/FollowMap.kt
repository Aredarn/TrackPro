package com.example.trackpro.screens.livemap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.managerClasses.calculationClasses.LiveTripState
import com.example.trackpro.theme.DataVizColors
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource

/** How far down the map the car sits: most of the picture is the road ahead. */
private const val CAR_HEIGHT = 0.72f

/**
 * A street map that stays on the car and turns so that the direction of travel is up.
 *
 * The camera glides from fix to fix, and the arrow is drawn over the spot the camera is locked to
 * instead of on the map, so the two cannot drift apart. That needs the map's gestures off.
 *
 * The gauges cover [hudWidth] on the right, so the car is centred in what is left of the map.
 */
@Composable
fun FollowMap(state: LiveTripState, trail: List<LatLng>, skin: SkinColors, hudWidth: Dp, modifier: Modifier = Modifier) {
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var trailSource by remember { mutableStateOf<GeoJsonSource?>(null) }
    var unstyled by remember { mutableStateOf<MapLibreMap?>(null) }
    val view = rememberMapView { unstyled = it }

    LaunchedEffect(unstyled, skin) {
        val ready = unstyled ?: return@LaunchedEffect
        // A source belongs to one style; the old one must not be written to once that is gone.
        trailSource = null
        ready.setStyle(Style.Builder().fromJson(skin.styleJson())) { style ->
            val source = GeoJsonSource("trip-src")
            style.addSource(source)
            fun trailLayer(id: String, width: Float) = LineLayer(id, "trip-src").withProperties(
                PropertyFactory.lineColor(skin.accent),
                PropertyFactory.lineWidth(width),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
            style.addLayer(
                trailLayer("trip-glow", 22f).withProperties(
                    PropertyFactory.lineBlur(16f),
                    PropertyFactory.lineOpacity(0.6f)
                )
            )
            style.addLayer(trailLayer("trip-layer", 6f))
            trailSource = source
            map = ready
        }
    }

    LaunchedEffect(trailSource, trail) {
        // The newest point is ahead of the camera, which is still gliding to it.
        val points = trail.dropLast(1)
        val source = trailSource ?: return@LaunchedEffect
        if (points.size < 2) return@LaunchedEffect
        val coordinates = points.joinToString(",") { "[${it.longitude},${it.latitude}]" }
        source.setGeoJson("""{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[$coordinates]}}""")
    }

    var placed by remember(map) { mutableStateOf(false) }
    val density = LocalDensity.current
    LaunchedEffect(map, hudWidth, state.latitude, state.longitude, state.headingDeg) {
        val ready = map ?: return@LaunchedEffect
        val target = LatLng(state.latitude ?: return@LaunchedEffect, state.longitude ?: return@LaunchedEffect)
        val update = CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder()
                .target(target)
                .zoom(zoomFor(state.speedKmh))
                .tilt(45.0)
                .bearing(state.headingDeg ?: 0.0)
                // Centres the target in what is left below the padding, which is CAR_HEIGHT.
                .padding(0.0, view.height * (2 * CAR_HEIGHT - 1.0), with(density) { hudWidth.toPx() }.toDouble(), 0.0)
                .build()
        )
        if (placed) {
            // One fix interval, so a 1 Hz phone glides instead of hopping.
            val glide = state.updateHz?.let { (1000 / it).toInt() } ?: 1000
            ready.easeCamera(update, glide.coerceIn(100, 1200), false)
        } else {
            ready.moveCamera(update)
            placed = true
        }
    }

    BoxWithConstraints(modifier) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        if (placed) {
            CarArrow(
                color = TrackProTheme.colors.accent,
                edge = TrackProTheme.colors.mapMarkerOutline,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(x = -hudWidth / 2, y = maxHeight * CAR_HEIGHT - 48.dp)
                    .size(96.dp)
            )
        }
    }
}

/** Close in for streets, wider on a motorway where the next bend is far away. */
private fun zoomFor(speedKmh: Double): Double = 17.0 - (speedKmh / 130.0).coerceIn(0.0, 1.0) * 2.5

@Composable
private fun CarArrow(color: Color, edge: Color, modifier: Modifier) {
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            // A pool of light under the car, and the arrow in the middle of it.
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0f))))
            val w = 17.dp.toPx()
            val h = 21.dp.toPx()
            val arrow = Path().apply {
                moveTo(center.x, center.y - h)
                lineTo(center.x + w, center.y + h)
                lineTo(center.x, center.y + h * 0.5f)
                lineTo(center.x - w, center.y + h)
                close()
            }
            drawPath(arrow, edge, style = Stroke(6.dp.toPx(), join = StrokeJoin.Round))
            drawPath(arrow, color)
        }
    }
}

/** A MapView that follows the screen's lifecycle and hands over its map, which has no style yet. */
@Composable
private fun rememberMapView(onReady: (MapLibreMap) -> Unit): MapView {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = remember {
        MapLibre.getInstance(context)
        MapView(context).apply {
            onCreate(null)
            getMapAsync { map ->
                map.uiSettings.setAllGesturesEnabled(false)
                map.uiSettings.isCompassEnabled = false
                // The map data's credit has to stay readable, so it sits above the trip plate.
                fun px(dp: Int) = (dp * resources.displayMetrics.density).toInt()
                map.uiSettings.setLogoMargins(px(20), 0, 0, px(84))
                map.uiSettings.setAttributionMargins(px(112), 0, 0, px(84))
                map.uiSettings.setAttributionTintColor(DataVizColors.attributionTint)
                onReady(map)
            }
        }
    }
    DisposableEffect(lifecycle, view) {
        var started = false
        var resumed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> { view.onStart(); started = true }
                Lifecycle.Event.ON_RESUME -> { view.onResume(); resumed = true }
                Lifecycle.Event.ON_PAUSE -> { view.onPause(); resumed = false }
                Lifecycle.Event.ON_STOP -> { view.onStop(); started = false }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (resumed) view.onPause()
            if (started) view.onStop()
            view.onDestroy()
        }
    }
    return view
}
