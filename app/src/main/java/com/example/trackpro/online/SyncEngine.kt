package com.example.trackpro.online

import com.example.trackpro.dao.SyncDao
import com.example.trackpro.dataClasses.LapTimeData
import com.example.trackpro.dataClasses.RemoteLink
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_PREMADE_TRACK
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_SESSION
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_TRACK
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_VEHICLE
import com.example.trackpro.dataClasses.SessionData
import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.dataClasses.TrackMainData
import com.example.trackpro.managerClasses.calculationClasses.DragBoardResult
import com.example.trackpro.managerClasses.calculationClasses.DragBoardRuns
import java.util.UUID

/** A reason one record could not be synced, already phrased for the driver. */
class SyncProblem(message: String) : Exception(message)

/**
 * Mirrors the driver's leaderboard-eligible sessions onto TrackBoard, and brings the account's
 * tracks and sessions back down onto this phone (see [AccountRestore]).
 *
 * What goes up is decided fresh on every run from local data, so every path — first sync,
 * a voided session, an unpublished track, sharing switched off, a deleted session — is the
 * same comparison of "what should be online" against "what was sent last time":
 *
 * - A session is posted when sharing is on, it recorded its GPS source, it has a timed lap,
 *   and its track is either premade or published by the driver.
 * - A session driven during a joined event, on the event's track, is posted too - joining is
 *   the consent - as Private when sharing is off, so it reaches the event board but not the
 *   public leaderboard. While it is still running, [pushLive] sends it after every lap.
 * - A drag session is posted when sharing is on, the driver chose to post it, it has a car, and
 *   it holds a clean result (see [DragBoardRuns]).
 * - Premade tracks are linked to the one shared server track every install derives the same
 *   id for; the first driver to post on one creates it.
 * - Anything online that no longer qualifies is withdrawn.
 *
 * A problem with one record never stops the others. A lost connection stops the run — the
 * rest would fail the same way — and WorkManager tries again later.
 */
