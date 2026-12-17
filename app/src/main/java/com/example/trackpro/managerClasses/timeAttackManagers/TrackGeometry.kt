package com.example.trackpro.managerClasses.timeAttackManagers

import android.util.Log
import com.example.trackpro.dataClasses.LatLonOffset
import com.example.trackpro.dataClasses.RawGPSData
import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.managerClasses.utilities.haversineDistance
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

object TrackGeometry {
    private const val TAG = "TrackGeometry"
    private const val FINISH_LINE_WIDTH_METERS = 12.0
    private const val METERS_PER_DEGREE_LATITUDE = 111320.0
    private const val SPRINT_GATE_WIDTH_METERS = 80.0
    private const val SPRINT_BACKUP_MAX_GAP_M = 80.0
    private const val GATE_DIRECTION_POINTS = 5
    /**
     * Points closer to a gate than this say nothing about the road's direction. A live recording
     * usually starts parked, so the first fixes are GPS jitter around one spot.
     */
    private const val GATE_DIRECTION_MIN_DISTANCE_M = 5.0
    /**
     * The widest gap a manually built path may have. A gate takes its direction from the points
     * either side of it, so those have to be close enough to describe the road at the gate.
     */
    private const val MAX_POINT_SPACING_M = 10.0
    /** Stays under what TrackBoard accepts for one track, however long the route. */
    private const val MAX_DENSE_POINTS = 15_000

    data class Vector(val x: Double, val y: Double) {
        operator fun plus(v: Vector) = Vector(x + v.x, y + v.y)
        operator fun minus(v: Vector) = Vector(x - v.x, y - v.y)
        operator fun times(scalar: Double) = Vector(x * scalar, y * scalar)
        fun cross(v: Vector) = x * v.y - y * v.x
        fun length() = sqrt(x * x + y * y)
        fun normalized() = this * (1.0 / length())
    }

    enum class CrossingDirection { ENTERING, EXITING }
    /**
     * A detected crossing of a gate line.
     *
     * [isForward] is true when the crossing matches the direction the track was *recorded*
     * in. It is NOT "is this a valid lap": a track driven in reverse produces a perfectly
     * valid lap whose every crossing is non-forward. Circuit timing therefore ignores this
     * and locks onto whichever direction the first crossing of the session establishes;
     * only Sprint timing, whose start and finish are distinct lines, still requires forward.
     *
     * [fraction] is how far along the car's path from the earlier fix to the later one the
     * line was crossed, 0.0 to 1.0. It is what turns a crossing into a *time* finer than the
     * GPS rate - see [crossingTimeMs].
     */
    data class CrossingResult(
        val isForward: Boolean,
        val direction: CrossingDirection,
        val fraction: Double
    )

    /**
     * When the car crossed a line, on the fixes' own clock: interpolated between the two fixes
     * either side of it by how far along that segment the crossing lay.
     *
     * Timing a crossing by the fix *after* it rounds every lap boundary up to the next sample -
     * up to 100 ms at 10 Hz at each end of a lap, on a display that shows hundredths. Assuming
     * constant speed across one sample interval is far closer than that.
     */
    fun crossingTimeMs(prev: RawGPSData, curr: RawGPSData, fraction: Double): Double =
        prev.timestamp + fraction.coerceIn(0.0, 1.0) * (curr.timestamp - prev.timestamp)

    fun calculateFinishLine(track: List<TrackCoordinatesData>): List<TrackCoordinatesData> {
        // Tracks saved before the builder marked a start have none, and those began at their
        // first point. Their rows stay as they are: the start flag is part of timingFingerprint.
        val startPoint = track.find { it.isStartPoint } ?: track.firstOrNull() ?: return track

        return buildGateLine(track, startPoint, idBase = -1) ?: run {
            Log.w(TAG, "Not enough points near start")
            if (track.size >= 2) listOf(track[0], track[1]) else track
        }
    }

    /**
     * Computes a perpendicular gate line (2 points) through each point on the track that was
     * marked as a sector split during track building, ordered by sectorIndex. Tracks with no
     * marked sector points (e.g. the bundled seed tracks) simply return an empty list.
     */
    fun calculateSectorLines(track: List<TrackCoordinatesData>): List<List<TrackCoordinatesData>> {
        val sectorPoints = track.filter { it.isSectorPoint }
            .sortedBy { it.sectorIndex ?: Int.MAX_VALUE }

        return sectorPoints.mapIndexedNotNull { index, point ->
            buildGateLine(track, point, idBase = -100 - (index * 2L))
        }
    }

