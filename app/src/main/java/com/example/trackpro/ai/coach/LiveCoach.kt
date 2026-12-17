package com.example.trackpro.ai.coach

import com.example.trackpro.dataClasses.LatLonOffset
import com.example.trackpro.managerClasses.timeAttackManagers.ReferenceLap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max

/** One GPS fix as the coach needs it: where, how fast, and when. Speed is km/h. */
data class CoachFix(val lat: Double, val lon: Double, val kmh: Double, val timeMs: Long)

enum class Side { LEFT, RIGHT }

/** Something worth telling the driver. */
sealed class CoachCue {
    /** A braking zone is coming; [meters] is how far its start is, rounded to ten. */
    data class BrakeSoon(val zone: Int, val meters: Int) : CoachCue()

    data class BrakeNow(val zone: Int) : CoachCue()

    /**
     * How the driver took a corner, against the reference. [brakeDeltaM] is positive when they
     * braked later than the reference did, negative when earlier; [apexDeltaKmh] is positive
     * when they were faster at the slowest point.
     */
    data class Corner(val zone: Int, val brakeDeltaM: Double, val apexDeltaKmh: Double) : CoachCue()

    /** The driver has been [meters] to one side of the reference line for a while. */
    data class OffLine(val side: Side, val meters: Int) : CoachCue()
}

/** What the coach knows right now, for a map to draw. */
data class CoachState(
    val locked: Boolean = false,
    val progressM: Double = 0.0,
    /** Positive to the left of the reference line, in metres. */
    val lateralM: Double = 0.0,
    val nextZone: Int? = null,
    val metersToNextBrake: Double? = null,
    val referenceKmh: Double? = null,
    val lap: Int = 0,
)

/** The line being followed, for a map: its shape, speed at each point and braking zones. */
class CoachCourse(
    val line: List<LatLonOffset>,
    val distances: DoubleArray,
    val speedKmh: DoubleArray,
    val zones: List<BrakeZone>,
)

/**
 * Follows a driver around the lap they are trying to beat and says when to brake and where
 * they are off the line.
 *
 * Everything is measured against reference laps from earlier laps of the same track - the
 * driver's own, so what it asks for is what this car and driver have already done. The
 * coach picks whichever reference matches the direction being driven, locks on once the car
 * is on it, and from then on works out where along the lap the car is and how far to one side
 * of the line.
 *
 * A fix every second or so is too slow to say anything about the line, which GPS cannot
 * resolve to a couple of metres at that rate anyway; braking calls still work, with more
 * notice. [lineAdvice] turns on only when fixes arrive quickly enough.
 *
 * Not thread-safe: feed it from one place. Pure, so tests drive it with synthetic fixes.
 */
class LiveCoach(references: List<ReferenceLap>) {

    private class Course(val reference: ReferenceLap) {
        val zones: List<BrakeZone> = BrakeZones.find(reference)
        val profile = SpeedProfile.of(reference.trace)
        val length: Double = reference.trace.last().first
        val x = DoubleArray(reference.path.size)
        val y = DoubleArray(reference.path.size)
        val d = DoubleArray(reference.path.size) { reference.trace[it].first }
    }

    private val originLat: Double
    private val originLon: Double
    private val metersPerDegreeLon: Double
    private val courses: List<Course>

    init {
        val usable = references.filter { it.path.size == it.trace.size && it.path.size >= 3 }
        val anchor = usable.firstOrNull()?.path?.first()
        originLat = anchor?.lat ?: 0.0
        originLon = anchor?.lon ?: 0.0
        metersPerDegreeLon = METERS_PER_DEGREE * cos(Math.toRadians(originLat))
        courses = usable.map { ref ->
            Course(ref).also { c ->
                ref.path.forEachIndexed { i, p ->
                    c.x[i] = east(p.lon)
                    c.y[i] = north(p.lat)
                }
            }
        }
    }

