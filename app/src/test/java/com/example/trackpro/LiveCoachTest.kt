package com.example.trackpro

import com.example.trackpro.ai.coach.BrakeZones
import com.example.trackpro.ai.coach.CoachCue
import com.example.trackpro.ai.coach.CoachFix
import com.example.trackpro.ai.coach.CoachPhrases
import com.example.trackpro.ai.coach.LiveCoach
import com.example.trackpro.ai.coach.Side
import com.example.trackpro.dataClasses.LatLonOffset
import com.example.trackpro.managerClasses.timeAttackManagers.ReferenceLap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt

class LiveCoachTest {

    // A 800 x 400 m rectangle driven anticlockwise from the middle of the bottom edge. Its four
    // corners are 400, 800, 1600 and 2000 m into the 2400 m lap.
    private val forward = listOf(
        0.0 to 0.0, 400.0 to 0.0, 400.0 to 400.0, -400.0 to 400.0, -400.0 to 0.0, 0.0 to 0.0
    ).map { (x, y) -> x to y }
    private val cornersAt = listOf(400.0, 800.0, 1600.0, 2000.0)
    private val reverse = forward.reversed()

    private val topKmh = 150.0
    private val cornerKmh = 60.0
    private val brake = 7.0
    private val accelerate = 4.0

    private class Sample(val d: Double, val x: Double, val y: Double, val kmh: Double, val tMs: Long)

    private class Polyline(val points: List<Pair<Double, Double>>) {
        val cumulative = DoubleArray(points.size).also {
            for (i in 1 until points.size) {
                it[i] = it[i - 1] + hypot(points[i].first - points[i - 1].first, points[i].second - points[i - 1].second)
            }
        }
        val length get() = cumulative.last()

        /** Position at [d] metres along, pushed [left] metres to the left of the direction of travel. */
        fun at(d: Double, left: Double = 0.0): Pair<Double, Double> {
            val i = (1 until points.size).first { cumulative[it] >= d.coerceAtMost(length) }
            val a = points[i - 1]; val b = points[i]
            val seg = cumulative[i] - cumulative[i - 1]
            val t = (d - cumulative[i - 1]) / seg
            val dx = (b.first - a.first) / seg
            val dy = (b.second - a.second) / seg
            return (a.first + t * (b.first - a.first) - dy * left) to (a.second + t * (b.second - a.second) + dx * left)
        }
    }

    private fun kmhOf(ms: Double) = ms * 3.6

    /** Speed in m/s at [d]: the lower envelope of braking into and accelerating out of each corner. */
    private fun speedAt(d: Double, length: Double, corners: List<Double>, lateBy: Double): Double {
        val vTop = topKmh / 3.6
        val vCorner = cornerKmh / 3.6
        val brakeDistance = (vTop * vTop - vCorner * vCorner) / (2 * brake)
        val harder = (vTop * vTop - vCorner * vCorner) / (2 * (brakeDistance - lateBy))
        var v = vTop
        for (c in corners) for (shift in listOf(-length, 0.0, length)) {
            val at = c + shift
            v = minOf(
                v,
                if (d <= at) sqrt(vCorner * vCorner + 2 * harder * (at - d))
                else sqrt(vCorner * vCorner + 2 * accelerate * (d - at))
            )
        }
        return v
    }

    /** One lap driven at 10 Hz from the start line. */
    private fun lap(
        track: Polyline,
        corners: List<Double>,
        lateBy: Double = 0.0,
        left: (Double) -> Double = { 0.0 },
        everyNth: Int = 1,
    ): List<Sample> {
        val all = ArrayList<Sample>()
        var d = 0.0
        var t = 0L
        while (d < track.length) {
            val v = speedAt(d, track.length, corners, lateBy)
            val (x, y) = track.at(d, left(d))
            all += Sample(d, x, y, kmhOf(v), t)
            d += v * 0.1
            t += 100
        }
        val (x, y) = track.at(track.length)
        all += Sample(track.length, x, y, kmhOf(speedAt(track.length, track.length, corners, lateBy)), t)
        return if (everyNth == 1) all else all.filterIndexed { i, _ -> i % everyNth == 0 }
    }

    private val lat0 = 47.0
    private val lon0 = 19.0
    private fun lat(y: Double) = lat0 + y / 111_320.0
    private fun lon(x: Double) = lon0 + x / (111_320.0 * cos(Math.toRadians(lat0)))

    private fun reference(samples: List<Sample>) = ReferenceLap(
        lapMs = samples.last().tMs,
        trace = samples.map { it.d to it.tMs },
        path = samples.map { LatLonOffset(lat(it.y), lon(it.x)) },
    )

