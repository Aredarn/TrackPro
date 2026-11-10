package com.example.trackpro.online

import com.example.trackpro.dataClasses.DerivedData
import com.example.trackpro.dataClasses.LapInfoData
import com.example.trackpro.dataClasses.LapTimeData
import com.example.trackpro.dataClasses.RawGPSData
import com.example.trackpro.dataClasses.SectorTimeData
import com.example.trackpro.dataClasses.SessionData
import com.example.trackpro.dataClasses.SmoothedGPSData
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Everything one recorded session holds, as it goes into the account's private backup: the
 * session row, its laps with sectors and per-lap points, and the raw, smoothed and derived GPS.
 * The server stores it as opaque gzip'd bytes; only the app reads it.
 *
 * Every local id in it is zeroed and the car and track travel as server ids instead, since a
 * restore lands them under new local ids. That also makes the archive a pure function of the
 * recorded data: rebuilt from rows a restore just wrote, it hashes the same, so a restored
 * session is never sent back up.
 */
@Serializable
data class SessionArchive(
    val schemaVersion: Int = SCHEMA_VERSION,
    val session: SessionData,
    val vehicleRemoteId: String? = null,
    /** The track's server id: the driver's own, a premade one, or one shared for an event. */
    val trackRemoteId: String? = null,
    val laps: List<ArchivedLap> = emptyList(),
    val rawGps: List<RawGPSData> = emptyList(),
    val smoothedGps: List<SmoothedGPSData> = emptyList(),
    val derived: List<DerivedData> = emptyList(),
    /** Whether the driver chose to post this drag session to the drag boards. */
    val dragPublished: Boolean = false,
    /** The leaderboard copy of this session, if it has one, so a restore does not bring it down twice. */
    val leaderboardSessionId: String? = null,
) {
    companion object {
        const val SCHEMA_VERSION = 1

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun encode(archive: SessionArchive): String = json.encodeToString(serializer(), archive)

        fun decode(text: String): SessionArchive = json.decodeFromString(serializer(), text)

        fun sha256(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        fun gzip(text: String): ByteArray = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        }.toByteArray()

        fun gunzip(bytes: ByteArray): String =
            GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes().toString(Charsets.UTF_8) }
    }
}

@Serializable
data class ArchivedLap(
    val lap: LapTimeData,
    val sectors: List<SectorTimeData> = emptyList(),
    val points: List<LapInfoData> = emptyList(),
)

// ── The backup endpoints (/api/v1/me/backup) ──

@Serializable
enum class ApiArchiveKind { Track, Drag, Other }

@Serializable
data class ArchiveUploadRequest(val sizeBytes: Long)

@Serializable
data class ArchiveUploadTarget(val uploadUrl: String, val path: String)

@Serializable
data class ArchiveCommit(
    val path: String,
    val contentHash: String,
    val sizeBytes: Long,
    val schemaVersion: Int,
    val kind: ApiArchiveKind,
    val startedAt: String,
)

@Serializable
data class BackupSession(
    val id: String,
    val contentHash: String,
    val sizeBytes: Long = 0,
    val schemaVersion: Int = 1,
    val kind: ApiArchiveKind = ApiArchiveKind.Other,
    val startedAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class BackupSessionPage(
    val items: List<BackupSession>,
    val page: Int,
    val pageSize: Int,
    val totalCount: Long,
)

@Serializable
data class ArchiveDownload(val url: String, val expiresAt: String? = null)

/**
 * The private backup: one archive per recorded session. Archives go straight to storage through
 * signed URLs, never through the API body. A 404 or 503 on these means the server has no backup
 * yet, which sync takes as "skip it this time", not as a failure.
 */
interface TrackBoardBackupApi {
    suspend fun requestArchiveUpload(accessToken: String, id: String, sizeBytes: Long): ArchiveUploadTarget
    /** PUTs the gzip'd archive to the signed URL. No TrackBoard token: the URL carries its own. */
    suspend fun uploadArchive(url: String, bytes: ByteArray)
    suspend fun commitArchive(accessToken: String, id: String, body: ArchiveCommit): BackupSession
    suspend fun listArchives(accessToken: String, page: Int, pageSize: Int = 500): BackupSessionPage
    /** Null when the archive is gone. */
    suspend fun archiveDownload(accessToken: String, id: String): ArchiveDownload?
    /** Fetches the bytes behind a signed download URL. Null when they are gone. */
    suspend fun downloadArchive(url: String): ByteArray?
    /** Succeeds when already gone. */
    suspend fun deleteArchive(accessToken: String, id: String)
}
