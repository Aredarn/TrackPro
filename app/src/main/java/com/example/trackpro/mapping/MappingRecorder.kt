package com.example.trackpro.mapping

import com.example.trackpro.dao.MappingDao
import com.example.trackpro.dataClasses.MappingFixData
import com.example.trackpro.dataClasses.MappingSessionData
import com.example.trackpro.dataClasses.toRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the recording screen shows while a mapping session runs. */
data class MappingProgress(
    /** Fixes safely in the database. */
    val stored: Long = 0,
    /** Of everything received: how many the quality gate would accept, and how many it would not. */
    val accepted: Long = 0,
    val rejected: Long = 0,
    val lastFix: MappingFix? = null,
    /** The last database write failed (e.g. storage full); the recorder keeps retrying. */
    val writeError: String? = null,
    /** Fixes lost because the database stayed unwritable for too long. Should stay 0. */
    val droppedByStorage: Long = 0
)

/**
 * Writes a stream of [MappingFix]es into the mapping tables in small batches.
 *
 * Every fix is stored, accepted or not: the quality gate only counts them for the live display.
 * Judging fixes at processing time means a tighter gate, or an RTK receiver, never needs a
 * re-recording.
 *
 * The collector starts before [start] returns, so the caller can start the Bluetooth link
 * straight afterwards without losing the first epochs. A failed write is kept and retried
 * (about once a second) rather than dropped; only past [maxPending] fixes - 17 minutes at 25 Hz -
 * does the oldest data give way, and that is counted.
 */
class MappingRecorder(
    private val dao: MappingDao,
    private val scope: CoroutineScope,
    private val gate: FixQualityGate = FixQualityGate(),
    private val now: () -> Long = System::currentTimeMillis,
    private val batchSize: Int = 50,
    private val maxPending: Int = 25_000
) {
    private val _progress = MutableStateFlow(MappingProgress())
    val progress: StateFlow<MappingProgress> = _progress.asStateFlow()

    private var sessionId = -1L
    private var job: Job? = null
    private var health: () -> MappingLinkHealth = { MappingLinkHealth() }
    private val pending = ArrayList<MappingFixData>()
    private var retryNotBefore = 0L

    /** Creates the session row and begins collecting [fixes]. Returns the session id. */
    suspend fun start(
        name: String,
        receiver: String?,
        rateHz: Int,
        fixes: Flow<MappingFix>,
        /** A [com.example.trackpro.mapping.processing.PassRole] name. */
        role: String = "CENTER",
        health: () -> MappingLinkHealth
    ): Long {
        check(job == null) { "A mapping session is already being recorded" }
        this.health = health
        pending.clear()
        retryNotBefore = 0L
        _progress.value = MappingProgress()
        sessionId = dao.insertSession(
            MappingSessionData(
                startTime = now(), endTime = null, name = name, receiver = receiver,
                rateHz = rateHz, fixCount = 0, missingEpochs = 0, role = role
            )
        )
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            fixes.collect { onFix(it) }
        }
        return sessionId
    }

    /** Stops collecting, writes what is left and closes the session row. Safe to call twice. */
    suspend fun stop() {
        val running = job ?: return
        running.cancelAndJoin()
        job = null
        withContext(NonCancellable) {
            retryNotBefore = 0L
            flush()
            dao.finishSession(sessionId, now(), _progress.value.stored, health().missingEpochs)
        }
    }

    private suspend fun onFix(fix: MappingFix) {
        val ok = gate.judge(fix) == FixVerdict.OK
        pending.add(fix.toRow(sessionId))
        _progress.value = _progress.value.let {
            it.copy(
                accepted = it.accepted + if (ok) 1 else 0,
                rejected = it.rejected + if (ok) 0 else 1,
                lastFix = fix
            )
        }
        if (pending.size >= batchSize && now() >= retryNotBefore) flush()
    }

    private suspend fun flush() {
        if (pending.isEmpty()) return
        try {
            val batch = ArrayList(pending)
            dao.insertFixes(batch)
            pending.clear()
            val stored = _progress.value.stored + batch.size
            _progress.value = _progress.value.copy(stored = stored, writeError = null)
            // Keeps the session row honest if the app dies before stop(): the fixes are there,
            // and the row says how many.
            dao.updateProgress(sessionId, stored, health().missingEpochs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            retryNotBefore = now() + RETRY_MS
            var dropped = _progress.value.droppedByStorage
            if (pending.size > maxPending) {
                val excess = pending.size - maxPending
                pending.subList(0, excess).clear()
                dropped += excess
            }
            _progress.value = _progress.value.copy(
                writeError = e.message ?: (e::class.simpleName ?: "write failed"),
                droppedByStorage = dropped
            )
        }
    }

    private companion object {
        const val RETRY_MS = 1_000L
    }
}
