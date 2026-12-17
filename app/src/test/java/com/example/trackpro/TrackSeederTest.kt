package com.example.trackpro

import com.example.trackpro.dataClasses.LatLon
import com.example.trackpro.dataClasses.TrackJson
import com.example.trackpro.managerClasses.TrackSeeder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSeederTest {

    private fun track(name: String, points: Int) = TrackJson(
        trackName = name,
        totalLength = 1.0,
        country = "Hungary",
        type = "Circuit",
        coordinates = List(points) { LatLon(47.0 + it * 0.0001, 19.0) },
    )

    @Test
    fun `adds the tracks the database does not have by name`() {
        val plan = TrackSeeder.plan(
            listOf(track("Hungaroring", 5), track("Red Bull Ring", 5)),
            existingNames = setOf("Hungaroring"),
            emptyTrackIds = emptyMap(),
        )
        assertEquals(listOf("Red Bull Ring"), plan.insert.map { it.trackName })
        assertTrue(plan.fill.isEmpty())
    }

    @Test
    fun `fills in a track that was seeded without points`() {
        val plan = TrackSeeder.plan(
            listOf(track("Euro-ring", 5), track("Hungaroring", 5)),
            existingNames = setOf("Euro-ring", "Hungaroring"),
            emptyTrackIds = mapOf("Euro-ring" to 3L),
        )
        assertTrue(plan.insert.isEmpty())
        assertEquals(listOf(3L to "Euro-ring"), plan.fill.map { (id, t) -> id to t.trackName })
    }

    @Test
    fun `leaves a track with points alone, and fills nothing from an empty bundled track`() {
        val plan = TrackSeeder.plan(
            listOf(track("Hungaroring", 5), track("Somewhere", 0)),
            existingNames = setOf("Hungaroring", "Somewhere"),
            emptyTrackIds = mapOf("Somewhere" to 9L),
        )
        assertTrue(plan.isEmpty)
    }

    @Test
    fun `marks only the first point as the start`() {
        val points = TrackSeeder.points(7, track("Kakucs ring", 4))
        assertEquals(listOf(true, false, false, false), points.map { it.isStartPoint })
        assertTrue(points.all { it.trackId == 7L && it.altitude == null })
    }
}
