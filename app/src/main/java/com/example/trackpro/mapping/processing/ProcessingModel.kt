package com.example.trackpro.mapping.processing

import com.example.trackpro.mapping.FixQualityGate

/** Ground height from another source (lidar, a DEM tile), above mean sea level like the receiver's hMSL. */
fun interface ElevationReference {
    /** Null where the source has no value. */
    fun heightM(latitude: Double, longitude: Double): Double?
}

/**
 * Every knob of the post-processing, with defaults picked for road and circuit mapping with a
 * single-band receiver. The wavelengths say what is *noise*: a bend or crest shorter than the
 * wavelength is smoothed away, one longer is kept.
 */
data class ProcessingConfig(
    val gate: FixQualityGate = FixQualityGate(),
    /** Spacing of the output stations, metres. */
    val stepM: Double = 1.0,
    /** Centreline shape: nothing tighter than this survives. */
    val shapeWavelengthM: Double = 20.0,
    val headingWavelengthM: Double = 20.0,
    val elevationWavelengthM: Double = 30.0,
    /**
     * Each pass's slow height drift is estimated against the other passes at this scale and
     * removed. Only possible with two or more passes over the same stretch.
     */
    val driftWavelengthM: Double = 400.0,
    /** A circuit: laps are cut at the start gate and the seam is smoothed as a loop. */
    val closed: Boolean = false,
    val minPassLengthM: Double = 100.0,
    /** A longer silence in the stream ends a pass. */
    val maxGapMs: Long = 2_000,
    /** A fix this far from the line is not part of this road (a pit lane, a turn-around). */
    val maxLateralM: Double = 40.0,
    val iterations: Int = 3,
    /** Fewer passes than this and a stretch is reported as thin. */
    val minPasses: Int = 2,
    val weakLateralSpreadM: Double = 2.5,
    val weakElevationSpreadM: Double = 1.5,
    val reference: ElevationReference? = null,
    /**
     * The car's width. An edge pass drives with the outer wheels on the edge line, so the antenna
     * runs half a car width inside it: the edge is that much further out than the path.
     */
    val vehicleWidthM: Double = 1.8,
    /** Edges vary faster than the centreline does (a widening, a kerb): they are smoothed less. */
    val edgeWavelengthM: Double = 10.0,
    /** With a [reference]: below this wavelength the recording rules, above it the reference does. */
    val referenceCrossoverM: Double = 300.0
)

/**
 * What a recording is for. The centreline follows the centre passes only; a pass driven at the left
 * or right edge of the track (outer wheels on the edge line) is what the width is measured from.
 * Left and right are as the driver sees them, in the direction that pass was driven.
 */
enum class PassRole { CENTER, LEFT_EDGE, RIGHT_EDGE }

enum class WeakReason { FEW_PASSES, WIDE_LATERAL_SPREAD, WIDE_ELEVATION_SPREAD }

/** A stretch of the track the data does not support well, in metres along the centreline. */
data class WeakSpan(val fromM: Double, val toM: Double, val reasons: Set<WeakReason>)

/**
 * One point of the finished centreline. Curvature is positive for a left turn, 1/radius.
 * Extents are where the passes actually drove, relative to the centreline (left positive): only a
 * width if edge passes were driven, otherwise the line the cars took.
 */
data class TrackStation(
    val sM: Double,
    val latitude: Double,
    val longitude: Double,
    val x: Double,
    val y: Double,
    val elevationM: Double,
    val headingDeg: Double,
    val curvaturePerM: Double,
    val passes: Int,
    val lateralSpreadM: Double,
    val elevationSpreadM: Double,
    val leftExtentM: Double,
    val rightExtentM: Double,
    /** Centreline to the left and right track edge, metres; NaN where no edge pass was driven. */
    val leftWidthM: Double = Double.NaN,
    val rightWidthM: Double = Double.NaN
)

data class ProcessedTrack(
    val stations: List<TrackStation>,
    val passCount: Int,
    val closed: Boolean,
    val weakSpans: List<WeakSpan>,
    /**
     * With a reference: its long-wave height minus the recording's, averaged. A constant ~40 m
     * means the two use different height datums (ellipsoid against sea level); a few metres is
     * the recording's own bias.
     */
    val referenceOffsetM: Double?,
    /** How many stations took their curvature from the Doppler heading rather than from positions. */
    val headingBasedShare: Double,
    /** Edge passes the width came from (a pass driven against the line counts for the other side). */
    val leftEdgePasses: Int = 0,
    val rightEdgePasses: Int = 0
) {
    val lengthM: Double get() = stations.lastOrNull()?.sM ?: 0.0
}