    private fun east(lon: Double) = (lon - originLon) * metersPerDegreeLon
    private fun north(lat: Double) = (lat - originLat) * METERS_PER_DEGREE

    /** False when there was nothing to follow. */
    val hasReference: Boolean get() = courses.isNotEmpty()

    /** Zones of the lap being followed, for a map; empty until locked. */
    val zones: List<BrakeZone> get() = course?.zones ?: emptyList()

    /** The line being followed, for a map; empty until locked. */
    val line: List<LatLonOffset> get() = course?.reference?.path ?: emptyList()

    /** The speed along the followed line, for colouring it. */
    val lineSpeedKmh: DoubleArray get() = course?.profile?.kmh ?: DoubleArray(0)

    /** Where each point of [line] is along the lap. */
    val lineDistances: DoubleArray get() = course?.d ?: DoubleArray(0)

    /** True once fixes have been arriving fast enough to judge the line from. */
    var lineAdvice: Boolean = false
        private set

    var state: CoachState = CoachState()
        private set

    // ---- following ----

    private var course: Course? = null
    private var segment = 0
    private var progress = 0.0
    private var lapCount = 0
    private var offCourseFixes = 0

    private var previous: CoachFix? = null
    private var intervalMs = 1000.0

    // Per-lap memory. A cue belongs to the lap the zone is driven on, which for a zone just
    // over the finish line is the next one.
    private val fired = HashSet<Triple<Int, Int, Int>>()
    private val lap = ArrayList<Pair<Double, Double>>()
    private var offLineSince: Long? = null
    private var lastOffLineCueMs: Long? = null

    /** Feeds the next fix. Returns the cues it triggered, usually none. */
    fun onFix(fix: CoachFix): List<CoachCue> {
        val prev = previous
        previous = fix
        if (prev != null) {
            val dt = (fix.timeMs - prev.timeMs).toDouble()
            if (dt > 0) intervalMs = intervalMs * 0.8 + dt * 0.2
        }
        lineAdvice = intervalMs <= LINE_ADVICE_MAX_INTERVAL_MS

        val x = east(fix.lon)
        val y = north(fix.lat)
        val followed = course ?: lock(x, y, prev, fix).also { course = it }
        if (followed == null) {
            state = CoachState()
            return emptyList()
        }

        val hit = nearest(followed, x, y, windowOnly = true)
        if (hit == null || abs(hit.lateral) > LOST_METERS) {
            if (++offCourseFixes >= LOST_AFTER_FIXES) release()
            return emptyList()
        }
        offCourseFixes = 0

        val wrapped = hit.progress < progress - followed.length / 2
        if (wrapped) {
            lapCount++
            lap.clear()
            fired.removeAll { it.first < lapCount }
        }
        segment = hit.segment
        progress = hit.progress
        lap += progress to fix.kmh

        val cues = ArrayList<CoachCue>()
        cues += brakeCues(followed, fix)
        cues += cornerCues(followed)
        cues += lineCue(hit, fix)

        val ahead = nextZone(followed)
        state = CoachState(
            locked = true,
            progressM = progress,
            lateralM = hit.lateral,
            nextZone = ahead?.first,
            metersToNextBrake = ahead?.second,
            referenceKmh = referenceSpeedAt(followed, progress),
            lap = lapCount,
        )
        return cues
    }

    /** Forgets the lap; call when the driver stops or the session changes. */
    fun reset() {
        release()
        previous = null
        lapCount = 0
        fired.clear()
    }

    private fun release() {
        course = null
        segment = 0
        progress = 0.0
        offCourseFixes = 0
        lap.clear()
        offLineSince = null
        state = CoachState()
    }

    // ---- cues ----

