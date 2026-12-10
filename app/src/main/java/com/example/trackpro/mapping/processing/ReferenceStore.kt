package com.example.trackpro.mapping.processing

import java.io.File
import java.util.Locale

/** What the list of imported references shows, without loading a whole profile. */
data class ReferenceInfo(
    val name: String,
    val pointCount: Int,
    val lengthM: Double,
    val minElevationM: Double,
    val maxElevationM: Double,
    val savedAt: Long
)

/**
 * Imported lidar profiles, kept as plain files so there is nothing to migrate: one normalised CSV
 * per reference, with a one-line summary at the top so the list can be drawn by reading that line
 * only. A road's map export picks the newest reference that actually covers it.
 */
class ReferenceStore(private val dir: File, private val now: () -> Long = System::currentTimeMillis) {

    /** Saves [points] as [name] (a number is added if the name is taken) and returns its summary. */
    fun save(name: String, points: List<ReferencePoint>): ReferenceInfo {
        dir.mkdirs()
        val profile = ReferenceProfile(points)
        val base = sanitize(name)
        var file = File(dir, "$base.csv")
        var n = 2
        while (file.exists()) file = File(dir, "$base-${n++}.csv")
        val savedAt = now()
        val info = ReferenceInfo(file.nameWithoutExtension, points.size, profile.lengthM, profile.minElevationM, profile.maxElevationM, savedAt)
        file.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("# trackpro-reference points=${info.pointCount} length_m=${f(info.lengthM, 1)} min=${f(info.minElevationM, 2)} max=${f(info.maxElevationM, 2)}\n")
            w.write("lat,lon,ele\n")
            for (p in points) w.write("${f(p.latitude, 8)},${f(p.longitude, 8)},${f(p.elevationM, 3)}\n")
        }
        file.setLastModified(savedAt)
        return info
    }

    /** Newest first. */
    fun list(): List<ReferenceInfo> =
        (dir.listFiles { f -> f.isFile && f.extension == "csv" } ?: emptyArray())
            .mapNotNull { info(it) }
            .sortedByDescending { it.savedAt }

    fun load(name: String): ReferenceProfile? {
        val file = File(dir, "$name.csv")
        if (!file.isFile) return null
        val result = ReferenceImport.parse(file.readText(Charsets.UTF_8))
        return (result as? ImportResult.Ok)?.let { ReferenceProfile(it.points) }
    }

    fun delete(name: String): Boolean = File(dir, "$name.csv").delete()

    /** The newest reference with a height at ([latitude], [longitude]), and its name. */
    fun bestFor(latitude: Double, longitude: Double): Pair<ReferenceInfo, ReferenceProfile>? {
        for (info in list()) {
            val profile = load(info.name) ?: continue
            if (profile.heightM(latitude, longitude) != null) return info to profile
        }
        return null
    }

    private fun info(file: File): ReferenceInfo? {
        val header = file.useLines { it.firstOrNull() } ?: return null
        if (!header.startsWith("# trackpro-reference")) return null
        val fields = header.removePrefix("# trackpro-reference").trim().split(' ').mapNotNull {
            val kv = it.split('=', limit = 2)
            if (kv.size == 2) kv[0] to kv[1] else null
        }.toMap()
        return ReferenceInfo(
            name = file.nameWithoutExtension,
            pointCount = fields["points"]?.toIntOrNull() ?: return null,
            lengthM = fields["length_m"]?.toDoubleOrNull() ?: 0.0,
            minElevationM = fields["min"]?.toDoubleOrNull() ?: 0.0,
            maxElevationM = fields["max"]?.toDoubleOrNull() ?: 0.0,
            savedAt = file.lastModified()
        )
    }

    private fun sanitize(name: String): String =
        name.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_', '.').ifEmpty { "reference" }.take(60)

    private fun f(v: Double, decimals: Int) = String.format(Locale.ROOT, "%.${decimals}f", v)
}
