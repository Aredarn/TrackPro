package com.example.trackpro.ai

import com.example.trackpro.dataClasses.VehicleInformationData
import com.example.trackpro.managerClasses.calculationClasses.DragBoardMetric
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * What the air and road were like for a session, as far as the weather lookup knew.
 *
 * Every field is nullable because sessions recorded offline have none. A missing value
 * counts as "reference conditions" in the model, so it neither teaches it anything nor
 * pushes a prediction around.
 */
data class Conditions(
    val tempC: Double? = null,
    val pressureHpa: Double? = null,
    val precipitationMm: Double? = null,
) {
    /**
     * ln of the air density relative to 20 °C and 1013.25 hPa, or null without a temperature.
     * Engines make power in proportion to the air they swallow, so this one number carries
     * heat and pressure together.
     */
    val logDensity: Double?
        get() = tempC?.let { t ->
            val pressure = pressureHpa ?: REFERENCE_PRESSURE_HPA
            ln((pressure / REFERENCE_PRESSURE_HPA) * (REFERENCE_TEMP_K / (t + 273.15)))
        }

    val wet: Boolean get() = (precipitationMm ?: 0.0) >= WET_MM

    companion object {
        val REFERENCE = Conditions()
        private const val REFERENCE_PRESSURE_HPA = 1013.25
        private const val REFERENCE_TEMP_K = 293.15
        private const val WET_MM = 0.2
    }
}

/** The best clean time of one metric from one drag session. */
data class DragObservation(
    val metric: DragBoardMetric,
    val seconds: Double,
    val conditions: Conditions,
    val timeMs: Long,
)

/** One timed lap. The model groups these by session itself. */
data class LapObservation(
    val trackId: Long,
    val sessionId: Long,
    val lapMs: Long,
    val conditions: Conditions,
    val timeMs: Long,
)

enum class Confidence {
    /** Nothing driven yet: the figure comes from the car's spec sheet alone. */
    PRIOR,
    LOW,
    MEDIUM,
    HIGH,
}

/** A predicted time with the range the car's own history says it should land in (about 80%). */
data class Prediction(
    val seconds: Double,
    val lowSeconds: Double,
    val highSeconds: Double,
    val confidence: Confidence,
    /** Sessions this figure was learned from. */
    val sessions: Int,
)

/**
 * What one car does, learned from what it has done.
 *
 * Drag times start from a physics estimate built from the spec sheet (power to weight), and
 * every session the car runs pulls that estimate toward what the car really does: a per-metric
 * correction for the car itself, and how much heat, pressure and a wet surface cost it. With no
 * sessions the spec estimate stands, flagged [Confidence.PRIOR]; with a few it is mostly the
 * car's own numbers.
 *
 * Lap times have no physics prior, since a lap depends on the track, so a track only gets a
 * prediction once the car has driven it. The effect of conditions is shared across all of the
 * car's tracks.
 *
 * Everything is learned in log space: conditions scale a time rather than add to it, so the
 * same correction fits a six-second 0-100 and a one-minute lap. Recent sessions weigh more, as
 * a driver improves. Pure and deterministic, so it runs the same in tests as on the phone.
 */
