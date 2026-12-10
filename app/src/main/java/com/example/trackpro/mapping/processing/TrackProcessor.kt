package com.example.trackpro.mapping.processing

import com.example.trackpro.mapping.MappingFix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Turns recordings of a road into one centreline: its shape, its height, how tight each bend is,
 * and where the data is too thin to trust.
 *
 * What it relies on, in order of how much each recovers (the numbers are from the 2026-12 phone
 * recordings, see docs/track-mapping-logger-options.md):
 *
 *  - **Many passes.** The receiver's relative path is clean (0.1 to 0.2 m scatter on a straight on
 *    a good run) but each run carries its own offset and its own slow height drift, tens of metres
 *    on a bad one. Passes are compared at every station; the consensus is a robust median, so a
 *    pass that wanders is outvoted instead of averaged in.
 *  - **Per-pass drift removal.** The slow height error of each pass, separated from the shared
 *    road profile by the other passes, is subtracted. It cannot be separated with one pass.
 *  - **Doppler heading.** The receiver's velocity-derived course is far cleaner than the second
 *    difference of noisy positions, so bend sharpness comes from heading change along the road.
 *  - **Curvature-minimising smoothing** ([WhittakerSmoother]) instead of a moving average, which
 *    shortens every bend.
 *  - **Optional lidar/DEM reference** for the long-wave height, which no single-band receiver can
 *    deliver on its own: the recording supplies the detail, the reference the level.
 */
object TrackProcessor {

    /**
     * [sessions] are the recordings in arrival order, each a list of fixes. Returns null if no
     * pass of usable length could be cut from them.
     */
    fun process(
        sessions: List<List<MappingFix>>,
        cfg: ProcessingConfig = ProcessingConfig(),
        /** What each session is: one per session, or none for all centre passes. */
        roles: List<PassRole>? = null
    ): ProcessedTrack? {
        require(roles == null || roles.size == sessions.size) { "One role per session" }
        val first = sessions.asSequence().flatten()
            .firstOrNull { cfg.gate.judge(it) == com.example.trackpro.mapping.FixVerdict.OK } ?: return null
        val frame = LocalFrame(first.latitude, first.longitude)
        val passes = buildPasses(sessions, frame, cfg, roles)
        if (passes.isEmpty()) return null

        // The centreline follows the centre passes alone: a pass driven at an edge is an offset path,
        // with a different radius in every bend. If only edges were driven, they are all there is.
        val linePasses = passes.filter { it.role == PassRole.CENTER }.ifEmpty { passes }
        var ref = initialReference(linePasses, cfg) ?: return null
        repeat(cfg.iterations) {
            val samples = linePasses.mapNotNull { samplePass(it, ref, cfg) }
            if (samples.isEmpty()) return null
            ref = refine(ref, samples, cfg).first
        }
        val lineSamples = linePasses.mapNotNull { samplePass(it, ref, cfg) }
        if (lineSamples.isEmpty()) return null
        // Height is the same road whichever side it was driven on, so every pass counts for it.
        val allSamples = passes.mapNotNull { samplePass(it, ref, cfg) }
        return finish(frame, ref, lineSamples, allSamples, cfg)
    }

    // ── The working centreline ────────────────────────────────────────────────────────────

    /** The centreline on an even grid, in the local frame. A grid index times [step] is "s". */
    internal class Centerline(val x: DoubleArray, val y: DoubleArray, val step: Double, closed: Boolean, shapeWavelengthM: Double) {
        val size: Int get() = x.size

        /** Direction of each segment, mathematical radians, unwrapped so a full loop adds 2*pi. */
        val segAngle = DoubleArray(max(0, size - 1))

        /** Smoothed direction at each station, unwrapped, used as the heading datum. */
        val theta: DoubleArray

        init {
            for (k in 0 until size - 1) {
                var a = atan2(y[k + 1] - y[k], x[k + 1] - x[k])
                if (k > 0) a = unwrapNear(a, segAngle[k - 1])
                segAngle[k] = a
            }
            val atStations = DoubleArray(size) { k ->
                when {
                    size < 2 -> 0.0
                    k == 0 -> segAngle[0]
                    k == size - 1 -> segAngle[size - 2]
                    else -> (segAngle[k - 1] + segAngle[k]) / 2
                }
            }
            theta = smoothAngles(atStations, closed, shapeWavelengthM, step)
        }

