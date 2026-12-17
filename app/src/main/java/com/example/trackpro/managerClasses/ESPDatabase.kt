package com.example.trackpro.managerClasses

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.trackpro.dao.CareerDao
import com.example.trackpro.dao.DerivedDataDao
import com.example.trackpro.dao.LapInfoDataDAO
import com.example.trackpro.dao.LapTimeDataDAO
import com.example.trackpro.dao.MappingDao
import com.example.trackpro.dao.RawGPSDataDao
import com.example.trackpro.dao.SectorTimeDataDAO
import com.example.trackpro.dao.SessionDataDao
import com.example.trackpro.dao.SmoothedGPSDataDAO
import com.example.trackpro.dao.SyncDao
import com.example.trackpro.dao.TrackCoordinatesDataDAO
import com.example.trackpro.dao.TrackMainDataDAO
import com.example.trackpro.dao.VehicleInformationDAO
import com.example.trackpro.dataClasses.DerivedData
import com.example.trackpro.dataClasses.LapInfoData
import com.example.trackpro.dataClasses.LapTimeData
import com.example.trackpro.dataClasses.MappingFixData
import com.example.trackpro.dataClasses.MappingSessionData
import com.example.trackpro.dataClasses.RawGPSData
import com.example.trackpro.dataClasses.DragPublication
import com.example.trackpro.dataClasses.RemoteLink
import com.example.trackpro.dataClasses.SectorTimeData
import com.example.trackpro.dataClasses.SessionData
import com.example.trackpro.dataClasses.SmoothedGPSData
import com.example.trackpro.dataClasses.TrackCoordinatesData
import com.example.trackpro.dataClasses.TrackMainData
import com.example.trackpro.dataClasses.TrackPublication
import com.example.trackpro.dataClasses.VehicleInformationData

@Database(entities =
[
    SessionData::class,
    RawGPSData::class,
    DerivedData::class,
    SmoothedGPSData::class,
    TrackMainData::class,
    TrackCoordinatesData::class,
    VehicleInformationData::class,
    LapTimeData::class,
    LapInfoData::class,
    SectorTimeData::class,
    RemoteLink::class,
    TrackPublication::class,
    DragPublication::class,
    MappingSessionData::class,
    MappingFixData::class
], version = 13, exportSchema = true)
abstract class ESPDatabase : RoomDatabase() {
    abstract fun sessionDataDao(): SessionDataDao
    abstract fun rawGPSDataDao(): RawGPSDataDao
    abstract fun derivedDataDao(): DerivedDataDao
    abstract fun smoothedDataDao() : SmoothedGPSDataDAO
    abstract fun trackMainDao(): TrackMainDataDAO
    abstract fun trackCoordinatesDao(): TrackCoordinatesDataDAO
    abstract fun vehicleInformationDAO(): VehicleInformationDAO
    abstract fun lapTimeDataDAO(): LapTimeDataDAO
    abstract fun lapInfoDataDAO(): LapInfoDataDAO
    abstract fun sectorTimeDataDAO(): SectorTimeDataDAO

    abstract fun syncDao(): SyncDao

    abstract fun careerDao(): CareerDao

    abstract fun mappingDao(): MappingDao