    /**
     * Returns a copy of [track] with sector markers placed automatically at [sectorCount] even
     * distance intervals along the path (e.g. sectorCount=3 marks the two points closest to
     * 1/3 and 2/3 of the total distance). Any existing sector markers are cleared first, so
     * calling this again with a different count simply replaces the previous slicing. Points
     * are matched back to the DB by id, so this is safe to persist with an @Update.
     */
    fun autoSliceSectors(track: List<TrackCoordinatesData>, sectorCount: Int): List<TrackCoordinatesData> {
        if (sectorCount < 2 || track.size < sectorCount) {
            return track.map { it.copy(isSectorPoint = false, sectorIndex = null) }
        }

        val cumulative = DoubleArray(track.size)
        for (i in 1 until track.size) {
            cumulative[i] = cumulative[i - 1] + haversineDistance(
                track[i - 1].latitude, track[i - 1].longitude,
                track[i].latitude, track[i].longitude
            )
        }
        val totalDist = cumulative.last()
        if (totalDist <= 0.0) {
            return track.map { it.copy(isSectorPoint = false, sectorIndex = null) }
        }

        // One boundary per internal division point (sectorCount-1 boundaries -> sectorCount sectors)
        val boundaryIndices = (1 until sectorCount).map { k ->
            val target = totalDist * k / sectorCount
            cumulative.indices.minByOrNull { abs(cumulative[it] - target) } ?: 0
        }.distinct().sorted()

        return track.mapIndexed { i, point ->
            val sectorIdx = boundaryIndices.indexOf(i)
            if (sectorIdx >= 0) {
                point.copy(isSectorPoint = true, sectorIndex = sectorIdx)
            } else if (point.isSectorPoint) {
                point.copy(isSectorPoint = false, sectorIndex = null)
            } else {
                point
            }
        }
    }

    /** A copy of [points] ready to save: the first one is the start, and only that one. */
    fun withStartPoint(points: List<TrackCoordinatesData>): List<TrackCoordinatesData> =
        points.mapIndexed { index, point -> point.copy(isStartPoint = index == 0) }

    /**
     * The path of a manually built track: [start], then each routed leg in turn, with repeats
     * dropped and no gap over [MAX_POINT_SPACING_M]. [sectorWaypoints] holds waypoint indices in
     * sector order; waypoint 0 is [start] and waypoint n is the end of leg n-1.
     */
    fun buildManualPath(
        start: LatLonOffset,
        legs: List<List<LatLonOffset>>,
        sectorWaypoints: List<Int>
    ): List<TrackCoordinatesData> {
        fun sectorIdxFor(waypointIdx: Int): Int? =
            sectorWaypoints.indexOf(waypointIdx).takeIf { it >= 0 }

        val path = mutableListOf<TrackCoordinatesData>()
        fun add(point: LatLonOffset, sector: Int?) {
            val last = path.lastOrNull()
            if (last == null || last.latitude != point.lat || last.longitude != point.lon) {
                path += TrackCoordinatesData(
                    trackId = 0L,
                    latitude = point.lat,
                    longitude = point.lon,
                    altitude = null,
                    isSectorPoint = sector != null,
                    sectorIndex = sector
                )
            } else if (sector != null && !last.isSectorPoint) {
                // The repeat is dropped, but the sector marked on it is not.
                path[path.lastIndex] = last.copy(isSectorPoint = true, sectorIndex = sector)
            }
        }

        add(start, sectorIdxFor(0))
        legs.forEachIndexed { legIdx, leg ->
            leg.forEachIndexed { i, point ->
                add(point, if (i == leg.lastIndex) sectorIdxFor(legIdx + 1) else null)
            }
        }
        return densifyPath(path)
    }

    /** [path] with plain points added along its straights, so no two are far apart. */
    private fun densifyPath(path: List<TrackCoordinatesData>): List<TrackCoordinatesData> {
        val gaps = path.zipWithNext { a, b ->
            haversineDistance(a.latitude, a.longitude, b.latitude, b.longitude)
        }
        val spacing = max(MAX_POINT_SPACING_M, gaps.sum() / MAX_DENSE_POINTS)

        return path.flatMapIndexed { i, point ->
            val next = path.getOrNull(i + 1) ?: return@flatMapIndexed listOf(point)
            val steps = ceil(gaps[i] / spacing).toInt()
            listOf(point) + (1 until steps).map { step ->
                point.copy(
                    latitude = point.latitude + (next.latitude - point.latitude) * step / steps,
                    longitude = point.longitude + (next.longitude - point.longitude) * step / steps,
                    isSectorPoint = false,
                    sectorIndex = null
                )
            }
        }
    }