        fun normalX(k: Int): Double = -sin(angleAt(k))
        fun normalY(k: Int): Double = cos(angleAt(k))
        private fun angleAt(k: Int) = theta[k.coerceIn(0, size - 1)]

        fun thetaAt(s: Double): Double {
            val f = (s / step).coerceIn(0.0, (size - 1).toDouble())
            val k = min(f.toInt(), size - 2)
            val t = f - k
            return theta[k] * (1 - t) + theta[k + 1] * t
        }

        class Hit(val s: Double, val n: Double, val dist: Double, val seg: Int)

        /** Nearest point on segments [lo, hi]; n is the signed distance, left of travel positive. */
        fun project(px: Double, py: Double, lo: Int, hi: Int): Hit? {
            var best: Hit? = null
            for (k in max(0, lo)..min(size - 2, hi)) {
                val ax = x[k]; val ay = y[k]
                val dx = x[k + 1] - ax; val dy = y[k + 1] - ay
                val len2 = dx * dx + dy * dy
                if (len2 == 0.0) continue
                val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
                val cx = ax + t * dx; val cy = ay + t * dy
                val dist = hypot(px - cx, py - cy)
                if (best == null || dist < best.dist) {
                    val len = sqrt(len2)
                    val n = (dx / len) * (py - ay) - (dy / len) * (px - ax)
                    best = Hit((k + t) * step, n, dist, k)
                }
            }
            return best
        }
    }

    /**
     * The first draft of the centreline: the best single pass (longest, with the smallest receiver
     * error), laid out by integrating the Doppler speed rather than by summing noisy position
     * steps, then smoothed.
     */
    private fun initialReference(passes: List<Pass>, cfg: ProcessingConfig): Centerline? {
        val seed = passes.maxByOrNull { it.lengthM() / sqrt(median(it.hVar)) } ?: return null
        val n = seed.size
        val s = DoubleArray(n)
        val viaPositions = DoubleArray(n)
        for (i in 1 until n) {
            s[i] = s[i - 1] + 0.5 * (seed.speed[i] + seed.speed[i - 1]) * (seed.tSec[i] - seed.tSec[i - 1])
            viaPositions[i] = viaPositions[i - 1] + hypot(seed.x[i] - seed.x[i - 1], seed.y[i] - seed.y[i - 1])
        }
        // A speed channel that disagrees with the positions by more than a few percent is the
        // suspect one (a stuck value, a unit error): fall back to the positions.
        val arc = if (abs(s[n - 1] - viaPositions[n - 1]) <= 0.05 * viaPositions[n - 1]) s else viaPositions
        val total = arc[n - 1]
        val count = (total / cfg.stepM).toInt() + 1
        if (count < 8) return null
        val x = interpolate(arc, seed.x, count, cfg.stepM, Double.MAX_VALUE)
        val y = interpolate(arc, seed.y, count, cfg.stepM, Double.MAX_VALUE)
        if (cfg.closed) closeLoop(x, y, total)
        val sx = WhittakerSmoother.lowPass(x, cfg.shapeWavelengthM, cfg.stepM, cfg.closed)
        val sy = WhittakerSmoother.lowPass(y, cfg.shapeWavelengthM, cfg.stepM, cfg.closed)
        return Centerline(sx, sy, cfg.stepM, cfg.closed, cfg.shapeWavelengthM)
    }

    /**
     * A lap never ends exactly where it began: the receiver's own error differs between the two
     * moments by up to a metre or so. Smoothed as a loop, that step would turn into a kink at the
     * seam, so the gap is shared out evenly round the lap first, as in any loop closure. Only a
     * small gap is treated this way; a large one means it is not a closed loop at all.
     */
    private fun closeLoop(x: DoubleArray, y: DoubleArray, lengthM: Double) {
        val n = x.size
        val gx = x[n - 1] - x[0]
        val gy = y[n - 1] - y[0]
        if (hypot(gx, gy) > max(30.0, 0.05 * lengthM)) return
        for (i in 0 until n) {
            x[i] -= gx * i / (n - 1)
            y[i] -= gy * i / (n - 1)
        }
    }

