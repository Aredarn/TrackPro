package com.example.trackpro.online

import com.example.trackpro.dataClasses.DerivedData
import com.example.trackpro.dataClasses.LapInfoData
import com.example.trackpro.dataClasses.LapTimeData
import com.example.trackpro.dataClasses.RawGPSData
import com.example.trackpro.dataClasses.RemoteLink
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_SESSION
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_SESSION_ARCHIVE
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_TRACK
import com.example.trackpro.dataClasses.RemoteLink.Companion.KIND_VEHICLE
import com.example.trackpro.dataClasses.SectorTimeData
import com.example.trackpro.dataClasses.SessionData
import com.example.trackpro.dataClasses.SmoothedGPSData
import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.dataClasses.TrackMainData
import com.example.trackpro.dataClasses.VehicleInformationData
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stands in for /me/backup and its private storage: archives by id, bytes by signed URL. */
class FakeBackupApi : TrackBoardBackupApi {
    class Stored(val hash: String, val bytes: ByteArray, val kind: ApiArchiveKind)

    val archives = linkedMapOf<String, Stored>()
    private val pending = mutableMapOf<String, ByteArray>()
    val calls = mutableListOf<String>()

    /** Answer every call with this status, as a server without the backup does. */
    var down: Int? = null

    private fun check() = down?.let { throw ApiException(it, "Not found on the server.") }

    override suspend fun requestArchiveUpload(accessToken: String, id: String, sizeBytes: Long): ArchiveUploadTarget {
        check(); calls += "UPLOAD $id"
        return ArchiveUploadTarget("mem://up/$id/${calls.size}", "users/me/sessions/$id/${calls.size}.json.gz")
    }

    override suspend fun uploadArchive(url: String, bytes: ByteArray) { pending[url] = bytes }

    override suspend fun commitArchive(accessToken: String, id: String, body: ArchiveCommit): BackupSession {
        check(); calls += "COMMIT $id"
        val bytes = pending.entries.single { it.key.startsWith("mem://up/$id/") }.also { pending.remove(it.key) }.value
        archives[id] = Stored(body.contentHash, bytes, body.kind)
        return BackupSession(id, body.contentHash, body.sizeBytes, body.schemaVersion, body.kind, body.startedAt)
    }

    override suspend fun listArchives(accessToken: String, page: Int, pageSize: Int): BackupSessionPage {
        check(); calls += "LIST"
        val all = archives.map { (id, s) -> BackupSession(id, s.hash, s.bytes.size.toLong(), kind = s.kind) }
        return BackupSessionPage(all.drop((page - 1) * pageSize).take(pageSize), page, pageSize, all.size.toLong())
    }

    override suspend fun archiveDownload(accessToken: String, id: String): ArchiveDownload? {
        check(); calls += "DOWNLOAD $id"
        return if (id in archives) ArchiveDownload("mem://down/$id") else null
    }

    override suspend fun downloadArchive(url: String): ByteArray? = archives[url.removePrefix("mem://down/")]?.bytes

    override suspend fun deleteArchive(accessToken: String, id: String) {
        check(); calls += "DELETE $id"
        archives.remove(id)
    }
}

class SessionBackupTest {

    private val core = FakeApi()
    private val backup = FakeBackupApi()
    private var nextId = 0

    private fun engine(dao: FakeSyncDao) = SessionBackup(
        api = backup,
        core = core,
        auth = AuthRepository(core, signedInStore()),
        dao = dao,
        premade = PremadeTracks { _, _ -> null },
        transaction = { it() },
        newId = { "archive-${++nextId}" },
        clock = { 1_000L },
    )

    private fun sync(dao: FakeSyncDao): BackupTally = runBlocking {
        val tally = BackupTally()
        engine(dao).run {
            restore(tally)
            upload(tally)
        }
        tally
    }

    // ── Fixtures: a Lexus lapping a track, with everything a real recording leaves behind ──