    /**
     * Builds a perpendicular gate line through [atPoint], oriented to the track's local
     * direction of travel around it (same construction as the finish/sector lines), or null
     * if there aren't enough nearby points to establish a direction.
     */
    private fun buildGateLine(
        track: List<TrackCoordinatesData>,
        atPoint: TrackCoordinatesData,
        idBase: Long
    ): List<TrackCoordinatesData>? {
        fun nearestMoved(side: List<TrackCoordinatesData>) = side.asSequence()
            .filter {
                haversineDistance(atPoint.latitude, atPoint.longitude, it.latitude, it.longitude) >=
                        GATE_DIRECTION_MIN_DISTANCE_M
            }
            .take(GATE_DIRECTION_POINTS)
            .toList()

        fun sumOfOffsets(points: List<TrackCoordinatesData>) =
            points.fold(Vector(0.0, 0.0)) { acc, point ->
                acc + Vector(point.longitude - atPoint.longitude, point.latitude - atPoint.latitude)
            }

        val index = track.indexOf(atPoint)
        val ahead = nearestMoved(track.subList(index + 1, track.size))
        val behind = nearestMoved(track.subList(0, index).asReversed())
        if (ahead.isEmpty() && behind.isEmpty()) return null

        // Points behind count backwards. Added as they are, the two sides cancel out on a straight.
        val avgDirection = (sumOfOffsets(ahead) - sumOfOffsets(behind)) *
                (1.0 / (ahead.size + behind.size))
        if (avgDirection.length() == 0.0) return null

        val perpendicular = Vector(-avgDirection.y, avgDirection.x).normalized()
        val lineLength = FINISH_LINE_WIDTH_METERS / METERS_PER_DEGREE_LATITUDE
        val scaledPerpendicular = perpendicular * lineLength

        return listOf(
            atPoint.copy(
                id = idBase,
                latitude = atPoint.latitude - scaledPerpendicular.y,
                longitude = atPoint.longitude - scaledPerpendicular.x,
                isStartPoint = false,
                isSectorPoint = false
            ),
            atPoint.copy(
                id = idBase - 1,
                latitude = atPoint.latitude + scaledPerpendicular.y,
                longitude = atPoint.longitude + scaledPerpendicular.x,
                isStartPoint = false,
                isSectorPoint = false
            )
        )
    }


    fun calculateSprintLines(
        track: List<TrackCoordinatesData>
    ): Pair<List<TrackCoordinatesData>, List<TrackCoordinatesData>> {
        if (track.size < 2) return emptyList<TrackCoordinatesData>() to emptyList()

        // Start line: first 2 points with perpendicular offset
        val startPoint = track.first()
        val startDirection = calculateDirection(startPoint, track[1])
        val startPerpendicular = Vector(-startDirection.y, startDirection.x).normalized()
        val startLineLength = FINISH_LINE_WIDTH_METERS / METERS_PER_DEGREE_LATITUDE
        val startLine = listOf(
            startPoint.copy(
                id = -10,
                latitude = startPoint.latitude - startPerpendicular.y * startLineLength / 2,
                longitude = startPoint.longitude - startPerpendicular.x * startLineLength / 2
            ),
            startPoint.copy(
                id = -11,
                latitude = startPoint.latitude + startPerpendicular.y * startLineLength / 2,
                longitude = startPoint.longitude + startPerpendicular.x * startLineLength / 2
            )
        )

        // Finish line: last 2 points with perpendicular offset
        val finishPoint = track.last()
        val finishDirection = calculateDirection(track[track.size - 2], finishPoint)
        val finishPerpendicular = Vector(-finishDirection.y, finishDirection.x).normalized()
        val finishLineLength = FINISH_LINE_WIDTH_METERS / METERS_PER_DEGREE_LATITUDE
        val finishLine = listOf(
            finishPoint.copy(
                id = -20,
                latitude = finishPoint.latitude - finishPerpendicular.y * finishLineLength / 2,
                longitude = finishPoint.longitude - finishPerpendicular.x * finishLineLength / 2
            ),
            finishPoint.copy(
                id = -21,
                latitude = finishPoint.latitude + finishPerpendicular.y * finishLineLength / 2,
                longitude = finishPoint.longitude + finishPerpendicular.x * finishLineLength / 2
            )
        )

        return startLine to finishLine
    }

