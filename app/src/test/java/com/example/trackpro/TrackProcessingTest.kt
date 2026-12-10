package com.example.trackpro

import com.example.trackpro.mapping.MappingFix
import com.example.trackpro.mapping.processing.ElevationReference
import com.example.trackpro.mapping.processing.ProcessedTrack
import com.example.trackpro.mapping.processing.ProcessingConfig
import com.example.trackpro.mapping.processing.TrackProcessor
import com.example.trackpro.mapping.processing.WeakReason
import com.example.trackpro.mapping.processing.WhittakerSmoother
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class TrackProcessingTest {

    // ── The road everything is judged against ─────────────────────────────────────────────

    private fun smoothstep(t: Double): Double { val c = t.coerceIn(0.0, 1.0); return c * c * (3 - 2 * c) }

    /** Left and right bends joined by 20 m clothoid-like ramps: radii 80, 50, 120 and 60 m. */
    private val bends = listOf(
        Triple(150.0, 270.0, 1 / 80.0), Triple(370.0, 470.0, -1 / 50.0),
        Triple(650.0, 800.0, 1 / 120.0), Triple(900.0, 1000.0, -1 / 60.0)
    )
    private fun curvature(s: Double) = bends.sumOf { (a, b, k) -> k * (smoothstep((s - a) / 20) - smoothstep((s - b) / 20)) }
    private fun height(s: Double) = 220.0 + 12.0 * sin(2 * PI * s / 600) + 0.01 * s + 1.5 * sin(2 * PI * s / 60)

    private val road = SyntheticRoad(::curvature, lengthM = 1_600.0, height = ::height)

    private fun sevenRuns(seed: Long = 1, tweak: (Int, SyntheticRoad.Run) -> SyntheticRoad.Run = { _, r -> r }): List<List<MappingFix>> {
        val rng = Random(seed)
        return (0 until 7).map { i ->
            road.drive(tweak(i, SyntheticRoad.Run(laneOffsetM = (i - 3) * 0.4, iTowStart = 100_000_000L + i * 1_000_000L)), rng)
        }
    }

    // ── Scoring ───────────────────────────────────────────────────────────────────────────

    private class Score(val lateralRms: Double, val elevationRms: Double, val curvatureRms: Double, val curvatureCorr: Double, val peakRatio: Double)

    /** The truth smoothed the same way the output is, so only noise and bias count as error. */
    private val truthKappa = WhittakerSmoother.smooth(road.kappa, WhittakerSmoother.lambdaFor(20.0, road.step))

    private fun score(track: ProcessedTrack, edgeM: Double = 40.0): Score {
        var hint = -1
        val js = track.stations.map { st ->
            road.nearest(road.frame.x(st.longitude), road.frame.y(st.latitude), hint).also { hint = it }
        }
        val sign = if (js.last() > js.first()) 1 else -1
        var lat = 0.0; var elev = 0.0; var kap = 0.0; var count = 0
        val outK = ArrayList<Double>(); val trueK = ArrayList<Double>()
        var peakOut = 0.0; var peakTrue = 0.0
        for ((i, st) in track.stations.withIndex()) {
            val j = js[i]
            if (j * road.step < edgeM || j * road.step > road.lengthM - edgeM) continue
            val px = road.frame.x(st.longitude); val py = road.frame.y(st.latitude)
            val nx = -sin(road.theta[j]); val ny = kotlin.math.cos(road.theta[j])
            lat += ((px - road.x[j]) * nx + (py - road.y[j]) * ny).let { it * it }
            elev += (st.elevationM - road.z[j]).let { it * it }
            val t = sign * truthKappa[j]
            kap += (st.curvaturePerM - t).let { it * it }
            outK.add(st.curvaturePerM); trueK.add(t)
            peakOut = max(peakOut, abs(st.curvaturePerM)); peakTrue = max(peakTrue, abs(t))
            count++
        }
        return Score(sqrt(lat / count), sqrt(elev / count), sqrt(kap / count), correlation(outK, trueK), peakOut / peakTrue)
    }

    private fun correlation(a: List<Double>, b: List<Double>): Double {
        val ma = a.average(); val mb = b.average()
        var ab = 0.0; var aa = 0.0; var bb = 0.0
        for (i in a.indices) { ab += (a[i] - ma) * (b[i] - mb); aa += (a[i] - ma) * (a[i] - ma); bb += (b[i] - mb) * (b[i] - mb) }
        return ab / sqrt(aa * bb)
    }

    /** What one raw run is worth: its own positions and heights against the truth, un-averaged. */
    private fun rawError(fixes: List<MappingFix>): Pair<Double, Double> {
        var hint = -1
        var lat = 0.0; var elev = 0.0
        for (f in fixes) {
            val px = road.frame.x(f.longitude); val py = road.frame.y(f.latitude)
            val j = road.nearest(px, py, hint).also { hint = it }
            val nx = -sin(road.theta[j]); val ny = kotlin.math.cos(road.theta[j])
            lat += ((px - road.x[j]) * nx + (py - road.y[j]) * ny).let { it * it }
            elev += (f.mslHeightM - road.z[j]).let { it * it }
        }
        return sqrt(lat / fixes.size) to sqrt(elev / fixes.size)
    }

    // ── Smoother ──────────────────────────────────────────────────────────────────────────

    @Test
    fun `smoother leaves a straight line exactly alone`() {
        val y = DoubleArray(200) { 3.0 + 0.5 * it }
        val s = WhittakerSmoother.smooth(y, 500.0)
        for (i in y.indices) assertEquals(y[i], s[i], 1e-6)
    }

    @Test
    fun `smoother response is one half at the chosen wavelength`() {
        val wavelength = 30.0
        val y = DoubleArray(2_000) { sin(2 * PI * it / wavelength) }
        val s = WhittakerSmoother.smooth(y, WhittakerSmoother.lambdaFor(wavelength, 1.0))
        val amp = (500 until 1_500).maxOf { abs(s[it]) }
        assertEquals(0.5, amp, 0.02)
    }

    @Test
    fun `smoother keeps a long bend and removes short noise`() {
        val rng = Random(7)
        val truth = DoubleArray(1_000) { 20.0 * sin(2 * PI * it / 400.0) }
        val noisy = DoubleArray(1_000) { truth[it] + rng.nextGaussian() * 0.5 }
        val s = WhittakerSmoother.smooth(noisy, WhittakerSmoother.lambdaFor(20.0, 1.0))
        val before = sqrt((100 until 900).sumOf { (noisy[it] - truth[it]).let { d -> d * d } } / 800)
        val after = sqrt((100 until 900).sumOf { (s[it] - truth[it]).let { d -> d * d } } / 800)
        assertTrue("noise $before -> $after", after < before / 3)
        // The bend's amplitude survives (a 15-sample moving average would flatten the same bend more).
        assertEquals(20.0, (100 until 900).maxOf { abs(s[it]) }, 0.5)
    }

    @Test
    fun `missing samples are bridged and an empty series stays empty`() {
        val y = DoubleArray(100) { 2.0 * it }
        for (i in 40 until 60) y[i] = Double.NaN
        val s = WhittakerSmoother.smooth(y, 50.0)
        for (i in 40 until 60) assertEquals(2.0 * i, s[i], 0.05)
        assertTrue(WhittakerSmoother.smooth(DoubleArray(10) { Double.NaN }, 5.0).all { it.isNaN() })
    }

    @Test
    fun `a periodic smooth has no seam and keeps a straight line's slope across it`() {
        // A loop sampled start to end: the last sample is the first one again.
        val n = 600
        val y = DoubleArray(n + 1) { sin(2 * PI * (it % n) / n) * 10 }
        val s = WhittakerSmoother.smoothPeriodic(y, 20.0, 1.0)
        assertEquals(s[0], s[n], 1e-6)
        assertEquals(y[0], s[0], 0.1)
        // A circle of positions: the step into the seam and the step out of it must match. The old wrap
        // repeated the seam point, which doubled one of them.
        val ring = DoubleArray(n + 1) { 100 * kotlin.math.cos(2 * PI * (it % n) / n) }
        val r = WhittakerSmoother.smoothPeriodic(ring, 20.0, 1.0)
        assertEquals(abs(r[n] - r[n - 1]), abs(r[1] - r[0]), 0.02)
    }

    // ── Pipeline on the synthetic road ────────────────────────────────────────────────────

    @Test
    fun `seven passes recover the road far better than any single pass`() {
        val runs = sevenRuns()
        val track = TrackProcessor.process(runs)!!
        val score = score(track)
        val (rawLat, rawElev) = rawError(runs[3])
        println("single run: lateral ${"%.2f".format(rawLat)} m, height ${"%.2f".format(rawElev)} m")
        println("7 passes:   lateral ${"%.2f".format(score.lateralRms)} m, height ${"%.2f".format(score.elevationRms)} m, " +
            "curvature rms ${"%.5f".format(score.curvatureRms)} corr ${"%.3f".format(score.curvatureCorr)} peak ${"%.2f".format(score.peakRatio)}")
        assertEquals(7, track.passCount)
        // Each run carries its own slow position error (0.8 m per axis here), so seven of them cannot
        // do better than about 0.8 / sqrt(7) = 0.3 m however they are combined: that is the floor.
        assertTrue("lateral ${score.lateralRms} vs raw $rawLat", score.lateralRms < 0.7 * rawLat)
        assertTrue("lateral ${score.lateralRms}", score.lateralRms < 0.45)
        assertTrue("height ${score.elevationRms} vs raw $rawElev", score.elevationRms < 0.6 * rawElev)
    }

    @Test
    fun `curvature follows the real bends and does not shorten them`() {
        val score = score(TrackProcessor.process(sevenRuns())!!)
        assertTrue("correlation ${score.curvatureCorr}", score.curvatureCorr > 0.95)
        assertTrue("peak ratio ${score.peakRatio}", score.peakRatio in 0.85..1.15)
        assertTrue("rms ${score.curvatureRms}", score.curvatureRms < 0.004)
    }

    @Test
    fun `curvature from the Doppler heading beats curvature differenced from raw positions`() {
        val runs = sevenRuns()
        val track = TrackProcessor.process(runs)!!
        assertTrue("heading share ${track.headingBasedShare}", track.headingBasedShare > 0.9)
        // The naive way: second difference of one run's raw positions over about 10 m.
        val f = runs[3]
        val xs = f.map { road.frame.x(it.longitude) }; val ys = f.map { road.frame.y(it.latitude) }
        val naive = (50 until f.size - 50).map { i ->
            val a1 = Math.atan2(ys[i] - ys[i - 5], xs[i] - xs[i - 5]); val a2 = Math.atan2(ys[i + 5] - ys[i], xs[i + 5] - xs[i])
            val d = Math.atan2(sin(a2 - a1), kotlin.math.cos(a2 - a1))
            d / hypot(xs[i + 5] - xs[i - 5], ys[i + 5] - ys[i - 5]) * 2
        }
        val naiveRms = sqrt(naive.sumOf { it * it } / naive.size)
        val s = score(track)
        println("naive raw-position curvature rms ${"%.4f".format(naiveRms)}  vs  processed error ${"%.5f".format(s.curvatureRms)}")
        assertTrue(s.curvatureRms < naiveRms / 5)
    }

    @Test
    fun `a pass driven the other way, and a few that wander, do not move the result`() {
        val clean = score(TrackProcessor.process(sevenRuns())!!)
        val mixed = score(
            TrackProcessor.process(
                sevenRuns { i, r ->
                    when (i) {
                        1, 5 -> SyntheticRoad.Run(laneOffsetM = r.laneOffsetM, reverse = true, iTowStart = r.iTowStart)
                        2 -> SyntheticRoad.Run(laneOffsetM = r.laneOffsetM, spikes = true, iTowStart = r.iTowStart)
                        else -> r
                    }
                }
            )!!
        )
        println("clean lateral ${"%.2f".format(clean.lateralRms)} height ${"%.2f".format(clean.elevationRms)};  mixed lateral ${"%.2f".format(mixed.lateralRms)} height ${"%.2f".format(mixed.elevationRms)}")
        assertTrue(mixed.lateralRms < clean.lateralRms + 0.35)
        assertTrue(mixed.elevationRms < clean.elevationRms + 0.8)
        assertTrue(mixed.curvatureCorr > 0.93)
    }

    @Test
    fun `a pass the quality gate rejects is simply left out`() {
        val rng = Random(3)
        val good = sevenRuns()
        val poor = road.drive(SyntheticRoad.Run(laneOffsetM = 20.0, hAccM = 6.0, iTowStart = 400_000_000), rng)
        val track = TrackProcessor.process(good + listOf(poor))!!
        assertEquals(7, track.passCount)
    }

    @Test
    fun `a stale first fix far from the road does not become part of it`() {
        val runs = sevenRuns().toMutableList()
        val first = runs[0]
        val stale = first[0].copy(latitude = first[0].latitude + 0.01, iTowMs = first[0].iTowMs - 54_000)
        runs[0] = listOf(stale) + first
        val track = TrackProcessor.process(runs)!!
        assertEquals(7, track.passCount)
        assertTrue(score(track).lateralRms < 1.0)
    }

    @Test
    fun `a dropout longer than the limit splits a pass in two instead of bridging it`() {
        val runs = sevenRuns().toMutableList()
        val cut = runs[2]
        val gapStart = cut.size / 2
        // Remove 5 s: 125 fixes at 25 Hz, ending the pass there and starting another.
        runs[2] = cut.take(gapStart) + cut.drop(gapStart + 125)
        val track = TrackProcessor.process(runs)!!
        assertEquals(8, track.passCount)
    }

    @Test
    fun `a stretch only one run covered is reported as thin where it starts`() {
        val rng = Random(5)
        val runs = (0 until 6).map { i ->
            road.drive(
                SyntheticRoad.Run(laneOffsetM = (i - 2) * 0.4, toM = if (i == 0) 1_600.0 else 1_000.0, iTowStart = 100_000_000L + i * 1_000_000L),
                rng
            )
        }
        val track = TrackProcessor.process(runs)!!
        val thin = track.weakSpans.filter { WeakReason.FEW_PASSES in it.reasons }
        assertTrue("spans ${track.weakSpans}", thin.isNotEmpty())
        val span = thin.maxByOrNull { it.toM - it.fromM }!!
        assertEquals(1_000.0, span.fromM, 40.0)
        assertTrue(span.toM > 1_500.0)
        // And the well-covered stretch is not.
        assertTrue(track.weakSpans.none { it.toM < 900.0 && WeakReason.FEW_PASSES in it.reasons })
    }

    @Test
    fun `a single pass still gives a smooth line, with every station marked thin`() {
        val track = TrackProcessor.process(listOf(sevenRuns()[3]))!!
        assertEquals(1, track.passCount)
        assertTrue(track.weakSpans.any { WeakReason.FEW_PASSES in it.reasons && it.toM - it.fromM > 1_000.0 })
        assertTrue(score(track).curvatureCorr > 0.85)
    }

    @Test
    fun `nothing usable gives no track`() {
        assertNull(TrackProcessor.process(emptyList()))
        assertNull(TrackProcessor.process(listOf(sevenRuns()[0].take(10))))
    }

    @Test
    fun `recordings from different days average each day's own height error out`() {
        // Each day has an error all its runs share (here +3.0 m and -2.5 m). Within one day it cannot be
        // told from the road; across days it can, because the two days disagree.
        fun day(common: Double, seed: Long) = (0 until 4).map { i ->
            road.drive(
                SyntheticRoad.Run(laneOffsetM = (i - 2) * 0.4, commonHeightM = common, iTowStart = 100_000_000L + i * 1_000_000L),
                Random(seed + i)
            )
        }
        val dayA = day(3.0, 100)
        val dayB = day(-2.5, 200)
        val alone = listOf(dayA, dayB).map { score(TrackProcessor.process(it)!!).elevationRms }
        val together = score(TrackProcessor.process(dayA + dayB)!!)
        println("height error: day A alone ${"%.2f".format(alone[0])} m, day B alone ${"%.2f".format(alone[1])} m, both ${"%.2f".format(together.elevationRms)} m")
        assertTrue("both ${together.elevationRms} vs alone $alone", together.elevationRms < 0.5 * alone.min())
        assertTrue(together.lateralRms < 0.5)
    }

    // ── Height: reference fusion ──────────────────────────────────────────────────────────

    @Test
    fun `a lidar reference fixes the level the receiver cannot, and the receiver keeps the detail`() {
        val rng = Random(11)
        val withoutRef = TrackProcessor.process(sevenRuns())!!

        // Lidar: right on average but noisy under trees, and 40 m off in datum (ellipsoid height).
        val datum = 40.0
        val noise = DoubleArray(road.n) { rng.nextGaussian() * 1.0 }
        val lidar = ElevationReference { lat, lon ->
            val j = road.nearest(road.frame.x(lon), road.frame.y(lat))
            road.z[j] + noise[j] + datum
        }
        val withRef = TrackProcessor.process(sevenRuns(), ProcessingConfig(reference = lidar))!!

        // The reported datum offset is the difference the user needs to see: ~40 m plus the receiver's own bias.
        assertEquals(datum, withRef.referenceOffsetM!!, 3.0)
        // Judged in the reference's datum: the fused height follows the lidar's level.
        var err = 0.0; var count = 0
        var hint = -1
        for (st in withRef.stations) {
            val j = road.nearest(road.frame.x(st.longitude), road.frame.y(st.latitude), hint).also { hint = it }
            if (j * road.step < 40 || j * road.step > road.lengthM - 40) continue
            err += (st.elevationM - (road.z[j] + datum)).let { it * it }; count++
        }
        val fusedRms = sqrt(err / count)
        println("fused height vs truth (reference datum): ${"%.2f".format(fusedRms)} m; recording alone ${"%.2f".format(score(withoutRef).elevationRms)} m")
        assertTrue("fused $fusedRms", fusedRms < 1.2)
        assertNull(withoutRef.referenceOffsetM)
    }

    // ── A circuit ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `laps of a circuit are cut at the start gate and the seam is smooth`() {
        // A rounded loop: two straights and two half-circles, about 1.1 km round.
        val radius = 80.0
        val straight = 300.0
        val half = PI * radius
        val loopLength = 2 * straight + 2 * half
        // The start gate sits in the middle of a straight, where the curvature really is zero on both
        // sides of the seam (at a bend's end it would jump there in the truth, whatever the processing does).
        fun loopKappa(s0: Double): Double {
            val s = (s0 + straight / 2) % loopLength
            return when {
                s < straight -> 0.0
                s < straight + half -> 1 / radius
                s < 2 * straight + half -> 0.0
                else -> 1 / radius
            }
        }
        val loop = SyntheticRoad({ loopKappa(it) }, loopLength, { 200.0 + 6.0 * sin(2 * PI * it / loopLength) })
        val rng = Random(9)
        // One session, five laps: the road repeated, start gate at its beginning.
        val laps = ArrayList<MappingFix>()
        var tow = 100_000_000L
        for (lap in 0 until 5) {
            val one = loop.drive(SyntheticRoad.Run(laneOffsetM = (lap - 2) * 0.4, iTowStart = tow, positionBiasM = 0.6), rng)
            laps += one
            tow = one.last().iTowMs + 40
        }
        val track = TrackProcessor.process(listOf(laps), ProcessingConfig(closed = true))!!
        println("circuit: ${track.passCount} laps, ${"%.0f".format(track.lengthM)} m, true ${"%.0f".format(loopLength)} m")
        assertTrue("laps ${track.passCount}", track.passCount in 4..5)
        assertEquals(loopLength, track.lengthM, loopLength * 0.03)
        // Against the truth, all the way round and in particular across the seam.
        val truth = WhittakerSmoother.smoothPeriodic(loop.kappa, 20.0, loop.step)
        val js = track.stations.map { loop.nearest(loop.frame.x(it.longitude), loop.frame.y(it.latitude)) }
        val sign = if (js[200] > js[100]) 1 else -1
        var sq = 0.0
        var worstAtSeam = 0.0
        for ((i, st) in track.stations.withIndex()) {
            val e = abs(st.curvaturePerM - sign * truth[js[i]])
            sq += e * e
            if (st.sM < 25 || st.sM > track.lengthM - 25) worstAtSeam = max(worstAtSeam, e)
        }
        val rms = sqrt(sq / track.stations.size)
        println("circuit curvature rms ${"%.5f".format(rms)}, worst within 25 m of the seam ${"%.5f".format(worstAtSeam)}")
        assertTrue("circuit rms $rms", rms < 0.002)
        assertTrue("seam worst $worstAtSeam", worstAtSeam < 0.004)
        // Curvature does not jump at the seam: the first and last stations are the same place.
        val seam = abs(track.stations.first().curvaturePerM - track.stations.last().curvaturePerM)
        assertTrue("seam jump $seam", seam < 0.004)
        assertTrue(track.closed)
    }
}