    private fun phoneWithASession(
        dao: FakeSyncDao = FakeSyncDao(),
        carLocalId: Long = 1,
        trackLocalId: Long = 3,
        sessionId: Long = 7,
    ): FakeSyncDao {
        dao.vehicles += VehicleInformationData(
            vehicleId = carLocalId, manufacturer = "Lexus", model = "IS 200", year = 1999, engineType = "Inline-6",
            horsepower = 155, torque = 195, weight = 1360.0, topSpeed = 215.0, acceleration = 9.5,
            drivetrain = "RWD", fuelType = "Petrol", tireType = "Street", fuelCapacity = 70.0,
            transmission = "Manual", suspensionType = "Double Wishbone",
        )
        dao.links[KIND_VEHICLE to carLocalId] = RemoteLink(KIND_VEHICLE, carLocalId, "car-lexus", "h", 1)
        dao.tracks += TrackMainData(trackId = trackLocalId, trackName = "Kakucsring", totalLength = 1.9, country = "Hungary", type = "Circuit")
        dao.points += listOf(
            TrackCoordinatesData(id = trackLocalId * 100, trackId = trackLocalId, latitude = 47.2, longitude = 19.4, altitude = null, isStartPoint = true),
            TrackCoordinatesData(id = trackLocalId * 100 + 1, trackId = trackLocalId, latitude = 47.201, longitude = 19.4, altitude = null),
        )
        dao.links[KIND_TRACK to trackLocalId] = RemoteLink(KIND_TRACK, trackLocalId, "track-kakucs", "h", 1)

        dao.sessions += SessionData(
            id = sessionId, startTime = 1_700_000_000_000, endTime = 1_700_000_300_000, eventType = "Lap timing",
            vehicleId = carLocalId, trackId = trackLocalId, weatherTempC = 18.5, gpsSource = "WIFI",
        )
        dao.laps += LapTimeData(id = 50, sessionid = sessionId, lapnumber = 1, laptime = "01:12.345")
        dao.laps += LapTimeData(id = 51, sessionid = sessionId, lapnumber = 2, laptime = "01:11.900", signalGap = true)
        dao.sectors += SectorTimeData(id = 90, lapid = 50, sectorIndex = 0, splitTimeMs = 35_000)
        dao.lapPoints += LapInfoData(id = 200, lapid = 50, lat = 47.2, lon = 19.4, alt = 120.0, spd = 88.5f, latgforce = 0.4, longforce = -0.2, timestamp = 1)
        dao.lapPoints += LapInfoData(id = 201, lapid = 51, lat = 47.21, lon = 19.41, alt = null, spd = 92f, latgforce = null, longforce = null)
        dao.rawGps += RawGPSData(id = 300, sessionid = sessionId, latitude = 47.2, longitude = 19.4, altitude = 120.0, timestamp = 10, speed = 80f, fixQuality = 1, valid = true)
        dao.rawGps += RawGPSData(id = 301, sessionid = sessionId, latitude = 47.21, longitude = 19.41, altitude = null, timestamp = 20, speed = 90f, fixQuality = 1)
        dao.smoothedGps += SmoothedGPSData(id = 400, sessionid = sessionId, latitude = 47.2, longitude = 19.4, altitude = null, timestamp = 10, smoothedSpeed = 81f)
        dao.derived += DerivedData(id = 5, sessionid = sessionId.toInt(), startSpeed = 0f, endSpeed = 100f, elapsedTime = 9.4f, startLatitude = 47.2, startLongitude = 19.4, endLatitude = null, endLongitude = null)
        return dao
    }

    /** A new phone after the garage and track restore: the same car and track, under other local ids. */
    private fun newPhone() = FakeSyncDao().also { dao ->
        dao.vehicles += VehicleInformationData(
            vehicleId = 11, manufacturer = "Lexus", model = "IS 200", year = 1999, engineType = "Inline-6",
            horsepower = 155, torque = 195, weight = 1360.0, topSpeed = 215.0, acceleration = 9.5,
            drivetrain = "RWD", fuelType = "Petrol", tireType = "Street", fuelCapacity = 70.0,
            transmission = "Manual", suspensionType = "Double Wishbone",
        )
        dao.links[KIND_VEHICLE to 11L] = RemoteLink(KIND_VEHICLE, 11, "car-lexus", "h", 1)
        dao.tracks += TrackMainData(trackId = 13, trackName = "Kakucsring", totalLength = 1.9, country = "Hungary", type = "Circuit")
        dao.links[KIND_TRACK to 13L] = RemoteLink(KIND_TRACK, 13, "track-kakucs", "h", 1)
    }

    // ── Tests ──

    @Test
    fun `a session goes up once and is left alone while it does not change`() {
        val phone = phoneWithASession()

        val first = sync(phone)
        assertEquals(1, first.uploaded)
        assertEquals(listOf("archive-1"), backup.archives.keys.toList())
        assertEquals(ApiArchiveKind.Track, backup.archives["archive-1"]!!.kind)

        backup.calls.clear()
        val second = sync(phone)
        assertEquals(0, second.uploaded)
        assertEquals(listOf("LIST"), backup.calls)
    }

