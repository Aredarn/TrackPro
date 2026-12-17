package com.example.trackpro

import com.example.trackpro.dataClasses.LatLonOffset
import com.example.trackpro.dataClasses.RawGPSData
import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.managerClasses.timeAttackManagers.TrackGeometry
import com.example.trackpro.managerClasses.utilities.haversineDistance
import org.junit.Assert.*
import org.junit.Test

class TrackGeometryTest {

    private fun gpsPoint(lat: Double, lon: Double) = RawGPSData(
        id = 0,
        sessionid = 1L,
        timestamp = 0L,
        latitude = lat,
        longitude = lon,
        altitude = 0.0,
        speed = 0f,
        fixQuality = 0
    )

    private fun trackPoint(id: Long, lat: Double, lon: Double, isStart: Boolean = false) =
        TrackCoordinatesData(
            id = id,
            trackId = 1L,
            latitude = lat,
            longitude = lon,
            altitude = 0.0,
            isStartPoint = isStart
        )

    private fun sectorPoint(id: Long, lat: Double, lon: Double, sectorIndex: Int) =
        TrackCoordinatesData(
            id = id,
            trackId = 1L,
            latitude = lat,
            longitude = lon,
            altitude = 0.0,
            isSectorPoint = true,
            sectorIndex = sectorIndex
        )

    // A road running east along latitude 47, in metres from its first point.
    private fun roadAt(eastM: Double, northM: Double = 0.0) = LatLonOffset(
        lat = 47.0 + northM / 111320.0,
        lon = 19.0 + eastM / 75900.0
    )

    private fun road(vararg eastM: Double) = eastM.map { roadAt(it) }

    /** The points as they come back from the database after saving. */
    private fun saved(points: List<TrackCoordinatesData>) =
        TrackGeometry.withStartPoint(points).mapIndexed { i, p -> p.copy(id = i + 1L) }

    private fun fixAt(point: LatLonOffset) = gpsPoint(point.lat, point.lon)

    private fun assertCarOnTheRoadCrosses(
        fromEastM: Double,
        toEastM: Double,
        gate: List<TrackCoordinatesData>
    ) {
        val crossing = TrackGeometry.checkLineCrossing(fixAt(roadAt(fromEastM)), fixAt(roadAt(toEastM)), gate)
        assertNotNull("a car on the road should cross the gate", crossing)
        assertTrue(crossing!!.isForward)
    }

    // ─────────────────────────────────────────────
    // checkLineCrossing basics
    // ─────────────────────────────────────────────

    @Test
    fun `checkLineCrossing returns null when line has fewer than 2 points`() {
        val prev = gpsPoint(47.0, 19.0)
        val curr = gpsPoint(47.0, 19.001)
        val line = listOf(trackPoint(1, 47.001, 19.0005))

        assertNull(TrackGeometry.checkLineCrossing(prev, curr, line))
    }

    @Test
    fun `checkLineCrossing returns null when path does not cross the line`() {
        val prev = gpsPoint(47.0, 19.0)
        val curr = gpsPoint(47.0, 19.001)
        // Line is far to the east; the short east-moving path never reaches it
        val line = listOf(
            trackPoint(1, 46.999, 19.5),
            trackPoint(2, 47.001, 19.5)
        )

        assertNull(TrackGeometry.checkLineCrossing(prev, curr, line))
    }

    // ─────────────────────────────────────────────
    // Direction-aware validity (regression test for the bug where
    // isForward was hardcoded true regardless of crossing direction)
    // ─────────────────────────────────────────────

    @Test
    fun `checkLineCrossing marks a forward crossing valid with ENTERING direction`() {
        // North-south line, built the same way calculateFinishLine/calculateSprintLines
        // build lines for an eastward track: line[0] is the "south" endpoint,
        // line[1] is the "north" endpoint.
        val line = listOf(
            trackPoint(1, 46.999, 19.0005),
            trackPoint(2, 47.001, 19.0005)
        )

        val prev = gpsPoint(47.0, 19.0000) // west of the line
        val curr = gpsPoint(47.0, 19.0010) // east of the line -> forward crossing

        val result = TrackGeometry.checkLineCrossing(prev, curr, line)

        assertNotNull(result)
        assertTrue(result!!.isForward)
        assertEquals(TrackGeometry.CrossingDirection.ENTERING, result.direction)
    }

    @Test
    fun `checkLineCrossing marks a backward rollback crossing invalid with EXITING direction`() {
        val line = listOf(
            trackPoint(1, 46.999, 19.0005),
            trackPoint(2, 47.001, 19.0005)
        )

        val prev = gpsPoint(47.0, 19.0010) // east of the line
        val curr = gpsPoint(47.0, 19.0000) // west of the line -> rolled back

        val result = TrackGeometry.checkLineCrossing(prev, curr, line)

        assertNotNull(result)
        assertFalse(result!!.isForward)
        assertEquals(TrackGeometry.CrossingDirection.EXITING, result.direction)
    }

