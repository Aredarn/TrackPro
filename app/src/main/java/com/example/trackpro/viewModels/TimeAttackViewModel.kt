package com.example.trackpro.viewModels

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.trackpro.TrackProApp
import com.example.trackpro.dataClasses.LapInfoData
import com.example.trackpro.dataClasses.LapTimeData
import com.example.trackpro.dataClasses.RawGPSData
import com.example.trackpro.dataClasses.SectorTimeData
import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.ai.coach.CoachCourse
import com.example.trackpro.ai.coach.CoachCue
import com.example.trackpro.ai.coach.CoachFix
import com.example.trackpro.ai.coach.CoachState
import com.example.trackpro.ai.coach.LiveCoach
import com.example.trackpro.dataClasses.LatLonOffset
import com.example.trackpro.managerClasses.timeAttackManagers.CircuitTimingManager
import com.example.trackpro.managerClasses.timeAttackManagers.CompletedLap
import com.example.trackpro.managerClasses.timeAttackManagers.DeltaReference
import com.example.trackpro.managerClasses.timeAttackManagers.ReferenceLap
import com.example.trackpro.managerClasses.timeAttackManagers.ReferenceLapBuilder
import com.example.trackpro.managerClasses.timeAttackManagers.SectorSplit
import com.example.trackpro.managerClasses.timeAttackManagers.SprintTimingManager
import com.example.trackpro.managerClasses.timeAttackManagers.TimingManager
import com.example.trackpro.managerClasses.timeAttackManagers.TimingMode
import com.example.trackpro.managerClasses.timeAttackManagers.TrackGeometry
import com.example.trackpro.managerClasses.timeAttackManagers.TrackGeometry.calculateFinishLine
import com.example.trackpro.managerClasses.RecordingService
import com.example.trackpro.managerClasses.utilities.LapStatus
import com.example.trackpro.managerClasses.utilities.toLapTimeMillisOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.onFailure
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.collections.emptyList

