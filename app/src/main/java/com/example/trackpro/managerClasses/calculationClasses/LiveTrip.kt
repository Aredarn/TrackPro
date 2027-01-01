package com.example.trackpro.managerClasses.calculationClasses

import com.example.trackpro.dataClasses.RawGPSData
import com.example.trackpro.managerClasses.utilities.haversineDistance
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Everything the live map shows, after the latest fix. */
data class LiveTripState(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val speedKmh: Double = 0.0,
    val altitudeM: Double? = null,
    /** Direction of travel, 0-360 from north. Null until the car has moved; held while it stands. */
    val headingDeg: Double? = null,
    /** Positive accelerating, negative braking. */
    val longitudinalG: Double = 0.0,
    /** Positive in a right-hand bend. */
    val lateralG: Double = 0.0,
    val distanceM: Double = 0.0,
    /** Time spent moving; standing at a light does not count. */
    val movingMs: Long = 0,
    val topSpeedKmh: Double = 0.0,
    /** Fixes per second over the last few seconds, or null with too few to say. */
    val updateHz: Double? = null,
) {
    val averageSpeedKmh: Double
        get() = if (movingMs > 0) distanceM / (movingMs / 1000.0) * 3.6 else 0.0
}

/**
 * Turns a stream of GPS fixes into the live map's figures. Nothing is stored.
 *
 * Distance and top speed use every fix. Heading and g-force are worked out over steps of at least
 * [STEP_MS]: at 10 Hz two neighbouring fixes are a metre or so apart, and the receiver's own
 * jitter over a metre would swing the map and read as a hard corner.
 */
class LiveTrip {
    var state = LiveTripState()
        private set

    private var last: RawGPSData? = null
    private var stepStart: RawGPSData? = null
    /** Course over the previous step and the moment it applies to, halfway along the step. */
    private var course: Double? = null
    private var courseAt = 0L
    private val recentTimes = ArrayDeque<Long>()

    fun add(fix: RawGPSData): LiveTripState {
        if (fix.latitude == 0.0 && fix.longitude == 0.0) return state
        val previous = last
        if (previous != null && fix.timestamp <= previous.timestamp) return state

        val speed = (fix.speed ?: 0f).toDouble()
        var next = state.copy(
            latitude = fix.latitude,
            longitude = fix.longitude,
            speedKmh = speed,
            altitudeM = fix.altitude ?: state.altitudeM,
            topSpeedKmh = maxOf(state.topSpeedKmh, speed),
            updateHz = rate(fix.timestamp),
        )

        if (previous != null) {
            val dt = fix.timestamp - previous.timestamp
            // Standing still, the position wanders by metres; only count ground covered by a
            // moving car. A short gap such as a tunnel is bridged with a straight line.
            val moving = speed >= MOVING_KMH || (previous.speed ?: 0f) >= MOVING_KMH
            if (moving && dt <= MAX_GAP_MS) {
                next = next.copy(
                    distanceM = next.distanceM + metres(previous, fix),
                    movingMs = next.movingMs + dt,
                )
            }
        }
        last = fix
        state = step(next, fix)
        return state
    }

    private fun step(next: LiveTripState, fix: RawGPSData): LiveTripState {
        val from = stepStart
        if (from == null) {
            stepStart = fix
            return next
        }
        val dt = fix.timestamp - from.timestamp
        if (dt < STEP_MS) return next
        stepStart = fix

        // After a dropout there is nothing to take a rate of change from.
        if (dt > MAX_STEP_MS) {
            course = null
            return next.copy(longitudinalG = 0.0, lateralG = 0.0)
        }

        val seconds = dt / 1000.0
        val fromMs = (from.speed ?: 0f) / 3.6
        val toMs = (fix.speed ?: 0f) / 3.6
        val longitudinal = (toMs - fromMs) / seconds / GRAVITY

        val rolling = minOf(fromMs, toMs) * 3.6 >= HEADING_KMH
        if (!rolling || metres(from, fix) < MIN_STEP_M) {
            course = null
            return next.copy(longitudinalG = plausible(longitudinal) ?: next.longitudinalG, lateralG = 0.0)
        }

        val bearing = bearing(from, fix)
        val at = from.timestamp + dt / 2
        val lateral = course?.let { before ->
            val turnRate = Math.toRadians(turn(before, bearing)) / ((at - courseAt) / 1000.0)
            (fromMs + toMs) / 2 * turnRate / GRAVITY
        } ?: 0.0
        course = bearing
        courseAt = at

        return next.copy(
            headingDeg = bearing,
            longitudinalG = plausible(longitudinal) ?: next.longitudinalG,
            lateralG = plausible(lateral) ?: next.lateralG,
        )
    }

    private fun rate(now: Long): Double? {
        recentTimes.addLast(now)
        while (now - recentTimes.first() > RATE_WINDOW_MS) recentTimes.removeFirst()
        val span = now - recentTimes.first()
        return if (recentTimes.size < 3 || span <= 0) null else (recentTimes.size - 1) * 1000.0 / span
    }

    /** A road car does not pull this much: it is a position glitch, so keep the last good value. */
    private fun plausible(g: Double): Double? = g.takeIf { abs(it) <= MAX_G }

    private fun metres(a: RawGPSData, b: RawGPSData) =
        haversineDistance(a.latitude, a.longitude, b.latitude, b.longitude)

    private fun bearing(a: RawGPSData, b: RawGPSData): Double {
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /** The short way round from one bearing to another, -180 to 180. */
    private fun turn(from: Double, to: Double): Double = ((to - from + 540.0) % 360.0) - 180.0

    private companion object {
        const val GRAVITY = 9.80665
        const val MOVING_KMH = 3.0
        const val HEADING_KMH = 5.0
        const val MIN_STEP_M = 1.5
        const val STEP_MS = 500L
        const val MAX_STEP_MS = 3_000L
        const val MAX_GAP_MS = 60_000L
        const val RATE_WINDOW_MS = 5_000L
        const val MAX_G = 2.5
    }
}