    @Test
    fun `finish line built from an eastward track only validates eastward crossings`() {
        // A short straight track heading east from the start point.
        val track = listOf(
            trackPoint(1, 47.0, 19.0000, isStart = true),
            trackPoint(2, 47.0, 19.0001),
            trackPoint(3, 47.0, 19.0002),
            trackPoint(4, 47.0, 19.0003),
            trackPoint(5, 47.0, 19.0004)
        )
        val finishLine = TrackGeometry.calculateFinishLine(track)
        assertEquals(2, finishLine.size)

        // Driving forward (east) through the line should be a valid crossing.
        val forward = TrackGeometry.checkLineCrossing(
            gpsPoint(47.0, 18.9998),
            gpsPoint(47.0, 19.0002),
            finishLine
        )
        assertNotNull(forward)
        assertTrue(forward!!.isForward)

        // Overshooting and rolling back (west) across the same line must not
        // register as another valid crossing.
        val rollback = TrackGeometry.checkLineCrossing(
            gpsPoint(47.0, 19.0002),
            gpsPoint(47.0, 18.9998),
            finishLine
        )
        assertNotNull(rollback)
        assertFalse(rollback!!.isForward)
    }

    // ─────────────────────────────────────────────
    // Where along the path the line was crossed
    // ─────────────────────────────────────────────

    @Test
    fun `checkLineCrossing reports how far along the path the line was crossed`() {
        val line = listOf(
            trackPoint(1, 46.999, 19.0005),
            trackPoint(2, 47.001, 19.0005)
        )
        // 0.0003 of the 0.0010 travelled is before the line.
        val result = TrackGeometry.checkLineCrossing(
            gpsPoint(47.0, 19.0002),
            gpsPoint(47.0, 19.0012),
            line
        )

        assertEquals(0.3, result!!.fraction, 1e-6)
    }

    @Test
    fun `crossingTimeMs interpolates between the two fixes`() {
        val before = gpsPoint(47.0, 19.0002).copy(timestamp = 10_000L)
        val after = gpsPoint(47.0, 19.0012).copy(timestamp = 10_100L)

        assertEquals(10_030.0, TrackGeometry.crossingTimeMs(before, after, 0.3), 1e-6)
        assertEquals(10_000.0, TrackGeometry.crossingTimeMs(before, after, 0.0), 1e-6)
        assertEquals(10_100.0, TrackGeometry.crossingTimeMs(before, after, 1.0), 1e-6)
    }

    // ─────────────────────────────────────────────
    // calculateFinishLine
    // ─────────────────────────────────────────────

    @Test
    fun `calculateFinishLine treats the first point as the start when none is marked`() {
        val track = listOf(
            trackPoint(1, 47.0, 19.0000),
            trackPoint(2, 47.0, 19.0001),
            trackPoint(3, 47.0, 19.0002)
        )

        val finishLine = TrackGeometry.calculateFinishLine(track)

        assertEquals(2, finishLine.size)
        assertEquals(19.0, finishLine.map { it.longitude }.average(), 1e-9)
        assertCarOnTheRoadCrosses(-5.0, 5.0, finishLine)
    }

    @Test
    fun `calculateFinishLine ignores the fixes of a car parked at the start`() {
        // Jitter that alone would point north, then the car drives off east.
        val parked = (0..20).map { i ->
            val jitter = roadAt(0.0, northM = (i % 3) * 0.4)
            trackPoint(i + 1L, jitter.lat, jitter.lon)
        }
        val drive = (1..10).map { i ->
            val p = roadAt(i * 3.0)
            trackPoint(100L + i, p.lat, p.lon)
        }

        val finishLine = TrackGeometry.calculateFinishLine(parked + drive)

        assertCarOnTheRoadCrosses(-5.0, 5.0, finishLine)
    }

    @Test
    fun `calculateFinishLine stays finite when every point is in the same place`() {
        val track = (1L..4L).map { trackPoint(it, 47.0, 19.0) }

        TrackGeometry.calculateFinishLine(track).forEach {
            assertTrue(it.latitude.isFinite() && it.longitude.isFinite())
        }
    }

    @Test
    fun `calculateFinishLine returns an empty line for an empty track`() {
        assertTrue(TrackGeometry.calculateFinishLine(emptyList()).isEmpty())
    }

    // ─────────────────────────────────────────────
    // Tracks as the builder saves them
    // ─────────────────────────────────────────────

