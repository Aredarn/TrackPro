package com.example.trackpro.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.trackpro.dataClasses.MappingFixData
import com.example.trackpro.dataClasses.MappingSessionData
import com.example.trackpro.managerClasses.ESPDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v11 -> v12, the track-mapping logger: two new tables, nothing else.
 *
 * Built from the committed `schemas/.../11.json` - the version every released install is on -
 * validated against `12.json`, then reopened with the production [ESPDatabase] class. The point
 * of the second half is the user's own history: a failed migration here would fall through to
 * the destructive fallback and drop every drag run and lap.
 */
@RunWith(AndroidJUnit4::class)
class Migration11To12Test {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        ESPDatabase::class.java
    )

    @Before
    fun startWithoutADatabaseFile() {
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun migrating11to12_producesExactlyTheExportedSchema() {
        createVersion11Database()
        helper.runMigrationsAndValidate(TEST_DB, 12, true, *ESPDatabase.MIGRATIONS).close()
    }

    @Test
    fun migrating11to12_keepsEveryExistingRow() = runBlocking<Unit> {
        createVersion11Database()
        helper.runMigrationsAndValidate(TEST_DB, 12, true, *ESPDatabase.MIGRATIONS).close()

        withProductionDatabase { db ->
            val session = db.sessionDataDao().getSessionById(1L)!!
            assertEquals("Drag - old", session.eventType)
            assertEquals("BLUETOOTH", session.gpsSource)
            val raw = db.rawGPSDataDao().getGPSDataBySession(1L)
            assertEquals(2, raw.size)
            assertEquals(222.4, raw[0].altitude!!, 0.0)
            // The new tables start empty, and no mapping session leaks into the normal lists.
            assertTrue(db.mappingDao().getUnfinishedSessions().isEmpty())
        }
    }

    @Test
    fun theNewTablesWork_andDeletingASessionRemovesItsFixes() = runBlocking<Unit> {
        createVersion11Database()
        helper.runMigrationsAndValidate(TEST_DB, 12, true, *ESPDatabase.MIGRATIONS).close()

        withProductionDatabase { db ->
            val dao = db.mappingDao()
            val id = dao.insertSession(
                MappingSessionData(
                    startTime = 1_800_000_000_000, endTime = null, name = "Devi Ring", receiver = "M10Q",
                    rateHz = 25, fixCount = 0, missingEpochs = 0
                )
            )
            dao.insertFixes(listOf(row(id, 1_000), row(id, 1_040)))
            assertEquals(2L, dao.countFixes(id))

            // The foreign key cascades: a fix cannot outlive its session.
            dao.deleteSession(id)
            assertEquals(0L, dao.countFixes(id))
            // And the drag run from before the upgrade is untouched by any of it.
            assertNotNull(db.sessionDataDao().getSessionById(1L))
        }
    }

    private fun row(sessionId: Long, iTow: Long) = MappingFixData(
        sessionId = sessionId, iTowMs = iTow, utcMillis = null, latitude = 47.09, longitude = 17.53,
        ellipsoidHeightM = 262.7, mslHeightM = 221.7, hAccM = 1.2, vAccM = 2.1, velNorthMps = 0.0,
        velEastMps = 0.0, velDownMps = 0.0, groundSpeedMps = 0.0, headingDeg = 0.0, speedAccMps = 0.1,
        headingAccDeg = 1.0, pDop = 1.1, fixType = 3, numSv = 14, gnssFixOk = true
    )

    private fun createVersion11Database() {
        helper.createDatabase(TEST_DB, 11).apply {
            execSQL(
                "INSERT INTO `vehicle_information_data` (`vehicleId`, `manufacturer`, `model`, `year`, " +
                    "`engineType`, `horsepower`, `torque`, `weight`, `topSpeed`, `acceleration`, `drivetrain`, " +
                    "`fuelType`, `tireType`, `fuelCapacity`, `transmission`, `suspensionType`, `photoFile`) VALUES " +
                    "(1, 'Lexus', 'IS 200', 1999, 'Inline-6', 155, 190, 1300.0, 220.0, 9.0, 'RWD', 'Petrol', " +
                    "'Road', 60.0, 'Manual', NULL, NULL)"
            )
            execSQL(
                "INSERT INTO `session_data` (`id`, `startTime`, `endTime`, `eventType`, `vehicleId`, `trackId`, " +
                    "`voided`, `gpsSource`) VALUES (1, 1700000000000, 1700000060000, 'Drag - old', 1, NULL, 0, 'BLUETOOTH')"
            )
            execSQL(
                "INSERT INTO `raw_gps_data` (`id`, `sessionid`, `latitude`, `longitude`, `altitude`, `timestamp`, " +
                    "`speed`, `fixQuality`, `valid`) VALUES " +
                    "(1, 1, 47.0, 17.5, 222.4, 1700000000000, 0.0, 12, 1), (2, 1, 47.0001, 17.5, 222.5, 1700000000100, 3.0, 12, 1)"
            )
            close()
        }
    }

    private suspend fun withProductionDatabase(block: suspend (ESPDatabase) -> Unit) {
        val db = Room.databaseBuilder(context, ESPDatabase::class.java, TEST_DB)
            .addMigrations(*ESPDatabase.MIGRATIONS)
            .build()
        try {
            block(db)
        } finally {
            db.close()
            context.deleteDatabase(TEST_DB)
        }
    }

    private companion object {
        const val TEST_DB = "migration-11-12-test.db"
    }
}
