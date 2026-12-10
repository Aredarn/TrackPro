package com.example.trackpro

import com.example.trackpro.mapping.MappingFix
import com.example.trackpro.mapping.processing.PassRole
import com.example.trackpro.mapping.processing.ProcessedTrack
import com.example.trackpro.mapping.processing.ProcessingConfig
import com.example.trackpro.mapping.processing.TrackProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Track width from passes driven at the two edges. The truth is a road that is 8 m wide for the first
 * half and widens to 11 m; the car is 1.8 m wide, so an edge pass runs 0.9 m inside the edge line.
 */
class TrackWidthTest {

    private val road = SyntheticRoad(
        curvature = { s -> if (s in 300.0..420.0) 1 / 90.0 else 0.0 },
        lengthM = 1_000.0,
        height = { 200.0 + 4.0 * sin(it / 160.0) }
    )

    /** Half the track width at [s]: 4.0 m up to 500 m, widening to 5.5 m by 600 m. */
    private fun half(s: Double) = 4.0 + 1.5 * ((s - 500.0) / 100.0).coerceIn(0.0, 1.0)
    private val carHalf = 0.9

    private var counter = 0
    private fun drive(lane: (Double) -> Double, reverse: Boolean = false): List<MappingFix> {
        val i = counter++
        return road.drive(
            SyntheticRoad.Run(laneOffsetFn = lane, reverse = reverse, iTowStart = 100_000_000L + i * 1_000_000L),
            Random(40L + i)
        )
    }

    private fun centre(n: Int) = (0 until n).map { drive({ _ -> (it - n / 2) * 0.4 }) }
    private fun leftEdge(n: Int) = (0 until n).map { drive({ s -> half(s) - carHalf }) }
    private fun rightEdge(n: Int) = (0 until n).map { drive({ s -> -(half(s) - carHalf) }) }

    private fun process(sessions: List<List<MappingFix>>, roles: List<PassRole>?): ProcessedTrack {
        counter = 0
        return TrackProcessor.process(sessions, ProcessingConfig(), roles)!!
    }

    private class Errors(val left: Double, val right: Double, val total: Double, val lateral: Double, val widening: Double)

    private fun judge(track: ProcessedTrack): Errors {
        var hint = -1
        var l = 0.0; var r = 0.0; var t = 0.0; var lat = 0.0; var n = 0
        var wideAt200 = Double.NaN; var wideAt800 = Double.NaN
        for (st in track.stations) {
            val j = road.nearest(road.frame.x(st.longitude), road.frame.y(st.latitude), hint).also { hint = it }
            val s = j * road.step
            val nx = -sin(road.theta[j]); val ny = cos(road.theta[j])
            val px = road.frame.x(st.longitude); val py = road.frame.y(st.latitude)
            if (s in 200.0..199.0 + 1.0 || abs(s - 200.0) < 0.6) wideAt200 = st.leftWidthM + st.rightWidthM
            if (abs(s - 800.0) < 0.6) wideAt800 = st.leftWidthM + st.rightWidthM
            if (s < 40 || s > road.lengthM - 40) continue
            lat += ((px - road.x[j]) * nx + (py - road.y[j]) * ny).let { it * it }
            if (!st.leftWidthM.isNaN() && !st.rightWidthM.isNaN()) {
                l += (st.leftWidthM - half(s)).let { it * it }
                r += (st.rightWidthM - half(s)).let { it * it }
                t += (st.leftWidthM + st.rightWidthM - 2 * half(s)).let { it * it }
                n++
            }
        }
        return Errors(sqrt(l / n), sqrt(r / n), sqrt(t / n), sqrt(lat / track.stations.size), wideAt800 - wideAt200)
    }

    @Test
    fun `both edges driven give the width on each side and see it widen`() {
        val sessions = centre(4) + leftEdge(3) + rightEdge(3)
        val roles = List(4) { PassRole.CENTER } + List(3) { PassRole.LEFT_EDGE } + List(3) { PassRole.RIGHT_EDGE }
        val track = process(sessions, roles)
        val e = judge(track)
        println("width error: left ${"%.2f".format(e.left)} m, right ${"%.2f".format(e.right)} m, total ${"%.2f".format(e.total)} m; widening 200 -> 800 m: ${"%.2f".format(e.widening)} m (true 3.00)")
        assertEquals(3, track.leftEdgePasses)
        assertEquals(3, track.rightEdgePasses)
        // Each side carries its own passes' slow receiver error (0.8 m per run, three runs): about 0.5 m each.
        assertTrue("left ${e.left}", e.left < 0.8)
        assertTrue("right ${e.right}", e.right < 0.8)
        assertTrue("total ${e.total}", e.total < 1.0)
        assertEquals(3.0, e.widening, 1.2)
    }

