package com.example.trackpro.mapping.processing

import com.example.trackpro.mapping.FixVerdict
import com.example.trackpro.mapping.MappingFix
import kotlin.math.PI
import kotlin.math.hypot

/**
 * One continuous drive along the road: one lap of a circuit, or one run of a road. Everything is
 * in the local metric frame, heading in mathematical radians (east 0, counter-clockwise positive;
 * the receiver reports compass degrees), NaN where a value is not trustworthy.
 */
internal class Pass(
    val x: DoubleArray,
    val y: DoubleArray,
    val z: DoubleArray,
    val zVar: DoubleArray,
    val hVar: DoubleArray,
    val speed: DoubleArray,
    val heading: DoubleArray,
    val headVar: DoubleArray,
    /** Seconds since the pass's first fix, from the receiver's own time of week. */
    val tSec: DoubleArray,
    val role: PassRole = PassRole.CENTER
) {
    val size: Int get() = x.size

    fun lengthM(): Double {
        var sum = 0.0
        for (i in 1 until size) sum += hypot(x[i] - x[i - 1], y[i] - y[i - 1])
        return sum
    }
}

private const val WEEK_MS = 604_800_000L
private const val MIN_FIXES = 20

/**
 * Cuts the recordings into passes: keeps only fixes the quality gate accepts, ends a pass where
 * the stream goes quiet or the position jumps (the stale first sample the pre-mapping sessions
 * stored sat 1.1 km from the rest), and, for a circuit, at every crossing of the start gate.
 */
internal fun buildPasses(
    sessions: List<List<MappingFix>>, frame: LocalFrame, cfg: ProcessingConfig, roles: List<PassRole>? = null
): List<Pass> {
    val passes = ArrayList<Pass>()
    var gate: StartGate? = null

    for ((sessionIndex, session) in sessions.withIndex()) {
        val role = roles?.get(sessionIndex) ?: PassRole.CENTER
        val fixes = session.filter { cfg.gate.judge(it) == FixVerdict.OK }
        val n = fixes.size
        if (n < MIN_FIXES) continue
        val xs = DoubleArray(n) { frame.x(fixes[it].longitude) }
        val ys = DoubleArray(n) { frame.y(fixes[it].latitude) }

        val segmentStarts = ArrayList<Int>().apply { add(0) }
        for (i in 1 until n) {
            val dt = Math.floorMod(fixes[i].iTowMs - fixes[i - 1].iTowMs, WEEK_MS)
            val dist = hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            val v = (fixes[i].groundSpeedMps + fixes[i - 1].groundSpeedMps) / 2
            val backwards = dt > WEEK_MS / 2
            val gap = dt > cfg.maxGapMs
            val jump = dist > maxOf(20.0, 2.5 * v * dt / 1000.0 + 8.0)
            if (backwards || gap || jump) segmentStarts.add(i)
        }
        segmentStarts.add(n)

        for (s in 0 until segmentStarts.size - 1) {
            val a = segmentStarts[s]
            val b = segmentStarts[s + 1]
            if (b - a < MIN_FIXES) continue
            if (cfg.closed) {
                if (gate == null) gate = StartGate.at(xs, ys, a, b)
                val g = gate
                if (g == null) {
                    addPass(passes, fixes, xs, ys, a, b - 1, cfg, role)
                } else {
                    for ((from, to) in g.laps(xs, ys, a, b)) addPass(passes, fixes, xs, ys, from, to, cfg, role)
                }
            } else {
                addPass(passes, fixes, xs, ys, a, b - 1, cfg, role)
            }
        }
    }
    return passes
}

private fun addPass(
    out: MutableList<Pass>, fixes: List<MappingFix>, xs: DoubleArray, ys: DoubleArray,
    from: Int, toInclusive: Int, cfg: ProcessingConfig, role: PassRole
) {
    val n = toInclusive - from + 1
    if (n < MIN_FIXES) return
    val pass = Pass(
        x = DoubleArray(n) { xs[from + it] },
        y = DoubleArray(n) { ys[from + it] },
        z = DoubleArray(n) { fixes[from + it].mslHeightM },
        zVar = DoubleArray(n) { maxOf(fixes[from + it].vAccM, MIN_V_ACC).let { v -> v * v } },
        hVar = DoubleArray(n) { maxOf(fixes[from + it].hAccM, MIN_H_ACC).let { v -> v * v } },
        speed = DoubleArray(n) { fixes[from + it].groundSpeedMps },
        heading = DoubleArray(n) {
            val f = fixes[from + it]
            // Course over ground means nothing at a crawl, or when the receiver says it is unsure.
            if (f.groundSpeedMps >= MIN_HEADING_SPEED && f.headingAccDeg <= MAX_HEADING_ACC_DEG) {
                PI / 2 - Math.toRadians(f.headingDeg)
            } else {
                Double.NaN
            }
        },
        headVar = DoubleArray(n) { maxOf(Math.toRadians(fixes[from + it].headingAccDeg), MIN_HEAD_ACC_RAD).let { v -> v * v } },
        tSec = DoubleArray(n).also { t ->
            for (i in 1 until n) {
                t[i] = t[i - 1] + Math.floorMod(fixes[from + i].iTowMs - fixes[from + i - 1].iTowMs, WEEK_MS) / 1000.0
            }
        },
        role = role
    )
    if (pass.lengthM() >= cfg.minPassLengthM) out.add(pass)
}

private const val MIN_V_ACC = 0.3
private const val MIN_H_ACC = 0.1
private const val MIN_HEADING_SPEED = 2.0
private const val MAX_HEADING_ACC_DEG = 10.0
private val MIN_HEAD_ACC_RAD = Math.toRadians(0.5)

/**
 * The line across the track where a lap starts and ends: through the first fix, square to the
 * direction of travel. A lap is the stretch between two crossings in the direction of travel.
 */
internal class StartGate private constructor(
    private val ox: Double, private val oy: Double, private val ux: Double, private val uy: Double
) {
    private fun along(x: Double, y: Double) = (x - ox) * ux + (y - oy) * uy
    private fun across(x: Double, y: Double) = -(x - ox) * uy + (y - oy) * ux

    /** Index ranges (first, last inclusive) of whole laps within [from, to). */
    fun laps(xs: DoubleArray, ys: DoubleArray, from: Int, to: Int): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var lapStart = if (hypot(xs[from] - ox, ys[from] - oy) < GATE_HALF_WIDTH_M) from else -1
        for (i in from + 1 until to) {
            val before = along(xs[i - 1], ys[i - 1])
            val now = along(xs[i], ys[i])
            if (before < 0 && now >= 0 && kotlin.math.abs(across(xs[i], ys[i])) < GATE_HALF_WIDTH_M) {
                if (lapStart >= 0) out.add(lapStart to i)
                lapStart = i
            }
        }
        return out
    }

    companion object {
        private const val GATE_HALF_WIDTH_M = 25.0

        /** Null when the segment never travels far enough from its first fix to give a direction. */
        fun at(xs: DoubleArray, ys: DoubleArray, from: Int, to: Int): StartGate? {
            for (j in from + 1 until to) {
                val d = hypot(xs[j] - xs[from], ys[j] - ys[from])
                if (d >= 15.0) {
                    return StartGate(xs[from], ys[from], (xs[j] - xs[from]) / d, (ys[j] - ys[from]) / d)
                }
            }
            return null
        }
    }
}
