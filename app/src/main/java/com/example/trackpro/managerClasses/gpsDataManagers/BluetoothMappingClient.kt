package com.example.trackpro.managerClasses.gpsDataManagers

import android.content.Context
import com.example.trackpro.mapping.MappingFix
import com.example.trackpro.mapping.MappingLinkHealth
import com.example.trackpro.mapping.UbxMappingDecoder
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

/**
 * The same Bluetooth SPP link as [BluetoothClassicClient], switched into the ESP32's mapping
 * mode: on every (re)connect it sends `MODE:MAP` and `RATE:<hz>`, after which the firmware passes
 * the receiver's raw UBX bytes through (and writes them to its SD card). Reconnecting, the stall
 * watchdog and start/stop come unchanged from [LineStreamGpsProvider].
 *
 * It must not run at the same time as [BluetoothClassicClient]: an ESP32 serves one SPP client.
 * Whoever starts a mapping session pauses the normal provider first.
 *
 * Fixes leave through [fixes]; [health] reports how the link is doing. [gpsFlow] stays empty, so
 * nothing that listens for lap or drag fixes ever sees mapping data.
 */
class BluetoothMappingClient(
    context: Context,
    private val rateHz: Int = 25
) : BluetoothClassicClient(context) {

    // Room for 80 s of 25 Hz. If the database writer ever falls that far behind, the overflow is
    // counted instead of silently blocking the Bluetooth read (which would lose bytes anyway).
    private val _fixes = MutableSharedFlow<MappingFix>(extraBufferCapacity = 2_000, onBufferOverflow = BufferOverflow.SUSPEND)
    val fixes: SharedFlow<MappingFix> = _fixes.asSharedFlow()

    private val _health = MutableStateFlow(MappingLinkHealth())
    val health: StateFlow<MappingLinkHealth> = _health.asStateFlow()

    private val _overflowed = MutableStateFlow(0L)

    /** Fixes the app itself had to drop because the consumer fell behind. Should stay 0. */
    val overflowed: StateFlow<Long> = _overflowed.asStateFlow()

    /** A new session starts from clean numbers, not the last session's. */
    override fun start() {
        _health.value = MappingLinkHealth()
        _overflowed.value = 0
        super.start()
    }

    override suspend fun consume(link: Link, self: Job, onData: () -> Unit) {
        // A fresh decoder per link: a reconnect must not read the new stream against old framing
        // or old time-of-week.
        val decoder = UbxMappingDecoder(rateHz)
        link.output.write("MODE:MAP\nRATE:$rateHz\n".toByteArray(Charsets.US_ASCII))
        link.output.flush()

        val buffer = ByteArray(READ_CHUNK)
        while (self.isActive) {
            val n = try {
                link.input.read(buffer)
            } catch (_: IOException) {
                -1 // closed by stop() or the watchdog
            }
            if (n < 0) break
            if (n == 0) continue
            onData()
            for (fix in decoder.feed(buffer, n)) {
                if (!_fixes.tryEmit(fix)) _overflowed.value += 1
            }
            _health.value = decoder.health()
        }
    }

    private companion object {
        const val READ_CHUNK = 1024
    }
}
