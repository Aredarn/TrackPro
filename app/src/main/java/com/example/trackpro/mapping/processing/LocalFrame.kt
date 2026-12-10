package com.example.trackpro.mapping.processing

import kotlin.math.cos

/**
 * A flat metric frame around one point: x east, y north, in metres.
 *
 * An equirectangular projection with the scale fixed at the origin's latitude. That is exact
 * enough for what the processing does, which is local: smoothing windows of tens of metres and
 * comparing passes of the same road. Over a 10 km east-west extent at 47 degrees north its
 * distance scale is off by under 0.2 %. Positions go back to latitude and longitude through the
 * exact inverse, so nothing drifts on the way out.
 */
class LocalFrame(val latitude0: Double, val longitude0: Double) {
    private val kx = EARTH_RADIUS_M * cos(Math.toRadians(latitude0))

    fun x(longitude: Double): Double = Math.toRadians(longitude - longitude0) * kx
    fun y(latitude: Double): Double = Math.toRadians(latitude - latitude0) * EARTH_RADIUS_M
    fun latitude(y: Double): Double = latitude0 + Math.toDegrees(y / EARTH_RADIUS_M)
    fun longitude(x: Double): Double = longitude0 + Math.toDegrees(x / kx)

    private companion object {
        const val EARTH_RADIUS_M = 6_371_000.0
    }
}
