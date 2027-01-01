package com.example.trackpro

import com.example.trackpro.dataClasses.RawGPSData
import com.example.trackpro.managerClasses.calculationClasses.LiveTrip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The live map's figures, checked on drives whose answers are known in advance. */
class LiveTripTest {

    /** A fix [east] and [north] metres from a point in Hungary. */
    private fun fix(ms: Long, east: Double, north: Double, kmh: Double) = RawGPSData(
        sessionid = 0,
        latitude = 47.5 + Math.toDegrees(north / EARTH),
        longitude = 19.0 + Math.toDegrees(east / (EARTH * cos(Math.toRadians(47.5)))),
        altitude = 120.0,
        timestamp = 1_000_000 + ms,
        speed = kmh.toFloat(),
        fixQuality = 3
    )

    @Test
    fun `steady drive east`() {
        val trip = LiveTrip()
        for (i in 0..100) trip.add(fix(i * 100L, i * 2.0, 0.0, 72.0))
        val s = trip.state
        assertEquals(200.0, s.distanceM, 0.5)
        assertEquals(10_000L, s.movingMs)
        assertEquals(72.0, s.averageSpeedKmh, 0.3)
        assertEquals(90.0, s.headingDeg!!, 0.1)
        assertEquals(0.0, s.longitudinalG, 0.01)
        assertEquals(0.0, s.lateralG, 0.02)
        assertEquals(10.0, s.updateHz!!, 0.01)
    }

    @Test
    fun `braking reads negative`() {
        val trip = LiveTrip()
        // 20 m/s, losing half a g.
        val a = 0.5 * 9.80665
        for (i in 0..20) {
            val t = i / 10.0
            trip.add(fix(i * 100L, 0.0, 20 * t - a * t * t / 2, (20 - a * t) * 3.6))
        }
        assertEquals(-0.5, trip.state.longitudinalG, 0.02)
        assertEquals(72.0, trip.state.topSpeedKmh, 0.01)
    }

    @Test
    fun `cornering g at 10 Hz and at 1 Hz, right positive, through north`() {
        for (stepMs in listOf(100L, 1000L)) for (side in listOf(1, -1)) {
            val trip = LiveTrip()
            // 15 m/s round a 50 m radius: v2/r = 4.5 m/s2.
            val lastMs = 8_000L
            for (ms in 0..lastMs step stepMs) {
                val angle = 15.0 * ms / 1000 / 50 - 1.0
                trip.add(fix(ms, side * 50 * (1 - cos(angle)), 50 * sin(angle), 54.0))
            }
            assertEquals("$stepMs ms", side * 4.5 / 9.80665, trip.state.lateralG, 0.02)
        }
    }

    @Test
    fun `standing still adds nothing and keeps the heading`() {
        val trip = LiveTrip()
        for (i in 0..10) trip.add(fix(i * 1000L, 0.0, i * 10.0, 36.0))
        trip.add(fix(11_000, 0.0, 100.0, 0.0))
        val before = trip.state
        for (i in 12..60) trip.add(fix(i * 1000L, 3 * sin(i * PI / 3), 100.0 + 3 * cos(i * 1.0), 0.0))
        assertEquals(before.distanceM, trip.state.distanceM, 0.001)
        assertEquals(before.movingMs, trip.state.movingMs)
        assertEquals(0.0, trip.state.headingDeg!!, 0.1)
        assertEquals(0.0, trip.state.lateralG, 0.0)
    }

    @Test
    fun `a dropout clears the g-force`() {
        val trip = LiveTrip()
        for (i in 0..5) trip.add(fix(i * 1000L, 0.0, i * 10.0, 36.0 + 5 * i))
        assertTrue(trip.state.longitudinalG > 0.1)
        trip.add(fix(20_000, 0.0, 300.0, 90.0))
        assertEquals(0.0, trip.state.longitudinalG, 0.0)
        assertEquals(300.0, trip.state.distanceM, 1.0)
    }

    @Test
    fun `an empty position is ignored`() {
        val trip = LiveTrip()
        trip.add(RawGPSData(sessionid = 0, latitude = 0.0, longitude = 0.0, altitude = null, timestamp = 1, speed = 5f, fixQuality = 0))
        assertNull(trip.state.latitude)
    }

    private companion object {
        const val EARTH = 6_371_000.0
    }
}
