package com.nova.downloader

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.nova.downloader.core.database.DatabaseModule
import com.nova.downloader.core.database.NovaDatabase
import com.nova.downloader.core.database.toDomain
import com.nova.downloader.core.database.toEntity
import com.nova.downloader.core.model.AdaptiveStreamKind
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.model.PostProcessState
import com.nova.downloader.core.model.VaultStorageFormat
import com.nova.downloader.engine.extraction.MediaUrlClassifier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DownloadDaoTest {

    private lateinit var database: NovaDatabase

    @Before
    fun createDatabase() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NovaDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun closeDatabase() = database.close()

    private fun task(id: String, status: DownloadStatus) = DownloadTask(
        id = id, title = id, sourceUrl = "https://cdn.example.com/$id.mp4",
        format = "MP4", quality = "1080p", totalBytes = 100, downloadedBytes = 25,
        status = status, etag = "etag-$id", fileName = "$id.mp4",
        destinationPath = "/downloads/$id.mp4"
    )

    @Test
    fun upsert_persists_all_resume_metadata() = runTest {
        val dao = database.downloadDao()
        val original = task("a", DownloadStatus.DOWNLOADING)
        dao.upsert(original.toEntity())

        val loaded = dao.get("a")
        assertNotNull(loaded)
        assertEquals("etag-a", loaded!!.etag)
        assertEquals(25L, loaded.downloadedBytes)
        assertEquals(DownloadStatus.DOWNLOADING, loaded.toDomain().status)
        assertEquals("/downloads/a.mp4", loaded.destinationPath)
    }

    @Test
    fun request_replay_contract_survives_database_round_trip() = runTest {
        val original = task("post", DownloadStatus.QUEUED).copy(
            requestData = MediaRequestData(
                method = "POST",
                body = "asset=42",
                headers = mapOf("Authorization" to "Bearer test", "X-Playback-Id" to "abc")
            )
        )

        database.downloadDao().upsert(original.toEntity())

        assertEquals(original.requestData, database.downloadDao().get("post")?.toDomain()?.requestData)
    }

    @Test
    fun conversion_phase_survives_database_round_trip() = runTest {
        val original = task("convert", DownloadStatus.DOWNLOADING).copy(
            outputProfile = OutputProfile.AUDIO_M4A,
            postProcessState = PostProcessState.SOURCE_READY,
            conversionSourcePath = "/downloads/.convert.source.mp4"
        )

        database.downloadDao().upsert(original.toEntity())
        val loaded = requireNotNull(database.downloadDao().get("convert")?.toDomain())

        assertEquals(OutputProfile.AUDIO_M4A, loaded.outputProfile)
        assertEquals(PostProcessState.SOURCE_READY, loaded.postProcessState)
        assertEquals("/downloads/.convert.source.mp4", loaded.conversionSourcePath)
    }

    @Test
    fun pending_and_finished_queries_partition_the_queue() = runTest {
        val dao = database.downloadDao()
        listOf(
            task("a", DownloadStatus.QUEUED),
            task("b", DownloadStatus.DOWNLOADING),
            task("c", DownloadStatus.COMPLETED),
            task("d", DownloadStatus.CANCELED)
        ).forEach { dao.upsert(it.toEntity()) }

        assertEquals(setOf("a", "b"), dao.pending().map { it.id }.toSet())
        assertEquals(setOf("c", "d"), dao.finished().map { it.id }.toSet())
    }

    @Test
    fun progress_updates_are_observable() = runTest {
        val dao = database.downloadDao()
        dao.upsert(task("a", DownloadStatus.DOWNLOADING).toEntity())
        dao.updateProgress("a", 70L, 1_000L)
        assertEquals(70L, dao.observeAll().first().first().downloadedBytes)
    }

    @Test
    fun extensionless_stream_kind_survives_output_mime_and_retry() = runTest {
        val dao = database.downloadDao()
        val sourceUrl = "https://cdn.example.com/manifest?token=123"
        val manifests = listOf(
            Triple("Application/Vnd.Apple.MpegURL; charset=utf-8", "video/mp2t", AdaptiveStreamKind.HLS),
            Triple("application/dash+xml", "video/mp4", AdaptiveStreamKind.DASH)
        )
        manifests.forEach { (inputMime, outputMime, kind) ->
            val initial = task(kind.name, DownloadStatus.RETRY_WAIT).copy(
                sourceUrl = sourceUrl,
                resolvedUrl = sourceUrl,
                mimeType = outputMime,
                adaptiveStreamKind = MediaUrlClassifier.adaptiveStreamKind(sourceUrl, inputMime)
            )
            dao.upsert(initial.toEntity())

            val retry = requireNotNull(dao.get(initial.id)).toDomain().copy(status = DownloadStatus.QUEUED)
            assertEquals(outputMime, retry.mimeType)
            assertEquals(kind, retry.adaptiveStreamKind)
            assertEquals(kind, MediaUrlClassifier.adaptiveStreamKind(retry))
        }
    }

    @Test
    fun vaulted_rows_are_observable_and_are_excluded_from_public_completed_feed() = runTest {
        val dao = database.downloadDao()
        dao.upsert(task("a", DownloadStatus.COMPLETED).copy(vaulted = true).toEntity())
        dao.upsert(task("b", DownloadStatus.COMPLETED).toEntity())

        // The vault projection only carries flagged rows, newest first.
        assertEquals(listOf("a"), dao.observeVaulted().first().map { it.id })
        assertEquals(true, dao.get("a")!!.vaulted)
        assertEquals(false, dao.get("b")!!.vaulted)
        assertEquals(listOf("b"), dao.observeCompleted().first().map { it.id })
    }

    /**
     * Per-version matrix: a real v1 layout is advanced to each start version
     * with the production migration objects, then Room must complete the rest
     * and validate the final schema. This catches a migration that only works
     * when entered from v3.
     */
    @Test
    fun migration_matrix_reaches_current_schema_from_every_legacy_version() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val migrations = listOf(
            DatabaseModule.MIGRATION_1_2,
            DatabaseModule.MIGRATION_2_3,
            DatabaseModule.MIGRATION_3_4,
            DatabaseModule.MIGRATION_4_5,
            DatabaseModule.MIGRATION_5_6,
            DatabaseModule.MIGRATION_6_7,
            DatabaseModule.MIGRATION_7_8,
            DatabaseModule.MIGRATION_8_9,
            DatabaseModule.MIGRATION_9_10,
            DatabaseModule.MIGRATION_10_11,
            DatabaseModule.MIGRATION_11_12,
            DatabaseModule.MIGRATION_12_13,
            DatabaseModule.MIGRATION_13_14,
            DatabaseModule.MIGRATION_14_15
        )

        for (start in 1..14) {
            val name = "nova-matrix-v$start.db"
            val dbFile = context.getDatabasePath(name)
            dbFile.parentFile?.mkdirs()
            dbFile.delete()

            val raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            raw.execSQL(V1_DOWNLOADS_SCHEMA)
            raw.execSQL(
                "INSERT INTO downloads (`id`, `title`, `source_url`, `resolved_url`, " +
                    "`format`, `quality`, `file_name`, `mime_type`, `destination_path`, " +
                    "`total_bytes`, `downloaded_bytes`, `status`, `etag`, `retry_count`, " +
                    "`created_at`, `updated_at`) VALUES ('legacy', 'Legacy v$start', " +
                    "'https://cdn.example.com/legacy.mp4', " +
                    "'https://cdn.example.com/legacy.mp4', 'MP4', '1080p', " +
                    "'legacy.mp4', 'video/mp4', '/downloads/legacy.mp4', 100, 100, " +
                    "'COMPLETED', 'etag-legacy', 0, 1, 2)"
            )
            raw.execSQL(
                "CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)"
            )
            raw.execSQL(
                "INSERT INTO room_master_table (id, identity_hash) " +
                    "VALUES (42, 'matrix-v$start-identity')"
            )
            raw.version = 1

            // Migrations only call execSQL; a dynamic proxy keeps the test on
            // the production Migration objects without pulling in Room's
            // internal FrameworkSQLiteDatabase type.
            val supported = java.lang.reflect.Proxy.newProxyInstance(
                SupportSQLiteDatabase::class.java.classLoader,
                arrayOf(SupportSQLiteDatabase::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "execSQL" -> raw.execSQL(args[0] as String)
                    "toString" -> "migration-v$start"
                    "hashCode" -> System.identityHashCode(raw)
                    "equals" -> raw === args?.firstOrNull()
                    else -> throw UnsupportedOperationException(
                        "Migration called ${method.name} unexpectedly"
                    )
                }
            } as SupportSQLiteDatabase
            // Advance to the selected start version with the real migrations.
            for (index in 0 until start - 1) {
                migrations[index].migrate(supported)
            }
            raw.version = start
            raw.close()

            val db = Room.databaseBuilder(context, NovaDatabase::class.java, name)
                .addMigrations(*migrations.drop(start - 1).toTypedArray())
                .allowMainThreadQueries()
                .build()
            try {
                val row = db.downloadDao().get("legacy")
                assertNotNull("v$start did not produce the legacy row", row)
                assertEquals(
                    "v$start migrated to the wrong file format",
                    VaultStorageFormat.PLAIN_V1.name,
                    row!!.storageFormat
                )
                assertEquals("v$start plaintext size", 0L, row.plaintextSize)
                assertEquals("v$start request method", "GET", row.requestMethod)
                assertEquals("v$start output profile", OutputProfile.ORIGINAL.name, row.outputProfile)
                assertEquals("v$start post-process", PostProcessState.NONE.name, row.postProcessState)
                assertTrue("v$start visibility", row.visibleInDownloads)
                assertNull("v$start page url", row.pageUrl)
                assertNull("v$start audio url", row.audioUrl)
                assertNull("v$start wait reason", row.waitReason)
                assertNull("v$start content sha256", row.contentSha256)
                assertEquals("v$start artist", "", row.artist)
                assertNull("v$start thumb url", row.thumbUrl)
                assertNull("v$start audio bitrate", row.audioBitrateKbps)
                assertNull("v$start burn subtitle", row.burnSubtitleUrl)
                assertEquals("v$start album", "", row.album)
                assertEquals("v$start release year", "", row.releaseYear)
                assertNull("v$start track number", row.trackNumber)
                assertEquals("Legacy v$start", row.title)
                assertEquals(100L, row.totalBytes)
            } finally {
                db.close()
                dbFile.delete()
            }
        }
    }

    @Test
    fun migration_3_to_4_opens_a_legacy_database_and_backfills_the_vault_flag() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("nova-migration-v3.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        // Hand-built v3 database: exactly the schema Room shipped before
        // `vaulted` existed (all pre-vault columns, no flag).
        val raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        raw.execSQL(
            "CREATE TABLE `downloads` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`source_url` TEXT NOT NULL, `resolved_url` TEXT NOT NULL, `page_url` TEXT, " +
                "`audio_url` TEXT, `format` TEXT NOT NULL, `quality` TEXT NOT NULL, " +
                "`file_name` TEXT NOT NULL, `mime_type` TEXT NOT NULL, " +
                "`destination_path` TEXT NOT NULL, `total_bytes` INTEGER NOT NULL, " +
                "`downloaded_bytes` INTEGER NOT NULL, `status` TEXT NOT NULL, `etag` TEXT, " +
                "`last_modified` TEXT, `retry_count` INTEGER NOT NULL, `error_code` TEXT, " +
                "`error` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))"
        )
        raw.execSQL(
            "INSERT INTO downloads (`id`, `title`, `source_url`, `resolved_url`, `format`, " +
                "`quality`, `file_name`, `mime_type`, `destination_path`, `total_bytes`, " +
                "`downloaded_bytes`, `status`, `etag`, `retry_count`, `created_at`, " +
                "`updated_at`) VALUES ('legacy', 'Legacy row', " +
                "'https://cdn.example.com/legacy.mp4', 'https://cdn.example.com/legacy.mp4', " +
                "'MP4', '1080p', 'legacy.mp4', 'video/mp4', '/downloads/legacy.mp4', 100, " +
                "100, 'COMPLETED', 'etag-legacy', 0, 1, 2)"
        )
        raw.execSQL(
            "CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)"
        )
        raw.execSQL(
            "INSERT INTO room_master_table (id, identity_hash) VALUES (42, 'legacy-v3-identity')"
        )
        raw.version = 3
        raw.close()

        // Reopening with the current schema runs the migration chain and then
        // validates the result against the expected schema — a migration that
        // forgot a column (or mistyped it) throws instead of passing silently.
        val migrated = Room.databaseBuilder(context, NovaDatabase::class.java, "nova-migration-v3.db")
            .addMigrations(
                DatabaseModule.MIGRATION_3_4,
                DatabaseModule.MIGRATION_4_5,
                DatabaseModule.MIGRATION_5_6,
                DatabaseModule.MIGRATION_6_7,
                DatabaseModule.MIGRATION_7_8,
                DatabaseModule.MIGRATION_8_9,
                DatabaseModule.MIGRATION_9_10,
                DatabaseModule.MIGRATION_10_11,
                DatabaseModule.MIGRATION_11_12,
                DatabaseModule.MIGRATION_12_13,
                DatabaseModule.MIGRATION_13_14,
                DatabaseModule.MIGRATION_14_15
            )
            .allowMainThreadQueries()
            .build()
        try {
            val dao = migrated.downloadDao()
            val legacy = dao.get("legacy")
            assertNotNull(legacy)
            // History survives the migration; existing rows backfill to 0.
            assertEquals(false, legacy!!.vaulted)
            // A v3 row has no wait reason: the nullable column stays null.
            assertNull(legacy.waitReason)
            assertNull(legacy.adaptiveStreamKind)
            assertEquals("GET", legacy.requestMethod)
            assertNull(legacy.requestBody)
            assertNull(legacy.requestHeadersJson)
            assertEquals(OutputProfile.ORIGINAL.name, legacy.outputProfile)
            assertEquals(PostProcessState.NONE.name, legacy.postProcessState)
            assertNull(legacy.conversionSourcePath)
            assertEquals(true, legacy.visibleInDownloads)
            assertNull(legacy.preVaultVisibleInDownloads)
            // v11 backfills the encrypted-vault columns: every row that
            // existed before B1 is a plaintext V1 item with no recorded
            // plaintext size.
            assertEquals(VaultStorageFormat.PLAIN_V1.name, legacy.storageFormat)
            assertEquals(0L, legacy.plaintextSize)
            val legacyHls = legacy.toDomain().copy(
                resolvedUrl = "https://cdn.example.com/legacy.m3u8?token=123",
                mimeType = "video/mp2t"
            )
            assertEquals(AdaptiveStreamKind.HLS, MediaUrlClassifier.adaptiveStreamKind(legacyHls))
            assertEquals("Legacy row", legacy.title)
            assertEquals("", legacy.artist)
            assertNull(legacy.thumbUrl)
            assertNull(legacy.audioBitrateKbps)
            assertNull(legacy.burnSubtitleUrl)
            assertEquals(100L, legacy.totalBytes)
            assertEquals("etag-legacy", legacy.etag)

            // The new column is usable end to end: flag the row, observe it.
            dao.upsert(legacy.copy(vaulted = true))
            assertEquals(listOf("legacy"), dao.observeVaulted().first().map { it.id })
        } finally {
            migrated.close()
            dbFile.delete()
        }
    }
}

/** Exactly the columns Room shipped at database version 1. */
private const val V1_DOWNLOADS_SCHEMA =
    "CREATE TABLE `downloads` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
        "`source_url` TEXT NOT NULL, `resolved_url` TEXT NOT NULL, `format` TEXT NOT NULL, " +
        "`quality` TEXT NOT NULL, `file_name` TEXT NOT NULL, `mime_type` TEXT NOT NULL, " +
        "`destination_path` TEXT NOT NULL, `total_bytes` INTEGER NOT NULL, " +
        "`downloaded_bytes` INTEGER NOT NULL, `status` TEXT NOT NULL, `etag` TEXT, " +
        "`last_modified` TEXT, `retry_count` INTEGER NOT NULL, `error_code` TEXT, " +
        "`error` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, " +
        "PRIMARY KEY(`id`))"
