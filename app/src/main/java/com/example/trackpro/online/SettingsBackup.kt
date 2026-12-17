package com.example.trackpro.online

import com.example.trackpro.dao.SyncDao
import com.example.trackpro.dataClasses.RemoteLink
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * The app's preferences that belong to the driver rather than to this phone. Pairing details
 * (the Bluetooth device, the ESP32's address) are left out: they name hardware, not a choice.
 * Every field has a default, so a document written by an older or newer app still reads.
 */
@Serializable
data class AppSettings(
    val metricUnits: Boolean = true,
    val darkTheme: Boolean = false,
    val sunlightContrast: Boolean = false,
    /** A DeltaReference name. */
    val deltaReference: String = "SESSION_BEST",
    /** An AppLanguage tag: system, en or hu. */
    val language: String = "system",
    /** A GpsProviderType name. */
    val gpsSource: String = "WIFI",
    val gpsRateHz: Int = 10,
    val leaderboardSharing: Boolean = false,
)

/** Reads the current preferences and applies restored ones, through the app's own setters. */
interface SettingsStore {
    fun read(): AppSettings
    suspend fun apply(settings: AppSettings)
}

@Serializable
data class SettingsDocument(val schemaVersion: Int = 1, val data: JsonObject, val updatedAt: String? = null)

@Serializable
data class SettingsWrite(val schemaVersion: Int, val data: JsonObject)

interface TrackBoardSettingsApi {
    /** Null when the account has no settings stored yet. */
    suspend fun getSettings(accessToken: String): SettingsDocument?
    suspend fun putSettings(accessToken: String, body: SettingsWrite)
}

/**
 * The preferences, kept in step with the account. Compared by hash against what was last
 * agreed, like everything else that syncs:
 * - never synced on this phone (a new phone, a reinstall) → the account's copy is applied
 * - changed here → uploaded; the phone wins, it is where the driver just changed them
 * - changed on the account only (another phone) → applied here
 */
class SettingsBackup(
    private val api: TrackBoardSettingsApi,
    private val auth: AuthRepository,
    private val dao: SyncDao,
    private val store: SettingsStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun run(tally: BackupTally) {
        try {
            sync()
        } catch (e: ApiException) {
            if (e.status == 401) throw e
            // 404 or 503: a server without the backup. Nothing to report.
            if (e.status != 404 && e.status != 503) tally.fail(e.message)
        } catch (e: kotlinx.serialization.SerializationException) {
            tally.fail("Your saved settings could not be read.")
        }
    }

    private suspend fun sync() {
        val local = store.read()
        val localHash = hashOf(local)
        val link = dao.getLink(KIND, 0)

        if (link != null && link.uploadedHash != localHash) {
            upload(local, localHash)
            return
        }

        val remote = auth.authorized { token -> api.getSettings(token) }
        if (remote == null) {
            if (link == null) upload(local, localHash)
            return
        }
        val restored = json.decodeFromJsonElement(AppSettings.serializer(), remote.data)
        val remoteHash = hashOf(restored)
        if (remoteHash != localHash) store.apply(restored)
        // Read back rather than assumed: a value this app cannot apply keeps the local one.
        remember(hashOf(store.read()))
    }

    private suspend fun upload(settings: AppSettings, hash: String) {
        val data = json.encodeToJsonElement(AppSettings.serializer(), settings).jsonObject
        auth.authorized { token -> api.putSettings(token, SettingsWrite(SCHEMA_VERSION, data)) }
        remember(hash)
    }

    private suspend fun remember(hash: String) {
        dao.putLink(RemoteLink(KIND, 0, "settings", hash, clock()))
    }

    private fun hashOf(settings: AppSettings) =
        SessionArchive.sha256(json.encodeToString(AppSettings.serializer(), settings))

    companion object {
        const val KIND = "settings"
        const val SCHEMA_VERSION = 1

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