    // ── One pass seen from the centreline ─────────────────────────────────────────────────

    /** A pass resampled onto the centreline's stations. NaN where the pass does not cover one. */
    internal class Sampled(
        val n: DoubleArray, val hVar: DoubleArray,
        val z: DoubleArray, val zVar: DoubleArray,
        val dpsi: DoubleArray, val psiVar: DoubleArray,
        val role: PassRole = PassRole.CENTER,
        /** Driven against the centreline's direction. */
        val reversed: Boolean = false
    )

    private fun samplePass(p: Pass, ref: Centerline, cfg: ProcessingConfig): Sampled? {
        val k = ref.size
        val direction = direction(p, ref) ?: return null
        val order = if (direction > 0) 0 until p.size else (p.size - 1) downTo 0

        val count = p.size
        val s = DoubleArray(count); val nn = DoubleArray(count); val hv = DoubleArray(count)
        val z = DoubleArray(count); val zv = DoubleArray(count)
        val dpsi = DoubleArray(count) { Double.NaN }; val pv = DoubleArray(count)
        var m = 0
        var seg = -1
        for (i in order) {
            var hit = if (seg < 0) ref.project(p.x[i], p.y[i], 0, k - 2)
            else ref.project(p.x[i], p.y[i], seg - BACK_WINDOW, seg + FORWARD_WINDOW)
            if (hit == null || hit.dist > REACQUIRE_DIST_M) hit = ref.project(p.x[i], p.y[i], 0, k - 2)
            if (hit == null || abs(hit.n) > cfg.maxLateralM) continue
            seg = hit.seg
            s[m] = hit.s; nn[m] = hit.n; hv[m] = p.hVar[i]
            z[m] = p.z[i]; zv[m] = p.zVar[i]
            val h = p.heading[i]
            if (!h.isNaN()) {
                // Travelling against the centreline's direction: the course points the other way along it.
                val along = if (direction > 0) h else h + PI
                dpsi[m] = wrapPi(along - ref.thetaAt(hit.s))
                pv[m] = p.headVar[i]
            }
            m++
        }
        if (m < MIN_SAMPLES) return null

        val keep = trimSeam(s, m, ref.size * ref.step)
        if (keep.last - keep.first + 1 < MIN_SAMPLES) return null
        // Running maximum: projection jitter must not make the progress step backwards.
        for (i in keep.first + 1..keep.last) if (s[i] < s[i - 1]) s[i] = s[i - 1]

        val idx = (keep.first..keep.last).toList()
        fun grid(values: DoubleArray, valid: (Int) -> Boolean = { true }): DoubleArray {
            val sel = idx.filter(valid)
            if (sel.size < 2) return DoubleArray(k) { Double.NaN }
            return interpolate(DoubleArray(sel.size) { s[sel[it]] }, DoubleArray(sel.size) { values[sel[it]] }, k, ref.step, MAX_INTERP_GAP_M)
        }
        return Sampled(
            n = grid(nn), hVar = grid(hv), z = grid(z), zVar = grid(zv),
            dpsi = grid(dpsi) { !dpsi[it].isNaN() }, psiVar = grid(pv) { !dpsi[it].isNaN() },
            role = p.role, reversed = direction < 0
        )
    }

    /** +1 if the pass runs along the centreline, -1 if against it, from points well clear of a loop's seam. */
    private fun direction(p: Pass, ref: Centerline): Int? {
        if (p.size < 15) return 1
        val a = ref.project(p.x[p.size / 10], p.y[p.size / 10], 0, ref.size - 2) ?: return null
        val b = ref.project(p.x[3 * p.size / 10], p.y[3 * p.size / 10], 0, ref.size - 2) ?: return null
        return if (b.s >= a.s) 1 else -1
    }

    /**
     * On a loop the first and last fixes sit at the gate, which is both the start and the end of
     * the centreline, so a fix there can project to the wrong end. Leading samples far ahead of the
     * ones that follow, and trailing ones far behind the ones before, are that mistake.
     */
    private fun trimSeam(s: DoubleArray, m: Int, length: Double): IntRange {
        var from = 0
        var to = m - 1
        val window = min(20, m / 2)
        val limit = max(100.0, length * 0.1)
        while (from < to && s[from] - median(s, from + 1, min(m, from + 1 + window)) > limit) from++
        while (to > from && median(s, max(from, to - window), to) - s[to] > limit) to--
        return from..to
    }