    @Test
    fun `withStartPoint marks the first point and only that one`() {
        val points = listOf(
            trackPoint(1, 47.0, 19.0000),
            trackPoint(2, 47.0, 19.0001, isStart = true),
            trackPoint(3, 47.0, 19.0002)
        )

        assertEquals(listOf(true, false, false), TrackGeometry.withStartPoint(points).map { it.isStartPoint })
    }

    @Test
    fun `a manually built circuit gets a start gate across the road`() {
        val path = TrackGeometry.buildManualPath(
            start = roadAt(0.0),
            legs = listOf(road(500.0), listOf(roadAt(500.0, 300.0)), listOf(roadAt(0.0, 300.0), roadAt(0.0))),
            sectorWaypoints = emptyList()
        )

        val finishLine = TrackGeometry.calculateFinishLine(saved(path))

        assertCarOnTheRoadCrosses(-5.0, 5.0, finishLine)
    }

    @Test
    fun `buildManualPath starts at the given start and ends at the last routed point`() {
        val path = TrackGeometry.buildManualPath(roadAt(3.0), listOf(road(8.0, 12.0)), emptyList())

        assertEquals(roadAt(3.0).lon, path.first().longitude, 1e-12)
        assertEquals(roadAt(12.0).lon, path.last().longitude, 1e-12)
    }

    @Test
    fun `buildManualPath leaves no gap over 10 m and keeps every routed point`() {
        val routed = road(95.0, 100.0, 437.0)

        val path = TrackGeometry.buildManualPath(roadAt(0.0), listOf(routed), emptyList())

        path.zipWithNext { a, b ->
            assertTrue(haversineDistance(a.latitude, a.longitude, b.latitude, b.longitude) <= 10.01)
        }
        routed.forEach { point -> assertTrue(path.any { it.longitude == point.lon }) }
    }

    @Test
    fun `buildManualPath leaves a path alone when it is already close together`() {
        val path = TrackGeometry.buildManualPath(roadAt(0.0), listOf(road(5.0, 10.0)), emptyList())

        assertEquals(3, path.size)
    }

    @Test
    fun `buildManualPath drops consecutive identical points`() {
        val path = TrackGeometry.buildManualPath(
            roadAt(0.0),
            listOf(road(0.0, 5.0, 5.0), road(5.0, 9.0)),
            emptyList()
        )

        assertEquals(listOf(roadAt(0.0).lon, roadAt(5.0).lon, roadAt(9.0).lon), path.map { it.longitude })
    }

    @Test
    fun `buildManualPath keeps a sector marked on a point it drops as a repeat`() {
        val path = TrackGeometry.buildManualPath(
            roadAt(0.0),
            listOf(road(5.0), road(5.0), road(9.0)),
            sectorWaypoints = listOf(2)
        )

        assertEquals(listOf(false, true, false), path.map { it.isSectorPoint })
    }

    @Test
    fun `buildManualPath puts sectors on the leg ends and none on added points`() {
        val path = TrackGeometry.buildManualPath(
            roadAt(0.0),
            listOf(road(100.0), road(200.0), road(300.0)),
            sectorWaypoints = listOf(2, 1)
        )

        val marked = path.filter { it.isSectorPoint }
        assertEquals(listOf(roadAt(100.0).lon, roadAt(200.0).lon), marked.map { it.longitude })
        assertEquals(listOf(1, 0), marked.map { it.sectorIndex })
    }

    @Test
    fun `buildManualPath stays within what TrackBoard takes on a very long route`() {
        val path = TrackGeometry.buildManualPath(roadAt(0.0), listOf(road(400_000.0)), emptyList())

        assertTrue(path.size <= 15_001)
    }

    // ─────────────────────────────────────────────
    // calculateSprintLines
    // ─────────────────────────────────────────────

    @Test
    fun `calculateSprintLines returns a 2-point start line and a 2-point finish line`() {
        val track = listOf(
            trackPoint(1, 47.0, 19.0000, isStart = true),
            trackPoint(2, 47.0, 19.0001),
            trackPoint(3, 47.0, 19.0002),
            trackPoint(4, 47.0, 19.0003)
        )

        val (startLine, finishLine) = TrackGeometry.calculateSprintLines(track)

        assertEquals(2, startLine.size)
        assertEquals(2, finishLine.size)
    }

    @Test
    fun `calculateSprintLines returns empty lines for a track with fewer than 2 points`() {
        val (startLine, finishLine) = TrackGeometry.calculateSprintLines(listOf(trackPoint(1, 47.0, 19.0)))

        assertTrue(startLine.isEmpty())
        assertTrue(finishLine.isEmpty())
    }

    // ─────────────────────────────────────────────
    // calculateSectorLines
    // ─────────────────────────────────────────────

