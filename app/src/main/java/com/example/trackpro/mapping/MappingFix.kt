package com.example.trackpro.mapping

import kotlin.math.hypot

/**
 * One receiver epoch in SI units, with everything the mapping pipeline needs to decide how far
 * to trust it. Receiver-independent on purpose: an RTK receiver later fills the same fields
 * (with a much smaller [hAccM]) and nothing downstream changes.
 *
 * Both heights are kept. The NMEA path reports height above mean sea level, the phone reports
 * height above the ellipsoid, and in Hungary the two differ by about 40 m. Mixing them silently
 * is how a lidar comparison ends up tens of metres off.
 */
data class MappingFix(
    /** GPS time of week, ms. Wraps weekly; the link-loss counter uses it to spot missing epochs. */
    val iTowMs: Long,
    /** UTC wall-clock time, or null while the receiver has not resolved the date yet. */
    val utcMillis: Long?,
    val latitude: Double,
    val longitude: Double,
    /** Metres above the WGS84 ellipsoid. */
    val ellipsoidHeightM: Double,
    /** Metres above mean sea level. */
    val mslHeightM: Double,
    /** Receiver's own 1-sigma-style estimates, metres. */
    val hAccM: Double,
    val vAccM: Double,
    val velNorthMps: Double,
    val velEastMps: Double,
    /** Positive downwards, as the receiver reports it. */
    val velDownMps: Double,
    val groundSpeedMps: Double,
    /** Direction of travel, degrees from north. Meaningless when [groundSpeedMps] is near zero. */
    val headingDeg: Double,
    val speedAccMps: Double,
    val headingAccDeg: Double,
    val pDop: Double,
    val fixType: Int,
    val numSv: Int,
    val gnssFixOk: Boolean
) {
    /** Speed from the velocity vector; at standstill-to-walking speeds more stable than [headingDeg]. */
    val speed3dMps: Double get() = hypot(groundSpeedMps, velDownMps)
}

fun UbxNavPvt.toMappingFix(): MappingFix = MappingFix(
    iTowMs = iTowMs,
    utcMillis = utcMillis(),
    latitude = latE7 / 1e7,
    longitude = lonE7 / 1e7,
    ellipsoidHeightM = heightMm / 1000.0,
    mslHeightM = hMslMm / 1000.0,
    hAccM = hAccMm / 1000.0,
    vAccM = vAccMm / 1000.0,
    velNorthMps = velNMms / 1000.0,
    velEastMps = velEMms / 1000.0,
    velDownMps = velDMms / 1000.0,
    groundSpeedMps = gSpeedMms / 1000.0,
    headingDeg = headMotE5 / 1e5,
    speedAccMps = sAccMms / 1000.0,
    headingAccDeg = headAccE5 / 1e5,
    pDop = pDopE2 / 100.0,
    fixType = fixType,
    numSv = numSv,
    gnssFixOk = gnssFixOk
)
