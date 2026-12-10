package com.example.trackpro.mapping

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the controller needs from the Bluetooth link, so it can be tested without Bluetooth. */
interface MappingLink {
    val fixes: Flow<MappingFix>
    val health: StateFlow<MappingLinkHealth>
    val connected: StateFlow<Boolean>
    val lastFailure: StateFlow<String?>
    val overflowed: StateFlow<Long>
    fun start()
    fun stop()
}

/**
 * Hands the one Bluetooth connection over. An ESP32 serves a single SPP client, so the normal GPS
 * provider has to let go before mapping connects, and take the link back afterwards.
 */
interface GpsLinkArbiter {
    fun pause()
    fun resume()
}

/** Keeps the process alive with the screen off while a session records. */
interface ForegroundHold {
    fun acquire()
    fun release()
}

enum class MappingStartError { NO_DEVICE, NO_PERMISSION, DATABASE }

sealed interface MappingState {
    data object Idle : MappingState
    data object Starting : MappingState
    data class Recording(val sessionId: Long, val startedAt: Long) : MappingState
    data object Stopping : MappingState
}

/**
 * One mapping session at a time, owned by the application rather than by a screen: leaving the
 * recording screen (a phone call, a glance at another app) must not end a drive that is being
 * logged. The screen only reads this and asks it to start or stop.
 *
 * The order matters at both ends. Start: pause the normal GPS link, open the recorder (so it is
 * collecting before the first byte arrives), only then start the Bluetooth link. Stop: close the
 * link, let the recorder drain and close the session row, and only then give the link back. A
 * failure anywhere on the way in undoes what was already done, so a failed start never leaves the
 * driver without their normal GPS.
 */
class MappingSessionController(
    private val link: MappingLink,
    private val recorder: MappingRecorder,
    private val arbiter: GpsLinkArbiter,
    private val foreground: ForegroundHold,
    private val precondition: () -> MappingStartError?,
    private val now: () -> Long = System::currentTimeMillis,
    private val rateHz: Int = 25,
    private val receiver: String? = "M10Q"
) {
    private val lock = Mutex()
    private val _state = MutableStateFlow<MappingState>(MappingState.Idle)
    val state: StateFlow<MappingState> = _state.asStateFlow()

    private val _startError = MutableStateFlow<MappingStartError?>(null)
    val startError: StateFlow<MappingStartError?> = _startError.asStateFlow()

    val progress: StateFlow<MappingProgress> get() = recorder.progress
    val health: StateFlow<MappingLinkHealth> get() = link.health
    val connected: StateFlow<Boolean> get() = link.connected
    val lastFailure: StateFlow<String?> get() = link.lastFailure
    val overflowed: StateFlow<Long> get() = link.overflowed

    /** Returns whether a session is now recording. */
    suspend fun start(name: String, role: String = "CENTER"): Boolean = lock.withLock {
        if (_state.value != MappingState.Idle) return false
        _startError.value = null
        precondition()?.let { _startError.value = it; return false }

        _state.value = MappingState.Starting
        arbiter.pause()
        var recording = false
        var held = false
        try {
            val id = recorder.start(name, receiver, rateHz, link.fixes, role) { link.health.value }
            recording = true
            foreground.acquire()
            held = true
            link.start()
            _state.value = MappingState.Recording(id, now())
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            undoStart(recording, held)
            throw e
        } catch (e: Exception) {
            undoStart(recording, held)
            _startError.value = MappingStartError.DATABASE
            false
        }
    }

    private suspend fun undoStart(recording: Boolean, held: Boolean) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            runCatching { link.stop() }
            if (recording) runCatching { recorder.stop() }
            if (held) runCatching { foreground.release() }
            arbiter.resume()
            _state.value = MappingState.Idle
        }
    }

    suspend fun stop() = lock.withLock {
        if (_state.value !is MappingState.Recording) return@withLock
        _state.value = MappingState.Stopping
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            link.stop()
            recorder.stop()
            foreground.release()
            arbiter.resume()
            _state.value = MappingState.Idle
        }
    }
}
