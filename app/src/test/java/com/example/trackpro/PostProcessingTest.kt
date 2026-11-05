package com.example.trackpro

import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.managerClasses.calculationClasses.PostProcessing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PostProcessingTest {

    // Points along a line east, in metres from the start.
    private fun path(vararg eastM: Double) = eastM.map {
        TrackCoordinatesData(trackId = 1L, latitude = 47.0, longitude = 19.0 + it / 75900.0, altitude = null)
    }

    @Test
    fun `findLapEnd does not close the lap on the points just after the start`() {
        val points = path(0.0, 10.0, 20.0, 60.0, 100.0, 60.0, 30.0, 10.0)

        assertEquals(6, PostProcessing.findLapEnd(points, 0, lapThreshold = 50.0))
    }

    @Test
    fun `findLapEnd finds no end on a path that never comes back`() {
        assertNull(PostProcessing.findLapEnd(path(0.0, 10.0, 60.0, 100.0), 0, lapThreshold = 50.0))
    }

    @Test
    fun `findLapEnd finds no end on a path that never leaves the start`() {
        assertNull(PostProcessing.findLapEnd(path(0.0, 10.0, 20.0), 0, lapThreshold = 50.0))
    }
}