    @Test
    fun `edge passes do not drag the centreline toward the edge they drove`() {
        // More edge passes than centre passes, five of them on the left: a median over everything lands on the left edge.
        val centreRuns = centre(3)
        val edgeRuns = leftEdge(5) + rightEdge(1)
        val rolesCentre = List(3) { PassRole.CENTER }
        val rolesEdges = List(5) { PassRole.LEFT_EDGE } + PassRole.RIGHT_EDGE
        val onlyCentre = judge(process(centreRuns, rolesCentre)).lateral
        val withRoles = judge(process(centreRuns + edgeRuns, rolesCentre + rolesEdges)).lateral
        val withoutRoles = judge(process(centreRuns + edgeRuns, null)).lateral
        println("centreline lateral error: centre passes alone ${"%.2f".format(onlyCentre)} m, edge passes marked ${"%.2f".format(withRoles)} m, not marked ${"%.2f".format(withoutRoles)} m")
        // Marked as edges they leave the line exactly where the centre passes put it...
        assertEquals(onlyCentre, withRoles, 1e-6)
        // ...unmarked, the same recordings move it most of the way to the left edge.
        assertTrue("without roles $withoutRoles vs $onlyCentre", withoutRoles > onlyCentre + 1.5)
    }

    @Test
    fun `one edge driven gives that side only`() {
        val sessions = centre(4) + leftEdge(3)
        val roles = List(4) { PassRole.CENTER } + List(3) { PassRole.LEFT_EDGE }
        val track = process(sessions, roles)
        assertEquals(3, track.leftEdgePasses)
        assertEquals(0, track.rightEdgePasses)
        assertTrue(track.stations.all { it.rightWidthM.isNaN() })
        val mid = track.stations.filter { it.sM in 100.0..400.0 }
        assertTrue(mid.all { !it.leftWidthM.isNaN() })
        assertEquals(4.0, mid.map { it.leftWidthM }.average(), 0.8)
    }

    @Test
    fun `an edge pass driven against the line counts for the other side`() {
        // Seed runs forward. This pass drives backwards along the right edge of the road, so to its driver it is the left edge.
        val sessions = centre(4) + leftEdge(3) + listOf(
            drive({ s -> -(half(s) - carHalf) }, reverse = true),
            drive({ s -> -(half(s) - carHalf) }, reverse = true)
        )
        val roles = List(4) { PassRole.CENTER } + List(3) { PassRole.LEFT_EDGE } + List(2) { PassRole.LEFT_EDGE }
        val track = process(sessions, roles)
        assertEquals(3, track.leftEdgePasses)
        assertEquals(2, track.rightEdgePasses)
        val mid = track.stations.filter { it.sM in 100.0..400.0 && !it.rightWidthM.isNaN() }
        assertTrue(mid.isNotEmpty())
        assertEquals(4.0, mid.map { it.rightWidthM }.average(), 0.8)
    }

    @Test
    fun `with no centre passes the edges make the line and still give both widths`() {
        val sessions = leftEdge(3) + rightEdge(3)
        val roles = List(3) { PassRole.LEFT_EDGE } + List(3) { PassRole.RIGHT_EDGE }
        val track = process(sessions, roles)
        val e = judge(track)
        println("edges only: total width error ${"%.2f".format(e.total)} m, centreline ${"%.2f".format(e.lateral)} m")
        assertTrue("total ${e.total}", e.total < 1.3)
        // The line from the edges alone sits near the middle because the two sides balance.
        assertTrue("lateral ${e.lateral}", e.lateral < 0.8)
    }

    @Test
    fun `a pass labelled as the wrong edge gives no width rather than a wrong one`() {
        // These are right-edge passes, labelled left: they sit 3.1 m to the right, so the 'left' edge would be negative.
        val sessions = centre(4) + rightEdge(3)
        val roles = List(4) { PassRole.CENTER } + List(3) { PassRole.LEFT_EDGE }
        val track = process(sessions, roles)
        assertTrue(track.stations.filter { it.sM in 50.0..450.0 }.all { it.leftWidthM.isNaN() })
    }

    @Test
    fun `without edge passes nothing is reported as a width`() {
        val track = process(centre(4), null)
        assertTrue(track.stations.all { it.leftWidthM.isNaN() && it.rightWidthM.isNaN() })
        assertEquals(0, track.leftEdgePasses)
    }

    @Test
    fun `one role per session is required`() {
        try {
            TrackProcessor.process(centre(3), ProcessingConfig(), listOf(PassRole.CENTER))
            fail("a role list of the wrong length should be refused")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun `the exported edge points are a track width apart`() {
        val sessions = centre(4) + leftEdge(3) + rightEdge(3)
        val roles = List(4) { PassRole.CENTER } + List(3) { PassRole.LEFT_EDGE } + List(3) { PassRole.RIGHT_EDGE }
        val track = process(sessions, roles)
        val csv = com.example.trackpro.mapping.processing.ProcessedTrackExport.toCsv(track).trim().lines()
        val cols = csv[0].split(',')
        fun col(cells: List<String>, name: String) = cells[cols.indexOf(name)]
        var checked = 0
        for (line in csv.drop(1)) {
            val c = line.split(',')
            if (col(c, "left_edge_x_m").isEmpty() || col(c, "right_edge_x_m").isEmpty()) continue
            val apart = kotlin.math.hypot(
                col(c, "left_edge_x_m").toDouble() - col(c, "right_edge_x_m").toDouble(),
                col(c, "left_edge_y_m").toDouble() - col(c, "right_edge_y_m").toDouble()
            )
            // The widths are written to 0.01 m each, so the sum is good to 0.02 m.
            assertEquals(col(c, "left_width_m").toDouble() + col(c, "right_width_m").toDouble(), apart, 0.02)
            checked++
        }
        assertTrue("checked $checked rows", checked > 500)
    }
}
