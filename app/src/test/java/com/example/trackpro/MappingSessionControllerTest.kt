package com.example.trackpro

import com.example.trackpro.mapping.ForegroundHold
import com.example.trackpro.mapping.GpsLinkArbiter
import com.example.trackpro.mapping.MappingFix
import com.example.trackpro.mapping.MappingLink
import com.example.trackpro.mapping.MappingLinkHealth
import com.example.trackpro.mapping.MappingRecorder
import com.example.trackpro.mapping.MappingSessionController
import com.example.trackpro.mapping.MappingStartError
import com.example.trackpro.mapping.MappingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MappingSessionControllerTest {

    /** Every collaborator writes into one log, so the order of the hand-over can be asserted. */
    private class Rig(val dao: FakeMappingDao = FakeMappingDao()) {
        val log = mutableListOf<String>()
        val fixes = MutableSharedFlow<MappingFix>(extraBufferCapacity = 100)
        val health = MutableStateFlow(MappingLinkHealth())
        var precondition: MappingStartError? = null

        val link = object : MappingLink {
            override val fixes = this@Rig.fixes
            override val health: StateFlow<MappingLinkHealth> = this@Rig.health
            override val connected = MutableStateFlow(true)
            override val lastFailure = MutableStateFlow<String?>(null)
            override val overflowed = MutableStateFlow(0L)
            override fun start() { log += "link.start" }
            override fun stop() { log += "link.stop" }
        }
        val arbiter = object : GpsLinkArbiter {
            override fun pause() { log += "gps.pause" }
            override fun resume() { log += "gps.resume" }
        }
        val foreground = object : ForegroundHold {
            override fun acquire() { log += "fg.acquire" }
            override fun release() { log += "fg.release" }
        }
    }

    private fun <T> withController(
        rig: Rig = Rig(),
        block: suspend (MappingSessionController, Rig) -> T
    ): T = runBlocking {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val controller = MappingSessionController(
                link = rig.link,
                recorder = MappingRecorder(rig.dao, scope, batchSize = 2),
                arbiter = rig.arbiter,
                foreground = rig.foreground,
                precondition = { rig.precondition },
                now = { 5_000L }
            )
            block(controller, rig)
        } finally {
            scope.cancel()
        }
    }

    private fun fix(iTow: Long) = MappingFix(
        iTowMs = iTow, utcMillis = null, latitude = 47.0, longitude = 17.5, ellipsoidHeightM = 260.0,
        mslHeightM = 220.0, hAccM = 1.2, vAccM = 2.0, velNorthMps = 0.0, velEastMps = 0.0, velDownMps = 0.0,
        groundSpeedMps = 10.0, headingDeg = 90.0, speedAccMps = 0.1, headingAccDeg = 1.0, pDop = 1.1,
        fixType = 3, numSv = 14, gnssFixOk = true
    )

    @Test
    fun `a refused precondition changes nothing and leaves the normal GPS alone`() = withController { c, rig ->
        rig.precondition = MappingStartError.NO_DEVICE
        assertFalse(c.start("t"))
        assertEquals(MappingStartError.NO_DEVICE, c.startError.value)
        assertEquals(MappingState.Idle, c.state.value)
        assertTrue(rig.log.isEmpty())
        assertTrue(rig.dao.sessions.isEmpty())
    }

    @Test
    fun `starting takes the link over in the right order`() = withController { c, rig ->
        assertTrue(c.start("Devi Ring"))
        // The normal provider lets go first; the recorder is open before the link is started, and
        // the session row exists by then.
        assertEquals(listOf("gps.pause", "fg.acquire", "link.start"), rig.log)
        assertEquals(1, rig.dao.sessions.size)
        assertEquals("Devi Ring", rig.dao.sessions.single().name)
        assertEquals(MappingState.Recording(sessionId = 1L, startedAt = 5_000L), c.state.value)
        assertNull(c.startError.value)
    }

    @Test
    fun `fixes from the link are recorded and stopping gives the link back last`() = withController { c, rig ->
        c.start("t")
        repeat(3) { rig.fixes.emit(fix(1_000L + it * 40)) }
        rig.health.value = MappingLinkHealth(missingEpochs = 2)

        c.stop()

        // The session row is closed before the normal GPS resumes: nothing writes after the
        // hand-back, and the link is stopped before anything drains.
        assertEquals(
            listOf("gps.pause", "fg.acquire", "link.start", "link.stop", "fg.release", "gps.resume"),
            rig.log
        )
        val session = rig.dao.sessions.single()
        assertNotNull(session.endTime)
        assertEquals(3L, session.fixCount)
        assertEquals(2L, session.missingEpochs)
        assertEquals(3, rig.dao.rows.size)
        assertEquals(MappingState.Idle, c.state.value)
    }

    @Test
    fun `a database failure on start gives the normal GPS straight back`() {
        val dao = object : com.example.trackpro.dao.MappingDao by FakeMappingDao() {
            override suspend fun insertSession(session: com.example.trackpro.dataClasses.MappingSessionData): Long =
                throw java.io.IOException("no space left")
        }
        val rig = Rig()
        runBlocking {
            val scope = CoroutineScope(Dispatchers.Unconfined + Job())
            val c = MappingSessionController(
                link = rig.link, recorder = MappingRecorder(dao, scope), arbiter = rig.arbiter,
                foreground = rig.foreground, precondition = { null }
            )
            assertFalse(c.start("t"))
            assertEquals(MappingStartError.DATABASE, c.startError.value)
            assertEquals(MappingState.Idle, c.state.value)
            // The link never started, nothing is held, and the driver has their GPS back.
            assertFalse(rig.log.contains("link.start"))
            assertFalse(rig.log.contains("fg.acquire"))
            assertEquals("gps.resume", rig.log.last())
            scope.cancel()
        }
    }

    @Test
    fun `a second start while recording is refused and stop while idle does nothing`() = withController { c, rig ->
        c.stop()
        assertTrue(rig.log.isEmpty())

        assertTrue(c.start("a"))
        assertFalse(c.start("b"))
        assertEquals(1, rig.dao.sessions.size)
        assertEquals(1, rig.log.count { it == "gps.pause" })
    }

    @Test
    fun `a session can follow a session, each with its own row`() = withController { c, rig ->
        c.start("one"); rig.fixes.emit(fix(1)); c.stop()
        c.start("two"); rig.fixes.emit(fix(2)); rig.fixes.emit(fix(3)); c.stop()

        assertEquals(listOf("one", "two"), rig.dao.sessions.map { it.name })
        assertEquals(listOf(1L, 2L), rig.dao.sessions.map { it.fixCount })
        assertEquals(listOf(1L, 2L, 2L), rig.dao.rows.map { it.sessionId })
        assertEquals(2, rig.log.count { it == "gps.resume" })
    }
}
