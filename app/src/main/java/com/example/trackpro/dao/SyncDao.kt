package com.example.trackpro.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.trackpro.dataClasses.DerivedData
import com.example.trackpro.dataClasses.DragPublication
import com.example.trackpro.dataClasses.LapInfoData
import com.example.trackpro.dataClasses.LapTimeData
import com.example.trackpro.dataClasses.RawGPSData
import com.example.trackpro.dataClasses.RemoteLink
import com.example.trackpro.dataClasses.SectorTimeData
import com.example.trackpro.dataClasses.SessionData
import com.example.trackpro.dataClasses.SmoothedGPSData
import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.dataClasses.TrackMainData
import com.example.trackpro.dataClasses.TrackPublication
import com.example.trackpro.dataClasses.VehicleInformationData
import kotlinx.coroutines.flow.Flow

/** One recorded fix's speed, km/h, for working out a lap's top speed. */
data class LapSpeedSample(val lapid: Long, val spd: Float?)

/**
 * Everything TrackBoard sync reads and writes, in one place.
 *
 * The reads are one-shot `suspend` variants of queries other DAOs expose as flows: sync runs
 * in a background worker and wants a snapshot, not a subscription.
 */
@Dao
interface SyncDao {

    // ── Links to server records ──

    @Query("SELECT * FROM remote_link WHERE kind = :kind AND localId = :localId")
    suspend fun getLink(kind: String, localId: Long): RemoteLink?

    @Query("SELECT * FROM remote_link WHERE kind = :kind")
    suspend fun getLinks(kind: String): List<RemoteLink>

    /** Live, so the garage shows a car's backup state change the moment sync finishes. */
    @Query("SELECT * FROM remote_link WHERE kind = :kind")
    fun observeLinks(kind: String): Flow<List<RemoteLink>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putLink(link: RemoteLink)

    @Query("DELETE FROM remote_link WHERE kind = :kind AND localId = :localId")
    suspend fun deleteLink(kind: String, localId: Long)

    // ── Track publication ──

    @Query("SELECT EXISTS(SELECT 1 FROM track_publication WHERE trackId = :trackId)")
    fun observeIsPublished(trackId: Long): Flow<Boolean>

    @Query("SELECT trackId FROM track_publication")
    suspend fun getPublishedTrackIds(): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun publish(publication: TrackPublication)

    @Query("DELETE FROM track_publication WHERE trackId = :trackId")
    suspend fun unpublish(trackId: Long)

    // ── Drag publication ──

    @Query("SELECT EXISTS(SELECT 1 FROM drag_publication WHERE sessionId = :sessionId)")
    fun observeIsDragPublished(sessionId: Long): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun publishDrag(publication: DragPublication)

    @Query("DELETE FROM drag_publication WHERE sessionId = :sessionId")
    suspend fun unpublishDrag(sessionId: Long)

    // ── Snapshots of local data ──

    /**
     * Finished timed sessions: those with a track (drag sessions carry none, or -1) and an end
     * time. A session still recording is left alone until it closes.
     */
    @Query(
        """
        SELECT * FROM session_data
        WHERE trackId IS NOT NULL AND trackId != -1 AND endTime IS NOT NULL
        """
    )
    suspend fun getFinishedTrackSessions(): List<SessionData>

    /** Finished drag sessions the driver chose to post. See [getFinishedTrackSessions] for "drag". */
    @Query(
        """
        SELECT s.* FROM session_data s
        INNER JOIN drag_publication p ON p.sessionId = s.id
        WHERE (s.trackId IS NULL OR s.trackId = -1) AND s.endTime IS NOT NULL
        """
    )
    suspend fun getPublishedDragSessions(): List<SessionData>

    @Query("SELECT * FROM raw_gps_data WHERE sessionid = :sessionId ORDER BY timestamp ASC")
    suspend fun getRawGps(sessionId: Long): List<RawGPSData>

    @Query("SELECT * FROM session_data WHERE id = :id")
    suspend fun getSession(id: Long): SessionData?

    /** Sessions still recording. Sync never withdraws one of these: a live event upload may be in flight. */
    @Query("SELECT id FROM session_data WHERE endTime IS NULL")
    suspend fun getRunningSessionIds(): List<Long>

    @Query("SELECT * FROM lap_time_data WHERE sessionid = :sessionId ORDER BY lapnumber ASC")
    suspend fun getLaps(sessionId: Long): List<LapTimeData>

    @Query("SELECT * FROM sector_time_data WHERE lapid IN (:lapIds) ORDER BY lapid, sectorIndex")
    suspend fun getSectors(lapIds: List<Long>): List<SectorTimeData>

    /** Each lap's fix speeds in recorded order, which is id order. */
    @Query("SELECT lapid, spd FROM lap_info_data WHERE lapid IN (:lapIds) ORDER BY lapid, id")
    suspend fun getLapSpeeds(lapIds: List<Long>): List<LapSpeedSample>