class TimeAttackViewModel(
    context: Context
) : ViewModel() {
    private val app = context.applicationContext as TrackProApp
    val database = app.database

    // Timing state
    private var timingManager: TimingManager? = null
    /**
     * The driver's best on this track before this session started, or null if they have never
     * timed a lap here. Read once at load, before this session has written a lap, so the
     * summary can tell a new personal best apart from a good day.
     */
    private val _priorTrackBestMs = MutableStateFlow<Long?>(null)
    val priorTrackBestMs = _priorTrackBestMs.asStateFlow()

    private val _timingMode = MutableStateFlow<TimingMode>(TimingMode.Circuit)
    val timingMode: StateFlow<TimingMode> = _timingMode.asStateFlow()

    // Position tracking
    private val _driverPosition = MutableStateFlow<LatLonOffset?>(null)
    private val _fullTrack = MutableStateFlow<List<TrackCoordinatesData>>(emptyList())
    private val _startLine = MutableStateFlow<List<TrackCoordinatesData>>(emptyList())
    private val _finishLine = MutableStateFlow<List<TrackCoordinatesData>>(emptyList())
    private val _sectorLines = MutableStateFlow<List<List<TrackCoordinatesData>>>(emptyList())

    // Session state
    private var _sessionId: Long = -1
    private var _lapId: Long = -1

    // The screen re-runs its init effect every time it enters composition - which
    // includes every device rotation, since this screen has separate portrait and
    // landscape layouts. The ViewModel outlives those recompositions, so it is the only
    // place that can tell "the screen was rebuilt" apart from "the driver started a new
    // session". These guards are what keep one run from becoming ten sessions.
    private val sessionMutex = Mutex()
    private var trackLoaded = false
    private var gpsJob: Job? = null
    private var previousGPSData: RawGPSData? = null
    private val lapDataChannel = Channel<LapInfoData>(Channel.UNLIMITED)
    private val sessionManager = app.sessionManager

    // Driving coach. Circuit only, and only once the track has a lap to follow - see
    // setCoachReferences. It is fed from the same fixes as the timer and never touches timing.
    private val coachReferences = mutableMapOf<TrackGeometry.CrossingDirection, ReferenceLap>()
    @Volatile private var coach: LiveCoach? = null
    private var lastCoachLine: List<LatLonOffset>? = null
    private val _coachState = MutableStateFlow(CoachState())
    val coachState: StateFlow<CoachState> = _coachState.asStateFlow()
    private val _coachCourse = MutableStateFlow<CoachCourse?>(null)
    val coachCourse: StateFlow<CoachCourse?> = _coachCourse.asStateFlow()
    private val _coachReady = MutableStateFlow(false)
    /** False until there is a timed lap on this track for the coach to follow. */
    val coachReady: StateFlow<Boolean> = _coachReady.asStateFlow()
    private val _coachCues = MutableSharedFlow<CoachCue>(extraBufferCapacity = 16)
    val coachCues: SharedFlow<CoachCue> = _coachCues.asSharedFlow()

    // Expose state to UI
    val driverPosition: StateFlow<LatLonOffset?> = _driverPosition.asStateFlow()
    val fullTrack: StateFlow<List<TrackCoordinatesData>> = _fullTrack.asStateFlow()
    val startLine: StateFlow<List<TrackCoordinatesData>> = _startLine.asStateFlow()
    val finishLine: StateFlow<List<TrackCoordinatesData>> = _finishLine.asStateFlow()
    val sectorLines: StateFlow<List<List<TrackCoordinatesData>>> = _sectorLines.asStateFlow()

    // Sector splits for the lap currently in progress (Circuit mode only; empty for Sprint
    // or tracks with no marked sector points).
    val currentLapSplits: StateFlow<List<SectorSplit>>
        get() = (timingManager as? CircuitTimingManager)?.currentLapSplits
            ?: MutableStateFlow<List<SectorSplit>>(emptyList()).asStateFlow()

    // Continuously-updating delta, tracked by distance into the lap rather than only once at
    // the finish line. Null until there is a reference lap to measure against, and in Sprint.
    val liveDelta: StateFlow<Double?>
        get() = (timingManager as? CircuitTimingManager)?.liveDelta
            ?: MutableStateFlow<Double?>(null).asStateFlow()

    // What the live delta is actually measured against right now - which can differ from what
    // was chosen: a track best only exists once one has been set in this direction.
    val activeReference: StateFlow<DeltaReference?>
        get() = (timingManager as? CircuitTimingManager)?.activeReference
            ?: MutableStateFlow<DeltaReference?>(null).asStateFlow()

    // What the driver chose to measure against. App-wide and remembered, so it can be flipped
    // from the HUD mid-session as well as from Settings.
    val preferredReference: StateFlow<DeltaReference> get() = app.deltaReference

    fun setDeltaReference(reference: DeltaReference) = app.setDeltaReference(reference)

    // Every lap (or sprint run) closed this session, oldest first, with its sector splits.
    // Held by the timing manager rather than read back from the database so the HUD lists
    // them at full precision and without waiting on the lap-completion write.
    val completedLaps: StateFlow<List<CompletedLap>>
        get() = timingManager?.completedLaps
            ?: MutableStateFlow<List<CompletedLap>>(emptyList()).asStateFlow()

    // Expose timing state
    val currentTime: StateFlow<String>
        get() = timingManager?.currentTime ?: MutableStateFlow("00:00.00").asStateFlow()
    val bestTime: StateFlow<String>
        get() = timingManager?.bestTime ?: MutableStateFlow("--:--.--").asStateFlow()
    val lastTime: StateFlow<String>
        get() = timingManager?.lastTime ?: MutableStateFlow("--:--.--").asStateFlow()
    val delta: StateFlow<Double> get() = timingManager?.delta ?: MutableStateFlow(0.0).asStateFlow()
    val eventCount: StateFlow<Int>
        get() = timingManager?.eventCount ?: MutableStateFlow(0).asStateFlow()
    val stintStart: StateFlow<Long>
        get() = timingManager?.stintStart ?: MutableStateFlow(
            SystemClock.elapsedRealtime()
        ).asStateFlow()

    init {
        startLapDataConsumer()
        // Follows the preference for the life of the screen, so a switch takes effect on the
        // next fix, mid-lap included. The timer also reads the current value when created.
        viewModelScope.launch {
            app.deltaReference.collect { reference ->
                (timingManager as? CircuitTimingManager)?.preferredReference = reference
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        gpsJob?.cancel()
        gpsJob = null
        RecordingService.release(app, RECORDING_HOLDER)
        timingManager?.reset()
        app.applicationScope.launch(Dispatchers.IO) {
            endSession()
        }
    }

    fun loadTrack(trackId: Long, mode: TimingMode) {
        // getCoordinatesOfTrack returns a Flow that never completes, so calling this
        // twice would leave two live collectors racing to set the same state.
        if (trackLoaded) return
        trackLoaded = true
        _timingMode.value = mode
        viewModelScope.launch(Dispatchers.IO) {
            _priorTrackBestMs.value = database.lapTimeDataDAO().getCountedLapTimesForTrack(trackId)
                .mapNotNull { it.toLapTimeMillisOrNull() }
                .minOrNull()
        }
        viewModelScope.launch {
            database.trackCoordinatesDao().getCoordinatesOfTrack(trackId)
                .collect { coords ->
                    _fullTrack.value = coords

                    // Only init timing manager ONCE
                    if (timingManager == null) {
                        when (mode) {
                            TimingMode.Circuit -> {
                                _finishLine.value = calculateFinishLine(coords)
                                _startLine.value = emptyList()
                                _sectorLines.value = TrackGeometry.calculateSectorLines(coords)
                                val manager = CircuitTimingManager(_finishLine.value, _sectorLines.value)
                                manager.preferredReference = app.deltaReference.value
                                timingManager = manager
                                // Off the main thread: this reads and rebuilds several laps'
                                // worth of stored points. The timer uses them when they land.
                                val finish = _finishLine.value
                                viewModelScope.launch(Dispatchers.IO) {
                                    val bests = loadTrackBests(trackId, finish)
                                    manager.setTrackBests(bests)
                                    setCoachReferences(bests)
                                }
                                viewModelScope.launch {
                                    manager.lapCompletedChannel.consumeAsFlow().collect { lap ->
                                        handleCompletedLap(lap)
                                    }
                                }
                                viewModelScope.launch {
                                    manager.sectorCompletedChannel.consumeAsFlow().collect { split ->
                                        handleCompletedSector(split)
                                    }
                                }
                            }
                            TimingMode.Sprint -> {
                                val (start, finish) = TrackGeometry.calculateSprintLines(coords)
                                val (extraStarts, extraFinishes) = TrackGeometry.calculateSprintBackupGates(coords)
                                // The map shows the gates that sit on the road. The recorded
                                // end points are wherever the driver stood while building the
                                // track, often beside it.
                                _startLine.value = extraStarts.firstOrNull() ?: start
                                _finishLine.value = extraFinishes.firstOrNull() ?: finish
                                val manager = SprintTimingManager(
                                    start, finish,
                                    extraStartLines = extraStarts,
                                    extraFinishLines = extraFinishes
                                )
                                timingManager = manager
                                viewModelScope.launch {
                                    manager.sprintCompletedChannel.consumeAsFlow().collect { run ->
                                        handleCompletedSprint(run)
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }

    internal fun handleGpsUpdate(current: RawGPSData) {
        Log.d("TimeAttackViewModel", "handleGpsUpdate START - lat=${current.latitude}, lon=${current.longitude}")

        val sprint = timingManager as? SprintTimingManager
        val wasRunning = sprint?.isRunning ?: true
        timingManager?.handleGpsUpdate(previousGPSData, current)
        val isRunning = sprint?.isRunning ?: true

        Log.d("TimeAttackViewModel", "Setting driver position to lat=${current.latitude}, lon=${current.longitude}")
        _driverPosition.value = LatLonOffset(lat = current.latitude, lon = current.longitude)
        Log.d("TimeAttackViewModel", "Driver position set. Current value: ${_driverPosition.value}")

        coach?.let { publishCoach(it, current) }

        previousGPSData = current
        // A circuit lap is continuous, so every fix belongs to it. A sprint run is only the
        // stretch between its start and finish: the approach before and the roll-out after
        // are not part of it. The fix that starts the run and the one that finishes it are.
        if (wasRunning || isRunning) processLapData(current)

        Log.d("TimeAttackViewModel", "handleGpsUpdate END")
    }

    private fun publishCoach(c: LiveCoach, fix: RawGPSData) {
        val cues = c.onFix(CoachFix(fix.latitude, fix.longitude, (fix.speed ?: 0f).toDouble(), fix.timestamp))
        _coachState.value = c.state
        if (c.line !== lastCoachLine) {
            lastCoachLine = c.line
            _coachCourse.value = if (c.line.isEmpty()) null
            else CoachCourse(c.line, c.lineDistances, c.lineSpeedKmh, c.zones)
        }
        cues.forEach { _coachCues.tryEmit(it) }
    }

    /** Adds laps to follow, keeping the faster one where a direction already has one. */
    private fun setCoachReferences(laps: Map<TrackGeometry.CrossingDirection, ReferenceLap>) {
        synchronized(coachReferences) {
            var changed = false
            for ((direction, lap) in laps) {
                val have = coachReferences[direction]
                if (have == null || lap.lapMs < have.lapMs) {
                    coachReferences[direction] = lap
                    changed = true
                }
            }
            if (!changed) return
            val usable = coachReferences.values.toList()
            _coachReady.value = usable.any { it.path.isNotEmpty() }
            coach = LiveCoach(usable)
        }
    }

    /**
     * A lap just driven may be the best there is to follow. Read back from storage like any
     * earlier lap, after a moment for its last points to be written.
     */
    private suspend fun refreshCoachFrom(lapId: Long, lap: CompletedLap) {
        if (lap.signalGap || lap.timeMs <= 0) return
        delay(COACH_SETTLE_MS)
        val points = database.lapInfoDataDAO().getLapData(lapId)
        val built = ReferenceLapBuilder.build(points, lap.timeMs, _finishLine.value) ?: return
        setCoachReferences(mapOf(built.direction to built.lap))
    }

    private fun processLapData(current: RawGPSData) {
        if (_sessionId == -1L || _lapId == -1L) return

        val lapInfoData = LapInfoData(
            lapid = _lapId,
            lat = current.latitude,
            lon = current.longitude,
            spd = current.speed,
            alt = current.altitude,
            latgforce = null,
            longforce = null,
            // Lets this lap be replayed exactly as a delta reference in a later session.
            timestamp = current.timestamp
        )

        lapDataChannel.trySend(lapInfoData).onFailure {
            Log.e("LapInsert", "Failed to queue lap data: ${it?.message}")
        }
    }

    private fun startLapDataConsumer() {
        viewModelScope.launch(Dispatchers.IO) {
            for (lapData in lapDataChannel) {
                try {
                    database.lapInfoDataDAO().insert(lapData)
                } catch (e: Exception) {
                    Log.e("LapInsert", "Failed to insert lap data", e)
                }
            }
        }
    }

    private fun handleCompletedLap(lap: CompletedLap) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_sessionId == -1L || _lapId == -1L) {
                Log.w("TimeAttack", "Cannot complete lap: session or lap ID invalid")
                return@launch
            }

            val lapTimeStr = formatLapTime(lap.timeMs)

            try {
                // 1. Mark the current lap as COMPLETED, with whether GPS dropped out during it
                database.lapTimeDataDAO().completeLap(_lapId, lapTimeStr, lap.signalGap)
                Log.d("TimeAttack", "Lap $_lapId COMPLETED with time $lapTimeStr" +
                        if (lap.signalGap) " (GPS gap during lap)" else "")
                // A joined event's board takes the lap now, not when the session ends.
                app.online.onLapCompleted(_sessionId, app.applicationScope)

                // 2. For circuits, immediately start the next lap
                if (_timingMode.value is TimingMode.Circuit) {
                    val finishedLapId = _lapId
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching { refreshCoachFrom(finishedLapId, lap) }
                            .onFailure { Log.w("TimeAttack", "Coach could not use lap $finishedLapId: ${it.message}") }
                    }
                    val nextLapNumber = eventCount.value + 1
                    startNewLap(nextLapNumber)
                    Log.d("TimeAttack", "Started next lap: $nextLapNumber")
                }
            } catch (e: Exception) {
                Log.e("TimeAttack", "Error completing lap: ${e.message}", e)
            }
        }
    }

    private fun handleCompletedSector(split: SectorSplit) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_lapId == -1L) {
                Log.w("TimeAttack", "Cannot record sector split: no active lap")
                return@launch
            }
            try {
                database.sectorTimeDataDAO().insert(
                    SectorTimeData(
                        lapid = _lapId,
                        sectorIndex = split.sectorIndex,
                        splitTimeMs = split.splitMs
                    )
                )
            } catch (e: Exception) {
                Log.e("TimeAttack", "Error recording sector split: ${e.message}", e)
            }
        }
    }

    private fun handleCompletedSprint(run: CompletedLap) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_sessionId == -1L || _lapId == -1L) {
                Log.w("TimeAttack", "Cannot complete sprint: session or lap ID invalid")
                return@launch
            }

            val sprintTimeStr = formatLapTime(run.timeMs)

            try {
                // Mark the current sprint as COMPLETED, with whether GPS dropped out during it
                database.lapTimeDataDAO().completeLap(_lapId, sprintTimeStr, run.signalGap)
                Log.d("TimeAttack", "Sprint $_lapId COMPLETED with time $sprintTimeStr")
                app.online.onLapCompleted(_sessionId, app.applicationScope)

                // Ready the next run's lap now. Nothing is recorded into it until that run
                // starts, and one never started is deleted when the session ends. Without
                // this, a second run would overwrite the first run's lap and trace.
                startNewLap(eventCount.value + 1)
            } catch (e: Exception) {
                Log.e("TimeAttack", "Error completing sprint: ${e.message}", e)
            }
        }
    }

    private fun formatLapTime(millis: Long) = String.format(
        "%02d:%02d.%02d",
        millis / 60000,
        (millis % 60000) / 1000,
        (millis % 1000) / 10
    )

    /**
     * Creates the session for this screen, or does nothing if one is already running.
     *
     * SessionManager.startSession always INSERTs, so every call here produces another row
     * in the session list. The mutex closes the window where two rapid calls could both
     * see _sessionId == -1 and each insert one.
     */
    suspend fun ensureSession(trackId: Long, vehicleId: Long) {
        sessionMutex.withLock {
            if (_sessionId != -1L) {
                Log.d("TimeAttack", "Session $_sessionId already active - not creating another")
            } else {
                withContext(Dispatchers.IO) {
                    val track = database.trackMainDao().getTrack(trackId).firstOrNull() ?: return@withContext
                    val todayFormatted = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))
                    val eventType = "${track.trackName} - $todayFormatted"

                    _sessionId = sessionManager.startSession(
                        eventType = eventType,
                        vehicleId = vehicleId,
                        trackId = trackId
                    )

                    Log.d("TimeAttack", "Session created: $_sessionId")

                    // Start the first lap
                    startNewLap(lapNumber = 1)

                    // Held until onCleared, which is when this session ends.
                    RecordingService.acquire(app, RECORDING_HOLDER)

                    // Capture conditions in the background. The track's own coordinates are a
                    // better location source here than the live GPS fix: they're definitionally
                    // where the session happens and are available immediately, rather than
                    // waiting for a fix to arrive. Queried directly rather than read off
                    // _fullTrack, which loadTrack() may not have populated yet.
                    val createdSessionId = _sessionId
                    val anchor = database.trackCoordinatesDao()
                        .getCoordinatesOfTrack(trackId)
                        .firstOrNull()
                        ?.firstOrNull()
                    if (anchor != null) {
                        app.applicationScope.launch(Dispatchers.IO) {
                            sessionManager.captureWeather(
                                sessionId = createdSessionId,
                                latitude = anchor.latitude,
                                longitude = anchor.longitude
                            )
                        }
                    }
                }
            }
        }
        // Idempotent, and deliberately outside the branch above: it has to run even when
        // the session already existed, so a rebuilt screen re-attaches to GPS.
        startGpsCollection()
    }

    /**
     * Consumes GPS straight from the source flow.
     *
     * This deliberately does not go through the UI. collectAsState conflates - it keeps
     * only the newest value - so routing fixes through Compose state dropped any sample
     * that arrived faster than the next recomposition. Line-crossing detection compares
     * *consecutive* fixes, so a dropped sample is a missed lap, and a dropped run of them
     * is a lap trace with a hole in it.
     */
    private fun startGpsCollection() {
        if (gpsJob != null) return
        gpsJob = viewModelScope.launch {
            app.gpsManager.activeGpsFlow.collect { fix ->
                fix?.let { handleGpsUpdate(it) }
            }
        }
    }

    private suspend fun startNewLap(lapNumber: Int) {
        val lapTimeData = LapTimeData(
            sessionid = _sessionId,
            lapnumber = lapNumber,
            laptime = LapStatus.IN_PROGRESS
        )

        withContext(Dispatchers.IO) {
            _lapId = database.lapTimeDataDAO().insert(lapTimeData)
            Log.d("TimeAttack", "Started Lap $lapNumber with ID $_lapId (status: ${LapStatus.IN_PROGRESS})")
        }
    }

    /**
     * The fastest clean lap from earlier sessions on this track in each direction it has been
     * driven, rebuilt as delta references. Laps whose stored points cannot be turned into a
     * trustworthy reference - no clear finish crossing, or missing their start - are skipped
     * in favour of the next fastest.
     */
    private suspend fun loadTrackBests(
        trackId: Long,
        finishLine: List<TrackCoordinatesData>
    ): Map<TrackGeometry.CrossingDirection, ReferenceLap> {
        val bests = mutableMapOf<TrackGeometry.CrossingDirection, ReferenceLap>()
        try {
            val candidates = database.lapTimeDataDAO()
                .getFastestCleanLapsForTrack(trackId, TRACK_BEST_CANDIDATES)
            for (lap in candidates) {
                val lapMs = lap.laptime.toLapTimeMillisOrNull() ?: continue
                val points = database.lapInfoDataDAO().getLapData(lap.id)
                val built = ReferenceLapBuilder.build(points, lapMs, finishLine) ?: continue
                // Candidates arrive fastest first, so the first per direction is the best.
                if (built.direction !in bests) bests[built.direction] = built.lap
                if (bests.size == TrackGeometry.CrossingDirection.values().size) break
            }
            Log.d("TimeAttack", "Track bests loaded: ${bests.mapValues { it.value.lapMs }}")
        } catch (e: Exception) {
            Log.e("TimeAttack", "Could not load track bests: ${e.message}", e)
        }
        return bests
    }

    private companion object {
        /** This screen's claim on RecordingService; see RecordingService.acquire. */
        const val RECORDING_HOLDER = "timeAttack"

        /**
         * How many of the fastest laps to consider when looking for the best in each
         * direction. Enough to reach past a few laps that cannot be rebuilt, and past a
         * long run of fast laps all driven one way.
         */
        const val TRACK_BEST_CANDIDATES = 20

        /** How long a finished lap is given for its last stored points to land. */
        const val COACH_SETTLE_MS = 1_500L
    }

    /**
     * Marks the current session discarded, then ends it.
     *
     * Runs on the application scope, not the screen's: the driver taps this and leaves in
     * the same breath, and a write cancelled by navigation is exactly the bug that lost
     * drag runs. Captures the id first because [endSession] clears it.
     */
    fun voidAndEnd() {
        val id = _sessionId
        app.applicationScope.launch(Dispatchers.IO) {
            if (id != -1L) {
                runCatching { database.sessionDataDao().setVoided(id, true) }
                    .onFailure { Log.e("TimeAttack", "Could not void session $id", it) }
            }
            endSession()
        }
    }

    /** Ends and keeps. Same scope reasoning as [voidAndEnd]. */
    fun keepAndEnd() {
        app.applicationScope.launch(Dispatchers.IO) { endSession() }
    }

    suspend fun endSession() {
        if (_sessionId == -1L) {
            Log.d("TimeAttack", "No active session to end")
            return
        }

        withContext(Dispatchers.IO) {
            try {

                val allLapsInSession = database.lapTimeDataDAO()
                    .getLapsForSession(_sessionId)

                val inProgressLaps = allLapsInSession.filter { it.laptime == LapStatus.IN_PROGRESS }

                inProgressLaps.forEach { lap ->
                    database.lapTimeDataDAO().delete(lap)
                }

                // SessionManager.endSession now takes the session to close, so this no
                // longer has to stamp endTime itself to avoid its old shared "current
                // session" field. The read-modify-write this replaces could also drop a
                // weather lookup that landed between its read and its write.
                sessionManager.endSession(_sessionId)

                Log.d("TimeAttack", "Session $_sessionId ended. Deleted ${inProgressLaps.size} incomplete laps.")

                _sessionId = -1L
                _lapId = -1L

            } catch (e: Exception) {
                Log.e("TimeAttack", "Error ending session: ${e.message}", e)
            }
        }
    }
}