    // ── Consensus ─────────────────────────────────────────────────────────────────────────

    /** Moves the centreline to the (smoothed) consensus of the passes. Returns it with the offsets applied. */
    private fun refine(ref: Centerline, samples: List<Sampled>, cfg: ProcessingConfig): Pair<Centerline, DoubleArray> {
        val k = ref.size
        val raw = DoubleArray(k) { Double.NaN }
        // Only edge passes, on both sides: their offsets form two clusters, and the median of two
        // clusters sits on one of them. The line is the middle between the two sides' consensus.
        val left = samples.filter { sideOf(it) > 0 }
        val right = samples.filter { sideOf(it) < 0 }
        val edgesOnly = samples.none { sideOf(it) == 0 } && left.isNotEmpty() && right.isNotEmpty()
        for (i in 0 until k) {
            raw[i] = if (edgesOnly) {
                val a = consensus(left, i) { it.n[i] to 1.0 / it.hVar[i] }
                val b = consensus(right, i) { it.n[i] to 1.0 / it.hVar[i] }
                if (a.isNaN()) b else if (b.isNaN()) a else (a + b) / 2
            } else {
                consensus(samples, i) { it.n[i] to 1.0 / it.hVar[i] }
            }
        }
        if (cfg.closed) closeOffsets(raw)
        var offset = WhittakerSmoother.lowPass(raw, cfg.shapeWavelengthM, cfg.stepM, cfg.closed)
        if (offset.any { it.isNaN() }) offset = DoubleArray(k) { if (offset[it].isNaN()) 0.0 else offset[it] }
        val x = DoubleArray(k) { ref.x[it] + offset[it] * ref.normalX(it) }
        val y = DoubleArray(k) { ref.y[it] + offset[it] * ref.normalY(it) }
        return Centerline(x, y, ref.step, cfg.closed, cfg.shapeWavelengthM) to offset
    }

    /**
     * Each lap's start and end carry the receiver's error of that moment, so the offsets found at
     * the two ends of a loop differ by up to a metre even though it is one place. Left alone, a
     * periodic smooth turns that step into a kink in the line; it is shared out round the loop.
     */
    private fun closeOffsets(raw: DoubleArray) {
        val k = raw.size
        val head = raw.asSequence().take(CLOSURE_SPAN).filter { !it.isNaN() }.toList()
        val tail = raw.asSequence().drop(max(0, k - CLOSURE_SPAN)).filter { !it.isNaN() }.toList()
        if (head.isEmpty() || tail.isEmpty()) return
        val gap = tail.average() - head.average()
        if (abs(gap) > MAX_CLOSURE_OFFSET_M) return
        for (i in 0 until k) if (!raw[i].isNaN()) raw[i] -= gap * i / (k - 1)
    }

    private inline fun consensus(samples: List<Sampled>, station: Int, pick: (Sampled) -> Pair<Double, Double>): Double {
        val values = ArrayList<Double>(samples.size)
        val weights = ArrayList<Double>(samples.size)
        for (s in samples) {
            val (v, w) = pick(s)
            if (v.isNaN() || w.isNaN()) continue
            values.add(v); weights.add(w)
        }
        if (values.isEmpty()) return Double.NaN
        return weightedMedian(values, weights)
    }

    // ── The finished track ────────────────────────────────────────────────────────────────

