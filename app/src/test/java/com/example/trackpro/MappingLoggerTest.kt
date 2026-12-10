package com.example.trackpro

import com.example.trackpro.mapping.FixLossTracker
import com.example.trackpro.mapping.FixQualityGate
import com.example.trackpro.mapping.FixVerdict
import com.example.trackpro.mapping.MappingExport
import com.example.trackpro.mapping.MappingFix
import com.example.trackpro.mapping.UbxFrame
import com.example.trackpro.mapping.UbxFrameReader
import com.example.trackpro.mapping.UbxNavPvt
import com.example.trackpro.mapping.toMappingFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

class MappingLoggerTest {

    // ---- helpers -------------------------------------------------------------------------

    private fun ubx(cls: Int, id: Int, payload: ByteArray): ByteArray {
        val body = ByteArray(4 + payload.size)
        body[0] = cls.toByte(); body[1] = id.toByte()
        body[2] = (payload.size and 0xFF).toByte(); body[3] = (payload.size shr 8).toByte()
        payload.copyInto(body, 4)
        var a = 0; var b = 0
        for (x in body) { a = (a + (x.toInt() and 0xFF)) and 0xFF; b = (b + a) and 0xFF }
        return byteArrayOf(0xB5.toByte(), 0x62) + body + byteArrayOf(a.toByte(), b.toByte())
    }

