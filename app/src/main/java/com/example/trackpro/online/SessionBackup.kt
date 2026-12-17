package com.example.trackpro.online

import com.example.trackpro.dao.SyncDao
import com.example.trackpro.dataClasses.DragPublication
import com.example.trackpro.dataClasses.RemoteLink
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_PREMADE_TRACK
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_SESSION
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_SESSION_ARCHIVE
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_SHARED_TRACK
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_TRACK
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_VEHICLE
import com.example.trackpro.dataClasses.SessionData
import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.dataClasses.TrackMainData
import java.time.Instant
import java.util.UUID

/** What the session backup did in one run. Folded into the [SyncReport] the Settings screen shows. */
class BackupTally {
    var uploaded = 0
    var downloaded = 0
    var removed = 0
    var failed = 0
    var problem: String? = null

    fun fail(message: String?) {
        failed++
        if (problem == null) problem = message ?: "A session could not be backed up."
    }
}

/**
 * Every recorded session, in full, in the account's private backup - and back onto a phone that
 * does not have them. Unlike leaderboard sync this does not depend on sharing: it is the
 * driver's own data, so being signed in is the consent, as with the garage.
 *
 * One [SessionArchive] per session, compared by the hash of its JSON against what was last
 * uploaded:
 * - here, not in the backup or changed → uploaded
 * - in the backup, not here and never linked here → restored, which is how a new phone or a
 *   reinstall gets every session back with its GPS
 * - linked here but deleted here → deleted from the backup
 * - in the backup with a copy here already (same start, same kind) → linked to that copy; a
 *   copy without GPS, as the leaderboard restore makes, gives way to the full archive
 *
 * An archive refers to its car and track by server id, so it is only built once those are
 * linked, and only restored once they are here; until then the session simply waits for a
 * later sync. A server without the backup endpoints (404 or 503) turns the whole step off for
 * the run rather than failing every session.
 */