    @Test
    fun `calculateSectorLines returns empty list when no points are marked as sectors`() {
        val track = listOf(
            trackPoint(1, 47.0, 19.0000, isStart = true),
            trackPoint(2, 47.0, 19.0001),
            trackPoint(3, 47.0, 19.0002)
        )

        assertTrue(TrackGeometry.calculateSectorLines(track).isEmpty())
    }

    @Test
    fun `calculateSectorLines returns one 2-point gate per marked sector, ordered by sectorIndex`() {
        val track = listOf(
            trackPoint(1, 47.0, 19.0000, isStart = true),
            trackPoint(2, 47.0, 19.0001),
            sectorPoint(3, 47.0, 19.0002, sectorIndex = 1),
            trackPoint(4, 47.0, 19.0003),
            sectorPoint(5, 47.0, 19.0004, sectorIndex = 0),
            trackPoint(6, 47.0, 19.0005)
        )

        val sectorLines = TrackGeometry.calculateSectorLines(track)

        // Marked at sectorIndex 0 and 1 -> two gates, ordered 0 then 1 regardless of track position
        assertEquals(2, sectorLines.size)
        sectorLines.forEach { assertEquals(2, it.size) }

        // The first returned gate should be built around the sectorIndex=0 point (id=5),
        // which sits at a different longitude than the sectorIndex=1 point (id=3).
        val firstGateLon = sectorLines[0].map { it.longitude }.average()
        val secondGateLon = sectorLines[1].map { it.longitude }.average()
        assertEquals(19.0004, firstGateLon, 0.00001)
        assertEquals(19.0002, secondGateLon, 0.00001)
    }

    @Test
    fun `a sector gate mid-way along a straight lies across the road`() {
        val track = (0..100).map { i ->
            val p = roadAt(i * 10.0)
            if (i == 50) sectorPoint(i + 1L, p.lat, p.lon, sectorIndex = 0) else trackPoint(i + 1L, p.lat, p.lon)
        }

        val gate = TrackGeometry.calculateSectorLines(track).single()

        assertCarOnTheRoadCrosses(495.0, 505.0, gate)
    }

    @Test
    fun `a sector gate takes its direction from the points behind it at the end of a track`() {
        val track = (0..10).map { i ->
            val p = roadAt(i * 10.0)
            if (i == 10) sectorPoint(i + 1L, p.lat, p.lon, sectorIndex = 0) else trackPoint(i + 1L, p.lat, p.lon)
        }

        val gate = TrackGeometry.calculateSectorLines(track).single()

        assertCarOnTheRoadCrosses(95.0, 105.0, gate)
    }

    @Test
    fun `a sector with no direction to go on is left out rather than given a NaN gate`() {
        val track = listOf(
            trackPoint(1, 47.0, 19.0),
            sectorPoint(2, 47.0, 19.0, sectorIndex = 0),
            trackPoint(3, 47.0, 19.0)
        )

        assertTrue(TrackGeometry.calculateSectorLines(track).isEmpty())
    }

    // ─────────────────────────────────────────────
    // autoSliceSectors
    // ─────────────────────────────────────────────

    @Test
    fun `autoSliceSectors marks sectorCount minus 1 points evenly along the track`() {
        // 11 evenly-spaced points along a straight line -> ~evenly-spaced distance too
        val track = (0..10).map { i -> trackPoint(i.toLong(), 47.0, 19.0000 + i * 0.0001) }

        val sliced = TrackGeometry.autoSliceSectors(track, sectorCount = 3)

        val marked = sliced.filter { it.isSectorPoint }.sortedBy { it.sectorIndex }
        assertEquals(2, marked.size)
        assertEquals(listOf(0, 1), marked.map { it.sectorIndex })
        // Roughly 1/3 and 2/3 of the way along
        assertTrue(marked[0].id in 2..4)
        assertTrue(marked[1].id in 6..8)
    }

    @Test
    fun `autoSliceSectors replaces a previous slicing rather than accumulating`() {
        val track = (0..10).map { i -> trackPoint(i.toLong(), 47.0, 19.0000 + i * 0.0001) }

        val firstPass = TrackGeometry.autoSliceSectors(track, sectorCount = 5)
        assertEquals(4, firstPass.count { it.isSectorPoint })

        val secondPass = TrackGeometry.autoSliceSectors(firstPass, sectorCount = 2)
        assertEquals(1, secondPass.count { it.isSectorPoint })
    }

    @Test
    fun `autoSliceSectors with count under 2 clears all markers`() {
        val track = listOf(
            sectorPoint(1, 47.0, 19.0001, sectorIndex = 0),
            trackPoint(2, 47.0, 19.0002)
        )

        val cleared = TrackGeometry.autoSliceSectors(track, sectorCount = 1)

        assertTrue(cleared.none { it.isSectorPoint })
        assertTrue(cleared.all { it.sectorIndex == null })
    }
}
