package com.example.trackpro.mapping

/** One checksum-verified UBX message: [cls]/[id] name the message, [payload] is its body. */
class UbxFrame(val cls: Int, val id: Int, val payload: ByteArray)

/**
 * Pulls UBX frames out of a raw byte stream.
 *
 * The ESP32 passes the receiver's bytes through unchanged (and writes the same bytes to its SD
 * card), so the stream can start mid-frame, drop bytes on a failing link, or carry NMEA text next
 * to UBX. A frame is `B5 62 cls id len(2, little endian) payload ck_a ck_b`, with the Fletcher
 * checksum taken over `cls..payload`.
 *
 * Anything that is not a valid frame is skipped one byte at a time, so a real frame that starts
 * inside the bytes of a false header is still found. [checksumErrors] counts frames that looked
 * complete but failed the checksum; [skippedBytes] counts every byte that was not part of a frame.
 * Both are kept so the mapping screen can show how healthy the link is.
 */
class UbxFrameReader(private val maxPayload: Int = 2048) {
    private var buf = ByteArray(maxPayload + 8 + 512)
    private var len = 0

    var checksumErrors = 0L
        private set
    var skippedBytes = 0L
        private set

    fun feed(data: ByteArray, offset: Int = 0, count: Int = data.size - offset): List<UbxFrame> {
        if (len + count > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, len + count))
        System.arraycopy(data, offset, buf, len, count)
        len += count

        val out = ArrayList<UbxFrame>(2)
        var pos = 0
        while (pos < len) {
            if (buf.u8(pos) != SYNC_1) { pos++; skippedBytes++; continue }
            if (pos + 1 >= len) break // may be the first half of a header; wait for more
            if (buf.u8(pos + 1) != SYNC_2) { pos++; skippedBytes++; continue }
            if (pos + 6 > len) break
            val payloadLen = buf.u16(pos + 4)
            if (payloadLen > maxPayload) { pos++; skippedBytes++; continue }
            val total = payloadLen + 8
            if (pos + total > len) break

            var ckA = 0
            var ckB = 0
            for (i in pos + 2 until pos + 6 + payloadLen) {
                ckA = (ckA + buf.u8(i)) and 0xFF
                ckB = (ckB + ckA) and 0xFF
            }
            if (ckA != buf.u8(pos + 6 + payloadLen) || ckB != buf.u8(pos + 7 + payloadLen)) {
                checksumErrors++
                pos++
                skippedBytes++
                continue
            }
            out.add(UbxFrame(buf.u8(pos + 2), buf.u8(pos + 3), buf.copyOfRange(pos + 6, pos + 6 + payloadLen)))
            pos += total
        }

        System.arraycopy(buf, pos, buf, 0, len - pos)
        len -= pos
        return out
    }

    private companion object {
        const val SYNC_1 = 0xB5
        const val SYNC_2 = 0x62
    }
}

internal fun ByteArray.u8(o: Int): Int = this[o].toInt() and 0xFF
internal fun ByteArray.u16(o: Int): Int = u8(o) or (u8(o + 1) shl 8)
internal fun ByteArray.i32(o: Int): Int = u8(o) or (u8(o + 1) shl 8) or (u8(o + 2) shl 16) or (u8(o + 3) shl 24)
internal fun ByteArray.u32(o: Int): Long = i32(o).toLong() and 0xFFFFFFFFL
