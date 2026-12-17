package com.example.trackpro.dataClasses


data class TrackJson(
    val trackName: String,
    val totalLength: Double?,
    val country: String,
    val type: String,
    // Nullable because Gson bypasses Kotlin's null checks: a missing array arrives as null.
    val coordinates: List<LatLon>?
)

data class CoordinateJson(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double?,
    val isStartPoint: Boolean
)

data class LatLon(
    val lat: Double,
    val lon: Double
)