    private fun fixes(laps: List<List<Sample>>): List<CoachFix> {
        var offset = 1_000_000L
        val out = ArrayList<CoachFix>()
        for (lap in laps) {
            // The next lap starts where this one ended, so its first fix is a tick after.
            lap.forEach { out += CoachFix(lat(it.y), lon(it.x), it.kmh, offset + it.tMs) }
            offset += lap.last().tMs + 100
        }
        return out
    }

    private val course = Polyline(forward)
    private val best = lap(course, cornersAt)
    private val referenceLap = reference(best)

    private fun run(coach: LiveCoach, input: List<CoachFix>) = input.flatMap { coach.onFix(it) }

    // ---- brake zones ----

    @Test
    fun `finds every corner's braking zone where the reference braked`() {
        val zones = BrakeZones.find(referenceLap)
        assertEquals(4, zones.size)
        val brakeDistance = (topKmh * topKmh / 3.6 / 3.6 - cornerKmh * cornerKmh / 3.6 / 3.6) / (2 * brake)
        zones.forEachIndexed { i, z ->
            assertEquals("start of zone $i", cornersAt[i] - brakeDistance, z.startM, 20.0)
            assertEquals("apex of zone $i", cornersAt[i], z.apexM, 15.0)
            assertEquals(cornerKmh, z.apexKmh, 6.0)
        }
        // Each zone's start sits on the track, at a point of the reference's path.
        assertTrue(zones.all { z -> referenceLap.path.any { it == z.start } })
    }

    @Test
    fun `a lap with no path has no zones`() {
        assertTrue(BrakeZones.find(referenceLap.copy(path = emptyList())).isEmpty())
    }

    @Test
    fun `reading a driver's corner finds where they braked and how slow they got`() {
        val d = listOf(0.0, 10.0, 20.0, 30.0, 40.0, 50.0, 60.0, 70.0)
        val v = listOf(150.0, 150.0, 149.0, 130.0, 100.0, 70.0, 60.0, 62.0)
        val (at, apex) = BrakeZones.read(d, v)!!
        assertEquals(20.0, at, 0.1)
        assertEquals(60.0, apex, 0.1)
        assertNull(BrakeZones.read(d, List(8) { 100.0 }))
    }

    // ---- braking calls ----

    @Test
    fun `calls each braking zone before it, then again at the line, in order`() {
        val cues = run(LiveCoach(listOf(referenceLap)), fixes(listOf(best, best)))
        val soon = cues.filterIsInstance<CoachCue.BrakeSoon>()
        val now = cues.filterIsInstance<CoachCue.BrakeNow>()
        // Two laps of four corners; the first lap's first corner may be missed while locking on.
        assertTrue("brake calls: ${soon.size}", soon.size in 7..8)
        assertTrue("brake-now calls: ${now.size}", now.size in 7..8)
        assertEquals(listOf(0, 1, 2, 3, 0, 1, 2, 3).takeLast(now.size), now.map { it.zone })
        // Nothing is said twice for one corner of one lap: two laps, so twice per zone at most.
        assertTrue(soon.groupBy { it.zone }.values.all { it.size <= 2 })
        assertTrue(now.groupBy { it.zone }.values.all { it.size <= 2 })
        // The early call comes before the late one for the same corner.
        now.forEach { n ->
            val s = soon.lastOrNull { it.zone == n.zone && cues.indexOf(it) < cues.indexOf(n) }
            assertNotNull("a warning before brake-now for zone ${n.zone}", s)
        }
        assertTrue(soon.all { it.meters in 10..250 && it.meters % 10 == 0 })
    }

    @Test
    fun `a driver on the reference is not corrected`() {
        val cues = run(LiveCoach(listOf(referenceLap)), fixes(listOf(best, best)))
        assertTrue(cues.none { it is CoachCue.Corner })
        assertTrue(cues.none { it is CoachCue.OffLine })
    }

    @Test
    fun `braking late is reported with how late`() {
        val late = lap(course, cornersAt, lateBy = 25.0)
        val corners = run(LiveCoach(listOf(referenceLap)), fixes(listOf(best, late))).filterIsInstance<CoachCue.Corner>()
        assertTrue("one report per corner of the late lap, got ${corners.size}", corners.size >= 3)
        corners.forEach { assertEquals(25.0, it.brakeDeltaM, 12.0) }
    }

    @Test
    fun `braking early is reported as earlier`() {
        val early = lap(course, cornersAt, lateBy = -25.0)
        val corners = run(LiveCoach(listOf(referenceLap)), fixes(listOf(best, early))).filterIsInstance<CoachCue.Corner>()
        assertTrue(corners.size >= 3)
        corners.forEach { assertTrue("expected earlier, was ${it.brakeDeltaM}", it.brakeDeltaM < -10.0) }
    }

    // ---- the line ----

