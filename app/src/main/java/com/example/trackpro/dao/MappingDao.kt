package com.example.trackpro.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.trackpro.dataClasses.MappingFixData
import com.example.trackpro.dataClasses.MappingSessionData
import kotlinx.coroutines.flow.Flow

@Dao
interface MappingDao {
    @Insert
    suspend fun insertSession(session: MappingSessionData): Long

    @Insert
    suspend fun insertFixes(fixes: List<MappingFixData>)

    @Query("UPDATE mapping_session SET fixCount = :fixCount, missingEpochs = :missingEpochs WHERE id = :id")
    suspend fun updateProgress(id: Long, fixCount: Long, missingEpochs: Long)

    @Query("UPDATE mapping_session SET endTime = :endTime, fixCount = :fixCount, missingEpochs = :missingEpochs WHERE id = :id")
    suspend fun finishSession(id: Long, endTime: Long, fixCount: Long, missingEpochs: Long)

    @Query("UPDATE mapping_session SET role = :role WHERE id = :id")
    suspend fun updateRole(id: Long, role: String)

    @Query("SELECT * FROM mapping_session ORDER BY startTime DESC")
    fun observeSessions(): Flow<List<MappingSessionData>>

    @Query("SELECT * FROM mapping_session WHERE id = :id")
    suspend fun getSession(id: Long): MappingSessionData?

    /** Recordings the app never closed: it was killed, or the phone lost power, mid-session. */
    @Query("SELECT * FROM mapping_session WHERE endTime IS NULL")
    suspend fun getUnfinishedSessions(): List<MappingSessionData>

    /** In arrival order. */
    @Query("SELECT * FROM mapping_fix WHERE sessionId = :sessionId ORDER BY id ASC")
    suspend fun getFixes(sessionId: Long): List<MappingFixData>

    @Query("SELECT COUNT(*) FROM mapping_fix WHERE sessionId = :sessionId")
    suspend fun countFixes(sessionId: Long): Long

    @Query("DELETE FROM mapping_session WHERE id = :id")
    suspend fun deleteSession(id: Long)
}
