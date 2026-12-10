package com.example.trackpro

import com.example.trackpro.dao.MappingDao
import com.example.trackpro.dataClasses.MappingFixData
import com.example.trackpro.dataClasses.MappingSessionData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** An in-memory [MappingDao] for the JVM tests of the recorder and the session controller. */
internal class FakeMappingDao : MappingDao {
    val sessions = mutableListOf<MappingSessionData>()
    val rows = mutableListOf<MappingFixData>()
    var failWrites = 0
    var insertCalls = 0
    private var nextId = 1L

    override suspend fun insertSession(session: MappingSessionData): Long {
        val id = nextId++
        sessions.add(session.copy(id = id))
        return id
    }

    override suspend fun insertFixes(fixes: List<MappingFixData>) {
        insertCalls++
        if (failWrites > 0) { failWrites--; throw java.io.IOException("disk full") }
        rows.addAll(fixes)
    }

    override suspend fun updateProgress(id: Long, fixCount: Long, missingEpochs: Long) {
        sessions.replaceAll { if (it.id == id) it.copy(fixCount = fixCount, missingEpochs = missingEpochs) else it }
    }

    override suspend fun finishSession(id: Long, endTime: Long, fixCount: Long, missingEpochs: Long) {
        sessions.replaceAll {
            if (it.id == id) it.copy(endTime = endTime, fixCount = fixCount, missingEpochs = missingEpochs) else it
        }
    }

    override suspend fun updateRole(id: Long, role: String) {
        sessions.replaceAll { if (it.id == id) it.copy(role = role) else it }
    }

    override fun observeSessions(): Flow<List<MappingSessionData>> = flowOf(sessions.toList())
    override suspend fun getSession(id: Long) = sessions.firstOrNull { it.id == id }
    override suspend fun getUnfinishedSessions() = sessions.filter { it.endTime == null }
    override suspend fun getFixes(sessionId: Long) = rows.filter { it.sessionId == sessionId }
    override suspend fun countFixes(sessionId: Long) = rows.count { it.sessionId == sessionId }.toLong()
    override suspend fun deleteSession(id: Long) { sessions.removeAll { it.id == id }; rows.removeAll { it.sessionId == id } }
}
