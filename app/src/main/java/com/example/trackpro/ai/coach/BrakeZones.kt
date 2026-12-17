package com.example.trackpro.ai.coach

import com.example.trackpro.dataClasses.LatLonOffset
import com.example.trackpro.managerClasses.timeAttackManagers.ReferenceLap

/**
 * Where the reference lap brakes for a corner.
 *
 * [startM] is where the car committed to the brakes - the last point it was still at its top
 * speed - and [apexM] where it was slowest. Both are metres into the lap.
 */
data class BrakeZone(
    val startM: Double,
    val apexM: Double,
    val entryKmh: Double,
    val apexKmh: Double,
    val start: LatLonOffset,
)

/**
 * A lap's speed along its length, as the coach sees it.
 *
 * Distances and speeds are parallel arrays; speed is in km/h, smoothed over a fraction of a
 * second so GPS noise does not read as braking.
 */
class SpeedProfile(val distances: DoubleArray, val kmh: DoubleArray) {
    val size: Int get() = distances.size

    companion object {
        /** Half the window speed is averaged over, each side of a point. */
        private const val SMOOTHING_MS = 300L

        /** From a reference's (distance, elapsed ms) trace. */
        fun of(trace: List<Pair<Double, Long>>): SpeedProfile {
            val n = trace.size
            val speeds = DoubleArray(n)
            for (i in 0 until n) {
                var lo = i
                while (lo > 0 && trace[i].second - trace[lo].second < SMOOTHING_MS) lo--
                var hi = i
                while (hi < n - 1 && trace[hi].second - trace[i].second < SMOOTHING_MS) hi++
                val dt = (trace[hi].second - trace[lo].second) / 1000.0
                speeds[i] = if (dt > 0) (trace[hi].first - trace[lo].first) / dt * 3.6 else 0.0
            }
            return SpeedProfile(DoubleArray(n) { trace[it].first }, speeds)
        }
    }
}

object BrakeZones {
    /** A corner has to take at least this much speed off to count as one. */
    private const val MIN_DROP_KMH = 15.0

    /** Speed coming back up by this much after the low point means the corner is over. */
    private const val RISE_KMH = 3.0

    /** Within this of the top speed still counts as not yet braking. */
    const val PLATEAU_KMH = 3.0

    /** Braking zones this close together are one complex, not two. */
    private const val MERGE_M = 30.0

    /** Every braking zone of a lap, in the order they are driven. Empty without a path. */
    fun find(reference: ReferenceLap): List<BrakeZone> {
        if (reference.path.size != reference.trace.size) return emptyList()
        val profile = SpeedProfile.of(reference.trace)
        return find(profile).map { it.copy(start = nearestPath(reference, it.startM)) }
    }

    /** The zones of a profile; their [BrakeZone.start] positions are left for the caller. */
    internal fun find(profile: SpeedProfile): List<BrakeZone> {
        val d = profile.distances
        val v = profile.kmh
        val zones = ArrayList<BrakeZone>()
        var peak = 0
        var i = 1
        while (i < v.size) {
            if (v[i] >= v[peak]) {
                peak = i
            } else if (v[peak] - v[i] >= MIN_DROP_KMH) {
                // Descending: follow it down to the lowest point before speed comes back.
                var low = i
                var k = i
                while (k < v.size) {
                    if (v[k] < v[low]) low = k
                    if (v[k] - v[low] >= RISE_KMH) break
                    k++
                }
                val onset = (low downTo peak).first { v[it] >= v[peak] - PLATEAU_KMH }
                val zone = BrakeZone(d[onset], d[low], v[peak], v[low], LatLonOffset(0.0, 0.0))
                val previous = zones.lastOrNull()
                if (previous != null && zone.startM - previous.apexM < MERGE_M) {
                    zones[zones.lastIndex] = previous.copy(apexM = zone.apexM, apexKmh = zone.apexKmh)
                } else {
                    zones += zone
                }
                peak = low
                i = low
            }
            i++
        }
        return zones
    }

    /**
     * Where a driver braked and how slow they got, read from their own speed samples with the
     * same rule the reference was read with, so the two are comparable. Null when the samples
     * do not show a corner at all.
     */
    fun read(distances: List<Double>, kmh: List<Double>): Pair<Double, Double>? {
        if (distances.size < 3) return null
        val low = kmh.indices.minBy { kmh[it] }
        if (low == 0) return null
        val peak = (0 until low).maxBy { kmh[it] }
        if (kmh[peak] - kmh[low] < MIN_DROP_KMH) return null
        val onset = (low downTo peak).first { kmh[it] >= kmh[peak] - PLATEAU_KMH }
        return distances[onset] to kmh[low]
    }

    private fun nearestPath(reference: ReferenceLap, meters: Double): LatLonOffset {
        val i = reference.trace.indices.minBy { kotlin.math.abs(reference.trace[it].first - meters) }
        return reference.path[i]
    }
}
