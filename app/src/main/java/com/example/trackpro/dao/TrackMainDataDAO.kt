package com.example.trackpro.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.trackpro.dataClasses.TrackMainData
import kotlinx.coroutines.flow.Flow


@Dao
interface TrackMainDataDAO {
    @Insert
    suspend fun insertTrackMainDataDAO(trackMainData: TrackMainData): Long

    @Query("SELECT * FROM track_main_data ORDER BY trackName ASC")
    fun getAllTrack(): Flow<List<TrackMainData>>

    // One-shot (non-Flow) name lookup used to dedup premade-track seeding on startup.
    @Query("SELECT trackName FROM track_main_data")
    suspend fun getAllTrackNames(): List<String>

    /** Tracks with no points at all, which the premade seeder may fill in. */
    @Query("SELECT * FROM track_main_data WHERE trackId NOT IN (SELECT DISTINCT trackId FROM track_coordinates_data)")
    suspend fun getTracksWithoutPoints(): List<TrackMainData>

    @Query("Select * from track_main_data where trackId =:trackId")
    fun getTrack(trackId: Long): Flow<TrackMainData>

    @Query("DELETE FROM track_main_data WHERE trackId = :trackId")
    suspend fun deleteTrack(trackId: Long)

    @Query("UPDATE track_main_data SET totalLength = :length WHERE trackId = :trackId")
    suspend fun updateTotalLength(trackId: Long, length: Double)
}