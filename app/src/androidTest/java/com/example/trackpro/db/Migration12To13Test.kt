package com.example.trackpro.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.trackpro.managerClasses.ESPDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v12 -> v13, a role on every mapping recording. Recordings made before it were all centre-line
 * passes; a failed migration would fall through to the destructive fallback and drop everything.
 */
@RunWith(AndroidJUnit4::class)
class Migration12To13Test {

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
    fun migrating12to13_producesExactlyTheExportedSchema() {
        createVersion12Database()
        helper.runMigrationsAndValidate(TEST_DB, 13, true, *ESPDatabase.MIGRATIONS).close()
    }

    @Test
    fun existingRecordingsBecomeCentrePassesAndKeepTheirFixes() = runBlocking<Unit> {
        createVersion12Database()
        helper.runMigrationsAndValidate(TEST_DB, 13, true, *ESPDatabase.MIGRATIONS).close()

        val db = Room.databaseBuilder(context, ESPDatabase::class.java, TEST_DB)
            .addMigrations(*ESPDatabase.MIGRATIONS)
            .build()
        try {
            val dao = db.mappingDao()
            val session = dao.getSession(1L)!!
            assertEquals("Devi Ring", session.name)
            assertEquals("CENTER", session.role)
            assertEquals(2L, dao.countFixes(1L))
            dao.updateRole(1L, "RIGHT_EDGE")
            assertEquals("RIGHT_EDGE", dao.getSession(1L)!!.role)
        } finally {
            db.close()
            context.deleteDatabase(TEST_DB)
        }
    }

    private fun createVersion12Database() {
        helper.createDatabase(TEST_DB, 12).apply {
            execSQL(
                "INSERT INTO `mapping_session` (`id`, `startTime`, `endTime`, `name`, `receiver`, `rateHz`, `fixCount`, `missingEpochs`) " +
                    "VALUES (1, 1800000000000, 1800000900000, 'Devi Ring', 'M10Q', 25, 2, 0)"
            )
            for (i in 0..1) {
                execSQL(
                    "INSERT INTO `mapping_fix` (`sessionId`, `iTowMs`, `utcMillis`, `latitude`, `longitude`, `ellipsoidHeightM`, " +
                        "`mslHeightM`, `hAccM`, `vAccM`, `velNorthMps`, `velEastMps`, `velDownMps`, `groundSpeedMps`, `headingDeg`, " +
                        "`speedAccMps`, `headingAccDeg`, `pDop`, `fixType`, `numSv`, `gnssFixOk`) VALUES " +
                        "(1, ${1000 + i * 40}, NULL, 47.09, 17.53, 262.7, 221.7, 1.2, 2.1, 0.0, 0.0, 0.0, 20.0, 90.0, 0.1, 1.0, 1.1, 3, 14, 1)"
                )
            }
            close()
        }
    }

    private companion object {
        const val TEST_DB = "migration-12-13-test.db"
    }
}
