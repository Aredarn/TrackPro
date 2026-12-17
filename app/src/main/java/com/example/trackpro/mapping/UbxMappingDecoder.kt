package com.example.trackpro.mapping

/** How the mapping link is doing, for the recording screen and for the stored session summary. */
data class MappingLinkHealth(
    val bytes: Long = 0,
    val frames: Long = 0,
    val fixes: Long = 0,
    val checksumErrors: Long = 0,
    val skippedBytes: Long = 0,
    /** Epochs the link dropped, counted from the receiver's time of week. */
    val missingEpochs: Long = 0,
    val longestGapMs: Long = 0,
    /**
     * Plenty of bytes arrived and not one UBX frame came out of them: the ESP32 is still on its
     * old JSON stream, i.e. its firmware does not know `MODE:MAP`.
     */
    val wrongProtocol: Boolean = false
) {
    val lossRatio: Double
        get() = if (fixes + missingEpochs == 0L) 0.0 else missingEpochs.toDouble() / (fixes + missingEpochs)
}

/**
 * Turns the ESP32's raw byte stream into [MappingFix]es and keeps the link statistics.
 *
 * Pure and synchronous so it can be tested with byte arrays; the Bluetooth client only feeds it.
 * [rateHz] sets the expected epoch spacing the loss counter measures against.
 */
class UbxMappingDecoder(rateHz: Int = 25) {
    private val reader = UbxFrameReader()
    private val loss = FixLossTracker(periodMs = 1000L / rateHz)
    private var bytes = 0L
    private var frames = 0L
    private var fixes = 0L

    fun feed(data: ByteArray, count: Int = data.size): List<MappingFix> {
        bytes += count
        val out = ArrayList<MappingFix>(2)
        for (frame in reader.feed(data, 0, count)) {
            frames++
            val pvt = UbxNavPvt.decode(frame) ?: continue
            val fix = pvt.toMappingFix()
            loss.onFix(fix.iTowMs)
            fixes++
            out.add(fix)
        }
        return out
    }

    fun health(): MappingLinkHealth = MappingLinkHealth(
        bytes = bytes,
        frames = frames,
        fixes = fixes,
        checksumErrors = reader.checksumErrors,
        skippedBytes = reader.skippedBytes,
        missingEpochs = loss.missing,
        longestGapMs = loss.longestGapMs,
        wrongProtocol = frames == 0L && bytes >= WRONG_PROTOCOL_AFTER_BYTES
    )

    private companion object {
        /** About 25 JSON lines: more than any real UBX start-up delay, far less than a second of 25 Hz data. */
        const val WRONG_PROTOCOL_AFTER_BYTES = 4_096L
    }
}
