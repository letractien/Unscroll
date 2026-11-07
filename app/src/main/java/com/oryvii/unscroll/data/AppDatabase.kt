package com.oryvii.unscroll.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.oryvii.unscroll.data.learning.PhraseProgress
import com.oryvii.unscroll.data.learning.PhraseProgressDao

@Database(entities = [AppLimit::class, PhraseProgress::class], version = 13, exportSchema = true)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appLimitDao(): AppLimitDao
    abstract fun phraseProgressDao(): PhraseProgressDao

    companion object {
        @Volatile
        private var Instance: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return Instance ?: synchronized(this) {
                Instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "app_limit_database")
                    .addMigrations(*migrations())
                    // Versions before 7 predate the shipped app. Any other gap must fail loudly
                    // instead of wiping every limit the user configured.
                    .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2, 3, 4, 5, 6)
                    .build()
                    .also { Instance = it }
            }
        }

        /** Every upgrade step from version 7 on; a unit test checks the chain has no gap. */
        internal fun migrations(): Array<Migration> =
            arrayOf(MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13)

        /**
         * Must stay identical to the `createSql` Room exports for `phrase_progress` in
         * schemas/.../12.json and 13.json (checked by a unit test).
         */
        internal const val PHRASE_PROGRESS_CREATE_SQL =
            "CREATE TABLE IF NOT EXISTS `phrase_progress` (`phraseId` TEXT NOT NULL, `language` TEXT NOT NULL, " +
                "`firstSeenAt` INTEGER NOT NULL, `lastSeenAt` INTEGER NOT NULL, `seenCount` INTEGER NOT NULL, " +
                "`reviewStage` INTEGER NOT NULL, `nextReviewAt` INTEGER NOT NULL, `favorite` INTEGER NOT NULL, " +
                "PRIMARY KEY(`phraseId`, `language`))"

        /**
         * Study languages used to be stored by enum name; the content registry now identifies them by
         * BCP 47 tag. The table layout is unchanged, only the stored values are converted.
         */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // OR IGNORE: a row that already carries the tag wins over its legacy twin instead of aborting
                // the upgrade (a primary key clash would leave the database unopenable).
                db.execSQL("UPDATE OR IGNORE phrase_progress SET language = 'en-US' WHERE language = 'ENGLISH'")
                db.execSQL("UPDATE OR IGNORE phrase_progress SET language = 'zh-Hant-TW' WHERE language = 'TRADITIONAL_CHINESE'")
                db.execSQL("DELETE FROM phrase_progress WHERE language IN ('ENGLISH', 'TRADITIONAL_CHINESE')")
            }
        }

        /**
         * The English-only progress table is dropped, not copied: its ids named sentences that no
         * longer exist, and a reused id would attach old progress to a different sentence.
         */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `english_progress`")
                db.execSQL(PHRASE_PROGRESS_CREATE_SQL)
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `english_progress` (" +
                        "`itemId` TEXT NOT NULL, `firstSeenAt` INTEGER NOT NULL, `lastSeenAt` INTEGER NOT NULL, " +
                        "`seenCount` INTEGER NOT NULL, `reviewStage` INTEGER NOT NULL, " +
                        "`nextReviewAt` INTEGER NOT NULL, `favorite` INTEGER NOT NULL, PRIMARY KEY(`itemId`))"
                )
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_limits ADD COLUMN pauseDay INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_limits ADD COLUMN pauseCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_limits ADD COLUMN autoResumeDelayMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_limits ADD COLUMN resumeAt INTEGER")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE app_limits ADD COLUMN redirectPackageName TEXT"
                )
            }
        }
    }
}
