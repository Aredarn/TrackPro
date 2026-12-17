package com.example.trackpro.dataClasses


import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(
    tableName = "raw_gps_data",
    foreignKeys = [ForeignKey(
        entity = SessionData::class,
        parentColumns = ["id"],
        childColumns = ["sessionid"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("sessionid")]
)

@Serializable
data class RawGPSData(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionid: Long,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double?,
    val timestamp: Long,
    val speed: Float?,
    val fixQuality: Int?,
    val valid: Boolean? = null
)

