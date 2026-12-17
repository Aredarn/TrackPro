package com.example.trackpro.managerClasses

import android.content.Context
import android.util.Log
import com.example.trackpro.R
import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.dataClasses.TrackJson
import com.example.trackpro.dataClasses.TrackMainData
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Seeds the bundled premade tracks (res/raw/tracks.json) into the DB. Unlike Room's
 * onCreate callback (which only ever fires for a brand-new database file), this runs on
 * every app start and is matched by track name, so existing installs pick up newly-added
 * premade tracks on the next launch instead of only getting them on a fresh install, and
 * re-running it is always safe - already-seeded tracks are simply skipped.
 */
object TrackSeeder {
    private const val TAG = "TrackSeeder"

    /** What one launch does: tracks to add, and tracks already there by name but with no points. */
    data class Plan(val insert: List<TrackJson>, val fill: List<Pair<Long, TrackJson>>) {
        val isEmpty get() = insert.isEmpty() && fill.isEmpty()
    }

    /**
     * A track already in the database by name keeps the points it has: laps were timed against
     * them, and its TrackBoard id is derived from them. The one exception is a track with no
     * points at all, which nothing could have timed: Euro-ring shipped empty, and the release
     * that brings its line has to reach the installs that seeded it without one.
     */
    fun plan(bundled: List<TrackJson>, existingNames: Set<String>, emptyTrackIds: Map<String, Long>): Plan {
        val insert = bundled.filter { it.trackName !in existingNames }
        val fill = bundled.mapNotNull { track ->
            val id = emptyTrackIds[track.trackName] ?: return@mapNotNull null
            if (track.coordinates.isNullOrEmpty()) null else id to track
        }
        return Plan(insert, fill)
    }

    /** Rebuilt the same way everywhere: start flag on the first point only. */
    fun points(trackId: Long, track: TrackJson): List<TrackCoordinatesData> =
        track.coordinates.orEmpty().mapIndexed { index, coord ->
            TrackCoordinatesData(
                trackId = trackId,
                latitude = coord.lat,
                longitude = coord.lon,
                altitude = null,
                isStartPoint = index == 0
            )
        }

    suspend fun syncPremadeTracks(context: Context, database: ESPDatabase) {
        try {
            val jsonString = context.resources.openRawResource(R.raw.tracks)
                .bufferedReader().use { it.readText() }
            val tracks: List<TrackJson> = Gson().fromJson(
                jsonString,
                object : TypeToken<List<TrackJson>>() {}.type
            )

            val existingNames = database.trackMainDao().getAllTrackNames().toSet()
            val empty = database.trackMainDao().getTracksWithoutPoints()
                .associate { it.trackName to it.trackId }
            val plan = plan(tracks, existingNames, empty)

            if (plan.isEmpty) {
                Log.d(TAG, "All ${tracks.size} premade tracks already present, nothing to seed")
                return
            }

            for (track in plan.insert) {
                val trackId = database.trackMainDao().insertTrackMainDataDAO(
                    TrackMainData(
                        trackName = track.trackName,
                        totalLength = track.totalLength,
                        country = track.country,
                        type = track.type
                    )
                )
                val coords = points(trackId, track)
                if (coords.isNotEmpty()) database.trackCoordinatesDao().insertTrack(coords)
                Log.d(TAG, "Seeded ${coords.size} points for ${track.trackName}")
            }

            for ((trackId, track) in plan.fill) {
                database.trackCoordinatesDao().insertTrack(points(trackId, track))
                track.totalLength?.let { database.trackMainDao().updateTotalLength(trackId, it) }
                Log.d(TAG, "Filled in ${track.coordinates.orEmpty().size} points for ${track.trackName}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing premade tracks", e)
        }
    }
}
