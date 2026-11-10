package com.example.trackpro.online

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupTest {

    private class FakeStore(var current: AppSettings = AppSettings()) : SettingsStore {
        override fun read() = current
        override suspend fun apply(settings: AppSettings) { current = settings }
    }

    private class FakeSettingsApi : TrackBoardSettingsApi {
        var stored: SettingsWrite? = null
        var down: Int? = null
        var puts = 0

        override suspend fun getSettings(accessToken: String): SettingsDocument? {
            down?.let { throw ApiException(it, "down") }
            return stored?.let { SettingsDocument(it.schemaVersion, it.data) }
        }

        override suspend fun putSettings(accessToken: String, body: SettingsWrite) {
            down?.let { throw ApiException(it, "down") }
            stored = body
            puts++
        }
    }

    private val api = FakeSettingsApi()

    private fun sync(store: FakeStore, dao: FakeSyncDao): BackupTally = runBlocking {
        BackupTally().also {
            SettingsBackup(api, AuthRepository(FakeApi(), signedInStore()), dao, store, clock = { 1L }).run(it)
        }
    }

    private fun account(settings: AppSettings) {
        api.stored = SettingsWrite(1, Json.encodeToJsonElement(AppSettings.serializer(), settings).jsonObject)
    }

    @Test
    fun `the first phone puts its settings on the account`() {
        val phone = FakeStore(AppSettings(metricUnits = false, language = "hu"))

        sync(phone, FakeSyncDao())

        assertEquals(1, api.puts)
        assertTrue(api.stored!!.data.toString().contains("\"language\":\"hu\""))
    }

    @Test
    fun `a new phone takes the account's settings`() {
        account(AppSettings(darkTheme = true, gpsRateHz = 20, leaderboardSharing = true))
        val phone = FakeStore()

        sync(phone, FakeSyncDao())

        assertEquals(AppSettings(darkTheme = true, gpsRateHz = 20, leaderboardSharing = true), phone.current)
        assertEquals(0, api.puts)
    }

    @Test
    fun `a change here goes up, a change elsewhere comes down`() {
        val dao = FakeSyncDao()
        val phone = FakeStore()
        sync(phone, dao)

        phone.current = phone.current.copy(metricUnits = false)
        sync(phone, dao)
        assertEquals(2, api.puts)

        account(phone.current.copy(sunlightContrast = true))
        sync(phone, dao)
        assertTrue(phone.current.sunlightContrast)
        assertEquals(2, api.puts)
    }

    @Test
    fun `a server without the backup is not an error`() {
        api.down = 404

        val tally = sync(FakeStore(), FakeSyncDao())

        assertEquals(0, tally.failed)
        assertNull(tally.problem)
    }
}
