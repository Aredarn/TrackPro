package com.example.trackpro.mapping.processing

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class ImportFailure {
    /** Not a CSV, GPX or GeoJSON this importer understands, or a CSV whose columns it cannot identify. */
    UNSUPPORTED_FORMAT,

    /** Positions, but no height with them. */
    NO_ELEVATION,
    TOO_FEW_POINTS,
    BAD_COORDINATES
}

sealed interface ImportResult {
    class Ok(val points: List<ReferencePoint>) : ImportResult
    class Failed(val reason: ImportFailure) : ImportResult
}

/**
 * Reads a lidar (or any surveyed) height profile given as points along the road, in one of the
 * three formats such data usually comes in: CSV, GPX or GeoJSON. Heights are taken as metres
 * above sea level. The format is told from the content, not the file name.
 *
 * CSV: comma, semicolon or tab separated; a header row with column names such as `lat`, `lon`,
 * `ele` is used when there is one; without a header the columns are latitude, longitude, height,
 * unless the first row is plainly longitude, latitude (a first value below 30 and a second above
 * 40, which no latitude/longitude pair in Europe fits the other way round). A semicolon file may
 * use decimal commas, as Hungarian spreadsheets write them.
 */
object ReferenceImport {

    fun parse(text: String): ImportResult {
        val head = text.trimStart()
        val points = when {
            head.startsWith("{") || head.startsWith("[") -> geoJson(head)
            head.take(3_000).contains("<gpx", ignoreCase = true) -> gpx(text)
            else -> csv(text)
        }
        if (points is Parsed.Failed) return ImportResult.Failed(points.reason)
        val list = (points as Parsed.Points).list
        if (list.any { it.latitude !in -90.0..90.0 || it.longitude !in -180.0..180.0 }) {
            return ImportResult.Failed(ImportFailure.BAD_COORDINATES)
        }
        val sane = list.filter { it.elevationM.isFinite() && it.elevationM in -500.0..9_000.0 }
        if (sane.size < MIN_POINTS) return ImportResult.Failed(ImportFailure.TOO_FEW_POINTS)
        return ImportResult.Ok(sane)
    }

    private sealed interface Parsed {
        class Points(val list: List<ReferencePoint>) : Parsed
        class Failed(val reason: ImportFailure) : Parsed
    }

    // ── CSV ───────────────────────────────────────────────────────────────────────────────

    private val latNames = setOf("lat", "latitude", "y", "szelesseg", "szélesség")
    private val lonNames = setOf("lon", "lng", "long", "longitude", "x", "hosszusag", "hosszúság")
    private val eleNames = setOf("ele", "elevation", "alt", "altitude", "height", "z", "h", "magassag", "magasság")

    private fun csv(text: String): Parsed {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
        if (lines.isEmpty()) return Parsed.Failed(ImportFailure.TOO_FEW_POINTS)

        val delimiter = listOf(',', ';', '\t').maxByOrNull { d -> lines[0].count { it == d } }!!
        if (lines[0].count { it == delimiter } == 0) return Parsed.Failed(ImportFailure.UNSUPPORTED_FORMAT)
        val decimalComma = delimiter == ';'
        fun cells(line: String) = line.split(delimiter).map { it.trim().trim('"') }
        fun number(cell: String): Double? = (if (decimalComma) cell.replace(',', '.') else cell).toDoubleOrNull()

        val first = cells(lines[0])
        val hasHeader = first.any { number(it) == null }
        var latCol = 0; var lonCol = 1; var eleCol = 2
        var body = lines
        if (hasHeader) {
            val names = first.map { it.lowercase() }
            latCol = names.indexOfFirst { it in latNames }
            lonCol = names.indexOfFirst { it in lonNames }
            eleCol = names.indexOfFirst { it in eleNames }
            if (latCol < 0 || lonCol < 0) return Parsed.Failed(ImportFailure.UNSUPPORTED_FORMAT)
            if (eleCol < 0) return Parsed.Failed(ImportFailure.NO_ELEVATION)
            body = lines.drop(1)
        } else if (first.size < 3) {
            return Parsed.Failed(if (first.size == 2) ImportFailure.NO_ELEVATION else ImportFailure.UNSUPPORTED_FORMAT)
        } else {
            val a = number(first[0]); val b = number(first[1])
            if (a != null && b != null && abs(a) < 30 && abs(b) > 40) { latCol = 1; lonCol = 0 }
        }

        val needed = maxOf(latCol, lonCol, eleCol) + 1
        val out = ArrayList<ReferencePoint>(body.size)
        var skipped = 0
        for (line in body) {
            val c = cells(line)
            if (c.size < needed) { skipped++; continue }
            val lat = number(c[latCol]); val lon = number(c[lonCol]); val ele = number(c[eleCol])
            if (lat == null || lon == null || ele == null) { skipped++; continue }
            out.add(ReferencePoint(lat, lon, ele))
        }
        // Mostly rows that did not read as numbers: this is not the kind of file it looked like.
        if (out.isEmpty() || skipped > out.size) return Parsed.Failed(ImportFailure.UNSUPPORTED_FORMAT)
        return Parsed.Points(out)
    }

