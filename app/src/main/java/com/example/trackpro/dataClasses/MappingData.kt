package com.example.trackpro.dataClasses

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.trackpro.mapping.MappingFix

/**
 * A track-mapping recording. Deliberately not a [SessionData]: mapping sessions have no car,
 * track, laps or leaderboard, and must never show up in history, backups of drag runs, or the
 * TrackBoard sync, which all read `session_data`.
 */
@Entity(tableName = "mapping_session")
data class MappingSessionData(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTime: Long,
    /** Null while recording, and for a recording the app never got to close (crash, power loss). */
    val endTime: Long?,
    val name: String,
    /** The module behind the stream, for the record, e.g. "M10Q". */
    val receiver: String?,
    val rateHz: Int,
    val fixCount: Long,
    /** Epochs the live link dropped; the ESP32's SD card still has them. */
    val missingEpochs: Long,
    /**
     * What the recording is for: `CENTER`, `LEFT_EDGE` or `RIGHT_EDGE` (a [com.example.trackpro.mapping.processing.PassRole]
     * name). Edge passes give the track width; the centreline follows the centre ones.
     */
    @ColumnInfo(defaultValue = "CENTER") val role: String = "CENTER"
)

/**
 * One receiver epoch, stored as received. Every fix is kept, including ones the quality gate
 * would reject: the gate is a processing decision, and it can be tightened later (or an RTK
 * receiver can change what "good" means) without losing the recording.
 */
@Entity(
    tableName = "mapping_fix",
    foreignKeys = [ForeignKey(
        entity = MappingSessionData::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("sessionId")]
)
data class MappingFixData(
    // Insertion order is arrival order: the key, not iTowMs, orders a session, because the
    // receiver's time of week wraps every Sunday.
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val iTowMs: Long,
    val utcMillis: Long?,
    val latitude: Double,
    val longitude: Double,
    val ellipsoidHeightM: Double,
    val mslHeightM: Double,
    val hAccM: Double,
    val vAccM: Double,
    val velNorthMps: Double,
    val velEastMps: Double,
    val velDownMps: Double,
    val groundSpeedMps: Double,
    val headingDeg: Double,
    val speedAccMps: Double,
    val headingAccDeg: Double,
    val pDop: Double,
    val fixType: Int,
    val numSv: Int,
    val gnssFixOk: Boolean
)

fun MappingFix.toRow(sessionId: Long): MappingFixData = MappingFixData(
    sessionId = sessionId,
    iTowMs = iTowMs,
    utcMillis = utcMillis,
    latitude = latitude,
    longitude = longitude,
    ellipsoidHeightM = ellipsoidHeightM,
    mslHeightM = mslHeightM,
    hAccM = hAccM,
    vAccM = vAccM,
    velNorthMps = velNorthMps,
    velEastMps = velEastMps,
    velDownMps = velDownMps,
    groundSpeedMps = groundSpeedMps,
    headingDeg = headingDeg,
    speedAccMps = speedAccMps,
    headingAccDeg = headingAccDeg,
    pDop = pDop,
    fixType = fixType,
    numSv = numSv,
    gnssFixOk = gnssFixOk
)

fun MappingFixData.toFix(): MappingFix = MappingFix(
    iTowMs = iTowMs,
    utcMillis = utcMillis,
    latitude = latitude,
    longitude = longitude,
    ellipsoidHeightM = ellipsoidHeightM,
    mslHeightM = mslHeightM,
    hAccM = hAccM,
    vAccM = vAccM,
    velNorthMps = velNorthMps,
    velEastMps = velEastMps,
    velDownMps = velDownMps,
    groundSpeedMps = groundSpeedMps,
    headingDeg = headingDeg,
    speedAccMps = speedAccMps,
    headingAccDeg = headingAccDeg,
    pDop = pDop,
    fixType = fixType,
    numSv = numSv,
    gnssFixOk = gnssFixOk
)
