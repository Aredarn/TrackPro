package com.example.trackpro.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.trackpro.dataClasses.MappingSessionData
import com.example.trackpro.dataClasses.toFix
import com.example.trackpro.dataClasses.toRow
import com.example.trackpro.mapping.MappingFix
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MappingDaoTest {

    @get:Rule
    val database = InMemoryDatabaseRule()

    private fun session(start: Long, name: String = "s") = MappingSessionData(
        startTime = start, endTime = null, name = name, receiver = "M10Q", rateHz = 25, fixCount = 0, missingEpochs = 0
    )

    private fun fix(iTow: Long, utc: Long? = null) = MappingFix(
        iTowMs = iTow, utcMillis = utc, latitude = 47.0907005, longitude = 17.5332353,
        ellipsoidHeightM = 262.7, mslHeightM = 221.7, hAccM = 1.2, vAccM = 2.1,
        velNorthMps = 23.5, velEastMps = -4.2, velDownMps = -0.31, groundSpeedMps = 23.88,
        headingDeg = 312.5, speedAccMps = 0.09, headingAccDeg = 1.5, pDop = 1.05,
        fixType = 3, numSv = 14, gnssFixOk = true
    )

    @Test
    fun aFixSurvivesTheRoundTripThroughTheDatabaseUnchanged() = runBlocking<Unit> {
        val dao = database.db.mappingDao()
        val id = dao.insertSession(session(1_000))
        val original = fix(400_000_000, utc = 1_796_225_326_040L)
        dao.insertFixes(listOf(original.toRow(id)))

        assertEquals(original, dao.getFixes(id).single().toFix())
    }

    @Test
    fun fixesComeBackInArrivalOrder_evenAcrossTheWeeklyTimeOfWeekWrap() = runBlocking<Unit> {
        val dao = database.db.mappingDao()
        val id = dao.insertSession(session(1_000))
        val towOrder = listOf(604_799_920L, 604_799_960L, 0L, 40L, 80L)
        dao.insertFixes(towOrder.map { fix(it).toRow(id) })

        assertEquals(towOrder, dao.getFixes(id).map { it.iTowMs })
    }

    @Test
    fun finishingASessionStoresTheEndAndTheCounts() = runBlocking<Unit> {
        val dao = database.db.mappingDao()
        val id = dao.insertSession(session(1_000))
        assertEquals(listOf(id), dao.getUnfinishedSessions().map { it.id })

        dao.updateProgress(id, 120, 3)
        assertEquals(120L, dao.getSession(id)!!.fixCount)
        assertNull(dao.getSession(id)!!.endTime)

        dao.finishSession(id, endTime = 9_000, fixCount = 250, missingEpochs = 7)
        val done = dao.getSession(id)!!
        assertEquals(9_000L, done.endTime)
        assertEquals(250L, done.fixCount)
        assertEquals(7L, done.missingEpochs)
        assertTrue(dao.getUnfinishedSessions().isEmpty())
    }

    @Test
    fun sessionsListNewestFirst_andDeletingOneRemovesOnlyItsFixes() = runBlocking<Unit> {
        val dao = database.db.mappingDao()
        val older = dao.insertSession(session(1_000, "older"))
        val newer = dao.insertSession(session(5_000, "newer"))
        dao.insertFixes(listOf(fix(1).toRow(older), fix(2).toRow(older), fix(3).toRow(newer)))

        assertEquals(listOf("newer", "older"), dao.observeSessions().first().map { it.name })

        dao.deleteSession(older)
        assertEquals(0L, dao.countFixes(older))
        assertEquals(1L, dao.countFixes(newer))
        assertEquals(listOf("newer"), dao.observeSessions().first().map { it.name })
    }

    @Test
    fun aRecordingIsACentrePassUntilItsRoleIsChanged() = runBlocking<Unit> {
        val dao = database.db.mappingDao()
        val id = dao.insertSession(session(1_000))
        assertEquals("CENTER", dao.getSession(id)!!.role)

        dao.updateRole(id, "LEFT_EDGE")
        assertEquals("LEFT_EDGE", dao.getSession(id)!!.role)
        // The role is stored with the session and does not touch the rest of it.
        assertEquals("M10Q", dao.getSession(id)!!.receiver)

        val other = dao.insertSession(session(2_000).copy(role = "RIGHT_EDGE"))
        assertEquals("RIGHT_EDGE", dao.getSession(other)!!.role)
        assertEquals("LEFT_EDGE", dao.getSession(id)!!.role)
    }

    @Test
    fun mappingSessionsDoNotAppearAmongDriveSessions() = runBlocking<Unit> {
        database.db.mappingDao().insertSession(session(1_000))
        assertTrue(database.db.syncDao().getFinishedTrackSessions().isEmpty())
    }
}
