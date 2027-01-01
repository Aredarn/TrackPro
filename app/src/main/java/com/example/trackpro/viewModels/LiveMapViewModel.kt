package com.example.trackpro.viewModels

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.trackpro.TrackProApp
import com.example.trackpro.managerClasses.calculationClasses.LiveTrip
import com.example.trackpro.managerClasses.calculationClasses.LiveTripState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.maplibre.android.geometry.LatLng

/**
 * The trip on the live map. In a ViewModel because the screen turns the phone to landscape, which
 * recreates the activity; the trip starts when the screen opens and is gone when it closes.
 */
class LiveMapViewModel(context: Context) : ViewModel() {
    private val app = context.applicationContext as TrackProApp
    private val trip = LiveTrip()

    private val _state = MutableStateFlow(LiveTripState())
    val state = _state.asStateFlow()

    /** False when no fix has come for [STALE_MS]: the last speed must not stay up as if live. */
    private val _live = MutableStateFlow(false)
    val live = _live.asStateFlow()

    /** The driven line, thinned to a point every [TRAIL_STEP_M]. */
    private val _trail = MutableStateFlow<List<LatLng>>(emptyList())
    val trail = _trail.asStateFlow()

    private var lastFixAt = 0L

    init {
        viewModelScope.launch {
            app.gpsManager.activeGpsFlow.collect { fix ->
                // The provider replays its last fix to a new listener, however old it is.
                if (fix == null || System.currentTimeMillis() - fix.timestamp > STALE_MS) return@collect
                lastFixAt = SystemClock.elapsedRealtime()
                _state.value = trip.add(fix)
                _live.value = true
                extendTrail()
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(500)
                if (SystemClock.elapsedRealtime() - lastFixAt > STALE_MS) _live.value = false
            }
        }
    }

    private fun extendTrail() {
        val s = _state.value
        val here = LatLng(s.latitude ?: return, s.longitude ?: return)
        val end = _trail.value.lastOrNull()
        if (end == null || end.distanceTo(here) >= TRAIL_STEP_M) {
            _trail.value = (_trail.value + here).takeLast(TRAIL_POINTS)
        }
    }

    private companion object {
        const val STALE_MS = 3_000L
        const val TRAIL_STEP_M = 10.0
        const val TRAIL_POINTS = 3_000
    }
}

class LiveMapViewModelFactory(private val context: Context) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return LiveMapViewModel(context) as T
    }
}
