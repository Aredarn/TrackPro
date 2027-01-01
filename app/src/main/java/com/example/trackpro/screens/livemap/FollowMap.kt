package com.example.trackpro.screens.livemap

import android.graphics.Bitmap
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import org.maplibre.android.maps.MapLibreMapOptions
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
 * The map data's credit has to stay readable: it starts at [creditStart], above the trip plate.
 */
@Composable
fun FollowMap(state: LiveTripState, trail: List<LatLng>, skin: SkinColors, hudWidth: Dp, creditStart: Dp, modifier: Modifier = Modifier) {
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var trailSource by remember { mutableStateOf<GeoJsonSource?>(null) }
    var unstyled by remember { mutableStateOf<MapLibreMap?>(null) }
    val view = rememberMapView { unstyled = it }

    LaunchedEffect(unstyled, skin) {
        val ready = unstyled ?: return@LaunchedEffect
        // A source belongs to one style; the old one must not be written to once that is gone.
        trailSource = null
        val builder = Style.Builder().fromJson(skin.styleJson())
        if (skin.tuner) builder.withImage(
            WINDOWS,
            Bitmap.createBitmap(skin.windowPixels(), WINDOWS_SIZE, WINDOWS_SIZE, Bitmap.Config.ARGB_8888)
        )
        ready.setStyle(builder) { style ->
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

    val density = LocalDensity.current
    LaunchedEffect(unstyled, creditStart) {
        val settings = unstyled?.uiSettings ?: return@LaunchedEffect
        with(density) {
            settings.setLogoMargins(creditStart.roundToPx(), 0, 0, 84.dp.roundToPx())
            settings.setAttributionMargins((creditStart + 92.dp).roundToPx(), 0, 0, 84.dp.roundToPx())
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
    LaunchedEffect(map, skin.tuner, hudWidth, state.latitude, state.longitude, state.headingDeg) {
        val ready = map ?: return@LaunchedEffect
        val target = LatLng(state.latitude ?: return@LaunchedEffect, state.longitude ?: return@LaunchedEffect)
        val update = CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder()
                .target(target)
                .zoom(zoomFor(state.speedKmh) + if (skin.tuner) 1.2 else 0.0)
                // A chase camera: as low as the map goes.
                .tilt(if (skin.tuner) 60.0 else 45.0)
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
            CarMark(
                tuner = skin.tuner,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(x = -hudWidth / 2, y = maxHeight * CAR_HEIGHT - CAR_SIZE / 2)
                    .size(CAR_SIZE)
            )
        }
    }
}

/** Close in for streets, wider on a motorway where the next bend is far away. */
private fun zoomFor(speedKmh: Double): Double = 17.0 - (speedKmh / 130.0).coerceIn(0.0, 1.0) * 2.5

private val CAR_SIZE = 96.dp

/** The car on the map: an arrow, or on a tuner skin the car itself. */
@Composable
internal fun CarMark(tuner: Boolean, modifier: Modifier) {
    val colors = TrackProTheme.colors
    if (tuner) TunerCar(colors.accent, modifier) else CarArrow(colors.accent, colors.mapMarkerOutline, modifier)
}

/** A low coupe from behind and above, headlights on the road and neon under the sills. */
@Composable
private fun TunerCar(neon: Color, modifier: Modifier) {
    Canvas(modifier) {
        val u = 1.dp.toPx()
        fun at(x: Float, y: Float) = Offset(center.x + x * u, center.y + y * u)
        fun shape(vararg p: Pair<Float, Float>) = Path().apply {
            p.forEachIndexed { i, (x, y) -> at(x, y).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
            close()
        }
        fun body(x: Float, y: Float, w: Float, h: Float, corner: Float, color: Color) =
            drawRoundRect(color, at(x, y), Size(w * u, h * u), CornerRadius(corner * u))

        // Headlights, thrown well ahead of the car.
        for (side in listOf(-1f, 1f)) {
            drawPath(
                shape(side * 8f to -20f, side * 30f to -92f, side * 2f to -92f),
                Brush.verticalGradient(
                    listOf(Color(0x00FFF2D0), Color(0x80FFF2D0)), startY = at(0f, -92f).y, endY = at(0f, -18f).y
                )
            )
        }
        // Underglow: a wide pool, hottest along the sills.
        drawOval(
            Brush.radialGradient(listOf(neon.copy(alpha = 0.95f), neon.copy(alpha = 0.45f), neon.copy(alpha = 0f)), center, 46f * u),
            at(-40f, -40f), Size(80f * u, 84f * u)
        )
        body(-17f, -23f, 34f, 48f, 10f, neon)

        body(-16f, -12f, 32f, 9f, 2f, Color(0xFF050607)) // tyres, front and rear
        body(-16f, 9f, 32f, 10f, 2f, Color(0xFF050607))
        body(-14f, -24f, 28f, 48f, 8f, Color(0xFF20262E))
        drawPath(shape(-8f to -23f, 8f to -23f, 9f to -9f, -9f to -9f), Color(0xFF39434F)) // bonnet
        drawPath(shape(-9f to -9f, 9f to -9f, 11f to -2f, -11f to -2f), Color(0xFF0A0D12)) // windscreen
        body(-10f, -2f, 20f, 12f, 3f, Color(0xFF39434F)) // roof
        drawPath(shape(-10f to 10f, 10f to 10f, 11f to 16f, -11f to 16f), Color(0xFF0A0D12)) // rear glass
        body(-15f, 18f, 30f, 3.5f, 1.5f, Color(0xFF4A5664)) // wing
        for (x in listOf(-12f, 5f)) {
            drawCircle(Brush.radialGradient(listOf(Color(0xCCFF2020), Color(0x00FF2020)), at(x + 3.5f, 23f), 9f * u), 9f * u, at(x + 3.5f, 23f))
            body(x, 21.5f, 7f, 2.8f, 1.2f, Color(0xFFFF3A30))
        }
    }
}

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

/**
 * The round map in the corner: flat, turning with the car, about 600 m across. [modifier]
 * gives its size; the ring around it belongs to the HUD.
 */
@Composable
fun MiniMap(state: LiveTripState, skin: SkinColors, modifier: Modifier) {
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val view = rememberMapView(overlay = true) {
        // The credit is on the big map, which shows the same data.
        it.uiSettings.isLogoEnabled = false
        it.uiSettings.isAttributionEnabled = false
        map = it
    }
    LaunchedEffect(map, skin) { map?.setStyle(Style.Builder().fromJson(skin.miniStyleJson())) }

    var placed by remember(map) { mutableStateOf(false) }
    LaunchedEffect(map, state.latitude, state.longitude, state.headingDeg) {
        val ready = map ?: return@LaunchedEffect
        val target = LatLng(state.latitude ?: return@LaunchedEffect, state.longitude ?: return@LaunchedEffect)
        val update = CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder().target(target).zoom(13.6).tilt(0.0).bearing(state.headingDeg ?: 0.0).build()
        )
        val glide = state.updateHz?.let { (1000 / it).toInt() } ?: 1000
        if (placed) ready.easeCamera(update, glide.coerceIn(100, 1200), false) else ready.moveCamera(update)
        placed = true
    }
    AndroidView(factory = { view }, modifier = modifier)
}

/**
 * A MapView that follows the screen's lifecycle and hands over its map, which has no style yet.
 * An [overlay] one draws into the window like any other view, so it can sit on top of the big map
 * and be clipped round; that costs more, so it is also held to a lower frame rate.
 */
@Composable
private fun rememberMapView(overlay: Boolean = false, onReady: (MapLibreMap) -> Unit): MapView {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = remember {
        MapLibre.getInstance(context)
        val options = MapLibreMapOptions.createFromAttributes(context).textureMode(overlay)
        MapView(context, options).apply {
            onCreate(null)
            if (overlay) setMaximumFps(20)
            getMapAsync { map ->
                map.uiSettings.setAllGesturesEnabled(false)
                map.uiSettings.isCompassEnabled = false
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