    @Query("SELECT * FROM track_main_data WHERE trackId = :trackId")
    suspend fun getTrack(trackId: Long): TrackMainData?

    /** Ordered exactly as the timing code reads them, since that order defines the gates. */
    @Query("SELECT * FROM track_coordinates_data WHERE trackId = :trackId ORDER BY id ASC")
    suspend fun getTrackPoints(trackId: Long): List<TrackCoordinatesData>

    @Query("SELECT * FROM vehicle_information_data WHERE vehicleId = :vehicleId")
    suspend fun getVehicle(vehicleId: Long): VehicleInformationData?

    // ── Garage sync writes ──

    @Query("SELECT * FROM vehicle_information_data ORDER BY vehicleId")
    suspend fun getVehicles(): List<VehicleInformationData>

    @Insert
    suspend fun insertVehicle(vehicle: VehicleInformationData): Long

    @Update
    suspend fun updateVehicle(vehicle: VehicleInformationData)

    // ── Restore writes ──
    // Plain inserts: the restore wraps each record's rows in one transaction itself, so a
    // session is never left on the phone without its laps.

    @Query("SELECT * FROM track_main_data ORDER BY trackId")
    suspend fun getTracks(): List<TrackMainData>

    @Insert
    suspend fun insertTrack(track: TrackMainData): Long

    /** In list order, which becomes row id order - the order the timing code reads. */
    @Insert
    suspend fun insertTrackPoints(points: List<TrackCoordinatesData>)

    @Insert
    suspend fun insertSession(session: SessionData): Long

    @Insert
    suspend fun insertLap(lap: LapTimeData): Long

    @Insert
    suspend fun insertSectors(sectors: List<SectorTimeData>)

    /** Whether any lap of the session has recorded GPS points. A restored session never does. */
    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM lap_info_data
        WHERE lapid IN (SELECT id FROM lap_time_data WHERE sessionid = :sessionId))
        """
    )
    suspend fun hasGpsTrace(sessionId: Long): Boolean

    @Query("UPDATE session_data SET vehicleId = :vehicleId WHERE id = :sessionId")
    suspend fun setSessionVehicle(sessionId: Long, vehicleId: Long)

    /** Laps and sectors go with it, by foreign-key cascade. */
    @Query("DELETE FROM session_data WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    // ── Full backup ──
    // Everything one session recorded, for its archive, and the matching inserts to bring an
    // archive back. Read in id order, which is recorded order, so an archive rebuilt from
    // restored rows comes out identical to the one it was restored from.

    /** Every session that has finished recording, whatever kind. */
    @Query("SELECT * FROM session_data WHERE endTime IS NOT NULL ORDER BY id")
    suspend fun getFinishedSessions(): List<SessionData>

    @Query("SELECT * FROM session_data WHERE startTime = :startTime")
    suspend fun getSessionsStartingAt(startTime: Long): List<SessionData>

    @Query("SELECT * FROM lap_info_data WHERE lapid IN (:lapIds) ORDER BY lapid, id")
    suspend fun getLapPoints(lapIds: List<Long>): List<LapInfoData>

    @Query("SELECT * FROM raw_gps_data WHERE sessionid = :sessionId ORDER BY id")
    suspend fun getRawGpsInOrder(sessionId: Long): List<RawGPSData>

    @Query("SELECT * FROM smoothed_gps_data WHERE sessionid = :sessionId ORDER BY id")
    suspend fun getSmoothedGps(sessionId: Long): List<SmoothedGPSData>

    @Query("SELECT * FROM derived_data WHERE sessionid = :sessionId ORDER BY id")
    suspend fun getDerived(sessionId: Int): List<DerivedData>

    @Query("SELECT EXISTS(SELECT 1 FROM drag_publication WHERE sessionId = :sessionId)")
    suspend fun isDragPublished(sessionId: Long): Boolean

    /** Whether the session holds any GPS at all: raw fixes, or points under its laps. */
    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM raw_gps_data WHERE sessionid = :sessionId)
            OR EXISTS(SELECT 1 FROM lap_info_data
                WHERE lapid IN (SELECT id FROM lap_time_data WHERE sessionid = :sessionId))
        """
    )
    suspend fun hasAnyGps(sessionId: Long): Boolean

    @Insert
    suspend fun insertLapPoints(points: List<LapInfoData>)

    @Insert
    suspend fun insertRawGps(fixes: List<RawGPSData>)

    @Insert
    suspend fun insertSmoothedGps(fixes: List<SmoothedGPSData>)

    @Insert
    suspend fun insertDerived(rows: List<DerivedData>)

    /** Forgets every server link. Used when the account they point into is deleted. */
    @Query("DELETE FROM remote_link")
    suspend fun deleteAllLinks()
}
