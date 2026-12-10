package com.example.trackpro.mapping

/**
 * UBX-NAV-PVT (class 0x01, id 0x07): the one message the mapping logger needs at 25 Hz.
 * 92 payload bytes + 8 bytes of framing = 100 bytes per epoch, 22 % of a 115 200 baud link.
 *
 * Values are kept in the receiver's own integer units; [toMappingFix] converts them. Field
 * offsets follow the u-blox M10 SPG interface description.
 */
data class UbxNavPvt(
    val iTowMs: Long,
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val second: Int,
    val validFlags: Int,
    val nanoNs: Int,
    val fixType: Int,
    val flags: Int,
    val numSv: Int,
    val lonE7: Int,
    val latE7: Int,
    /** Height above the WGS84 ellipsoid, mm. */
    val heightMm: Int,
    /** Height above mean sea level (geoid), mm. NMEA GGA reports this one. */
    val hMslMm: Int,
    val hAccMm: Long,
    val vAccMm: Long,
    val velNMms: Int,
    val velEMms: Int,
    val velDMms: Int,
    val gSpeedMms: Int,
    val headMotE5: Int,
    val sAccMms: Long,
    val headAccE5: Long,
    val pDopE2: Int
) {
    val gnssFixOk: Boolean get() = flags and 0x01 != 0

    /** 0 = none, 1 = RTK float, 2 = RTK fixed. Always 0 on a standard-precision M10. */
    val carrSoln: Int get() = (flags shr 6) and 0x03

    /** validDate, validTime and fullyResolved all set. */
    val timeValid: Boolean get() = validFlags and 0x07 == 0x07

    fun utcMillis(): Long? {
        if (!timeValid) return null
        val seconds = daysFromCivil(year, month, day) * 86_400L + hour * 3_600L + minute * 60L + second
        return seconds * 1_000 + Math.floorDiv(nanoNs, 1_000_000)
    }

    companion object {
        const val CLASS = 0x01
        const val ID = 0x07
        const val PAYLOAD_SIZE = 92

        /** Null if [frame] is some other message or too short to be a NAV-PVT. */
        fun decode(frame: UbxFrame): UbxNavPvt? {
            if (frame.cls != CLASS || frame.id != ID || frame.payload.size < PAYLOAD_SIZE) return null
            val p = frame.payload
            return UbxNavPvt(
                iTowMs = p.u32(0),
                year = p.u16(4),
                month = p.u8(6),
                day = p.u8(7),
                hour = p.u8(8),
                minute = p.u8(9),
                second = p.u8(10),
                validFlags = p.u8(11),
                nanoNs = p.i32(16),
                fixType = p.u8(20),
                flags = p.u8(21),
                numSv = p.u8(23),
                lonE7 = p.i32(24),
                latE7 = p.i32(28),
                heightMm = p.i32(32),
                hMslMm = p.i32(36),
                hAccMm = p.u32(40),
                vAccMm = p.u32(44),
                velNMms = p.i32(48),
                velEMms = p.i32(52),
                velDMms = p.i32(56),
                gSpeedMms = p.i32(60),
                headMotE5 = p.i32(64),
                sAccMms = p.u32(68),
                headAccE5 = p.u32(72),
                pDopE2 = p.u16(76)
            )
        }
    }
}