class SyncEngine(
    private val api: TrackBoardApi,
    private val auth: AuthRepository,
    private val dao: SyncDao,
    private val premade: PremadeTracks,
    private val sharingEnabled: () -> Boolean,
    private val appVersion: String?,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = System::currentTimeMillis,
    /** The garage backup. Null in tests that only exercise leaderboard sync. */
    private val garage: GarageSync? = null,
    /** Runs a block atomically: Room's withTransaction in the app, a plain call in tests. */
    transaction: suspend (suspend () -> Unit) -> Unit = { it() },
    /** Events the driver joined. Their sessions go up even with sharing off. */
    private val events: () -> List<JoinedEvent> = { emptyList() },
    /** The full private backup of every session. Null in tests that only exercise leaderboard sync. */
    private val backup: SessionBackup? = null,
    /** The driver's preferences, kept in step with the account. Null in tests. */
    private val settings: SettingsBackup? = null,
) {
    private val restore = AccountRestore(api, auth, dao, premade, appVersion, transaction, clock)

    private class TrackInfo(
        val track: TrackMainData,
        val points: List<TrackCoordinatesData>,
        /**
         * Non-null when the track already exists on the server and is not this driver's to
         * upload: an unmodified premade track, or a published one downloaded for an event.
         */
        val premadeId: String?,
    )

    private class Plan(
        val session: SessionData,
        val track: TrackInfo,
        val laps: List<LapTimeData>,
        val visibility: ApiSessionVisibility,
    )

    private class DragPlan(val session: SessionData, val results: List<DragBoardResult>)

    private class Tally {
        var uploaded = 0
        var unchanged = 0
        var withdrawn = 0
        var failed = 0
        var problem: String? = null

        fun fail(message: String?) {
            failed++
            if (problem == null) problem = message ?: "Something could not be synced."
        }
    }

    suspend fun run(): SyncReport {
        if (!auth.isSignedIn) return SyncReport(clock(), problem = "Not signed in to TrackBoard.")

        val tally = Tally()
        val garageTally = GarageTally()
        val restoreTally = RestoreTally()
        val backupTally = BackupTally()
        try {
            restore.dropRestoredDuplicates()

            var published = dao.getPublishedTrackIds().toSet()
            val tracks = mutableMapOf<Long, TrackInfo?>()
            suspend fun track(id: Long) = tracks.getOrPut(id) { loadTrack(id) }

            val sharing = sharingEnabled()
            val wanted = planSessions(published, ::track, sharing).mapTo(mutableSetOf()) { it.session.id }
            val dragPlans = planDragSessions(sharing)
            dragPlans.mapTo(wanted) { it.session.id }
            // A session still recording may have gone up live for an event. It is not finished,
            // so it is not planned, but it must not be withdrawn from under the event board.
            val running = dao.getRunningSessionIds().toSet()

            // Withdrawals first: a session leaving the leaderboard should not queue behind uploads.
            for (link in dao.getLinks(KIND_SESSION)) {
                if (link.localId !in wanted && link.localId !in running) attempt(tally) { withdrawSession(link, tally) }
            }

            // After withdrawals, so a car deleted together with its sessions is no longer
            // held on the account by them; before uploads, so sessions find their car linked.
            garage?.run(garageTally)

            // After the garage, so restored sessions find their cars. Anything restored is
            // linked as already online, so the upload steps below leave it alone.
            restore.restoreTracks(restoreTally)
            // Full archives before the leaderboard's laps-only copies: the leaderboard restore
            // then finds these sessions here and only links them.
            backup?.restore(backupTally)
            if (sharing) restore.restoreSessions(restoreTally)
            // Restored tracks may be published; read again, or the step below would make them private.
            published = dao.getPublishedTrackIds().toSet()

            syncUserTracks(published, ::track, tally)

            // Planned again rather than reusing the plans above: the restore changes sessions
            // too - it gives a session brought down without its car the car back - and an
            // upload from the earlier snapshot would post the session without it.
            val plans = planSessions(published, ::track, sharing)
            for (plan in plans) attempt(tally) { uploadSession(plan, tally) }
            for (plan in dragPlans) attempt(tally) { uploadDragSession(plan, tally) }

            // Last: archives name their car and track by server id, linked by the steps above.
            backup?.upload(backupTally)
            settings?.run(backupTally)
        } catch (e: NetworkException) {
            return tally.report(garageTally, restoreTally, backupTally, offline = true, problem = e.message)
        } catch (e: ApiException) {
            // Only a 401 escapes attempt(): the refresh failed and the driver is now signed out.
            return tally.report(garageTally, restoreTally, backupTally, problem = e.message)
        }
        return tally.report(garageTally, restoreTally, backupTally)
    }

    // ── Planning ──

    private suspend fun planSessions(
        published: Set<Long>,
        track: suspend (Long) -> TrackInfo?,
        sharing: Boolean,
    ): List<Plan> = dao.getFinishedTrackSessions().mapNotNull { session ->
        plan(session, published, track, sharing)
    }

    /** Whether [session] goes up at all, and how: Ranked for the leaderboard, Private for an event only. */
    private suspend fun plan(
        session: SessionData,
        published: Set<Long>,
        track: suspend (Long) -> TrackInfo?,
        sharing: Boolean,
    ): Plan? {
        if (PayloadMapper.gpsSource(session.gpsSource) == null) return null
        val info = session.trackId?.let { track(it) } ?: return null

        val ranked = sharing && (info.premadeId != null || info.track.trackId in published)
        val inEvent = remoteTrackId(info, published)?.let { remote ->
            events().any { it.trackId == remote && it.covers(session.startTime) }
        } == true
        if (!ranked && !inEvent) return null

        val laps = dao.getLaps(session.id)
        // Same rules as the real upload, so "wanted" and "sendable" can never disagree.
        val sendable = PayloadMapper.session(session, laps, emptyList(), "planning", null, null) != null
        if (!sendable) return null
        val visibility = if (ranked) ApiSessionVisibility.Ranked else ApiSessionVisibility.Private
        return Plan(session, info, laps, visibility)
    }

    /** Timed from the GPS trace on every sync: nothing else stores a run's result. */
    private suspend fun planDragSessions(sharing: Boolean): List<DragPlan> {
        if (!sharing) return emptyList()
        return dao.getPublishedDragSessions().mapNotNull { session ->
            val source = PayloadMapper.gpsSource(session.gpsSource) ?: return@mapNotNull null
            if (session.vehicleId == null) return@mapNotNull null

            val maxGap = DragBoardRuns.maxGapSeconds(phoneGps = source == ApiGpsSource.PhoneGps)
            val results = DragBoardRuns.bestResults(dao.getRawGps(session.id), maxGap)
            val sendable = PayloadMapper.dragSession(session, results, null, null) != null
            if (sendable) DragPlan(session, results) else null
        }
    }

    /** The track's server id when it has one: shared or premade, or the driver's own once published and sent. */
    private suspend fun remoteTrackId(info: TrackInfo, published: Set<Long>): String? =
        info.premadeId
            ?: if (info.track.trackId in published) dao.getLink(KIND_TRACK, info.track.trackId)?.remoteId else null

    /**
     * Sends a session that is still recording, straight after a lap, when it falls in a joined
     * event. Uses the same links as [run], so the full sync afterwards sees it as already up.
     * Returns false when it is not an event session; a network problem throws, and the full
     * sync at the end of the session catches up.
     */
    suspend fun pushLive(sessionId: Long): Boolean {
        if (!auth.isSignedIn) return false
        val session = dao.getSession(sessionId) ?: return false
        val published = dao.getPublishedTrackIds().toSet()
        val info = session.trackId?.let { loadTrack(it) } ?: return false
        val remote = remoteTrackId(info, published) ?: return false
        if (events().none { it.trackId == remote && it.covers(session.startTime) }) return false

        val plan = plan(session, published, { id -> if (id == info.track.trackId) info else loadTrack(id) }, sharingEnabled())
            ?: return false
        uploadSession(plan, Tally())
        return true
    }

    private suspend fun loadTrack(trackId: Long): TrackInfo? {
        val track = dao.getTrack(trackId) ?: return null
        val points = dao.getTrackPoints(trackId)
        val shared = premade.remoteIdFor(track, points)
            ?: dao.getLink(RemoteLink.KIND_SHARED_TRACK, trackId)?.remoteId
        return TrackInfo(track, points, shared)
    }

    // ── Sessions ──

    private suspend fun uploadSession(plan: Plan, tally: Tally) {
        val trackRemoteId = if (plan.track.premadeId != null) {
            ensurePremadeTrack(plan.track)
        } else {
            ensureUserTrack(plan.track, ApiTrackVisibility.Published)
        }

        // A vehicle that cannot be sent costs the session its vehicle, not the session itself.
        val vehicleRemoteId = plan.session.vehicleId?.let { ensureVehicle(it) }

        val lapIds = plan.laps.map { it.id }
        val body = PayloadMapper.session(
            plan.session, plan.laps, dao.getSectors(lapIds), trackRemoteId, vehicleRemoteId, appVersion, plan.visibility,
            PayloadMapper.topSpeeds(dao.getLapSpeeds(lapIds)),
        ) ?: return
        sendSession(plan.session.id, body, tally)
    }

    private suspend fun uploadDragSession(plan: DragPlan, tally: Tally) {
        // Unlike a lap, a drag result cannot rank without its car, so there is no sending it bare.
        val vehicleRemoteId = plan.session.vehicleId?.let { ensureVehicle(it) }
            ?: throw SyncProblem("A drag run's car couldn't be sent to TrackBoard.")

        val body = PayloadMapper.dragSession(plan.session, plan.results, vehicleRemoteId, appVersion) ?: return
        sendSession(plan.session.id, body, tally)
    }

    private suspend fun sendSession(localId: Long, body: SessionWrite, tally: Tally) {
        val hash = PayloadMapper.hash(body)
        val link = dao.getLink(KIND_SESSION, localId)

        if (link != null && link.uploadedHash == hash) {
            link.lastError?.let { throw SyncProblem(it) }
            tally.unchanged++
            return
        }

        val remoteId = link?.remoteId ?: newId()
        put(KIND_SESSION, localId, remoteId, hash) { token -> api.putSession(token, remoteId, body) }
        tally.uploaded++
    }

    private suspend fun withdrawSession(link: RemoteLink, tally: Tally) {
        auth.authorized { token -> api.deleteSession(token, link.remoteId) }
        dao.deleteLink(KIND_SESSION, link.localId)
        tally.withdrawn++
    }

    // ── Tracks ──

    private suspend fun syncUserTracks(
        published: Set<Long>,
        track: suspend (Long) -> TrackInfo?,
        tally: Tally,
    ) {
        for (trackId in published) {
            val info = track(trackId) ?: continue
            // Premade tracks are shared automatically; publishing one is not a thing.
            if (info.premadeId != null) continue
            attempt(tally) { ensureUserTrack(info, ApiTrackVisibility.Published) }
        }

        // Every other track the driver built goes up too, Private: the account is their backup,
        // and a new phone gets them back from it. Ones already linked are handled below.
        val linked = dao.getLinks(KIND_TRACK).mapTo(mutableSetOf()) { it.localId }
        for (local in dao.getTracks()) {
            val trackId = local.trackId
            if (trackId in published || trackId in linked) continue
            val info = track(trackId) ?: continue
            if (info.premadeId != null) continue
            // A track without two usable points has nothing a timer could use; not worth a
            // failure on every sync for something the driver never asked to publish.
            if (PayloadMapper.track(info.track, info.points, ApiTrackVisibility.Private) == null) continue
            attempt(tally) { ensureUserTrack(info, ApiTrackVisibility.Private) }
        }

        for (link in dao.getLinks(KIND_TRACK)) {
            if (link.localId in published || link.uploadedHash == GarageSync.DELETED_HERE) continue
            val info = track(link.localId)
            attempt(tally) {
                if (info == null) {
                    // Deleted on the phone. If other drivers have laps on it the server keeps
                    // it for them, which is correct - but then the link stays, marked, or the
                    // next sync would restore the track the driver just deleted.
                    try {
                        auth.authorized { token -> api.deleteTrack(token, link.remoteId) }
                    } catch (e: ApiException) {
                        if (e.status == 401 || e.code != "TrackInUse") throw e
                        dao.putLink(link.copy(uploadedHash = GarageSync.DELETED_HERE, lastError = null))
                        return@attempt
                    }
                    dao.deleteLink(KIND_TRACK, link.localId)
                } else {
                    ensureUserTrack(info, ApiTrackVisibility.Private)
                }
            }
        }
    }

    /** Uploads the driver's own track at [visibility] if it changed, and returns its server id. */
    private suspend fun ensureUserTrack(info: TrackInfo, visibility: ApiTrackVisibility): String {
        val name = info.track.trackName
        val body = PayloadMapper.track(info.track, info.points, visibility)
            ?: throw SyncProblem("\"$name\" can't be published: it needs at least two valid track points.")
        val hash = PayloadMapper.hash(body)
        val link = dao.getLink(KIND_TRACK, info.track.trackId)

        if (link != null && link.uploadedHash == hash) {
            link.lastError?.let { throw SyncProblem(it) }
            return link.remoteId
        }

        val remoteId = link?.remoteId ?: newId()
        put(KIND_TRACK, info.track.trackId, remoteId, hash) { token -> api.putTrack(token, remoteId, body) }
        return remoteId
    }

    /**
     * Links a premade track to its shared server id, creating the server track if this driver
     * is the first to post on it. Never re-uploaded afterwards: the shared copy is not this
     * driver's to change, and a local sector re-slice must not try to.
     */
    private suspend fun ensurePremadeTrack(info: TrackInfo): String {
        val remoteId = info.premadeId!!
        val trackId = info.track.trackId
        val link = dao.getLink(KIND_PREMADE_TRACK, trackId)
        if (link != null && link.remoteId == remoteId && link.lastError == null) return remoteId

        val existing = auth.authorized { token -> api.getTrack(token, remoteId) }
        if (existing == null) {
            val body = PayloadMapper.track(info.track, info.points, ApiTrackVisibility.Published)
                ?: throw SyncProblem("\"${info.track.trackName}\" can't be shared: its bundled geometry is incomplete.")
            try {
                auth.authorized { token -> api.putTrack(token, remoteId, body) }
            } catch (e: ApiException) {
                if (e.status == 401) throw e
                // The account is full. The server's own message says so and what to do about
                // it, which "isn't available right now" below would hide.
                if (e.code == "QuotaExceeded") throw SyncProblem(e.message ?: "This account has reached its limit.")
                // 403: another driver created it between our check and our write. Theirs is
                // identical by construction, so linking to it is exactly right — if we can see it.
                val createdByAnother = e.status == 403 &&
                    auth.authorized { token -> api.getTrack(token, remoteId) } != null
                if (!createdByAnother) {
                    throw SyncProblem("\"${info.track.trackName}\" isn't available on TrackBoard right now.")
                }
            }
        }

        dao.putLink(RemoteLink(KIND_PREMADE_TRACK, trackId, remoteId, uploadedHash = "shared", uploadedAt = clock()))
        return remoteId
    }

    // ── Vehicles ──

    private suspend fun ensureVehicle(localId: Long): String? {
        val vehicle = dao.getVehicle(localId) ?: return null
        val body = PayloadMapper.vehicle(vehicle) ?: return null
        val hash = PayloadMapper.hash(body)
        val link = dao.getLink(KIND_VEHICLE, localId)

        if (link != null && link.uploadedHash == hash) {
            return link.remoteId.takeIf { link.lastError == null }
        }

        val remoteId = link?.remoteId ?: newId()
        return try {
            put(KIND_VEHICLE, localId, remoteId, hash) { token -> api.putVehicle(token, remoteId, body) }
            remoteId
        } catch (e: SyncProblem) {
            null
        }
    }

    // ── Plumbing ──

    /**
     * Sends one record and remembers the outcome either way. A rejection is stored against the
     * payload's hash, so the same rejected payload is not re-sent every sync.
     */
    private suspend fun put(
        kind: String,
        localId: Long,
        remoteId: String,
        hash: String,
        send: suspend (token: String) -> Unit,
    ) {
        try {
            auth.authorized { token -> send(token) }
            dao.putLink(RemoteLink(kind, localId, remoteId, hash, clock(), lastError = null))
        } catch (e: ApiException) {
            if (e.status == 401) throw e
            val message = e.message ?: "The server rejected it."
            dao.putLink(RemoteLink(kind, localId, remoteId, hash, uploadedAt = null, lastError = message))
            throw SyncProblem(message)
        }
    }

    /** Runs one record's sync; a problem is tallied and the run carries on. */
    private suspend fun attempt(tally: Tally, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: SyncProblem) {
            tally.fail(e.message)
        } catch (e: ApiException) {
            if (e.status == 401) throw e
            tally.fail(e.message)
        }
    }

    private fun Tally.report(
        garage: GarageTally,
        restored: RestoreTally,
        backup: BackupTally,
        offline: Boolean = false,
        problem: String? = this.problem ?: garage.problem ?: restored.problem ?: backup.problem,
    ) = SyncReport(
        finishedAt = clock(),
        uploaded = uploaded + garage.uploaded + backup.uploaded,
        unchanged = unchanged,
        withdrawn = withdrawn,
        downloaded = garage.downloaded + restored.downloaded + backup.downloaded,
        failed = failed + garage.failed + restored.failed + backup.failed,
        problem = problem,
        offline = offline,
    )
}