    private fun finish(
        frame: LocalFrame, previous: Centerline, samples: List<Sampled>, all: List<Sampled>, cfg: ProcessingConfig
    ): ProcessedTrack {
        val (line, offset) = refine(previous, samples, cfg)
        val k = line.size
        val step = cfg.stepM
        val closed = cfg.closed

        // True arc length of the finished line (grid index is only the working parameter).
        val sM = DoubleArray(k)
        for (i in 1 until k) sM[i] = sM[i - 1] + hypot(line.x[i] - line.x[i - 1], line.y[i] - line.y[i - 1])

        // Lateral spread and observed extent of the passes about the centreline.
        val lateralSpread = DoubleArray(k) { Double.NaN }
        val left = DoubleArray(k) { Double.NaN }
        val right = DoubleArray(k) { Double.NaN }
        val passesAt = IntArray(k)
        for (i in 0 until k) {
            var count = 0
            var sum = 0.0; var sumSq = 0.0; var wSum = 0.0
            var lo = Double.POSITIVE_INFINITY; var hi = Double.NEGATIVE_INFINITY
            for (smp in samples) {
                val v = smp.n[i] - offset[i]
                if (v.isNaN()) continue
                count++
                val w = 1.0 / smp.hVar[i]
                wSum += w; sum += w * v; sumSq += w * v * v
                lo = min(lo, v); hi = max(hi, v)
            }
            passesAt[i] = count
            if (count >= 2) {
                val mean = sum / wSum
                lateralSpread[i] = sqrt(max(0.0, sumSq / wSum - mean * mean))
            }
            if (count >= 1) { right[i] = lo; left[i] = hi }
        }

        // Heading consensus and the two curvature estimates.
        val deltaRaw = DoubleArray(k) { Double.NaN }
        for (i in 0 until k) deltaRaw[i] = consensus(samples, i) { it.dpsi[i] to 1.0 / it.psiVar[i] }
        val headingCovered = deltaRaw.count { !it.isNaN() }
        val delta = if (headingCovered >= k / 2) {
            WhittakerSmoother.lowPass(deltaRaw, cfg.headingWavelengthM, step, closed)
        } else {
            DoubleArray(k) { Double.NaN }
        }
        val psi = DoubleArray(k) { if (delta[it].isNaN()) Double.NaN else previous.theta[it] + delta[it] }
        val lineAngles = anglesOf(line, closed)
        val m = max(2, (cfg.shapeWavelengthM / (2 * step)).roundToInt())
        val curvatureFromPositions = curvature(lineAngles, sM, m, closed)
        val curvatureFromHeading = if (headingCovered >= k / 2) curvature(psi, sM, m, closed) else null
        val curvature = DoubleArray(k) { curvatureFromHeading?.get(it)?.takeIf { v -> !v.isNaN() } ?: curvatureFromPositions[it] }
        val headingShare = if (curvatureFromHeading == null) 0.0
        else curvatureFromHeading.count { !it.isNaN() }.toDouble() / k

        // Height: per-pass drift out, consensus, smoothing, then the optional reference.
        val heights = fuseHeights(all, line, frame, cfg)
        val edges = edgeWidths(all, offset, cfg)

        val stations = List(k) { i ->
            val math = if (psi[i].isNaN()) lineAngles[i] else psi[i]
            TrackStation(
                sM = sM[i],
                latitude = frame.latitude(line.y[i]),
                longitude = frame.longitude(line.x[i]),
                x = line.x[i], y = line.y[i],
                elevationM = heights.z[i],
                headingDeg = Math.floorMod(((90.0 - Math.toDegrees(math)) * 1000).roundToInt(), 360_000) / 1000.0,
                curvaturePerM = curvature[i],
                passes = passesAt[i],
                lateralSpreadM = lateralSpread[i],
                elevationSpreadM = heights.spread[i],
                leftExtentM = left[i],
                rightExtentM = right[i],
                leftWidthM = edges.left[i],
                rightWidthM = edges.right[i]
            )
        }
        return ProcessedTrack(
            stations = stations,
            passCount = all.size,
            closed = closed,
            weakSpans = weakSpans(stations, cfg),
            referenceOffsetM = heights.referenceOffset,
            headingBasedShare = headingShare,
            leftEdgePasses = edges.leftPasses,
            rightEdgePasses = edges.rightPasses
        )
    }

    private class Edges(val left: DoubleArray, val right: DoubleArray, val leftPasses: Int, val rightPasses: Int)

