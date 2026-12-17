package com.example.trackpro

import com.example.trackpro.mapping.MappingFix
import com.example.trackpro.mapping.processing.LocalFrame
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A road whose shape and height are known exactly, and a driver-and-receiver model that records
 * it the way the 2026-12 phone data says a single-band receiver does: a clean relative path, but
 * an offset of its own for every run, a slow height drift of several metres, and the odd spike.
 * That is what lets the processing be judged against the truth instead of against itself.
 */
class SyntheticRoad(
    /** Curvature (1/m, left positive) as a function of distance along the road. */
    curvature: (Double) -> Double,
    val lengthM: Double,
    /** Height above mean sea level as a function of distance along the road. */
    private val height: (Double) -> Double,
    val frame: LocalFrame = LocalFrame(47.09, 17.53)
) {
    val step = 0.1
    val n = (lengthM / step).toInt() + 1
    val x = DoubleArray(n)
    val y = DoubleArray(n)
    val theta = DoubleArray(n)
    val kappa = DoubleArray(n) { curvature(it * step) }
    val z = DoubleArray(n) { height(it * step) }

    init {
        for (i in 1 until n) {
            theta[i] = theta[i - 1] + 0.5 * (kappa[i] + kappa[i - 1]) * step
            x[i] = x[i - 1] + cos(0.5 * (theta[i] + theta[i - 1])) * step
            y[i] = y[i - 1] + sin(0.5 * (theta[i] + theta[i - 1])) * step
        }
    }

    private fun idx(s: Double) = (s / step).toInt().coerceIn(0, n - 1)

    /** Truth at the road point nearest to ([px], [py]), searched near [hint] if given. */
    fun nearest(px: Double, py: Double, hint: Int = -1): Int {
        val lo = if (hint < 0) 0 else maxOf(0, hint - 2_000)
        val hi = if (hint < 0) n - 1 else minOf(n - 1, hint + 2_000)
        var best = lo
        var bestD = Double.MAX_VALUE
        for (i in lo..hi) {
            val d = hypot(px - x[i], py - y[i])
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    class Run(
        val laneOffsetM: Double = 0.0,
        /** Lane offset that varies along the road (a track that widens); wins over [laneOffsetM]. */
        val laneOffsetFn: ((Double) -> Double)? = null,
        /** Std dev of the receiver's own slowly varying position error, per axis. */
        val positionBiasM: Double = 0.8,
        val positionNoiseM: Double = 0.15,
        /** Std dev of this run's constant height offset. */
        val heightOffsetM: Double = 2.0,
        /** Amplitude of this run's slow height drift. */
        val heightDriftM: Double = 3.0,
        val heightNoiseM: Double = 0.4,
        /** Height error shared by every run of one day (the sky, the atmosphere), added to all of them. */
        val commonHeightM: Double = 0.0,
        val spikes: Boolean = false,
        val reverse: Boolean = false,
        val fromM: Double = 0.0,
        val toM: Double = Double.NaN,
        val hAccM: Double = 1.2,
        val vAccM: Double = 2.0,
        val headingNoiseDeg: Double = 1.0,
        val speedNoiseMps: Double = 0.05,
        /** Receiver time of week of the first fix, ms. */
        val iTowStart: Long = 100_000_000
    )

    /** One drive of the road under [run], as the fixes a 25 Hz receiver would log. */
    fun drive(run: Run, rng: Random): List<MappingFix> {
        val end = if (run.toM.isNaN()) lengthM else run.toM
        // Slowly varying errors: a few random sinusoids each, so no two runs share them.
        fun slow(amplitude: Double, minWavelength: Double, maxWavelength: Double): (Double) -> Double {
            val parts = List(3) {
                Triple(rng.nextDouble() * 2 * PI, minWavelength + rng.nextDouble() * (maxWavelength - minWavelength), rng.nextGaussian())
            }
            return { s -> amplitude * parts.sumOf { (ph, wl, a) -> a * sin(2 * PI * s / wl + ph) } / 1.7 }
        }
        val biasX = slow(run.positionBiasM, 100.0, 300.0)
        val biasY = slow(run.positionBiasM, 100.0, 300.0)
        val driftZ = slow(run.heightDriftM, 300.0, 900.0)
        val offsetZ = rng.nextGaussian() * run.heightOffsetM
        val wander = slow(0.3, 80.0, 200.0)
        val spikeAt = if (run.spikes) run.fromM + (end - run.fromM) * (0.3 + 0.4 * rng.nextDouble()) else Double.NaN

        val out = ArrayList<MappingFix>()
        var s = if (run.reverse) end else run.fromM
        var tow = run.iTowStart
        while (if (run.reverse) s > run.fromM else s < end) {
            val i = idx(s)
            val v = 18.0 + 6.0 * sin(2 * PI * s / 350.0)
            val lane = (run.laneOffsetFn?.invoke(s) ?: run.laneOffsetM) + wander(s)
            val nx = -sin(theta[i]); val ny = cos(theta[i])
            val px = x[i] + lane * nx + biasX(s) + rng.nextGaussian() * run.positionNoiseM
            val py = y[i] + lane * ny + biasY(s) + rng.nextGaussian() * run.positionNoiseM
            var zz = z[i] + offsetZ + run.commonHeightM + driftZ(s) + rng.nextGaussian() * run.heightNoiseM
            if (!spikeAt.isNaN() && abs(s - spikeAt) < 30.0) zz -= 25.0 // the s59 kind: 40 m dips for a few seconds
            val travel = if (run.reverse) theta[i] + PI else theta[i]
            val compass = Math.floorMod(((90.0 - Math.toDegrees(travel) + rng.nextGaussian() * run.headingNoiseDeg) * 100).toLong(), 36_000L) / 100.0
            out.add(
                MappingFix(
                    iTowMs = tow, utcMillis = null,
                    latitude = frame.latitude(py), longitude = frame.longitude(px),
                    ellipsoidHeightM = zz + 40.0, mslHeightM = zz,
                    hAccM = run.hAccM, vAccM = run.vAccM,
                    velNorthMps = 0.0, velEastMps = 0.0, velDownMps = 0.0,
                    groundSpeedMps = v + rng.nextGaussian() * run.speedNoiseMps,
                    headingDeg = compass, speedAccMps = 0.1, headingAccDeg = 1.5,
                    pDop = 1.1, fixType = 3, numSv = 14, gnssFixOk = true
                )
            )
            tow += 40
            s += (if (run.reverse) -v else v) * 0.04
        }
        return out
    }
}