    companion object {
        @Volatile
        private var INSTANCE: ESPDatabase? = null

        /**
         * v1 -> v2: adds the foreign-key/filter indices.
         *
         * Index names must match what Room generates ("index_<table>_<column>") or the
         * post-migration schema validation fails even though the indices are functionally
         * identical.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "index_derived_data_sessionid" to "derived_data(`sessionid`)",
                    "index_lap_info_data_lapid" to "lap_info_data(`lapid`)",
                    "index_lap_time_data_sessionid" to "lap_time_data(`sessionid`)",
                    "index_raw_gps_data_sessionid" to "raw_gps_data(`sessionid`)",
                    "index_session_data_vehicleId" to "session_data(`vehicleId`)",
                    "index_session_data_trackId" to "session_data(`trackId`)",
                    "index_smoothed_gps_data_sessionid" to "smoothed_gps_data(`sessionid`)",
                    "index_track_coordinates_data_trackId" to "track_coordinates_data(`trackId`)"
                ).forEach { (name, target) ->
                    db.execSQL("CREATE INDEX IF NOT EXISTS `$name` ON $target")
                }
            }
        }

        /**
         * v2 -> v3: adds sector splits - the sector marker columns on track points, and the
         * sector_time_data table.
         *
         * track_coordinates_data is rebuilt rather than ALTERed because isSectorPoint is
         * non-null, and SQLite requires a DEFAULT on any NOT NULL column added via ALTER
         * TABLE. That default would then be baked into the stored schema, while the entity
         * declares none - a difference Room's schema validation can reject. Recreating the
         * table produces a column that matches the entity exactly.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_coordinates_data_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `trackId` INTEGER NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `altitude` REAL,
                        `isStartPoint` INTEGER NOT NULL,
                        `isSectorPoint` INTEGER NOT NULL,
                        `sectorIndex` INTEGER,
                        FOREIGN KEY(`trackId`) REFERENCES `track_main_data`(`trackId`)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `track_coordinates_data_new`
                        (`id`, `trackId`, `latitude`, `longitude`, `altitude`,
                         `isStartPoint`, `isSectorPoint`, `sectorIndex`)
                    SELECT `id`, `trackId`, `latitude`, `longitude`, `altitude`,
                           `isStartPoint`, 0, NULL
                    FROM `track_coordinates_data`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `track_coordinates_data`")
                db.execSQL("ALTER TABLE `track_coordinates_data_new` RENAME TO `track_coordinates_data`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_track_coordinates_data_trackId` " +
                            "ON `track_coordinates_data` (`trackId`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sector_time_data` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `lapid` INTEGER NOT NULL,
                        `sectorIndex` INTEGER NOT NULL,
                        `splitTimeMs` INTEGER NOT NULL,
                        FOREIGN KEY(`lapid`) REFERENCES `lap_time_data`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sector_time_data_lapid` " +
                            "ON `sector_time_data` (`lapid`)"
                )
            }
        }

        /** v3 -> v4: adds RawGPSData.valid (nullable, so a plain ALTER is enough). */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `raw_gps_data` ADD COLUMN `valid` INTEGER")
            }
        }

        /**
         * v4 -> v5: adds the automatically-captured session weather columns.
         *
         * All nullable with no default, so existing rows simply read as "no weather
         * captured" and a plain ALTER matches the entity exactly.
         */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "weatherTempC REAL",
                    "weatherHumidityPct INTEGER",
                    "weatherPrecipitationMm REAL",
                    "weatherCode INTEGER",
                    "weatherWindKph REAL",
                    "weatherWindDirDeg INTEGER",
                    "weatherPressureHpa REAL"
                ).forEach { column ->
                    db.execSQL("ALTER TABLE session_data ADD COLUMN $column")
                }
            }
        }

        /**
         * v5 -> v6: flags laps during which GPS dropped out.
         *
         * A plain ALTER works here, unlike the NOT NULL column added in 2 -> 3, because the
         * entity declares the same DEFAULT 0 - so the column this produces is exactly the
         * one Room validates against.
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `lap_time_data` ADD COLUMN `signalGap` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v6 -> v7: timestamps the points of a lap's recorded trace, so an old lap can be
         * replayed exactly as a live-delta reference. Nullable, so a plain ALTER matches the
         * entity and earlier laps simply have none.
         */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `lap_info_data` ADD COLUMN `timestamp` INTEGER")
            }
        }

        /**
         * Adds the discard flag. NOT NULL with a 0 default so every existing session
         * reads as kept, which is what it was.
         */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `session_data` ADD COLUMN `voided` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v8 -> v9: TrackBoard sync.
         *
         * - `session_data.gpsSource`: nullable, so existing sessions read as "source unknown",
         *   which is the truth - and is why they are never posted to a leaderboard.
         * - `remote_link`: local row -> server UUID, plus what was last uploaded.
         * - `track_publication`: which user-built tracks the driver chose to publish.
         *
         * The DDL is copied from Room's own export (schemas/.../9.json) so the result is
         * exactly the schema Room validates against, down to the foreign key clause.
         */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `session_data` ADD COLUMN `gpsSource` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `remote_link` (`kind` TEXT NOT NULL, " +
                        "`localId` INTEGER NOT NULL, `remoteId` TEXT NOT NULL, " +
                        "`uploadedHash` TEXT, `uploadedAt` INTEGER, `lastError` TEXT, " +
                        "PRIMARY KEY(`kind`, `localId`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `track_publication` (`trackId` INTEGER NOT NULL, " +
                        "`publishedAt` INTEGER NOT NULL, PRIMARY KEY(`trackId`), " +
                        "FOREIGN KEY(`trackId`) REFERENCES `track_main_data`(`trackId`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
            }
        }

        /** A photo per vehicle. Nullable, so every existing car simply has none. */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `vehicle_information_data` ADD COLUMN `photoFile` TEXT")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `drag_publication` (
                        `sessionId` INTEGER NOT NULL,
                        `publishedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`sessionId`),
                        FOREIGN KEY(`sessionId`) REFERENCES `session_data`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * v11 -> v12: the track-mapping logger. Two new tables and nothing else - no existing
         * table is touched, so every session, lap and drag run is exactly as it was.
         *
         * The DDL is copied from Room's own export (schemas/.../12.json), down to the foreign
         * key clause and the index name, so the result is the schema Room validates against.
         */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `mapping_session` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`startTime` INTEGER NOT NULL, `endTime` INTEGER, `name` TEXT NOT NULL, `receiver` TEXT, " +
                        "`rateHz` INTEGER NOT NULL, `fixCount` INTEGER NOT NULL, `missingEpochs` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `mapping_fix` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionId` INTEGER NOT NULL, `iTowMs` INTEGER NOT NULL, `utcMillis` INTEGER, " +
                        "`latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `ellipsoidHeightM` REAL NOT NULL, " +
                        "`mslHeightM` REAL NOT NULL, `hAccM` REAL NOT NULL, `vAccM` REAL NOT NULL, " +
                        "`velNorthMps` REAL NOT NULL, `velEastMps` REAL NOT NULL, `velDownMps` REAL NOT NULL, " +
                        "`groundSpeedMps` REAL NOT NULL, `headingDeg` REAL NOT NULL, `speedAccMps` REAL NOT NULL, " +
                        "`headingAccDeg` REAL NOT NULL, `pDop` REAL NOT NULL, `fixType` INTEGER NOT NULL, " +
                        "`numSv` INTEGER NOT NULL, `gnssFixOk` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`sessionId`) REFERENCES `mapping_session`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_mapping_fix_sessionId` ON `mapping_fix` (`sessionId`)"
                )
            }
        }

        /**
         * v12 -> v13: what a mapping recording is for (centre line or an edge pass, which gives the
         * track width). NOT NULL with a CENTER default, which the entity declares too, so every
         * recording made before it reads as the centre pass it was.
         */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `mapping_session` ADD COLUMN `role` TEXT NOT NULL DEFAULT 'CENTER'")
            }
        }

        /**
         * Every migration, in order. This is the single list the production database is
         * built with; the instrumented migration tests run exactly the same array so a
         * migration can't be tested but forgotten here, or vice versa.
         */
        internal val MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13
        )

        fun getInstance(context: Context): ESPDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ESPDatabase::class.java,
                    "esp_database"
                )
                    .addMigrations(*MIGRATIONS)
                    // Last-resort backstop, now that every released version has a real path
                    // above. It only fires for a version with no migration route at all -
                    // in practice an ad-hoc dev build - and when it fires it DROPS EVERYTHING.
                    //
                    // Two rules for any future schema change:
                    //   1. Bump the version AND add a Migration above. Relying on this
                    //      fallback instead silently destroys the user's entire history.
                    //   2. Never change an entity without bumping the version. This fallback
                    //      does not cover that case at all - Room sees a matching version
                    //      number with a mismatched schema and simply throws on first access.
                    .fallbackToDestructiveMigration()
                    .build()

                // Premade tracks (res/raw/tracks.json) are synced separately on every app
                // start via TrackSeeder, called from TrackProApp.onCreate() - not here, since
                // this factory can be called from a background thread and seeding is its own
                // idempotent, name-deduped operation rather than a one-time DB-creation hook.

                INSTANCE = instance
                instance
            }
        }
    }
}