    /**
     * How far each track edge is from the centreline. The edge passes' offsets from the finished
     * line, by robust consensus and light smoothing, plus half a car width: the antenna ran that far
     * inside the edge line. Only where an edge pass actually was; no value is invented between.
     */
    private fun edgeWidths(all: List<Sampled>, offset: DoubleArray, cfg: ProcessingConfig): Edges {
        val k = offset.size
        val left = all.filter { sideOf(it) > 0 }
        val right = all.filter { sideOf(it) < 0 }

        fun edge(group: List<Sampled>, sign: Int): DoubleArray {
            val none = DoubleArray(k) { Double.NaN }
            if (group.isEmpty()) return none
            val raw = DoubleArray(k) { i -> consensus(group, i) { (it.n[i] - offset[i]) to 1.0 / it.hVar[i] } }
            val smooth = WhittakerSmoother.lowPass(raw, cfg.edgeWavelengthM, cfg.stepM, cfg.closed)
            return DoubleArray(k) { i ->
                if (!hasDataNear(raw, i, EDGE_REACH)) Double.NaN
                else (sign * smooth[i] + cfg.vehicleWidthM / 2).takeIf { it >= 0.0 } ?: Double.NaN
            }
        }
        return Edges(edge(left, 1), edge(right, -1), left.size, right.size)
    }

    /**
     * +1: the pass was driven at the left of the centreline's direction, -1: at the right, 0: a centre
     * pass. A pass driven against the line has its own left on the line's right.
     */
    private fun sideOf(s: Sampled): Int {
        val driver = when (s.role) { PassRole.LEFT_EDGE -> 1; PassRole.RIGHT_EDGE -> -1; PassRole.CENTER -> 0 }
        return if (s.reversed) -driver else driver
    }

    private fun hasDataNear(values: DoubleArray, i: Int, reach: Int): Boolean {
        for (j in max(0, i - reach)..min(values.size - 1, i + reach)) if (!values[j].isNaN()) return true
        return false
    }

    private class Heights(val z: DoubleArray, val spread: DoubleArray, val referenceOffset: Double?)

    private fun fuseHeights(samples: List<Sampled>, line: Centerline, frame: LocalFrame, cfg: ProcessingConfig): Heights {
        val k = line.size
        val p = samples.size
        val step = cfg.stepM
        var drift = Array(p) { DoubleArray(k) }

        var consensus = DoubleArray(k)
        repeat(3) {
            consensus = DoubleArray(k) { i ->
                var num = 0.0; var den = 0.0
                for (j in 0 until p) {
                    val v = samples[j].z[i]
                    if (v.isNaN()) continue
                    val w = 1.0 / samples[j].zVar[i]
                    num += w * (v - drift[j][i]); den += w
                }
                if (den == 0.0) Double.NaN else num / den
            }
            if (p >= 2) {
                // Each pass's slow departure from the consensus is its own drift.
                val raw = Array(p) { j ->
                    DoubleArray(k) { i ->
                        val v = samples[j].z[i]
                        if (v.isNaN() || consensus[i].isNaN()) Double.NaN else v - consensus[i]
                    }
                }
                val slow = Array(p) { j ->
                    val smoothed = WhittakerSmoother.lowPass(raw[j], cfg.driftWavelengthM, step, cfg.closed)
                    DoubleArray(k) { i -> if (samples[j].z[i].isNaN()) Double.NaN else smoothed[i] }
                }
                // The common drift cannot be told from the road itself: remove only the part by
                // which passes differ from one another.
                drift = Array(p) { DoubleArray(k) }
                for (i in 0 until k) {
                    var sum = 0.0; var c = 0
                    for (j in 0 until p) if (!slow[j][i].isNaN()) { sum += slow[j][i]; c++ }
                    if (c == 0) continue
                    val mean = sum / c
                    for (j in 0 until p) if (!slow[j][i].isNaN()) drift[j][i] = slow[j][i] - mean
                }
            }
        }

        val spread = DoubleArray(k) { i ->
            var c = 0; var sumSq = 0.0
            for (j in 0 until p) {
                val v = samples[j].z[i]
                if (v.isNaN() || consensus[i].isNaN()) continue
                val r = v - drift[j][i] - consensus[i]
                sumSq += r * r; c++
            }
            if (c >= 2) sqrt(sumSq / (c - 1)) else Double.NaN
        }

        if (cfg.closed) {
            // The road is the same height where a lap ends as where it began; whatever the passes
            // disagree by there is left-over drift, shared out round the lap.
            val gap = consensus[k - 1] - consensus[0]
            if (!gap.isNaN() && abs(gap) < MAX_CLOSURE_HEIGHT_M) for (i in 0 until k) consensus[i] -= gap * i / (k - 1)
        }
        val smooth = WhittakerSmoother.lowPass(consensus, cfg.elevationWavelengthM, step, cfg.closed)
        val ref = cfg.reference ?: return Heights(smooth, spread, null)

        val referenceZ = DoubleArray(k) { ref.heightM(frame.latitude(line.y[it]), frame.longitude(line.x[it])) ?: Double.NaN }
        if (referenceZ.count { !it.isNaN() } < k / 2) return Heights(smooth, spread, null)
        val refLow = WhittakerSmoother.lowPass(referenceZ, cfg.referenceCrossoverM, step, cfg.closed)
        val ownLow = WhittakerSmoother.lowPass(smooth, cfg.referenceCrossoverM, step, cfg.closed)
        val fused = DoubleArray(k) { refLow[it] + (smooth[it] - ownLow[it]) }
        var offsetSum = 0.0; var offsetCount = 0
        for (i in 0 until k) if (!refLow[i].isNaN() && !ownLow[i].isNaN()) { offsetSum += refLow[i] - ownLow[i]; offsetCount++ }
        return Heights(fused, spread, if (offsetCount == 0) null else offsetSum / offsetCount)
    }