    @Test
    fun `a new phone gets the session back in full and does not send it up again`() {
        sync(phoneWithASession())

        val phone = newPhone()
        val restored = sync(phone)

        assertEquals(1, restored.downloaded)
        assertEquals(0, restored.uploaded)
        val session = phone.sessions.single()
        assertEquals(11L, session.vehicleId)
        assertEquals(13L, session.trackId)
        assertEquals(18.5, session.weatherTempC!!, 0.0)
        assertEquals(listOf("01:12.345", "01:11.900"), phone.laps.map { it.laptime })
        assertTrue(phone.laps[1].signalGap)
        assertEquals(1, phone.sectors.size)
        assertEquals(listOf(88.5f, 92f), phone.lapPoints.map { it.spd })
        assertEquals(phone.laps[0].id, phone.lapPoints[0].lapid)
        assertEquals(2, phone.rawGps.size)
        assertEquals(1, phone.smoothedGps.size)
        assertEquals(9.4f, phone.derived.single().elapsedTime, 0f)
        assertEquals("archive-1", phone.links[KIND_SESSION_ARCHIVE to session.id]!!.remoteId)
    }

    @Test
    fun `deleting a session here removes its archive`() {
        val phone = phoneWithASession()
        sync(phone)

        runBlocking { phone.deleteSession(7) }
        val tally = sync(phone)

        assertEquals(1, tally.removed)
        assertTrue(backup.archives.isEmpty())
        assertNull(phone.links[KIND_SESSION_ARCHIVE to 7L])
    }

    @Test
    fun `an empty phone never deletes anything from the backup`() {
        sync(phoneWithASession())

        sync(FakeSyncDao())

        assertEquals(1, backup.archives.size)
    }

    @Test
    fun `a session waits while its car has no server id`() {
        val phone = phoneWithASession()
        phone.links.remove(KIND_VEHICLE to 1L)

        val tally = sync(phone)

        assertEquals(0, tally.uploaded)
        assertEquals(0, tally.failed)
        assertTrue(backup.archives.isEmpty())
    }

    @Test
    fun `a laps-only copy from the leaderboard gives way to the full archive and keeps its link`() {
        sync(phoneWithASession())

        val phone = newPhone()
        phone.sessions += SessionData(id = 30, startTime = 1_700_000_000_000, endTime = 1_700_000_300_000, eventType = "Lap timing", vehicleId = 11, trackId = 13)
        phone.laps += LapTimeData(id = 80, sessionid = 30, lapnumber = 1, laptime = "01:12.345")
        phone.links[KIND_SESSION to 30L] = RemoteLink(KIND_SESSION, 30, "leaderboard-1", "h", 1)

        sync(phone)

        val session = phone.sessions.single()
        assertTrue(session.id != 30L)
        assertEquals(2, phone.laps.size)
        assertEquals("leaderboard-1", phone.links[KIND_SESSION to session.id]!!.remoteId)
        assertNull(phone.links[KIND_SESSION to 30L])
    }

    @Test
    fun `a copy recorded on this phone is linked, not doubled`() {
        sync(phoneWithASession())

        // The same history on a phone that lost its links: its own recording, with GPS.
        val phone = phoneWithASession(newPhone(), carLocalId = 11, trackLocalId = 13, sessionId = 70)
        val tally = sync(phone)

        assertEquals(0, tally.downloaded)
        assertEquals(1, phone.sessions.count { it.startTime == 1_700_000_000_000 })
        assertEquals("archive-1", phone.links[KIND_SESSION_ARCHIVE to 70L]!!.remoteId)
        assertEquals(1, backup.archives.size)
    }

    @Test
    fun `a server without the backup is skipped quietly`() {
        backup.down = 404
        val phone = phoneWithASession()

        val tally = sync(phone)

        assertEquals(0, tally.failed)
        assertNull(tally.problem)
        assertFalse(phone.links.keys.any { it.first == KIND_SESSION_ARCHIVE })
    }

    @Test
    fun `a drag run keeps its posting choice`() {
        val phone = phoneWithASession()
        phone.sessions.replaceAll { it.copy(trackId = -1, eventType = "Drag") }
        phone.publishedDrags += 7
        sync(phone)
        assertEquals(ApiArchiveKind.Drag, backup.archives.values.single().kind)

        val other = newPhone()
        sync(other)

        val session = other.sessions.single()
        assertEquals(-1L, session.trackId)
        assertTrue(session.id in other.publishedDrags)
    }
}
