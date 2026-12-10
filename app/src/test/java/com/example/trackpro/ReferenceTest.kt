package com.example.trackpro

import com.example.trackpro.mapping.processing.ImportFailure
import com.example.trackpro.mapping.processing.ImportResult
import com.example.trackpro.mapping.processing.ProcessingConfig
import com.example.trackpro.mapping.processing.ReferenceImport
import com.example.trackpro.mapping.processing.ReferencePoint
import com.example.trackpro.mapping.processing.ReferenceProfile
import com.example.trackpro.mapping.processing.ReferenceStore
import com.example.trackpro.mapping.processing.TrackProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class ReferenceTest {

    private fun ok(text: String): List<ReferencePoint> = (ReferenceImport.parse(text) as ImportResult.Ok).points
    private fun failure(text: String): ImportFailure = (ReferenceImport.parse(text) as ImportResult.Failed).reason

    // ── Profile ───────────────────────────────────────────────────────────────────────────

    /** Points 10 m apart going north on a 10 % grade: height = 200 + 0.1 * distance. */
    private val slope = (0..50).map { ReferencePoint(47.0 + it * 10.0 / 111_195.0, 17.5, 200.0 + it * 1.0) }

    @Test
    fun `height is interpolated along the segment, not taken from the nearest point`() {
        val profile = ReferenceProfile(slope)
        val atSevenMetres = profile.heightM(47.0 + 7.0 / 111_195.0, 17.5)!!
        // The nearest point is 3 m away and would say 201.0; the slope says 200.7.
        assertEquals(200.7, atSevenMetres, 0.02)
    }

    @Test
    fun `a place beside the road still gets the height of the road, one far away gets none`() {
        val profile = ReferenceProfile(slope)
        val beside = profile.heightM(47.0 + 200.0 / 111_195.0, 17.5 + 8.0 / (111_195.0 * cos(Math.toRadians(47.0))))
        assertEquals(220.0, beside!!, 0.05)
        assertNull(profile.heightM(47.0 + 200.0 / 111_195.0, 17.5 + 80.0 / (111_195.0 * cos(Math.toRadians(47.0)))))
        assertNull(profile.heightM(48.0, 17.5))
    }

    @Test
    fun `a long gap is not drawn as a line and describes the joined length`() {
        val a = ReferencePoint(47.0, 17.5, 100.0)
        val b = ReferencePoint(47.0 + 10.0 / 111_195.0, 17.5, 101.0)
        val far = ReferencePoint(47.0 + 1_000.0 / 111_195.0, 17.5, 150.0)
        val profile = ReferenceProfile(listOf(a, b, far))
        assertEquals(10.0, profile.lengthM, 0.2)
        // Midway across the gap there is nothing to interpolate between.
        assertNull(profile.heightM(47.0 + 500.0 / 111_195.0, 17.5))
        assertEquals(150.0, profile.heightM(47.0 + 1_000.0 / 111_195.0, 17.5)!!, 0.01)
        assertEquals(100.0, profile.minElevationM, 0.0)
        assertEquals(150.0, profile.maxElevationM, 0.0)
    }

    // ── CSV ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `CSV with a header, in any column order`() {
        val points = ok("elevation,lon,lat\n201.5,17.52,47.11\n202.5,17.53,47.12\n")
        assertEquals(ReferencePoint(47.11, 17.52, 201.5), points[0])
        assertEquals(2, points.size)
    }

    @Test
    fun `CSV without a header is latitude, longitude, height`() {
        val points = ok("47.11,17.52,201.5\n47.12,17.53,202.5\n")
        assertEquals(ReferencePoint(47.11, 17.52, 201.5), points[0])
    }

    @Test
    fun `a headerless CSV that is plainly longitude then latitude is read that way`() {
        val points = ok("17.52,47.11,201.5\n17.53,47.12,202.5\n")
        assertEquals(47.11, points[0].latitude, 0.0)
        assertEquals(17.52, points[0].longitude, 0.0)
    }

    @Test
    fun `semicolons and decimal commas, as a Hungarian spreadsheet writes them`() {
        val points = ok("szelesseg;hosszusag;magassag\n47,11;17,52;201,5\n47,12;17,53;202,5\n")
        assertEquals(ReferencePoint(47.11, 17.52, 201.5), points[0])
    }

    @Test
    fun `tabs, comments, blank lines and quoted cells`() {
        val points = ok("# lidar export\n\n\"lat\"\t\"lon\"\t\"ele\"\n47.11\t17.52\t201.5\n\n47.12\t17.53\t202.5\n")
        assertEquals(2, points.size)
    }

    @Test
    fun `CSV failures are named`() {
        assertEquals(ImportFailure.NO_ELEVATION, failure("47.11,17.52\n47.12,17.53\n"))
        assertEquals(ImportFailure.NO_ELEVATION, failure("lat,lon\n47.11,17.52\n47.12,17.53\n"))
        assertEquals(ImportFailure.UNSUPPORTED_FORMAT, failure("this is just some text\nwith lines\n"))
        assertEquals(ImportFailure.UNSUPPORTED_FORMAT, failure("a,b,c\n1,2,3\n4,5,6\n"))
        assertEquals(ImportFailure.BAD_COORDINATES, failure("lat,lon,ele\n147.11,17.52,200\n147.12,17.53,201\n"))
        assertEquals(ImportFailure.TOO_FEW_POINTS, failure("lat,lon,ele\n47.11,17.52,200\n"))
        assertEquals(ImportFailure.TOO_FEW_POINTS, failure(""))
        // A height of 99999 is a no-data marker, not a mountain.
        assertEquals(ImportFailure.TOO_FEW_POINTS, failure("lat,lon,ele\n47.11,17.52,99999\n47.12,17.53,99999\n"))
    }

    // ── GPX ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `GPX track points with heights, whichever attribute comes first`() {
        val gpx = """<?xml version="1.0"?><gpx version="1.1"><trk><name>x</name><trkseg>
            <trkpt lat="47.11" lon="17.52"><ele>201.5</ele><time>2026-01-01T00:00:00Z</time></trkpt>
            <trkpt lon="17.53" lat="47.12"><ele>202.5</ele></trkpt>
            </trkseg></trk></gpx>"""
        val points = ok(gpx)
        assertEquals(listOf(ReferencePoint(47.11, 17.52, 201.5), ReferencePoint(47.12, 17.53, 202.5)), points)
    }

    @Test
    fun `a self-closing GPX point without a height does not swallow the next one`() {
        val gpx = """<gpx><trkseg><trkpt lat="47.10" lon="17.50"/><trkpt lat="47.11" lon="17.52"><ele>201.5</ele></trkpt>
            <trkpt lat="47.12" lon="17.53"><ele>202.5</ele></trkpt></trkseg></gpx>"""
        assertEquals(2, ok(gpx).size)
    }

    @Test
    fun `GPX without any height is reported as that`() {
        assertEquals(ImportFailure.NO_ELEVATION, failure("""<gpx><trkseg><trkpt lat="47.1" lon="17.5"></trkpt><trkpt lat="47.2" lon="17.6"></trkpt></trkseg></gpx>"""))
        assertEquals(ImportFailure.UNSUPPORTED_FORMAT, failure("<gpx></gpx>"))
    }

    // ── GeoJSON ───────────────────────────────────────────────────────────────────────────

    @Test
    fun `GeoJSON line, collection and multi-line, with the height as the third coordinate`() {
        val line = """{"type":"LineString","coordinates":[[17.52,47.11,201.5],[17.53,47.12,202.5]]}"""
        assertEquals(ReferencePoint(47.11, 17.52, 201.5), ok(line)[0])

        val collection = """{"type":"FeatureCollection","features":[
            {"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[[[17.52,47.11,201.5],[17.53,47.12,202.5]],[[17.54,47.13,203.5]]]}}]}"""
        assertEquals(3, ok(collection).size)

        val points = """{"type":"MultiPoint","coordinates":[[17.52,47.11,201.5],[17.53,47.12,202.5]]}"""
        assertEquals(2, ok(points).size)
    }

    @Test
    fun `GeoJSON failures are named`() {
        assertEquals(ImportFailure.NO_ELEVATION, failure("""{"type":"LineString","coordinates":[[17.52,47.11],[17.53,47.12]]}"""))
        assertEquals(ImportFailure.UNSUPPORTED_FORMAT, failure("{ not json"))
        assertEquals(ImportFailure.UNSUPPORTED_FORMAT, failure("""{"type":"FeatureCollection","features":[]}"""))
    }

    // ── Store ─────────────────────────────────────────────────────────────────────────────

    private fun tempDir(): File = java.nio.file.Files.createTempDirectory("refs").toFile().also { it.deleteOnExit() }

    @Test
    fun `a saved reference comes back, listed with its summary, newest first`() {
        var clock = 1_000_000L
        val store = ReferenceStore(tempDir()) { clock }
        val a = store.save("Devi Ring lidar", slope)
        clock += 5_000
        val b = store.save("Another road", slope.map { it.copy(latitude = it.latitude + 1.0) })

        assertEquals(listOf(b.name, a.name), store.list().map { it.name })
        val info = store.list().first { it.name == a.name }
        assertEquals(slope.size, info.pointCount)
        assertEquals(500.0, info.lengthM, 1.0)
        assertEquals(200.0, info.minElevationM, 0.01)
        assertEquals(250.0, info.maxElevationM, 0.01)

        val loaded = store.load(a.name)!!
        assertEquals(200.7, loaded.heightM(47.0 + 7.0 / 111_195.0, 17.5)!!, 0.03)
    }

    @Test
    fun `saving under a taken name does not overwrite, and delete removes`() {
        val store = ReferenceStore(tempDir())
        val first = store.save("lidar", slope)
        val second = store.save("lidar", slope)
        assertTrue(first.name != second.name)
        assertEquals(2, store.list().size)
        assertTrue(store.delete(first.name))
        assertEquals(listOf(second.name), store.list().map { it.name })
        assertNull(store.load(first.name))
    }

    @Test
    fun `the reference that covers the road is chosen, and none if none does`() {
        var clock = 1L
        val store = ReferenceStore(tempDir()) { clock }
        store.save("here", slope); clock += 10
        store.save("elsewhere", slope.map { it.copy(latitude = it.latitude + 1.0) }); clock += 10

        val atHere = store.bestFor(47.0 + 100.0 / 111_195.0, 17.5)!!
        assertEquals("here", atHere.first.name)
        assertNull(store.bestFor(40.0, 10.0))
    }

    @Test
    fun `a stray or damaged file in the folder is ignored`() {
        val dir = tempDir()
        File(dir, "notes.csv").writeText("hello")
        File(dir, "readme.txt").writeText("hi")
        val store = ReferenceStore(dir)
        assertTrue(store.list().isEmpty())
        store.save("real", slope)
        assertEquals(1, store.list().size)
    }

    @Test
    fun `names are made safe for a file`() {
        val store = ReferenceStore(tempDir())
        assertEquals("a_b_c", store.save("../a b/c", slope).name)
        assertEquals("reference", store.save("///", slope).name)
    }

    // ── With the processor ────────────────────────────────────────────────────────────────

    private val road = SyntheticRoad(
        curvature = { s -> if (s in 150.0..250.0) 1 / 70.0 else 0.0 },
        lengthM = 800.0,
        height = { 220.0 + 8.0 * sin(2 * PI * it / 500) + 1.2 * sin(2 * PI * it / 50) }
    )

    private fun runs(): List<List<com.example.trackpro.mapping.MappingFix>> {
        val rng = Random(6)
        return (0 until 5).map { road.drive(SyntheticRoad.Run(laneOffsetM = (it - 2) * 0.4, iTowStart = 100_000_000L + it * 1_000_000L), rng) }
    }

    /** What a lidar download gives: points every [spacing] metres along the road, as CSV text. */
    private fun lidarCsv(spacing: Double, noise: Double, datum: Double, seed: Long): String {
        val rng = Random(seed)
        val sb = StringBuilder("lat,lon,ele\n")
        var s = 0.0
        while (s <= road.lengthM) {
            val i = (s / road.step).toInt()
            sb.append(String.format(Locale.ROOT, "%.8f,%.8f,%.3f\n", road.frame.latitude(road.y[i]), road.frame.longitude(road.x[i]), road.z[i] + datum + rng.nextGaussian() * noise))
            s += spacing
        }
        return sb.toString()
    }

    private fun heightRms(track: com.example.trackpro.mapping.processing.ProcessedTrack, datum: Double): Double {
        var hint = -1
        var sq = 0.0; var n = 0
        for (st in track.stations) {
            val j = road.nearest(road.frame.x(st.longitude), road.frame.y(st.latitude), hint).also { hint = it }
            if (j * road.step < 40 || j * road.step > road.lengthM - 40) continue
            sq += (st.elevationM - (road.z[j] + datum)).let { it * it }; n++
        }
        return sqrt(sq / n)
    }

    @Test
    fun `an imported lidar file fixes the level of the map`() {
        val reference = ReferenceProfile(ok(lidarCsv(spacing = 4.0, noise = 0.8, datum = 0.0, seed = 3)))
        val without = TrackProcessor.process(runs())!!
        val with = TrackProcessor.process(runs(), ProcessingConfig(reference = reference))!!
        val before = heightRms(without, 0.0)
        val after = heightRms(with, 0.0)
        println("height error without lidar ${"%.2f".format(before)} m, with ${"%.2f".format(after)} m; reported offset ${with.referenceOffsetM}")
        assertTrue("with $after vs without $before", after < before * 0.6)
        assertNotNull(with.referenceOffsetM)
    }

    @Test
    fun `a reference in another datum shows up as a large offset instead of silently shifting the map`() {
        val reference = ReferenceProfile(ok(lidarCsv(spacing = 4.0, noise = 0.3, datum = 40.0, seed = 4)))
        val track = TrackProcessor.process(runs(), ProcessingConfig(reference = reference))!!
        assertEquals(40.0, track.referenceOffsetM!!, 4.0)
    }

    @Test
    fun `a reference for another road is not used`() {
        val elsewhere = ReferenceProfile(ok(lidarCsv(4.0, 0.3, 0.0, 5)).map { it.copy(latitude = it.latitude + 0.5) })
        val without = TrackProcessor.process(runs())!!
        val with = TrackProcessor.process(runs(), ProcessingConfig(reference = elsewhere))!!
        assertNull(with.referenceOffsetM)
        assertEquals(heightRms(without, 0.0), heightRms(with, 0.0), 1e-9)
    }
}