    private fun abs(v: Double) = kotlin.math.abs(v)

    // ── GPX ───────────────────────────────────────────────────────────────────────────────

    private val gpxPoint = Regex("<(trkpt|rtept|wpt)\\b([^>]*?)(/?)>(.*?)</\\1>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val latAttr = Regex("\\blat\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    private val lonAttr = Regex("\\blon\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    private val eleTag = Regex("<ele>\\s*([^<\\s]+)\\s*</ele>", RegexOption.IGNORE_CASE)

    private val selfClosing = Regex("<(trkpt|rtept|wpt)\\b[^>]*/>", RegexOption.IGNORE_CASE)

    private fun gpx(raw: String): Parsed {
        val out = ArrayList<ReferencePoint>()
        // A point written as <trkpt lat=".." lon=".."/> has a position and no height. Taken out first, or
        // the pattern below would run on from it into the next point's content.
        var positions = selfClosing.findAll(raw).count()
        val text = selfClosing.replace(raw, "")
        for (m in gpxPoint.findAll(text)) {
            val lat = latAttr.find(m.groupValues[2])?.groupValues?.get(1)?.toDoubleOrNull()
            val lon = lonAttr.find(m.groupValues[2])?.groupValues?.get(1)?.toDoubleOrNull()
            if (lat == null || lon == null) continue
            positions++
            val ele = eleTag.find(m.groupValues[4])?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            out.add(ReferencePoint(lat, lon, ele))
        }
        if (positions == 0) return Parsed.Failed(ImportFailure.UNSUPPORTED_FORMAT)
        if (out.isEmpty()) return Parsed.Failed(ImportFailure.NO_ELEVATION)
        return Parsed.Points(out)
    }

    // ── GeoJSON ───────────────────────────────────────────────────────────────────────────

    private fun geoJson(text: String): Parsed {
        val root = try {
            Json.parseToJsonElement(text)
        } catch (_: Exception) {
            return Parsed.Failed(ImportFailure.UNSUPPORTED_FORMAT)
        }
        val out = ArrayList<ReferencePoint>()
        var positions = 0
        fun position(array: JsonArray) {
            if (array.size < 2) return
            val lon = (array[0] as? JsonPrimitive)?.doubleOrNull ?: return
            val lat = (array[1] as? JsonPrimitive)?.doubleOrNull ?: return
            positions++
            val ele = (array.getOrNull(2) as? JsonPrimitive)?.doubleOrNull ?: return
            out.add(ReferencePoint(lat, lon, ele))
        }
        fun coordinates(element: JsonElement) {
            val array = element as? JsonArray ?: return
            // A position is an array of numbers; anything else is a nesting of positions.
            if (array.isNotEmpty() && array[0] is JsonPrimitive) position(array) else array.forEach { coordinates(it) }
        }
        fun walk(element: JsonElement) {
            when (element) {
                is JsonArray -> element.forEach { walk(it) }
                is JsonObject -> when (element["type"]?.jsonPrimitive?.content) {
                    "FeatureCollection" -> element["features"]?.let { walk(it) }
                    "Feature" -> element["geometry"]?.let { walk(it) }
                    "GeometryCollection" -> element["geometries"]?.let { walk(it) }
                    else -> element["coordinates"]?.let { coordinates(it) }
                }
                else -> {}
            }
        }
        walk(root)
        if (positions == 0) return Parsed.Failed(ImportFailure.UNSUPPORTED_FORMAT)
        if (out.isEmpty()) return Parsed.Failed(ImportFailure.NO_ELEVATION)
        return Parsed.Points(out)
    }

    private const val MIN_POINTS = 2
}