    private fun weakSpans(stations: List<TrackStation>, cfg: ProcessingConfig): List<WeakSpan> {
        val spans = ArrayList<WeakSpan>()
        var from = -1
        var reasons = emptySet<WeakReason>()
        fun close(endIndex: Int) {
            if (from < 0) return
            val a = stations[from].sM
            val b = stations[endIndex].sM
            if (b - a >= MIN_WEAK_SPAN_M) spans.add(WeakSpan(a, b, reasons))
            from = -1
            reasons = emptySet()
        }
        for (i in stations.indices) {
            val s = stations[i]
            val r = buildSet {
                if (s.passes < cfg.minPasses) add(WeakReason.FEW_PASSES)
                if (s.lateralSpreadM > cfg.weakLateralSpreadM) add(WeakReason.WIDE_LATERAL_SPREAD)
                if (s.elevationSpreadM > cfg.weakElevationSpreadM) add(WeakReason.WIDE_ELEVATION_SPREAD)
            }
            if (r.isEmpty()) { close(i - 1); continue }
            if (from < 0) from = i
            reasons = reasons + r
        }
        close(stations.size - 1)
        return spans
    }

    // ── Numerics ──────────────────────────────────────────────────────────────────────────

    /**
     * Linear interpolation of knots (s ascending, ties allowed) onto an even grid of [count]
     * stations. Stations outside the knots, or inside a gap wider than [maxGap], are NaN.
     */
    private fun interpolate(s: DoubleArray, v: DoubleArray, count: Int, step: Double, maxGap: Double): DoubleArray {
        val out = DoubleArray(count) { Double.NaN }
        if (s.size < 2) return out
        var j = 0
        for (k in 0 until count) {
            val at = k * step
            if (at < s[0] || at > s[s.size - 1]) continue
            while (j < s.size - 2 && s[j + 1] < at) j++
            val a = s[j]; val b = s[j + 1]
            if (b - a > maxGap) continue
            out[k] = if (b - a < 1e-9) v[j + 1] else v[j] + (v[j + 1] - v[j]) * (at - a) / (b - a)
        }
        return out
    }

    /** Direction at each station of an arbitrary polyline, unwrapped, over a short baseline; wraps on a loop. */
    private fun anglesOf(line: Centerline, closed: Boolean): DoubleArray {
        val k = line.size
        val base = 3
        val period = k - 1
        fun px(i: Int) = if (closed) line.x[Math.floorMod(i, period)] else line.x[i.coerceIn(0, k - 1)]
        fun py(i: Int) = if (closed) line.y[Math.floorMod(i, period)] else line.y[i.coerceIn(0, k - 1)]
        val out = DoubleArray(k)
        for (i in 0 until k) {
            var angle = atan2(py(i + base) - py(i - base), px(i + base) - px(i - base))
            if (i > 0) angle = unwrapNear(angle, out[i - 1])
            out[i] = angle
        }
        return out
    }

