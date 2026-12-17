package com.example.trackpro

import com.example.trackpro.dataClasses.LatLon
import com.example.trackpro.dataClasses.TrackJson
import com.example.trackpro.managerClasses.TrackSeeder
import com.example.trackpro.managerClasses.utilities.haversineDistance
import com.example.trackpro.online.PayloadMapper
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * The premade tracks in `res/raw/tracks.json`, which the web app bundles as a copy (PARITY.md).
 * Everything after the first six is built from OpenStreetMap by `shared/tracks/build_tracks.py`.
 */
class PremadeTracksTest {

    private val tracks: List<TrackJson> by lazy {
        Gson().fromJson(
            File("src/main/res/raw/tracks.json").readText(),
            object : TypeToken<List<TrackJson>>() {}.type
        )
    }

    /**
     * The first tracks shipped, with the TrackBoard ids drivers already post laps to. The id comes
     * from a track's name and points, so these points must never change: the web app pins the same
     * ids in `sync.test.ts`.
     */
    private val shipped = mapOf(
        "Pannonia-ring" to "1211b787-d176-3178-ac90-698fe9e28c59",
        "Nordschleife - BTG" to "f86e82db-90f1-3b5f-bd7d-f3aa2295ad3c",
        "Hungaroring" to "f86dd751-04af-3132-ab8d-bf42ce6478b3",
        "Autodromo Internazionale del Mugello" to "13f73255-0290-3827-802a-8fe01d031c1c",
        "Circuit Paul Ricard (GP layout)" to "5b019795-75bb-3374-8b2a-4504665e8600",
        "Kakucs ring - Reverse" to "83c3b44b-8327-38a6-aa94-605e6d87c411",
    )

    private val built get() = tracks.filter { it.trackName !in shipped }

    private fun distance(a: LatLon, b: LatLon) = haversineDistance(a.lat, a.lon, b.lat, b.lon)

    private fun bearing(a: LatLon, b: LatLon): Double {
        val dLon = Math.toRadians(b.lon - a.lon)
        val la1 = Math.toRadians(a.lat)
        val la2 = Math.toRadians(b.lat)
        return Math.toDegrees(atan2(sin(dLon) * cos(la2), cos(la1) * sin(la2) - sin(la1) * cos(la2) * cos(dLon)))
    }

    /** The point [metres] along the line from the start, walking forward or back. */
    private fun along(points: List<LatLon>, metres: Double, forward: Boolean): LatLon {
        val walk = if (forward) points else points.reversed()
        var covered = 0.0
        for (i in 1 until walk.size) {
            covered += distance(walk[i - 1], walk[i])
            if (covered >= metres) return walk[i]
        }
        return walk.last()
    }

    @Test
    fun `names are unique`() {
        val names = tracks.map { it.trackName }
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `the first tracks keep the TrackBoard ids drivers already post to`() {
        for ((name, id) in shipped) {
            val track = tracks.single { it.trackName == name }
            val fingerprint = PayloadMapper.timingFingerprint(TrackSeeder.points(0, track))
            assertEquals(name, id, PayloadMapper.premadeTrackId(name, fingerprint))
        }
    }

    @Test
    fun `every track has a line`() {
        for (track in tracks) assertTrue(track.trackName, track.coordinates.orEmpty().size >= 50)
    }

    @Test
    fun `built tracks have a point at least every ten metres`() {
        for (track in built) {
            val points = track.coordinates!!
            val widest = points.zipWithNext { a, b -> distance(a, b) }.max()
            assertTrue("${track.trackName}: $widest m", widest <= 10.5)
        }
    }

    @Test
    fun `built circuits close on their start and are as long as stated`() {
        for (track in built.filter { it.type == "Circuit" }) {
            val points = track.coordinates!!
            assertTrue(track.trackName, distance(points.first(), points.last()) < 1.0)
            val km = points.zipWithNext { a, b -> distance(a, b) }.sum() / 1000
            val stated = track.totalLength!!
            // Kakucs ring keeps the 1.05 km its reverse states; its mapped line is 5.5 % shorter.
            assertTrue("${track.trackName}: $km km, stated $stated", abs(km / stated - 1) < 0.06)
        }
    }

    @Test
    fun `built tracks start on a straight`() {
        // The finish gate is laid square to the line at the first point, so the line has to run
        // straight through it: less than 20 degrees of turn over 60 m either side.
        for (track in built) {
            val points = track.coordinates!!
            val start = points.first()
            val ahead = bearing(start, along(points, 60.0, forward = true))
            val behind = bearing(along(points.dropLast(1), 60.0, forward = false), start)
            val turn = abs((ahead - behind + 540) % 360 - 180)
            assertTrue("${track.trackName}: $turn degrees", turn < 20)
        }
    }
}
