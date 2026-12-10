package com.example.trackpro

import com.example.trackpro.dao.MappingDao
import com.example.trackpro.dataClasses.MappingFixData
import com.example.trackpro.dataClasses.MappingSessionData
import com.example.trackpro.dataClasses.toFix
import com.example.trackpro.mapping.MappingFix
import com.example.trackpro.mapping.MappingLinkHealth
import com.example.trackpro.mapping.MappingRecorder
import com.example.trackpro.mapping.UbxMappingDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MappingStreamTest {

    // ---- helpers -------------------------------------------------------------------------

    private fun ubxNavPvt(iTow: Long, hAccMm: Int = 1_200): ByteArray {
        val p = ByteBuffer.allocate(92).order(ByteOrder.LITTLE_ENDIAN)
        p.putInt(0, iTow.toInt())
        p.putShort(4, 2026); p.put(6, 12); p.put(7, 2); p.put(8, 15); p.put(9, 28); p.put(10, 46)
        p.put(11, 0x07)
        p.put(20, 3); p.put(21, 0x01); p.put(23, 14)
        p.putInt(24, 175_332_353); p.putInt(28, 470_907_005)
        p.putInt(32, 262_700); p.putInt(36, 221_700)
        p.putInt(40, hAccMm); p.putInt(44, 2_100)
        p.putShort(76, 105)
        val body = ByteArray(4 + 92)
        body[0] = 0x01; body[1] = 0x07; body[2] = 92
        p.array().copyInto(body, 4)
        var a = 0; var b = 0
        for (x in body) { a = (a + (x.toInt() and 0xFF)) and 0xFF; b = (b + a) and 0xFF }
        return byteArrayOf(0xB5.toByte(), 0x62) + body + byteArrayOf(a.toByte(), b.toByte())
    }

    private class FakeMappingDao : MappingDao {
        val sessions = mutableListOf<MappingSessionData>()
        val rows = mutableListOf<MappingFixData>()
        var failWrites = 0
        var insertCalls = 0
        private var nextId = 1L

        override suspend fun insertSession(session: MappingSessionData): Long {
            val id = nextId++
            sessions.add(session.copy(id = id))
            return id
        }

        override suspend fun insertFixes(fixes: List<MappingFixData>) {
            insertCalls++
            if (failWrites > 0) { failWrites--; throw java.io.IOException("disk full") }
            rows.addAll(fixes)
        }

        override suspend fun updateProgress(id: Long, fixCount: Long, missingEpochs: Long) {
            sessions.replaceAll { if (it.id == id) it.copy(fixCount = fixCount, missingEpochs = missingEpochs) else it }
        }

        override suspend fun finishSession(id: Long, endTime: Long, fixCount: Long, missingEpochs: Long) {
            sessions.replaceAll {
                if (it.id == id) it.copy(endTime = endTime, fixCount = fixCount, missingEpochs = missingEpochs) else it
            }
        }

        override fun observeSessions(): Flow<List<MappingSessionData>> = flowOf(sessions.toList())
        override suspend fun getSession(id: Long) = sessions.firstOrNull { it.id == id }
        override suspend fun getUnfinishedSessions() = sessions.filter { it.endTime == null }
        override suspend fun getFixes(sessionId: Long) = rows.filter { it.sessionId == sessionId }
        override suspend fun countFixes(sessionId: Long) = rows.count { it.sessionId == sessionId }.toLong()
        override suspend fun deleteSession(id: Long) { sessions.removeAll { it.id == id }; rows.removeAll { it.sessionId == id } }
    }

    private fun fix(iTow: Long, hAcc: Double = 1.2) = MappingFix(
        iTowMs = iTow, utcMillis = null, latitude = 47.0, longitude = 17.5, ellipsoidHeightM = 260.0,
        mslHeightM = 220.0, hAccM = hAcc, vAccM = 2.0, velNorthMps = 0.0, velEastMps = 0.0, velDownMps = 0.0,
        groundSpeedMps = 10.0, headingDeg = 90.0, speedAccMps = 0.1, headingAccDeg = 1.0, pDop = 1.1,
        fixType = 3, numSv = 14, gnssFixOk = true
    )

    // ---- decoder -------------------------------------------------------------------------

    @Test
    fun `decoder yields one fix per NAV-PVT and counts a dropped epoch`() {
        val decoder = UbxMappingDecoder(rateHz = 25)
        val stream = ubxNavPvt(1_000) + ubxNavPvt(1_040) + ubxNavPvt(1_120) // 1_080 never arrived
        val fixes = decoder.feed(stream)
        assertEquals(listOf(1_000L, 1_040L, 1_120L), fixes.map { it.iTowMs })

        val health = decoder.health()
        assertEquals(3, health.fixes)
        assertEquals(1, health.missingEpochs)
        assertEquals(80, health.longestGapMs)
        assertEquals(0.25, health.lossRatio, 1e-9)
        assertFalse(health.wrongProtocol)
    }

    @Test
    fun `decoder copes with Bluetooth chunking at arbitrary boundaries`() {
        val decoder = UbxMappingDecoder()
        val stream = ubxNavPvt(2_000) + ubxNavPvt(2_040) + ubxNavPvt(2_080)
        val seen = ArrayList<MappingFix>()
        var i = 0
        val sizes = intArrayOf(7, 1, 99, 3, 150, 40)
        var s = 0
        while (i < stream.size) {
            val n = minOf(sizes[s++ % sizes.size], stream.size - i)
            seen += decoder.feed(stream.copyOfRange(i, i + n))
            i += n
        }
        assertEquals(listOf(2_000L, 2_040L, 2_080L), seen.map { it.iTowMs })
        assertEquals(0, decoder.health().missingEpochs)
    }

    @Test
    fun `an ESP32 still sending JSON is recognised as the wrong protocol`() {
        val decoder = UbxMappingDecoder()
        val line = """{"latitude":47.09,"longitude":17.53,"altitude":221.7,"speed":84.5,"satellites":12,"valid":true,"timestamp":"15:28:46.12"}""" + "\n"
        repeat(40) { assertTrue(decoder.feed(line.toByteArray()).isEmpty()) }
        val health = decoder.health()
        assertTrue(health.wrongProtocol)
        assertEquals(0, health.fixes)
        assertTrue(health.skippedBytes > 4_000)
    }

    @Test
    fun `a healthy start is not flagged while the first frames are still on their way`() {
        val decoder = UbxMappingDecoder()
        decoder.feed(ByteArray(300) { 0x20 })
        assertFalse(decoder.health().wrongProtocol)
    }

    // ---- recorder ------------------------------------------------------------------------

    private fun <T> withRecorder(
        dao: FakeMappingDao = FakeMappingDao(),
        batchSize: Int = 3,
        maxPending: Int = 25_000,
        clock: () -> Long = { 1_000L },
        block: suspend (MappingRecorder, MutableSharedFlow<MappingFix>, FakeMappingDao) -> T
    ): T = runBlocking {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val flow = MutableSharedFlow<MappingFix>(extraBufferCapacity = 100)
        try {
            block(MappingRecorder(dao, scope, batchSize = batchSize, maxPending = maxPending, now = clock), flow, dao)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `recorder writes in batches and closes the session with the link's loss count`() = withRecorder { rec, flow, dao ->
        val id = rec.start("Devi Ring", "M10Q", 25, flow) { MappingLinkHealth(missingEpochs = 4) }
        repeat(7) { flow.emit(fix(1_000L + it * 40)) }

        assertEquals(6, dao.rows.size) // two full batches, one fix still pending
        assertEquals(6L, rec.progress.value.stored)

        rec.stop()
        assertEquals(7, dao.rows.size)
        val session = dao.sessions.single()
        assertEquals(id, session.id)
        assertEquals("M10Q", session.receiver)
        assertEquals(7L, session.fixCount)
        assertEquals(4L, session.missingEpochs)
        assertNotNull(session.endTime)
        // Arrival order survives the round trip.
        assertEquals((0 until 7).map { 1_000L + it * 40 }, dao.rows.map { it.toFix().iTowMs })
    }

    @Test
    fun `every fix is stored but the live counts separate good from poor`() = withRecorder { rec, flow, dao ->
        rec.start("t", null, 25, flow) { MappingLinkHealth() }
        flow.emit(fix(1_000))
        flow.emit(fix(1_040, hAcc = 4.1)) // the s55 kind of fix
        flow.emit(fix(1_080))
        rec.stop()

        assertEquals(3, dao.rows.size)
        assertEquals(2L, rec.progress.value.accepted)
        assertEquals(1L, rec.progress.value.rejected)
    }

    @Test
    fun `a failed write is retried and nothing is lost or reordered`() {
        var now = 0L
        withRecorder(clock = { now }) { rec, flow, dao ->
            dao.failWrites = 1
            rec.start("t", null, 25, flow) { MappingLinkHealth() }
            repeat(3) { flow.emit(fix(it * 40L)) } // third fix fills the batch: write fails
            assertEquals(0, dao.rows.size)
            assertNotNull(rec.progress.value.writeError)

            now = 200 // too soon to retry
            flow.emit(fix(120))
            assertEquals(1, dao.insertCalls)

            now = 1_500 // past the retry delay
            flow.emit(fix(160))
            assertEquals(5, dao.rows.size)
            assertNull(rec.progress.value.writeError)
            assertEquals(listOf(0L, 40, 80, 120, 160), dao.rows.map { it.iTowMs })
            rec.stop()
        }
    }

    @Test
    fun `only past the pending limit does the oldest data give way, and it is counted`() {
        var now = 0L
        withRecorder(clock = { now }, batchSize = 2, maxPending = 4) { rec, flow, dao ->
            dao.failWrites = Int.MAX_VALUE
            rec.start("t", null, 25, flow) { MappingLinkHealth() }
            repeat(10) { now += 2_000; flow.emit(fix(it * 40L)) }
            assertTrue(rec.progress.value.droppedByStorage > 0)
            assertNotNull(rec.progress.value.writeError)

            dao.failWrites = 0
            now += 2_000
            rec.stop()
            // What survived is the newest data, in order.
            val kept = dao.rows.map { it.iTowMs }
            assertTrue(kept.isNotEmpty())
            assertEquals(kept.sorted(), kept)
            assertEquals(360L, kept.last())
            assertEquals(10, kept.size + rec.progress.value.droppedByStorage.toInt())
        }
    }

    @Test
    fun `stop is idempotent and a second start while recording is refused`() = withRecorder { rec, flow, dao ->
        rec.start("t", null, 25, flow) { MappingLinkHealth() }
        try {
            rec.start("again", null, 25, flow) { MappingLinkHealth() }
            fail("second start should be refused")
        } catch (_: IllegalStateException) {
        }
        rec.stop()
        rec.stop()
        assertEquals(1, dao.sessions.size)
    }

    @Test
    fun `the first epochs are not missed because collection begins before start returns`() = withRecorder { rec, flow, dao ->
        rec.start("t", null, 25, flow) { MappingLinkHealth() }
        // Emitted immediately after start, as the Bluetooth client does once it is launched.
        flow.emit(fix(5_000))
        rec.stop()
        assertEquals(5_000L, dao.rows.single().iTowMs)
    }
}