    /** A NAV-PVT payload with the values of the 2026-12-02 25 Hz session's first good epoch. */
    private fun navPvtPayload(
        iTow: Long = 400_000_000L,
        nano: Int = 40_000_000,
        fixType: Int = 3,
        flags: Int = 0x01,
        lonE7: Int = 175_332_353,
        latE7: Int = 470_907_005,
        heightMm: Int = 262_700,
        hMslMm: Int = 221_700,
        hAccMm: Long = 1_200,
        vAccMm: Long = 2_100,
        pDopE2: Int = 105
    ): ByteArray {
        val b = ByteBuffer.allocate(92).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0, iTow.toInt())
        b.putShort(4, 2026); b.put(6, 12); b.put(7, 2); b.put(8, 15); b.put(9, 28); b.put(10, 46)
        b.put(11, 0x07)
        b.putInt(12, 20)
        b.putInt(16, nano)
        b.put(20, fixType.toByte()); b.put(21, flags.toByte()); b.put(23, 14)
        b.putInt(24, lonE7); b.putInt(28, latE7)
        b.putInt(32, heightMm); b.putInt(36, hMslMm)
        b.putInt(40, hAccMm.toInt()); b.putInt(44, vAccMm.toInt())
        b.putInt(48, 23_500); b.putInt(52, -4_200); b.putInt(56, -310)
        b.putInt(60, 23_880)
        b.putInt(64, 31_250_000) // 312.5 deg
        b.putInt(68, 90); b.putInt(72, 150_000)
        b.putShort(76, pDopE2.toShort())
        return b.array()
    }

    private fun fix(iTow: Long, hAcc: Double = 1.0, vAcc: Double = 2.0, pDop: Double = 1.2, fixType: Int = 3, ok: Boolean = true) =
        MappingFix(
            iTowMs = iTow, utcMillis = 1_796_225_326_040L + iTow, latitude = 47.0907005, longitude = 17.53323533,
            ellipsoidHeightM = 262.7, mslHeightM = 221.7, hAccM = hAcc, vAccM = vAcc,
            velNorthMps = 23.5, velEastMps = -4.2, velDownMps = -0.3, groundSpeedMps = 23.88,
            headingDeg = 312.5, speedAccMps = 0.09, headingAccDeg = 1.5, pDop = pDop,
            fixType = fixType, numSv = 14, gnssFixOk = ok
        )

    // ---- frame reader --------------------------------------------------------------------

    @Test
    fun `reader accepts the documented 10 Hz CFG-RATE command`() {
        // From the u-blox docs: UBX-CFG-RATE measRate=100 ms, navRate=1, timeRef=GPS. Checked
        // against a published byte sequence, not against this test's own checksum helper.
        val published = intArrayOf(0xB5, 0x62, 0x06, 0x08, 0x06, 0x00, 0x64, 0x00, 0x01, 0x00, 0x01, 0x00, 0x7A, 0x12)
            .map { it.toByte() }.toByteArray()
        val frames = UbxFrameReader().feed(published)
        assertEquals(1, frames.size)
        assertEquals(0x06, frames[0].cls)
        assertEquals(0x08, frames[0].id)
        assertEquals(6, frames[0].payload.size)
    }

    @Test
    fun `the test helper agrees with the published checksum`() {
        val built = ubx(0x06, 0x08, byteArrayOf(0x64, 0x00, 0x01, 0x00, 0x01, 0x00))
        assertEquals(0x7A.toByte(), built[built.size - 2])
        assertEquals(0x12.toByte(), built[built.size - 1])
    }

    @Test
    fun `a frame split over many reads is still found once`() {
        val bytes = ubx(UbxNavPvt.CLASS, UbxNavPvt.ID, navPvtPayload())
        val reader = UbxFrameReader()
        val found = ArrayList<UbxFrame>()
        for (b in bytes) found += reader.feed(byteArrayOf(b))
        assertEquals(1, found.size)
        assertEquals(92, found[0].payload.size)
        assertEquals(0, reader.skippedBytes)
    }

    @Test
    fun `garbage and NMEA text between frames are skipped and counted`() {
        val a = ubx(0x01, 0x07, navPvtPayload(iTow = 1_000))
        val b = ubx(0x01, 0x07, navPvtPayload(iTow = 1_040))
        val noise = "\$GNGGA,152846.00,4705.44,N,01731.99,E,1,14,0.9,221.7,M,42.0,M,,*5B\r\n".toByteArray()
        val reader = UbxFrameReader()
        val frames = reader.feed(a + noise + b)
        assertEquals(2, frames.size)
        assertEquals(noise.size.toLong(), reader.skippedBytes)
        assertEquals(0, reader.checksumErrors)
    }

    @Test
    fun `a corrupted frame is dropped and the next one still arrives`() {
        val good = ubx(0x01, 0x07, navPvtPayload(iTow = 2_000))
        val bad = ubx(0x01, 0x07, navPvtPayload(iTow = 2_040)).also { it[30] = (it[30] + 1).toByte() }
        val next = ubx(0x01, 0x07, navPvtPayload(iTow = 2_080))
        val reader = UbxFrameReader()
        val frames = reader.feed(good + bad + next)
        assertEquals(listOf(2_000L, 2_080L), frames.map { UbxNavPvt.decode(it)!!.iTowMs })
        assertEquals(1, reader.checksumErrors)
    }

    @Test
    fun `a false header inside a damaged frame does not hide the real frame behind it`() {
        val real = ubx(0x01, 0x07, navPvtPayload(iTow = 3_000))
        // Looks like a header with a long length, then the real frame starts inside its "payload".
        val falseHeader = byteArrayOf(0xB5.toByte(), 0x62, 0x01, 0x07, 0x5C, 0x00, 0x11, 0x22)
        val frames = UbxFrameReader().feed(falseHeader + real)
        assertEquals(1, frames.size)
        assertEquals(3_000L, UbxNavPvt.decode(frames[0])!!.iTowMs)
    }

    @Test
    fun `an implausible length is not waited for`() {
        val real = ubx(0x01, 0x07, navPvtPayload())
        val huge = byteArrayOf(0xB5.toByte(), 0x62, 0x01, 0x07, 0xFF.toByte(), 0xFF.toByte())
        val frames = UbxFrameReader().feed(huge + real)
        assertEquals(1, frames.size)
    }

    // ---- NAV-PVT -------------------------------------------------------------------------

    @Test
    fun `NAV-PVT decodes to SI units`() {
        val frame = UbxFrameReader().feed(ubx(0x01, 0x07, navPvtPayload())).single()
        val fix = UbxNavPvt.decode(frame)!!.toMappingFix()

        assertEquals(400_000_000L, fix.iTowMs)
        assertEquals(47.0907005, fix.latitude, 1e-9)
        assertEquals(17.5332353, fix.longitude, 1e-9)
        assertEquals(262.7, fix.ellipsoidHeightM, 1e-9)
        assertEquals(221.7, fix.mslHeightM, 1e-9)
        assertEquals(1.2, fix.hAccM, 1e-9)
        assertEquals(2.1, fix.vAccM, 1e-9)
        assertEquals(23.5, fix.velNorthMps, 1e-9)
        assertEquals(-4.2, fix.velEastMps, 1e-9)
        assertEquals(-0.31, fix.velDownMps, 1e-9)
        assertEquals(23.88, fix.groundSpeedMps, 1e-9)
        assertEquals(312.5, fix.headingDeg, 1e-9)
        assertEquals(1.5, fix.headingAccDeg, 1e-9)
        assertEquals(1.05, fix.pDop, 1e-9)
        assertEquals(14, fix.numSv)
        assertTrue(fix.gnssFixOk)
    }

    @Test
    fun `NAV-PVT UTC time is the calendar time plus the nanosecond field`() {
        val pvt = UbxNavPvt.decode(UbxFrameReader().feed(ubx(0x01, 0x07, navPvtPayload(nano = 40_000_000))).single())!!
        val expected = LocalDateTime.of(2026, 12, 2, 15, 28, 46).toInstant(ZoneOffset.UTC).toEpochMilli() + 40
        assertEquals(expected, pvt.utcMillis())

        val early = UbxNavPvt.decode(UbxFrameReader().feed(ubx(0x01, 0x07, navPvtPayload(nano = -20_000_000))).single())!!
        assertEquals(expected - 40 - 20, early.utcMillis())
    }

    @Test
    fun `time is withheld until the receiver has resolved the date`() {
        val payload = navPvtPayload().also { it[11] = 0x03 } // validDate+validTime, not fullyResolved
        val pvt = UbxNavPvt.decode(UbxFrameReader().feed(ubx(0x01, 0x07, payload)).single())!!
        assertNull(pvt.utcMillis())
        assertNull(pvt.toMappingFix().utcMillis)
    }

    @Test
    fun `other messages and short payloads are not NAV-PVT`() {
        assertNull(UbxNavPvt.decode(UbxFrame(0x01, 0x35, ByteArray(92))))
        assertNull(UbxNavPvt.decode(UbxFrame(0x01, 0x07, ByteArray(60))))
        assertNotNull(UbxNavPvt.decode(UbxFrame(0x01, 0x07, ByteArray(92))))
    }

    // ---- quality gate --------------------------------------------------------------------

    @Test
    fun `gate separates the recorded failure modes`() {
        val gate = FixQualityGate()
        assertEquals(FixVerdict.OK, gate.judge(fix(0)))
        assertEquals(FixVerdict.NO_FIX, gate.judge(fix(0, fixType = 2)))
        assertEquals(FixVerdict.NO_FIX, gate.judge(fix(0, ok = false)))
        // s55-style: 4 m scatter, with a good satellite count.
        assertEquals(FixVerdict.POOR_HORIZONTAL, gate.judge(fix(0, hAcc = 4.1)))
        // s59-style: height wandering by tens of metres.
        assertEquals(FixVerdict.POOR_VERTICAL, gate.judge(fix(0, vAcc = 12.0)))
        assertEquals(FixVerdict.POOR_GEOMETRY, gate.judge(fix(0, pDop = 4.5)))
    }

    @Test
    fun `gate limits can be tightened for an RTK receiver`() {
        val rtk = FixQualityGate(maxHAccM = 0.05, maxVAccM = 0.1, maxPDop = 2.0)
        assertEquals(FixVerdict.POOR_HORIZONTAL, rtk.judge(fix(0, hAcc = 1.0)))
        assertEquals(FixVerdict.OK, rtk.judge(fix(0, hAcc = 0.02, vAcc = 0.04)))
    }

    // ---- link loss -----------------------------------------------------------------------

    @Test
    fun `missing 25 Hz epochs are counted from the time of week`() {
        val loss = FixLossTracker(periodMs = 40)
        assertEquals(0, loss.onFix(1_000))
        assertEquals(0, loss.onFix(1_040))
        assertEquals(1, loss.onFix(1_120)) // 80 ms after the previous: one epoch missed
        assertEquals(2, loss.onFix(1_240)) // 120 ms after the previous: two missed
        assertEquals(3, loss.missing.toInt())
    }

    @Test
    fun `loss ratio matches the share of expected epochs`() {
        val loss = FixLossTracker(periodMs = 40)
        var t = 10_000L
        // 100 epochs on the wire, every 10th one skipped: 90 received, 10 missing.
        repeat(100) { i ->
            if (i % 10 != 5) loss.onFix(t)
            t += 40
        }
        assertEquals(90, loss.received.toInt())
        assertEquals(10, loss.missing.toInt())
        assertEquals(0.10, loss.lossRatio, 1e-9)
        assertEquals(80, loss.longestGapMs.toInt())
    }

    @Test
    fun `repeats and out-of-order epochs are not counted as loss`() {
        val loss = FixLossTracker(periodMs = 40)
        loss.onFix(5_000); loss.onFix(5_040)
        assertEquals(0, loss.onFix(5_040))
        assertEquals(0, loss.onFix(5_000))
        assertEquals(1, loss.onFix(5_120))
        assertEquals(2, loss.duplicatesOrReordered.toInt())
        assertEquals(1, loss.missing.toInt())
    }

    @Test
    fun `time of week wrapping at the end of the week is not a gap`() {
        val loss = FixLossTracker(periodMs = 40)
        loss.onFix(604_799_960)
        assertEquals(0, loss.onFix(0)) // exactly 40 ms later
        assertEquals(0, loss.missing.toInt())
        assertEquals(1, loss.onFix(80))
    }

    // ---- export --------------------------------------------------------------------------

    @Test
    fun `GPX keeps good fixes, uses mean sea level, and splits segments at gaps`() {
        val fixes = listOf(
            fix(1_000), fix(1_040), fix(1_080, hAcc = 9.0), // third is rejected
            fix(1_120), fix(4_000), fix(4_040)               // 2.9 s gap before the fifth
        )
        val gpx = MappingExport.toGpx("Devi Ring & co", fixes)
        assertEquals(5, "<trkpt ".toRegex().findAll(gpx).count())
        assertEquals(2, "<trkseg>".toRegex().findAll(gpx).count())
        assertEquals(2, "</trkseg>".toRegex().findAll(gpx).count())
        assertTrue(gpx.contains("<name>Devi Ring &amp; co</name>"))
        assertTrue(gpx.contains("<ele>221.700</ele>"))
        assertTrue(gpx.contains("<ellipsoid>262.700</ellipsoid>"))
        assertTrue(gpx.contains("lat=\"47.09070050\" lon=\"17.53323533\""))
        assertTrue(gpx.contains("<time>2026-"))
    }

    @Test
    fun `exports write dots even when the app runs in Hungarian`() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale("hu", "HU"))
            val csv = MappingExport.toCsv(listOf(fix(1_000)))
            val gpx = MappingExport.toGpx("t", listOf(fix(1_000)))
            assertTrue(csv.lines()[1].startsWith("1000,2026-"))
            assertTrue(csv.lines()[1].contains(",47.09070050,17.53323533,262.700,221.700,"))
            assertFalse(gpx.contains("47,09"))
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test
    fun `CSV has a header, one row per fix, and the gate verdict`() {
        val csv = MappingExport.toCsv(listOf(fix(1_000), fix(1_040, hAcc = 6.0)))
        val lines = csv.trim().lines()
        assertEquals(3, lines.size)
        assertEquals(MappingExport.CSV_HEADER, lines[0])
        assertTrue(lines[1].endsWith(",OK"))
        assertTrue(lines[2].endsWith(",POOR_HORIZONTAL"))
        assertEquals(lines[0].count { it == ',' }, lines[1].count { it == ',' })
    }
}
