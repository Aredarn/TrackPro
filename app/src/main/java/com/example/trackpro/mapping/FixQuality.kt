package com.example.trackpro.mapping

enum class FixVerdict { OK, NO_FIX, POOR_HORIZONTAL, POOR_VERTICAL, POOR_GEOMETRY }

/**
 * Decides whether a fix is good enough to map with.
 *
 * The satellite count is deliberately not used: the phone's own recordings show it pinned at 12
 * on runs whose lateral noise ranged from 0.1 m to 1.3 m. The receiver's accuracy estimates and
 * the dilution of precision are the signals that actually moved.
 *
 * The defaults are starting points, not measured limits: they are meant to be tuned from the
 * first real 25 Hz captures (compare the accepted fixes' scatter on a straight with [hAccM]).
 */
data class FixQualityGate(
    val maxHAccM: Double = 3.0,
    val maxVAccM: Double = 6.0,
    val maxPDop: Double = 3.0
) {
    fun judge(fix: MappingFix): FixVerdict = when {
        fix.fixType < 3 || !fix.gnssFixOk -> FixVerdict.NO_FIX
        fix.hAccM > maxHAccM -> FixVerdict.POOR_HORIZONTAL
        fix.vAccM > maxVAccM -> FixVerdict.POOR_VERTICAL
        fix.pDop > maxPDop -> FixVerdict.POOR_GEOMETRY
        else -> FixVerdict.OK
    }
}

/**
 * Counts epochs the link dropped, from the receiver's time of week.
 *
 * At 25 Hz the epochs are 40 ms apart, so a gap of 80 ms is exactly one missing fix. The phone's
 * 2026-12-02 Devi Ring session lost about 8 % this way, which is why the SD card on the ESP32
 * stays the master copy and this counter only reports how the live link did.
 */
class FixLossTracker(private val periodMs: Long) {
    var received = 0L
        private set
    var missing = 0L
        private set
    var duplicatesOrReordered = 0L
        private set
    var longestGapMs = 0L
        private set

    private var lastTow = -1L

    /** Records an epoch and returns how many epochs went missing just before it. */
    fun onFix(iTowMs: Long): Int {
        if (lastTow < 0) {
            lastTow = iTowMs
            received++
            return 0
        }
        val delta = Math.floorMod(iTowMs - lastTow, WEEK_MS)
        // Zero is a repeat; more than half a week "ahead" is really behind.
        if (delta == 0L || delta > WEEK_MS / 2) {
            duplicatesOrReordered++
            return 0
        }
        lastTow = iTowMs
        received++
        val missed = maxOf(0L, Math.round(delta.toDouble() / periodMs) - 1).toInt()
        missing += missed
        if (delta > longestGapMs) longestGapMs = delta
        return missed
    }

    /** Share of expected epochs that never arrived, 0.0 when nothing has been seen. */
    val lossRatio: Double
        get() = if (received + missing == 0L) 0.0 else missing.toDouble() / (received + missing)

    private companion object {
        const val WEEK_MS = 604_800_000L
    }
}