    /**
     * Extra gates for a sprint: on the route's second point (start) and second-to-last point
     * (finish), each [SPRINT_GATE_WIDTH_METERS] wide. The first and last points are where the
     * driver stood while building the track, often off the road, so a car driving the route
     * never crosses a gate there. Only added when that point is close to its neighbour, so the
     * extra gate cannot shift the timing by more than a few car lengths.
     */
    fun calculateSprintBackupGates(
        track: List<TrackCoordinatesData>
    ): Pair<List<List<TrackCoordinatesData>>, List<List<TrackCoordinatesData>>> {
        if (track.size < 4) return emptyList<List<TrackCoordinatesData>>() to emptyList()

        fun gate(at: TrackCoordinatesData, toward: TrackCoordinatesData, id: Long): List<TrackCoordinatesData> {
            val d = calculateDirection(at, toward)
            val perp = Vector(-d.y, d.x).normalized()
            val half = SPRINT_GATE_WIDTH_METERS / METERS_PER_DEGREE_LATITUDE / 2
            return listOf(
                at.copy(id = id, latitude = at.latitude - perp.y * half, longitude = at.longitude - perp.x * half),
                at.copy(id = id - 1, latitude = at.latitude + perp.y * half, longitude = at.longitude + perp.x * half)
            )
        }

        fun near(a: TrackCoordinatesData, b: TrackCoordinatesData) =
            haversineDistance(a.latitude, a.longitude, b.latitude, b.longitude) <= SPRINT_BACKUP_MAX_GAP_M

        val n = track.size
        val starts = mutableListOf<List<TrackCoordinatesData>>()
        val finishes = mutableListOf<List<TrackCoordinatesData>>()
        if (near(track[0], track[1])) starts += gate(track[1], track[2], -30)
        if (near(track[n - 2], track[n - 1])) finishes += gate(track[n - 2], track[n - 1], -40)
        return starts to finishes
    }

    private fun calculateDirection(
        from: TrackCoordinatesData,
        to: TrackCoordinatesData
    ): Vector {
        return Vector(
            to.longitude - from.longitude,
            to.latitude - from.latitude
        ).normalized()
    }


    fun checkLineCrossing(
        prev: RawGPSData,
        curr: RawGPSData,
        line: List<TrackCoordinatesData>
    ): CrossingResult? {
        if (line.size < 2) return null

        // Standardize to (X = Lon, Y = Lat)
        val prevPos = Vector(prev.longitude, prev.latitude)
        val currPos = Vector(curr.longitude, curr.latitude)
        val lineStart = Vector(line[0].longitude, line[0].latitude)
        val lineEnd = Vector(line[1].longitude, line[1].latitude)

        val fraction = findIntersection(prevPos, currPos, lineStart, lineEnd)

        return fraction?.let {
            val direction = determineDirection(prevPos, currPos, lineStart, lineEnd)
            // Lines are built with the perpendicular rotated from the track's recorded
            // direction of travel, so ENTERING means the car crossed the way the track was
            // recorded. Callers use direction to reject the car overshooting a line and
            // rolling back across it - which is the *opposite* direction to however it
            // first crossed - without assuming the track is only ever driven one way.
            CrossingResult(direction == CrossingDirection.ENTERING, direction, it)
        }
    }

    /**
     * Where segment a1-a2 crosses segment b1-b2, as the fraction of the way from a1 to a2, or
     * null if they do not cross.
     */
    private fun findIntersection(a1: Vector, a2: Vector, b1: Vector, b2: Vector): Double? {
        val r = a2 - a1 // Car vector
        val s = b2 - b1 // Finish line vector
        val rxs = r.cross(s)

        // If rxs is 0, the lines are parallel and will never intersect
        if (Math.abs(rxs) < 1e-10) return null

        val qmp = b1 - a1
        val t = qmp.cross(s) / rxs
        val u = qmp.cross(r) / rxs

        // t is the "time" along the car's path (0.0 to 1.0)
        // u is the "position" along the finish line (0.0 to 1.0)
        return if (t in 0.0..1.0 && u in 0.0..1.0) t else null
    }

    private fun determineDirection(
        prevPos: Vector,
        currPos: Vector,
        lineStart: Vector,
        lineEnd: Vector
    ) = if ((currPos - prevPos).cross(lineEnd - lineStart) > 0) {
        CrossingDirection.ENTERING
    } else {
        CrossingDirection.EXITING
    }
}