class SessionBackup(
    private val api: TrackBoardBackupApi,
    private val core: TrackBoardApi,
    private val auth: AuthRepository,
    private val dao: SyncDao,
    private val premade: PremadeTracks,
    /** Runs a block atomically: Room's withTransaction in the app, a plain call in tests. */
    private val transaction: suspend (suspend () -> Unit) -> Unit,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** The server answered that it has no backup this run; the rest of it would too. */
    private var unavailable = false

    /** The account's archives, read once per run. */
    private var remote: List<BackupSession>? = null

    // ── Restore ──

    /**
     * Brings down every archive this phone has never had. Runs after the garage and the track
     * restore, so the cars and tracks the sessions belong to are here, and before the leaderboard
     * restore, which then finds these sessions and only links them.
     */
    suspend fun restore(tally: BackupTally) {
        unavailable = false
        remote = null
        val archives = listRemote(tally) ?: return

        val known = dao.getLinks(KIND_SESSION_ARCHIVE).mapTo(mutableSetOf()) { it.remoteId }
        val missing = archives.filter { it.id !in known }
        if (missing.isEmpty()) return

        val cars = carIndex()
        val tracks = trackIndex()
        for (summary in missing) {
            if (unavailable) return
            attempt(tally) { if (restoreOne(summary, cars, tracks)) tally.downloaded++ }
        }
    }

    private suspend fun restoreOne(
        summary: BackupSession,
        cars: Map<String, Long>,
        tracks: MutableMap<String, Long>,
    ): Boolean {
        val link = auth.authorized { token -> api.archiveDownload(token, summary.id) } ?: return false
        val bytes = api.downloadArchive(link.url) ?: return false
        val text = SessionArchive.gunzip(bytes)
        val archive = SessionArchive.decode(text)
        if (archive.schemaVersion > SessionArchive.SCHEMA_VERSION) {
            throw SyncProblem("A backed-up session needs a newer version of the app.")
        }

        // Waits for a later sync rather than coming back without its car or track: rebuilt
        // without them, it would go up again and lose them from the backup too.
        val vehicleId = archive.vehicleRemoteId?.let { cars[it] ?: return false }
        val trackId = archive.trackRemoteId?.let { tracks[it] ?: sharedTrack(it, tracks) ?: return false }
            ?: archive.session.trackId

        val start = archive.session.startTime
        val linked = dao.getLinks(KIND_SESSION_ARCHIVE).mapTo(mutableSetOf()) { it.localId }
        val copies = dao.getSessionsStartingAt(start)
            .filter { it.eventType == archive.session.eventType && it.id !in linked }

        // The phone's own recording of it wins: link it, and its next upload settles any difference.
        val original = copies.firstOrNull { dao.hasAnyGps(it.id) }
        if (original != null) {
            dao.putLink(RemoteLink(KIND_SESSION_ARCHIVE, original.id, summary.id, PAIRED, clock()))
            return false
        }

        transaction {
            // Copies without any GPS are what the leaderboard restore brings down: laps only.
            // The archive is the same session in full, so it takes their place - and their
            // leaderboard link, so the leaderboard record is not posted a second time.
            var leaderboardLink: RemoteLink? = null
            for (copy in copies) {
                leaderboardLink = leaderboardLink ?: dao.getLink(KIND_SESSION, copy.id)
                dao.deleteSession(copy.id)
                dao.deleteLink(KIND_SESSION, copy.id)
            }

            val sessionId = insert(archive, vehicleId, trackId)
            leaderboardLink?.let { dao.putLink(it.copy(localId = sessionId)) }
            dao.putLink(RemoteLink(KIND_SESSION_ARCHIVE, sessionId, summary.id, SessionArchive.sha256(text), clock()))
        }
        return true
    }

    /** Writes an archive's rows under fresh local ids, in recorded order. */
    private suspend fun insert(archive: SessionArchive, vehicleId: Long?, trackId: Long?): Long {
        val sessionId = dao.insertSession(archive.session.copy(id = 0, vehicleId = vehicleId, trackId = trackId))
        for (archived in archive.laps) {
            val lapId = dao.insertLap(archived.lap.copy(id = 0, sessionid = sessionId))
            if (archived.sectors.isNotEmpty()) {
                dao.insertSectors(archived.sectors.map { it.copy(id = 0, lapid = lapId) })
            }
            for (chunk in archived.points.chunked(CHUNK)) {
                dao.insertLapPoints(chunk.map { it.copy(id = 0, lapid = lapId) })
            }
        }
        for (chunk in archive.rawGps.chunked(CHUNK)) {
            dao.insertRawGps(chunk.map { it.copy(id = 0, sessionid = sessionId) })
        }
        for (chunk in archive.smoothedGps.chunked(CHUNK)) {
            dao.insertSmoothedGps(chunk.map { it.copy(id = 0, sessionid = sessionId) })
        }
        if (archive.derived.isNotEmpty()) {
            dao.insertDerived(archive.derived.map { it.copy(id = 0, sessionid = sessionId.toInt()) })
        }
        if (archive.dragPublished) dao.publishDrag(DragPublication(sessionId, clock()))
        return sessionId
    }

    /**
     * Someone else's published track a session was driven on - an event's. The account does
     * not list it as the driver's, so it is fetched on its own and kept as shared, exactly as
     * joining the event did. Null when it is no longer published.
     */
    private suspend fun sharedTrack(remoteId: String, tracks: MutableMap<String, Long>): Long? {
        val detail = auth.authorized { token -> core.getTrackDetail(token, remoteId) } ?: return null
        val points = detail.points.sortedBy { it.seq }.map { p ->
            TrackCoordinatesData(
                trackId = 0,
                latitude = p.latitude,
                longitude = p.longitude,
                altitude = p.altitude,
                isStartPoint = p.isStartPoint,
                isSectorPoint = p.isSectorPoint,
                sectorIndex = p.sectorIndex,
            )
        }
        if (points.size < 2) return null
        var localId = 0L
        transaction {
            localId = dao.insertTrack(
                TrackMainData(
                    trackName = detail.name,
                    totalLength = detail.lengthMeters?.let { it / 1000 },
                    country = detail.country,
                    type = if (detail.type == ApiTrackType.Sprint) "Sprint" else "Circuit",
                )
            )
            dao.insertTrackPoints(points.map { it.copy(trackId = localId) })
            dao.putLink(RemoteLink(KIND_SHARED_TRACK, localId, remoteId, uploadedHash = "shared", uploadedAt = clock()))
        }
        tracks[remoteId] = localId
        return localId
    }

    // ── Upload ──

    /**
     * Sends every session that changed since its last upload, and removes the archives of
     * sessions deleted here. Runs after the garage and the track upload, so archives can name
     * their car and track.
     */
    suspend fun upload(tally: BackupTally) {
        if (unavailable) return
        val archives = (remote ?: listRemote(tally)) ?: return
        val online = archives.associateBy { it.id }

        for (link in dao.getLinks(KIND_SESSION_ARCHIVE)) {
            if (unavailable) return
            if (dao.getSession(link.localId) != null) continue
            attempt(tally) {
                auth.authorized { token -> api.deleteArchive(token, link.remoteId) }
                dao.deleteLink(KIND_SESSION_ARCHIVE, link.localId)
                tally.removed++
            }
        }

        for (session in dao.getFinishedSessions()) {
            if (unavailable) return
            attempt(tally) { if (uploadOne(session, online)) tally.uploaded++ }
        }
    }

    private suspend fun uploadOne(session: SessionData, online: Map<String, BackupSession>): Boolean {
        val archive = archiveOf(session) ?: return false
        val text = SessionArchive.encode(archive)
        val hash = SessionArchive.sha256(text)
        val link = dao.getLink(KIND_SESSION_ARCHIVE, session.id)

        // Re-sent if the backup lost it, even unchanged: the phone's copy is the one to keep.
        if (link != null && link.uploadedHash == hash && online[link.remoteId]?.contentHash == hash) return false
        // Rejected before for exactly this content: say so again rather than resend it.
        if (link != null && link.uploadedHash == hash && link.lastError != null) throw SyncProblem(link.lastError)

        val id = link?.remoteId ?: newId()
        val bytes = SessionArchive.gzip(text)
        try {
            auth.authorized { token ->
                val target = api.requestArchiveUpload(token, id, bytes.size.toLong())
                api.uploadArchive(target.uploadUrl, bytes)
                api.commitArchive(
                    token, id,
                    ArchiveCommit(
                        path = target.path,
                        contentHash = hash,
                        sizeBytes = bytes.size.toLong(),
                        schemaVersion = archive.schemaVersion,
                        kind = kindOf(session),
                        startedAt = Instant.ofEpochMilli(session.startTime).toString(),
                    )
                )
            }
        } catch (e: ApiException) {
            if (e.status == 401 || isUnavailable(e)) throw e
            val message = e.message ?: "The backup refused a session."
            // Quota and size problems can clear up without the session changing, so they are
            // reported but not pinned to this content; anything else is.
            val pinned = e.status != 409 && e.status != 413
            dao.putLink(RemoteLink(KIND_SESSION_ARCHIVE, session.id, id, if (pinned) hash else link?.uploadedHash, null, message))
            throw SyncProblem(message)
        }
        dao.putLink(RemoteLink(KIND_SESSION_ARCHIVE, session.id, id, hash, clock(), lastError = null))
        return true
    }

    /**
     * The archive of [session], or null while its car or track has no server id yet - an
     * archive without them would restore as a session without them.
     */
    suspend fun archiveOf(session: SessionData): SessionArchive? {
        val vehicleRemoteId = session.vehicleId?.let { id ->
            dao.getLink(KIND_VEHICLE, id)?.takeIf { it.lastError == null }?.remoteId ?: return null
        }
        val ownTrack = session.trackId?.takeIf { it > 0 }
        val trackRemoteId = ownTrack?.let { remoteTrackId(it) ?: return null }

        val laps = dao.getLaps(session.id)
        val lapIds = laps.map { it.id }
        val sectors = if (lapIds.isEmpty()) emptyMap() else dao.getSectors(lapIds).groupBy { it.lapid }
        val points = if (lapIds.isEmpty()) emptyMap() else dao.getLapPoints(lapIds).groupBy { it.lapid }

        return SessionArchive(
            // Local ids mean nothing on another phone; the car and track go by server id.
            session = session.copy(id = 0, vehicleId = null, trackId = if (ownTrack != null) null else session.trackId),
            vehicleRemoteId = vehicleRemoteId,
            trackRemoteId = trackRemoteId,
            laps = laps.map { lap ->
                ArchivedLap(
                    lap = lap.copy(id = 0, sessionid = 0),
                    sectors = sectors[lap.id].orEmpty().map { it.copy(id = 0, lapid = 0) },
                    points = points[lap.id].orEmpty().map { it.copy(id = 0, lapid = 0) },
                )
            },
            rawGps = dao.getRawGpsInOrder(session.id).map { it.copy(id = 0, sessionid = 0) },
            smoothedGps = dao.getSmoothedGps(session.id).map { it.copy(id = 0, sessionid = 0) },
            derived = dao.getDerived(session.id.toInt()).map { it.copy(id = 0, sessionid = 0) },
            dragPublished = dao.isDragPublished(session.id),
        )
    }

    // ── Lookups ──

    /** The server id a session's track is known by: premade, shared for an event, or the driver's own. */
    private suspend fun remoteTrackId(trackId: Long): String? {
        val track = dao.getTrack(trackId) ?: return null
        premade.remoteIdFor(track, dao.getTrackPoints(trackId))?.let { return it }
        dao.getLink(KIND_SHARED_TRACK, trackId)?.let { return it.remoteId }
        return dao.getLink(KIND_TRACK, trackId)
            ?.takeIf { it.lastError == null && it.uploadedHash != GarageSync.DELETED_HERE }
            ?.remoteId
    }

    private suspend fun carIndex(): Map<String, Long> =
        dao.getLinks(KIND_VEHICLE)
            .filter { dao.getVehicle(it.localId) != null }
            .associate { it.remoteId to it.localId }

    /** Server track id to local track id, for every track here, however it is linked. */
    private suspend fun trackIndex(): MutableMap<String, Long> {
        val index = mutableMapOf<String, Long>()
        for (local in dao.getTracks()) {
            premade.remoteIdFor(local, dao.getTrackPoints(local.trackId))?.let { index.putIfAbsent(it, local.trackId) }
        }
        for (kind in listOf(KIND_TRACK, KIND_SHARED_TRACK, KIND_PREMADE_TRACK)) {
            for (link in dao.getLinks(kind)) {
                if (dao.getTrack(link.localId) != null) index.putIfAbsent(link.remoteId, link.localId)
            }
        }
        return index
    }

    private fun kindOf(session: SessionData): ApiArchiveKind = when {
        (session.trackId ?: -1) > 0 -> ApiArchiveKind.Track
        session.eventType.contains("drag", ignoreCase = true) -> ApiArchiveKind.Drag
        else -> ApiArchiveKind.Other
    }

    // ── Plumbing ──

    private suspend fun listRemote(tally: BackupTally): List<BackupSession>? {
        val all = mutableListOf<BackupSession>()
        try {
            var page = 1
            while (true) {
                val result = auth.authorized { token -> api.listArchives(token, page, PAGE_SIZE) }
                all += result.items
                if (result.items.isEmpty() || all.size >= result.totalCount) break
                page++
            }
        } catch (e: ApiException) {
            if (e.status == 401) throw e
            if (isUnavailable(e)) {
                unavailable = true
                return null
            }
            tally.fail(e.message)
            return null
        }
        remote = all
        return all
    }

    /** A server that has no backup: not deployed yet (404) or no storage configured (503). */
    private fun isUnavailable(e: ApiException) = e.status == 404 || e.status == 503

    private suspend fun attempt(tally: BackupTally, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: SyncProblem) {
            tally.fail(e.message)
        } catch (e: ApiException) {
            if (e.status == 401) throw e
            if (isUnavailable(e)) unavailable = true else tally.fail(e.message)
        } catch (e: kotlinx.serialization.SerializationException) {
            tally.fail("A backed-up session could not be read.")
        } catch (e: java.io.IOException) {
            // A corrupt download. A lost connection arrives as NetworkException and stops the run.
            tally.fail("A backed-up session could not be read.")
        }
    }

    companion object {
        private const val PAGE_SIZE = 500

        /** Rows per insert, under SQLite's bound-variable limit. */
        private const val CHUNK = 500

        /** Linked to a copy found here; the next upload compares and settles it. */
        const val PAIRED = "paired"
    }
}
