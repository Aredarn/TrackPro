package com.example.trackpro.ai

import com.example.trackpro.dataClasses.SessionData
import com.example.trackpro.dataClasses.VehicleInformationData
import com.example.trackpro.managerClasses.ESPDatabase
import com.example.trackpro.managerClasses.calculationClasses.DragBoardRuns
import com.example.trackpro.managerClasses.utilities.timed
import com.example.trackpro.models.GpsProviderType

/** Builds a [CarPerformanceModel] from what a car has done on this phone. */
object PerformanceHistory {

    /**
     * Drag sessions are re-timed from their raw GPS, which is heavy, so only the newest few
     * count. The model weighs recent sessions most anyway.
     */
    private const val MAX_DRAG_SESSIONS = 25

    suspend fun modelFor(database: ESPDatabase, vehicle: VehicleInformationData): CarPerformanceModel {
        val sessions = database.careerDao().sessionsForVehicle(vehicle.vehicleId)
        val (dragSessions, trackSessions) = sessions.partition { it.trackId == null || it.trackId == -1L }

        val drag = dragSessions.take(MAX_DRAG_SESSIONS).flatMap { session ->
            val phone = session.gpsSource == GpsProviderType.PHONE_GPS.name
            // A session with no recorded source is an old one; allow it the phone's looser gap.
            val maxGap = DragBoardRuns.maxGapSeconds(phoneGps = phone || session.gpsSource == null)
            val samples = database.rawGPSDataDao().getGPSDataBySession(session.id)
            DragBoardRuns.bestResults(samples, maxGap).map {
                DragObservation(it.metric, it.seconds, session.conditions(), session.startTime)
            }
        }

        val laps = trackSessions.flatMap { session ->
            val trackId = session.trackId ?: return@flatMap emptyList()
            database.lapTimeDataDAO().getLapsForSession(session.id)
                // A lap with a GPS dropout may be two merged into one; it says nothing about pace.
                .filterNot { it.signalGap }
                .timed()
                .map { LapObservation(trackId, session.id, it.millis, session.conditions(), session.startTime) }
        }

        return CarPerformanceModel.fit(vehicle, drag, laps)
    }

    private fun SessionData.conditions() = Conditions(
        tempC = weatherTempC,
        pressureHpa = weatherPressureHpa,
        precipitationMm = weatherPrecipitationMm,
    )
}