    private fun brakeCues(c: Course, fix: CoachFix): List<CoachCue> {
        val (index, meters) = nextZone(c) ?: return emptyList()
        val speed = max(fix.kmh / 3.6, 1.0)
        val timeToBrake = meters / speed
        // The call has to be said, heard and acted on before the line, so it leads by a second
        // plus however long the next fix is away.
        val nowLead = 1.0 + intervalMs / 1000.0
        val soonLead = SOON_SECONDS + intervalMs / 1000.0
        val owner = lapCount + if (c.zones[index].startM < progress - AHEAD_SLACK_M) 1 else 0
        val out = ArrayList<CoachCue>()
        if (timeToBrake <= soonLead && timeToBrake > nowLead && fired.add(Triple(owner, index, SOON))) {
            out += CoachCue.BrakeSoon(index, ((meters / 10).toInt() * 10).coerceAtLeast(10))
        }
        if (timeToBrake <= nowLead && fired.add(Triple(owner, index, NOW))) {
            // Having said "now", nothing earlier is worth saying.
            fired.add(Triple(owner, index, SOON))
            out += CoachCue.BrakeNow(index)
        }
        return out
    }

    /** After a corner's slowest point, how it compared. */
    private fun cornerCues(c: Course): List<CoachCue> {
        val out = ArrayList<CoachCue>()
        c.zones.forEachIndexed { i, zone ->
            val key = Triple(lapCount, i, DONE)
            if (progress < zone.apexM + EXIT_METERS || key in fired) return@forEachIndexed
            // Only the stretch around this corner, and only if the lap actually drove it.
            val from = zone.startM - APPROACH_METERS
            val window = lap.filter { it.first in from..(zone.apexM + EXIT_METERS) }
            if (window.size < 3 || window.first().first > zone.startM - MIN_APPROACH_M) return@forEachIndexed
            fired += key
            val read = BrakeZones.read(window.map { it.first }, window.map { it.second }) ?: return@forEachIndexed
            val brakeDelta = read.first - zone.startM
            val apexDelta = read.second - zone.apexKmh
            if (abs(brakeDelta) >= MIN_BRAKE_DELTA_M || abs(apexDelta) >= MIN_APEX_DELTA_KMH) {
                out += CoachCue.Corner(i, brakeDelta, apexDelta)
            }
        }
        return out
    }

    private fun lineCue(hit: Hit, fix: CoachFix): List<CoachCue> {
        if (!lineAdvice || abs(hit.lateral) < OFF_LINE_METERS) {
            offLineSince = null
            return emptyList()
        }
        val since = offLineSince ?: fix.timeMs.also { offLineSince = it }
        if (fix.timeMs - since < OFF_LINE_HOLD_MS || lastOffLineCueMs?.let { fix.timeMs - it < OFF_LINE_REPEAT_MS } == true) {
            return emptyList()
        }
        lastOffLineCueMs = fix.timeMs
        return listOf(
            CoachCue.OffLine(if (hit.lateral > 0) Side.LEFT else Side.RIGHT, abs(hit.lateral).toInt())
        )
    }

    /** The next braking zone ahead on this lap or, past the last one, over the finish line. */
    private fun nextZone(c: Course): Pair<Int, Double>? {
        var best: Pair<Int, Double>? = null
        c.zones.forEachIndexed { i, zone ->
            var ahead = zone.startM - progress
            if (ahead < -AHEAD_SLACK_M) ahead += c.length
            if (best == null || ahead < best!!.second) best = i to ahead
        }
        return best
    }

    private fun referenceSpeedAt(c: Course, meters: Double): Double? {
        val p = c.profile
        if (p.size == 0) return null
        val i = c.d.indexOfLast { it <= meters }.coerceAtLeast(0)
        return p.kmh[i]
    }

    // ---- locating the car on the line ----

    private class Hit(val segment: Int, val progress: Double, val lateral: Double)