    /**
     * d(angle)/d(arc length) over +-[m] stations, positive for a left turn. On a loop the stations
     * wrap, so the seam gets the same two-sided estimate as everywhere else (the angle gains whole
     * turns over one lap, which is added back when a window crosses it).
     */
    private fun curvature(angle: DoubleArray, s: DoubleArray, m: Int, closed: Boolean): DoubleArray {
        val k = angle.size
        if (!closed) {
            return DoubleArray(k) { i ->
                val a = max(0, i - m); val b = min(k - 1, i + m)
                val ds = s[b] - s[a]
                if (ds <= 0.0 || angle[a].isNaN() || angle[b].isNaN()) Double.NaN else (angle[b] - angle[a]) / ds
            }
        }
        val period = k - 1
        val turn = angle[k - 1] - angle[0]
        val total = s[k - 1]
        fun ang(i: Int) = angle[Math.floorMod(i, period)] + turn * Math.floorDiv(i, period)
        fun arc(i: Int) = s[Math.floorMod(i, period)] + total * Math.floorDiv(i, period)
        return DoubleArray(k) { i ->
            val a = ang(i - m); val b = ang(i + m)
            val ds = arc(i + m) - arc(i - m)
            if (ds <= 0.0 || a.isNaN() || b.isNaN()) Double.NaN else (b - a) / ds
        }
    }

    private const val BACK_WINDOW = 30
    private const val FORWARD_WINDOW = 200
    private const val REACQUIRE_DIST_M = 30.0
    private const val MIN_SAMPLES = 10
    private const val MAX_INTERP_GAP_M = 15.0
    private const val MIN_WEAK_SPAN_M = 10.0
    private const val EDGE_REACH = 15
    private const val MAX_CLOSURE_HEIGHT_M = 15.0
    private const val MAX_CLOSURE_OFFSET_M = 3.0
    private const val CLOSURE_SPAN = 5
}

// Free helpers shared by the processor (kept out of the object so the Centerline can use them).

internal fun wrapPi(a: Double): Double {
    var r = (a + PI) % (2 * PI)
    if (r < 0) r += 2 * PI
    return r - PI
}

/** [angle] shifted by whole turns so it is the closest equivalent to [reference]. */
internal fun unwrapNear(angle: Double, reference: Double): Double = angle + 2 * PI * Math.round((reference - angle) / (2 * PI))

/**
 * Smooths an unwrapped angle series. On a loop the angle gains a whole number of turns over one
 * lap, so that trend is taken out, the remainder (which is periodic) smoothed across the seam,
 * and the trend put back.
 */
internal fun smoothAngles(theta: DoubleArray, closed: Boolean, wavelengthM: Double, step: Double): DoubleArray {
    val n = theta.size
    if (n < 8) return theta.copyOf()
    if (!closed) return WhittakerSmoother.smooth(theta, WhittakerSmoother.lambdaFor(wavelengthM, step))
    // A straight ramp from the first angle to the last makes the remainder exactly periodic, even
    // when the two ends differ by a little more or less than a whole number of turns.
    val trend = DoubleArray(n) { (theta[n - 1] - theta[0]) * it / (n - 1) }
    val remainder = DoubleArray(n) { theta[it] - trend[it] }
    val smoothed = WhittakerSmoother.smoothPeriodic(remainder, wavelengthM, step)
    return DoubleArray(n) { smoothed[it] + trend[it] }
}

internal fun median(values: DoubleArray): Double = median(values, 0, values.size)

internal fun median(values: DoubleArray, from: Int, to: Int): Double {
    if (to <= from) return Double.NaN
    val copy = values.copyOfRange(from, to)
    copy.sort()
    val n = copy.size
    return if (n % 2 == 1) copy[n / 2] else (copy[n / 2 - 1] + copy[n / 2]) / 2
}

/** The value at which half the total weight lies below, the robust centre of a weighted sample. */
internal fun weightedMedian(values: List<Double>, weights: List<Double>): Double {
    if (values.size == 1) return values[0]
    val order = values.indices.sortedBy { values[it] }
    val total = weights.sum()
    var run = 0.0
    for (i in order) {
        run += weights[i]
        if (run >= total / 2) return values[i]
    }
    return values[order.last()]
}