class CarPerformanceModel private constructor(
    private val drag: Map<DragBoardMetric, DragFit>,
    private val lapTracks: Map<Long, LapFit>,
    private val lapSlopes: DoubleArray,
) {
    internal class DragFit(
        val priorLn: Double,
        val theta: DoubleArray, // car offset, density slope, wet penalty
        val sigma: Double,
        val sessions: Int,
    )

    internal class LapFit(val base: Double, val sigma: Double, val sessions: Int)

    /** Tracks the car has timed laps on. */
    val knownTracks: Set<Long> get() = lapTracks.keys

    fun predictDrag(
        metric: DragBoardMetric,
        conditions: Conditions = Conditions.REFERENCE,
    ): Prediction? {
        val fit = drag[metric] ?: return null
        val ln = fit.priorLn + fit.theta[0] + fit.theta[1] * (conditions.logDensity ?: 0.0) +
            fit.theta[2] * conditions.wet.toDouble()
        return prediction(ln, fit.sigma, fit.sessions)
    }

    fun predictLap(trackId: Long, conditions: Conditions = Conditions.REFERENCE): Prediction? {
        val fit = lapTracks[trackId] ?: return null
        val ln = fit.base + lapSlopes[0] * (conditions.logDensity ?: 0.0) +
            lapSlopes[1] * conditions.wet.toDouble()
        return prediction(ln, fit.sigma, fit.sessions)
    }

    private fun prediction(ln: Double, sigma: Double, sessions: Int) = Prediction(
        seconds = exp(ln),
        lowSeconds = exp(ln - Z80 * sigma),
        highSeconds = exp(ln + Z80 * sigma),
        confidence = when {
            sessions == 0 -> Confidence.PRIOR
            sessions < 3 -> Confidence.LOW
            sessions < 6 -> Confidence.MEDIUM
            else -> Confidence.HIGH
        },
        sessions = sessions,
    )

    companion object {
        private const val DRIVER_KG = 75.0
        private const val LB_PER_KG = 2.20462
        private const val HALE_CONSTANT = 5.825

        /** Where a 0-100 sits against the quarter mile, and a 100-200 against the 0-100. */
        private const val ZERO_TO_HUNDRED_OF_QUARTER = 0.42
        private const val HUNDRED_TO_TWO_HUNDRED_OF_ZERO_TO_HUNDRED = 3.0

        /** Manufacturers quote their best day, so a spec 0-100 is nudged slower. */
        private const val SPEC_OPTIMISM = 1.03

        // A time scales with air density to about the power -1/3: power scales with density,
        // and time with power to -1/3.
        private const val DRAG_DENSITY_SLOPE = -1.0 / 3.0
        private const val DRAG_WET_PENALTY = 0.05
        private const val LAP_DENSITY_SLOPE = -0.1
        private const val LAP_WET_PENALTY = 0.08

        // Pseudo-sessions of belief in each prior. The density slope's is in units of
        // x-squared: density moves a few percent, so its feature is tiny.
        private const val PRIOR_OFFSET_STRENGTH = 2.0
        private const val PRIOR_DENSITY_STRENGTH = 1.5e-3
        private const val PRIOR_WET_STRENGTH = 2.0

        private const val PRIOR_SIGMA_DRAG = 0.06
        private const val PRIOR_SIGMA_LAP = 0.03
        private const val SIGMA_FLOOR_DRAG = 0.015
        private const val SIGMA_FLOOR_LAP = 0.01
        private const val PRIOR_SIGMA_WEIGHT = 2.0

        private const val RECENCY_HALF_LIFE_SESSIONS = 6.0
        private const val LAPS_PER_SESSION = 3

        /** z for the middle 80% of a normal distribution. */
        private const val Z80 = 1.2816

        /**
         * The spec-sheet estimate for a drag metric, or null when the car lacks the power or
         * weight to work one out. Public so a screen can show what the model started from.
         */
        fun priorDragSeconds(vehicle: VehicleInformationData, metric: DragBoardMetric): Double? {
            if (vehicle.horsepower <= 0 || vehicle.weight <= 0.0) return null
            val pounds = (vehicle.weight + DRIVER_KG) * LB_PER_KG
            val drivetrain = when (vehicle.drivetrain.trim().uppercase()) {
                "AWD", "4WD" -> 0.985
                "FWD" -> 1.01
                else -> 1.0
            }
            val quarter = HALE_CONSTANT * cbrt(pounds / vehicle.horsepower) * drivetrain
            val spec = vehicle.acceleration?.takeIf { it in 0.5..30.0 }?.times(SPEC_OPTIMISM)
            val zeroToHundred = spec ?: (quarter * ZERO_TO_HUNDRED_OF_QUARTER)
            return when (metric) {
                DragBoardMetric.QuarterMile -> quarter
                DragBoardMetric.ZeroToHundred -> zeroToHundred
                DragBoardMetric.HundredToTwoHundred ->
                    zeroToHundred * HUNDRED_TO_TWO_HUNDRED_OF_ZERO_TO_HUNDRED
            }
        }

        fun fit(
            vehicle: VehicleInformationData,
            dragObservations: List<DragObservation> = emptyList(),
            lapObservations: List<LapObservation> = emptyList(),
        ): CarPerformanceModel {
            val (lapTracks, lapSlopes) = fitLaps(lapObservations)
            return CarPerformanceModel(fitDrag(vehicle, dragObservations), lapTracks, lapSlopes)
        }

        private fun fitDrag(
            vehicle: VehicleInformationData,
            observations: List<DragObservation>,
        ): Map<DragBoardMetric, DragFit> {
            val perMetric = DragBoardMetric.entries.mapNotNull { metric ->
                val prior = priorDragSeconds(vehicle, metric) ?: return@mapNotNull null
                val own = observations.filter { it.metric == metric && it.seconds > 0.0 }
                metric to Pair(ln(prior), own)
            }.toMap()

            fun rows(priorLn: Double, own: List<DragObservation>): List<Row> =
                recencyWeights(own.map { it.timeMs }).mapIndexed { i, w ->
                    val o = own[i]
                    Row(
                        y = ln(o.seconds) - priorLn,
                        x = doubleArrayOf(1.0, o.conditions.logDensity ?: 0.0, o.conditions.wet.toDouble()),
                        w = w,
                    )
                }

            fun solve(priorLn: Double, own: List<DragObservation>, offsetPrior: Double): DoubleArray =
                ridge(
                    rows(priorLn, own),
                    prior = doubleArrayOf(offsetPrior, DRAG_DENSITY_SLOPE, DRAG_WET_PENALTY),
                    strength = doubleArrayOf(PRIOR_OFFSET_STRENGTH, PRIOR_DENSITY_STRENGTH, PRIOR_WET_STRENGTH),
                )

            // First pass: each metric on its own. A car that runs a second slower than the
            // spec sheet at 0-100 is probably slower over the quarter mile too, so the second
            // pass starts a metric from what the others found - it matters most when a metric
            // has no sessions of its own yet.
            val first = perMetric.mapValues { (_, v) -> solve(v.first, v.second, 0.0)[0] }
            return perMetric.mapValues { (metric, v) ->
                val (priorLn, own) = v
                val others = perMetric.filterKeys { it != metric }
                val weight = others.values.sumOf { it.second.size }
                val offsetPrior = if (weight == 0) 0.0 else
                    others.entries.sumOf { (m, o) -> o.second.size * first.getValue(m) } /
                        (weight + PRIOR_OFFSET_STRENGTH)
                val theta = solve(priorLn, own, offsetPrior)
                val residuals = rows(priorLn, own).map { it.w to (it.y - dot(theta, it.x)) }
                DragFit(
                    priorLn = priorLn,
                    theta = theta,
                    sigma = sigma(residuals, own.size, PRIOR_SIGMA_DRAG, SIGMA_FLOOR_DRAG),
                    sessions = own.size,
                )
            }
        }

        /** One session on one track, reduced to the car's pace that day. */
        private class LapSession(val trackId: Long, val y: Double, val x: DoubleArray, val timeMs: Long)

        private fun fitLaps(observations: List<LapObservation>): Pair<Map<Long, LapFit>, DoubleArray> {
            // Each session's best few laps stand for its pace: the rest are out-laps, traffic
            // and mistakes, which say nothing about what the car can do.
            val sessions = observations
                .filter { it.lapMs > 0 }
                .groupBy { it.trackId to it.sessionId }
                .map { (key, laps) ->
                    val best = laps.sortedBy { it.lapMs }.take(LAPS_PER_SESSION)
                    val c = best.first().conditions
                    LapSession(
                        trackId = key.first,
                        y = best.map { ln(it.lapMs / 1000.0) }.average(),
                        x = doubleArrayOf(c.logDensity ?: 0.0, c.wet.toDouble()),
                        timeMs = best.first().timeMs,
                    )
                }
            val byTrack = sessions.groupBy { it.trackId }
            val weights = byTrack.mapValues { (_, s) -> recencyWeights(s.map { it.timeMs }) }

            // The cost of conditions is read from how one track's sessions differ from each
            // other, so no track's speed is mistaken for the weather.
            val within = ArrayList<Row>()
            for ((track, s) in byTrack) {
                val w = weights.getValue(track)
                val total = w.sum()
                val meanY = s.indices.sumOf { w[it] * s[it].y } / total
                val meanX = DoubleArray(2) { k -> s.indices.sumOf { w[it] * s[it].x[k] } / total }
                s.indices.forEach { i ->
                    within += Row(
                        y = s[i].y - meanY,
                        x = DoubleArray(2) { k -> s[i].x[k] - meanX[k] },
                        w = w[i],
                    )
                }
            }
            val slopes = ridge(
                within,
                prior = doubleArrayOf(LAP_DENSITY_SLOPE, LAP_WET_PENALTY),
                strength = doubleArrayOf(PRIOR_DENSITY_STRENGTH, PRIOR_WET_STRENGTH),
            )

            val tracks = byTrack.mapValues { (track, s) ->
                val w = weights.getValue(track)
                val adjusted = s.map { it.y - dot(slopes, it.x) }
                val base = adjusted.indices.sumOf { w[it] * adjusted[it] } / w.sum()
                val residuals = adjusted.indices.map { w[it] to (adjusted[it] - base) }
                LapFit(
                    base = base,
                    // One session fixes the base exactly, so it takes no part in the spread.
                    sigma = sigma(residuals, s.size - 1, PRIOR_SIGMA_LAP, SIGMA_FLOOR_LAP),
                    sessions = s.size,
                )
            }
            return tracks to slopes
        }

        private class Row(val y: Double, val x: DoubleArray, val w: Double)

        /** 1.0 for the newest, halving every [RECENCY_HALF_LIFE_SESSIONS] sessions back. */
        private fun recencyWeights(times: List<Long>): List<Double> {
            val rank = times.indices.sortedByDescending { times[it] }
                .withIndex().associate { (r, i) -> i to r }
            return times.indices.map { 0.5.pow(rank.getValue(it) / RECENCY_HALF_LIFE_SESSIONS) }
        }

        /** Spread of the residuals, pulled toward the prior's while there are few of them. */
        private fun sigma(
            residuals: List<Pair<Double, Double>>,
            degreesOfFreedom: Int,
            priorSigma: Double,
            floor: Double,
        ): Double {
            val spent = residuals.sumOf { (w, e) -> w * e * e }
            val variance = (PRIOR_SIGMA_WEIGHT * priorSigma * priorSigma + spent) /
                (PRIOR_SIGMA_WEIGHT + degreesOfFreedom.coerceAtLeast(0))
            return sqrt(variance).coerceAtLeast(floor)
        }

        private fun dot(a: DoubleArray, b: DoubleArray) = a.indices.sumOf { a[it] * b[it] }

        /**
         * Weighted least squares pulled toward [prior] by [strength] (per coefficient). Falls
         * back to the prior if the system cannot be solved, which only a degenerate input does.
         */
        private fun ridge(rows: List<Row>, prior: DoubleArray, strength: DoubleArray): DoubleArray {
            val n = prior.size
            val a = Array(n) { DoubleArray(n) }
            val b = DoubleArray(n)
            for (r in rows) for (i in 0 until n) {
                b[i] += r.w * r.x[i] * r.y
                for (j in 0 until n) a[i][j] += r.w * r.x[i] * r.x[j]
            }
            for (i in 0 until n) {
                a[i][i] += strength[i]
                b[i] += strength[i] * prior[i]
            }
            return solve(a, b) ?: prior
        }

        /** Gaussian elimination with partial pivoting. */
        private fun solve(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
            val n = b.size
            for (col in 0 until n) {
                val pivot = (col until n).maxBy { abs(a[it][col]) }
                if (abs(a[pivot][col]) < 1e-12) return null
                a[col] = a[pivot].also { a[pivot] = a[col] }
                b[col] = b[pivot].also { b[pivot] = b[col] }
                for (row in col + 1 until n) {
                    val f = a[row][col] / a[col][col]
                    for (k in col until n) a[row][k] -= f * a[col][k]
                    b[row] -= f * b[col]
                }
            }
            val x = DoubleArray(n)
            for (row in n - 1 downTo 0) {
                var s = b[row]
                for (k in row + 1 until n) s -= a[row][k] * x[k]
                x[row] = s / a[row][row]
            }
            return x
        }

        private fun Boolean.toDouble() = if (this) 1.0 else 0.0
    }
}