    /** Picks the reference that matches where, and which way, the car is going. */
    private fun lock(x: Double, y: Double, prev: CoachFix?, fix: CoachFix): Course? {
        if (prev == null) return null
        val px = east(prev.lon)
        val py = north(prev.lat)
        if (hypot(x - px, y - py) < MIN_HEADING_METERS) return null
        val heading = atan2(y - py, x - px)

        var best: Pair<Course, Double>? = null
        for (c in courses) {
            val hit = nearest(c, x, y, windowOnly = false) ?: continue
            if (abs(hit.lateral) > LOCK_METERS) continue
            val s = hit.segment
            val along = atan2(c.y[s + 1] - c.y[s], c.x[s + 1] - c.x[s])
            val turn = abs(Math.atan2(kotlin.math.sin(heading - along), cos(heading - along)))
            if (turn > Math.PI / 2) continue
            if (best == null || abs(hit.lateral) < best.second) best = c to abs(hit.lateral)
        }
        val chosen = best?.first ?: return null
        val hit = nearest(chosen, x, y, windowOnly = false) ?: return null
        segment = hit.segment
        progress = hit.progress
        return chosen
    }

    /**
     * The point on the line nearest the car: anywhere on it, or only a little ahead of where
     * it was last, which keeps a track that crosses itself from confusing the two crossings.
     */
    private fun nearest(c: Course, x: Double, y: Double, windowOnly: Boolean): Hit? {
        val last = c.x.size - 2
        val candidates: List<Int> = if (!windowOnly) {
            (0..last).toList()
        } else {
            val reach = (max(previous?.kmh ?: 0.0, 60.0) / 3.6 * WINDOW_SECONDS + WINDOW_MIN_M)
            val ahead = c.d.indexOfLast { it <= progress + reach }.coerceIn(0, last)
            val behind = c.d.indexOfFirst { it >= progress - WINDOW_BEHIND_M }.coerceIn(0, last)
            val wrapped = if (c.d.last() - progress < reach) {
                (0..c.d.indexOfLast { it <= progress + reach - c.length }.coerceIn(0, last)).toList()
            } else emptyList()
            (behind..max(ahead, behind)).toList() + wrapped
        }
        var best: Hit? = null
        for (i in candidates) {
            val ax = c.x[i]; val ay = c.y[i]
            val bx = c.x[i + 1] - ax; val by = c.y[i + 1] - ay
            val len2 = bx * bx + by * by
            if (len2 < 1e-9) continue
            val t = (((x - ax) * bx + (y - ay) * by) / len2).coerceIn(0.0, 1.0)
            val dx = x - (ax + t * bx); val dy = y - (ay + t * by)
            val dist = hypot(dx, dy)
            if (best != null && dist >= abs(best.lateral)) continue
            val side = if (bx * (y - ay) - by * (x - ax) >= 0) 1.0 else -1.0
            best = Hit(i, c.d[i] + t * (c.d[i + 1] - c.d[i]), side * dist)
        }
        return best
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_320.0

        // Brake calls
        const val SOON_SECONDS = 4.0
        const val AHEAD_SLACK_M = 5.0
        const val SOON = 0
        const val NOW = 1
        const val DONE = 2

        // Corner feedback
        const val APPROACH_METERS = 150.0
        const val EXIT_METERS = 40.0
        const val MIN_APPROACH_M = 40.0
        const val MIN_BRAKE_DELTA_M = 10.0
        const val MIN_APEX_DELTA_KMH = 5.0

        // The line
        const val LINE_ADVICE_MAX_INTERVAL_MS = 400.0
        const val OFF_LINE_METERS = 3.5
        const val OFF_LINE_HOLD_MS = 1_000L
        const val OFF_LINE_REPEAT_MS = 8_000L

        // Finding and keeping the car on the line
        const val LOCK_METERS = 25.0
        const val LOST_METERS = 40.0
        const val LOST_AFTER_FIXES = 3
        const val MIN_HEADING_METERS = 3.0
        const val WINDOW_SECONDS = 3.0
        const val WINDOW_MIN_M = 60.0
        const val WINDOW_BEHIND_M = 30.0
    }
}