    @Test
    fun `a driver wide of the line is told which side`() {
        val wide = lap(course, cornersAt, left = { if (it in 1000.0..1500.0) 6.0 else 0.0 })
        val cues = run(LiveCoach(listOf(referenceLap)), fixes(listOf(best, wide)))
        val off = cues.filterIsInstance<CoachCue.OffLine>()
        assertTrue("expected a line call", off.isNotEmpty())
        off.forEach {
            assertEquals(Side.LEFT, it.side)
            assertEquals(6.0, it.meters.toDouble(), 2.0)
        }
    }

    @Test
    fun `the line is judged on the right side when the driver is to the right`() {
        val wide = lap(course, cornersAt, left = { if (it in 1000.0..1500.0) -6.0 else 0.0 })
        val off = run(LiveCoach(listOf(referenceLap)), fixes(listOf(best, wide))).filterIsInstance<CoachCue.OffLine>()
        assertTrue(off.isNotEmpty())
        assertTrue(off.all { it.side == Side.RIGHT })
    }

    @Test
    fun `slow fixes cannot judge the line but still call the brakes`() {
        val wide = lap(course, cornersAt, left = { if (it in 1000.0..1500.0) 6.0 else 0.0 }, everyNth = 10)
        val coach = LiveCoach(listOf(referenceLap))
        val cues = run(coach, fixes(listOf(best.filterIndexed { i, _ -> i % 10 == 0 }, wide)))
        assertFalse(coach.lineAdvice)
        assertTrue(cues.none { it is CoachCue.OffLine })
        assertTrue(cues.any { it is CoachCue.BrakeNow })
    }

    // ---- following ----

    @Test
    fun `progress follows the car round the lap and wraps at the line`() {
        val coach = LiveCoach(listOf(referenceLap))
        val input = fixes(listOf(best, best))
        var lastProgress = 0.0
        var wrapped = false
        input.forEach {
            coach.onFix(it)
            if (coach.state.locked) {
                if (coach.state.progressM < lastProgress - 1000) wrapped = true
                lastProgress = coach.state.progressM
            }
        }
        assertTrue(wrapped)
        assertEquals(1, coach.state.lap)
        assertEquals(best.last().d, coach.state.progressM, 20.0)
    }

    @Test
    fun `picks the reference that matches the direction of travel`() {
        val backwards = Polyline(reverse)
        val backCorners = cornersAt.reversed().map { backwards.length - it }
        val backLap = lap(backwards, backCorners)
        val coach = LiveCoach(listOf(referenceLap, reference(backLap)))
        val input = fixes(listOf(backLap))
        input.forEachIndexed { i, fix ->
            coach.onFix(fix)
            if (i == input.size / 2) {
                assertTrue(coach.state.locked)
                assertEquals(backLap[i].d, coach.state.progressM, 15.0)
                assertTrue("lateral ${coach.state.lateralM}", abs(coach.state.lateralM) < 2.0)
            }
        }
    }

    @Test
    fun `far from the reference there is nothing to say`() {
        val coach = LiveCoach(listOf(referenceLap))
        val away = best.map { CoachFix(lat(it.y + 5_000.0), lon(it.x), it.kmh, 1_000_000L + it.tMs) }
        assertTrue(run(coach, away).isEmpty())
        assertFalse(coach.state.locked)
    }

    @Test
    fun `with no reference there is nothing to say`() {
        val coach = LiveCoach(emptyList())
        assertFalse(coach.hasReference)
        assertTrue(run(coach, fixes(listOf(best))).isEmpty())
    }

    @Test
    fun `a reference without a path is not used`() {
        val coach = LiveCoach(listOf(referenceLap.copy(path = emptyList())))
        assertFalse(coach.hasReference)
    }

    @Test
    fun `reset forgets the lap`() {
        val coach = LiveCoach(listOf(referenceLap))
        run(coach, fixes(listOf(best)).take(300))
        assertTrue(coach.state.locked)
        coach.reset()
        assertFalse(coach.state.locked)
    }

    // ---- what is said ----

    @Test
    fun `distances are spoken in round numbers in the driver's units`() {
        assertEquals(170, CoachPhrases.spoken(168.0, metric = true, meterStep = 10, feetStep = 50))
        assertEquals(550, CoachPhrases.spoken(168.0, metric = false, meterStep = 10, feetStep = 50))
        assertEquals(25, CoachPhrases.spoken(-25.2, metric = true, meterStep = 5, feetStep = 10))
        // Never "zero meters".
        assertEquals(1, CoachPhrases.spoken(0.2, metric = true, meterStep = 1, feetStep = 5))
        assertEquals(5, CoachPhrases.spoken(0.2, metric = false, meterStep = 1, feetStep = 5))
    }
}
