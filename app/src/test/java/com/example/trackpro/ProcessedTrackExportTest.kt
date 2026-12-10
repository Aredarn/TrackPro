package com.example.trackpro

import com.example.trackpro.mapping.MappingFix
import com.example.trackpro.mapping.processing.ProcessedTrackExport
import com.example.trackpro.mapping.processing.ProcessingConfig
import com.example.trackpro.mapping.processing.TrackProcessor
import com.example.trackpro.mapping.processing.looksLikeLoop
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.Random
import kotlin.math.PI
import kotlin.math.sin

class ProcessedTrackExportTest {

    private val road = SyntheticRoad(
        curvature = { s -> if (s in 200.0..300.0) 1 / 60.0 else 0.0 },
        lengthM = 600.0,
        height = { 220.0 + 5.0 * sin(2 * PI * it / 300) }
    )

    private fun runs(count: Int, stopAt: Double = 600.0): List<List<MappingFix>> {
        val rng = Random(2)
        return (0 until count).map { i ->
            road.drive(
                SyntheticRoad.Run(laneOffsetM = (i - count / 2) * 0.4, toM = if (i == 0) 600.0 else stopAt, iTowStart = 100_000_000L + i * 1_000_000L),
                rng
            )
        }
    }

    private val track = TrackProcessor.process(runs(4, stopAt = 400.0))!!

    @Test
    fun `CSV has a header, a row per station and a radius only in a bend`() {
        val lines = ProcessedTrackExport.toCsv(track).trim().lines()
        assertEquals(ProcessedTrackExport.CSV_HEADER, lines[0])
        assertEquals(track.stations.size + 1, lines.size)
        val cols = lines[0].split(',')
        assertTrue(lines.drop(1).all { it.split(',').size == cols.size })

        val radiusColumn = cols.indexOf("radius_m")
        val bend = lines.drop(1).map { it.split(',') }.filter { it[0].toDouble() in 220.0..280.0 }
        // Not the first stretch: at the end of an open road the estimate looks one way only, so it is
        // noisier there (documented in the options file).
        val straight = lines.drop(1).map { it.split(',') }.filter { it[0].toDouble() in 40.0..150.0 }
        assertTrue("bend rows ${bend.size}", bend.isNotEmpty() && bend.all { it[radiusColumn].isNotEmpty() })
        assertTrue("radius in the bend ${bend.map { it[radiusColumn] }.take(3)}", bend.map { it[radiusColumn].toDouble() }.average() in 40.0..90.0)
        assertTrue("straight radii ${straight.map { it[radiusColumn] }.filter { it.isNotEmpty() }.take(5)}", straight.all { it[radiusColumn].isEmpty() })
    }

    @Test
    fun `numbers use a dot even when the phone is set to Hungarian`() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale("hu", "HU"))
            val csv = ProcessedTrackExport.toCsv(track)
            val json = ProcessedTrackExport.toGeoJson("t", track)
            assertFalse(csv.lines()[1].contains("47,"))
            assertFalse(json.contains("47,09"))
            assertTrue(csv.lines()[1].contains("47.0"))
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test
    fun `GeoJSON is valid, carries height, and marks the thin stretch as its own feature`() {
        val text = ProcessedTrackExport.toGeoJson("Devi \"Ring\" & co", track)
        val root = Json.parseToJsonElement(text).jsonObject
        assertEquals("FeatureCollection", root["type"]!!.jsonPrimitive.content)

        val features = root["features"]!!.jsonArray
        val line = features[0].jsonObject
        val props = line["properties"]!!.jsonObject
        assertEquals("centerline", props["kind"]!!.jsonPrimitive.content)
        assertEquals("Devi \"Ring\" & co", props["name"]!!.jsonPrimitive.content)
        assertEquals(track.passCount, props["passes"]!!.jsonPrimitive.content.toInt())
        assertFalse(props["closed"]!!.jsonPrimitive.boolean)
        assertTrue(props["reference_offset_m"] is JsonNull)

        val coordinates = line["geometry"]!!.jsonObject["coordinates"]!!.jsonArray
        assertEquals(track.stations.size, coordinates.size)
        val first = coordinates[0].jsonArray
        assertEquals(3, first.size)
        assertEquals(track.stations[0].elevationM, first[2].jsonPrimitive.double, 0.001)

        // Only one run drove 400-600 m, so that stretch is thin.
        val weak = features.drop(1).map { it.jsonObject }
        assertTrue(weak.isNotEmpty())
        assertTrue(weak.all { it["properties"]!!.jsonObject["kind"]!!.jsonPrimitive.content == "weak" })
        assertTrue(weak.any { w -> w["properties"]!!.jsonObject["reasons"]!!.jsonArray.any { (it as JsonPrimitive).content == "FEW_PASSES" } })
    }

    @Test
    fun `a missing value becomes an empty cell and a JSON null, never the word NaN`() {
        val broken = track.copy(stations = track.stations.map { it.copy(elevationSpreadM = Double.NaN, leftExtentM = Double.NaN) })
        val csv = ProcessedTrackExport.toCsv(broken)
        assertFalse(csv.contains("NaN"))
        val json = ProcessedTrackExport.toGeoJson("t", broken.copy(stations = broken.stations.map { it.copy(elevationM = Double.NaN) }))
        assertFalse(json.contains("NaN"))
        Json.parseToJsonElement(json) // still valid
    }

    @Test
    fun `a recording that ends where it began is taken for a circuit, a road is not`() {
        assertFalse(looksLikeLoop(runs(1).single()))

        val radius = 80.0
        val loopLength = 2 * 300.0 + 2 * PI * radius
        fun k(s0: Double): Double {
            val s = (s0 + 150.0) % loopLength
            return when {
                s < 300 -> 0.0
                s < 300 + PI * radius -> 1 / radius
                s < 600 + PI * radius -> 0.0
                else -> 1 / radius
            }
        }
        val loop = SyntheticRoad({ k(it) }, loopLength, { 200.0 })
        val lap = loop.drive(SyntheticRoad.Run(), Random(4))
        assertTrue(looksLikeLoop(lap))
        // Short and nearly stationary is not a circuit either.
        assertFalse(looksLikeLoop(lap.take(60)))
        val closed = TrackProcessor.process(listOf(lap + lap), ProcessingConfig(closed = looksLikeLoop(lap)))!!
        assertTrue(closed.closed)
    }
}
