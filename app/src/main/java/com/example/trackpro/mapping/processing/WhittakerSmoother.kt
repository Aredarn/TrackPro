package com.example.trackpro.mapping.processing

import kotlin.math.PI
import kotlin.math.sin

/**
 * Penalised least-squares smoothing (Whittaker, 1922; Eilers, 2003): the series that stays close
 * to the data while keeping its second differences small. In effect a cubic smoothing spline on
 * an even grid.
 *
 * That is the right tool for a track. A moving average shortens every bend (it pulls the line to
 * the inside of a corner and lowers a crest), and the phone app's own 15-sample average on
 * 25 Hz data does exactly that over 25 m at 150 km/h. Minimising curvature instead leaves a
 * constant-radius arc alone and only removes what is shorter than the chosen wavelength.
 *
 * Missing samples (NaN) get zero weight and are bridged by the curvature-minimising fill.
 * The solve is a banded LDL^T factorisation, O(n), so a 20 km track at 1 m is instant.
 */
internal object WhittakerSmoother {

    /**
     * The smoothing strength whose response has fallen to half at [wavelengthM], for samples
     * [stepM] apart. Features much longer than this pass untouched; much shorter ones vanish.
     */
    fun lambdaFor(wavelengthM: Double, stepM: Double): Double {
        val s = 2.0 * sin(PI * stepM / wavelengthM)
        return 1.0 / (s * s * s * s)
    }

    fun smooth(y: DoubleArray, lambda: Double, weights: DoubleArray? = null): DoubleArray {
        val n = y.size
        if (n < 3 || lambda <= 0.0) return y.copyOf()

        val w = DoubleArray(n) { i ->
            if (y[i].isNaN()) 0.0 else weights?.get(i)?.takeIf { !it.isNaN() } ?: 1.0
        }
        val rhs = DoubleArray(n) { if (w[it] == 0.0) 0.0 else w[it] * y[it] }
        if (w.all { it == 0.0 }) return DoubleArray(n) { Double.NaN }

        // A = W + lambda * D'D, with D the second-difference operator. D'D is pentadiagonal:
        //   diagonal   1 5 6 6 ... 6 5 1
        //   off-by-1  -2 -4 -4 ... -4 -2
        //   off-by-2   1 1 1 ... 1
        val a0 = DoubleArray(n)
        val a1 = DoubleArray(n)
        val a2 = DoubleArray(n)
        for (i in 0 until n) {
            val diag = when (i) {
                0, n - 1 -> 1.0
                1, n - 2 -> 5.0
                else -> 6.0
            }
            a0[i] = w[i] + lambda * diag
            if (i < n - 1) a1[i] = lambda * (if (i == 0 || i == n - 2) -2.0 else -4.0)
            if (i < n - 2) a2[i] = lambda
        }
        // n == 3 and n == 4 have overlapping end rules; the general rule above is correct for n >= 5.
        if (n < 5) return smoothSmall(y, w, lambda)

        val d = DoubleArray(n)
        val l1 = DoubleArray(n)
        val l2 = DoubleArray(n)
        for (i in 0 until n) {
            if (i >= 2) l2[i] = a2[i - 2] / d[i - 2]
            if (i >= 1) {
                var v = a1[i - 1]
                if (i >= 2) v -= l2[i] * l1[i - 1] * d[i - 2]
                l1[i] = v / d[i - 1]
            }
            var dd = a0[i]
            if (i >= 1) dd -= l1[i] * l1[i] * d[i - 1]
            if (i >= 2) dd -= l2[i] * l2[i] * d[i - 2]
            d[i] = dd
        }

        val u = DoubleArray(n)
        for (i in 0 until n) {
            var v = rhs[i]
            if (i >= 1) v -= l1[i] * u[i - 1]
            if (i >= 2) v -= l2[i] * u[i - 2]
            u[i] = v
        }
        val z = DoubleArray(n)
        for (i in n - 1 downTo 0) {
            var v = u[i] / d[i]
            if (i + 1 < n) v -= l1[i + 1] * z[i + 1]
            if (i + 2 < n) v -= l2[i + 2] * z[i + 2]
            z[i] = v
        }
        return z
    }

    /**
     * For a closed loop: the series wraps, so the seam gets the same smoothing as everywhere else
     * instead of an end effect. Pads by about three wavelengths on each side.
     *
     * [period] is how many samples one lap spans. A loop sampled from its start to its end has the
     * first and last sample at the same place, so the period is one less than the length (the
     * default). Wrapping by the full length instead would repeat that point and put a step of one
     * sample's worth of travel into the seam: a metre, on a position series at 1 m spacing.
     */
    fun smoothPeriodic(
        y: DoubleArray, wavelengthM: Double, stepM: Double, weights: DoubleArray? = null, period: Int = y.size - 1
    ): DoubleArray {
        val n = y.size
        if (period < 8 || n < period) return smooth(y, lambdaFor(wavelengthM, stepM), weights)
        val pad = minOf(period - 1, (3 * wavelengthM / stepM).toInt() + 2)
        val total = n + 2 * pad
        val padded = DoubleArray(total) { y[Math.floorMod(it - pad, period)] }
        val paddedW = weights?.let { w -> DoubleArray(total) { w[Math.floorMod(it - pad, period)] } }
        val smoothed = smooth(padded, lambdaFor(wavelengthM, stepM), paddedW)
        return DoubleArray(n) { smoothed[it + pad] }
    }

    /** Smooths to [wavelengthM], periodically for a closed loop. The one entry the processor uses. */
    fun lowPass(y: DoubleArray, wavelengthM: Double, stepM: Double, periodic: Boolean, weights: DoubleArray? = null): DoubleArray =
        if (periodic) smoothPeriodic(y, wavelengthM, stepM, weights)
        else smooth(y, lambdaFor(wavelengthM, stepM), weights)

    // Only reached for n = 3 or 4: solves the dense system, which is trivial at that size.
    private fun smoothSmall(y: DoubleArray, w: DoubleArray, lambda: Double): DoubleArray {
        val n = y.size
        val m = Array(n) { DoubleArray(n) }
        for (i in 0 until n) m[i][i] = w[i]
        for (r in 0 until n - 2) {
            val coef = doubleArrayOf(1.0, -2.0, 1.0)
            for (p in 0..2) for (q in 0..2) m[r + p][r + q] += lambda * coef[p] * coef[q]
        }
        val b = DoubleArray(n) { if (w[it] == 0.0) 0.0 else w[it] * y[it] }
        for (c in 0 until n) {
            var piv = c
            for (r in c + 1 until n) if (kotlin.math.abs(m[r][c]) > kotlin.math.abs(m[piv][c])) piv = r
            val tmp = m[c]; m[c] = m[piv]; m[piv] = tmp
            val tb = b[c]; b[c] = b[piv]; b[piv] = tb
            for (r in c + 1 until n) {
                val f = m[r][c] / m[c][c]
                for (k in c until n) m[r][k] -= f * m[c][k]
                b[r] -= f * b[c]
            }
        }
        val z = DoubleArray(n)
        for (r in n - 1 downTo 0) {
            var v = b[r]
            for (k in r + 1 until n) v -= m[r][k] * z[k]
            z[r] = v / m[r][r]
        }
        return z
    }
}
