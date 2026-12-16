package com.nova.downloader.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    /** v1 → v2: downloads.page_url (referer context for engine requests). */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN page_url TEXT")
        }
    }

    /** v2 → v3: downloads.audio_url (Tier-2 merged-format audio stream). */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN audio_url TEXT")
        }
    }

    /**
     * v3 → v4: downloads.vaulted (NOVA Vault / Safe Box). SQLite has no
     * BOOLEAN: the flag is an INTEGER 0/1. SQLite refuses to add a NOT NULL
     * column without a default, so existing rows backfill to 0 (not vaulted).
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN vaulted INTEGER NOT NULL DEFAULT 0")
        }
    }

    /**
     * v4 → v5: downloads.wait_reason (why a queued task is not transferring:
     * Wi-Fi-only with no unmetered link, or a retry backoff still running).
     * Nullable, so existing rows simply carry no reason.
     */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN wait_reason TEXT")
        }
    }

    /** v5 → v6: downloads.adaptive_stream_kind (input HLS or DASH protocol). */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN adaptive_stream_kind TEXT")
        }
    }

    /** v6 → v7: restart-safe replay of POST/custom-header media requests. */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN request_method TEXT NOT NULL DEFAULT 'GET'")
            db.execSQL("ALTER TABLE downloads ADD COLUMN request_body TEXT")
            db.execSQL("ALTER TABLE downloads ADD COLUMN request_headers_json TEXT")
        }
    }

    /** v7 → v8: restart-safe download → conversion output pipeline. */
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN output_profile TEXT NOT NULL DEFAULT 'ORIGINAL'")
            db.execSQL("ALTER TABLE downloads ADD COLUMN post_process_state TEXT NOT NULL DEFAULT 'NONE'")
            db.execSQL("ALTER TABLE downloads ADD COLUMN conversion_source_path TEXT")
        }
    }

    /** v8 → v9: queue history visibility, independent of file ownership. */
    val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE downloads ADD COLUMN visible_in_downloads INTEGER NOT NULL DEFAULT 1"
            )
        }
    }

    /** v9 → v10: remember Downloads visibility across a vault round-trip. */
    val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN pre_vault_visible_in_downloads INTEGER")
        }
    }

    /** v10 → v11: B1 vault storage format and plaintext size. */
    val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE downloads ADD COLUMN storage_format TEXT NOT NULL DEFAULT 'PLAIN_V1'"
            )
            db.execSQL("ALTER TABLE downloads ADD COLUMN plaintext_size INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** v11 → v12: plaintext SHA-256 digest for duplicate-free vault imports. */
    val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN content_sha256 TEXT")
        }
    }

    /** v12 → v13: creator/artist name and poster URL for MP4/M4A container tagging. */
    val MIGRATION_12_13 = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN artist TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE downloads ADD COLUMN thumb_url TEXT")
        }
    }

    /** v13 → v14: custom audio encoding bitrate and burned subtitle source URL. */
    val MIGRATION_13_14 = object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN audio_bitrate_kbps INTEGER")
            db.execSQL("ALTER TABLE downloads ADD COLUMN burn_subtitle_url TEXT")
        }
    }

    /** v14 → v15: album, release year and track number for music downloads & tagging. */
    val MIGRATION_14_15 = object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN album TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE downloads ADD COLUMN release_year TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE downloads ADD COLUMN track_number INTEGER")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NovaDatabase =
        Room.databaseBuilder(context, NovaDatabase::class.java, "nova.db")
            .addMigrations(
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
                MIGRATION_12_13,
                MIGRATION_13_14,
                MIGRATION_14_15
            )
            .build()

    @Provides
    fun provideDownloadDao(database: NovaDatabase): DownloadDao = database.downloadDao()
}
