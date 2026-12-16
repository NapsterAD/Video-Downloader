package com.nova.downloader

import android.content.Context
import android.os.Environment
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.common.PublishedMedia
import com.nova.downloader.core.common.PublicMediaPublisher
import com.nova.downloader.core.database.NovaDatabase
import com.nova.downloader.core.database.toDomain
import com.nova.downloader.core.database.toEntity
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.VaultStorageFormat
import com.nova.downloader.core.vault.EncryptedVaultRepository
import com.nova.downloader.core.vault.FileVaultPinLockout
import com.nova.downloader.core.vault.VaultAuthMode
import com.nova.downloader.core.vault.VaultAvailableBytesProvider
import com.nova.downloader.core.vault.VaultBackupExportResult
import com.nova.downloader.core.vault.VaultBackupRestoreResult
import com.nova.downloader.core.vault.VaultFailureReason
import com.nova.downloader.core.vault.VaultGalleryImportResult
import com.nova.downloader.core.vault.VaultImportItemStatus
import com.nova.downloader.core.vault.VaultKeystoreFactory
import com.nova.downloader.core.vault.VaultPinChangeResult
import com.nova.downloader.core.vault.VaultPinMixerFactory
import com.nova.downloader.core.vault.VaultRecoveryResult
import com.nova.downloader.core.vault.VaultResult
import com.nova.downloader.core.vault.VaultSecureLock
import com.nova.downloader.core.vault.VaultSession
import com.nova.downloader.core.vault.VaultSetupResult
import com.nova.downloader.core.vault.VaultState
import com.nova.downloader.core.vault.VaultStorage
import com.nova.downloader.core.vault.VaultUnlockResult
import com.nova.downloader.core.vault.crypto.RecoveryCode
import com.nova.downloader.core.vault.crypto.VaultFileAad
import com.nova.downloader.core.vault.crypto.VaultFileCipher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * B1 engine: real streaming encryption against Robolectric storage and an
 * in-memory Room database. The Keystore is substituted with the pure-JVM
 * AES-GCM wrapper; the AndroidKeyStore wrapper itself is device-only.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EncryptedVaultRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: NovaDatabase
    private lateinit var session: VaultSession
    private lateinit var wrapper: AesGcmTestKeyWrapper
    private lateinit var mixer: HmacTestPinMixer
    private lateinit var publisher: RecordingPublisher
    private val createdPublicFiles = mutableListOf<File>()

    private val plaintext = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, NovaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        session = VaultSession()
        wrapper = AesGcmTestKeyWrapper()
        mixer = HmacTestPinMixer()
        publisher = RecordingPublisher()
        File(context.noBackupFilesDir, "vault").deleteRecursively()
        File(context.filesDir, "vault").deleteRecursively()
    }

    @After
    fun tearDown() {
        database.close()
        createdPublicFiles.forEach { it.delete() }
        File(publicRoot(), "legacy.mp4").delete()
        File(context.noBackupFilesDir, "vault").deleteRecursively()
        File(context.filesDir, "vault").deleteRecursively()
    }

    private fun repository(
        secureLock: Boolean = true,
        keystoreWrapper: com.nova.downloader.core.vault.crypto.VaultKeyWrapper = wrapper,
        pinMixer: com.nova.downloader.core.vault.crypto.VaultPinMixer = mixer,
        keystoreWithAlias: ((Boolean, String?) -> com.nova.downloader.core.vault.crypto.VaultKeyWrapper)? = null,
        availableBytes: Long = 10L * 1024L * 1024L * 1024L,
        clockMillis: () -> Long = System::currentTimeMillis
    ) = EncryptedVaultRepository(
        context = context,
        dao = database.downloadDao(),
        publicMediaPublisher = publisher,
        session = session,
        keystoreFactory = if (keystoreWithAlias != null) {
            VaultKeystoreFactory.withAlias(keystoreWithAlias)
        } else {
            VaultKeystoreFactory { keystoreWrapper }
        },
        secureLock = VaultSecureLock { secureLock },
        pinLockout = FileVaultPinLockout(VaultStorage(context).pinLockout, clockMillis),
        pinMixerFactory = VaultPinMixerFactory { pinMixer },
        availableBytesProvider = VaultAvailableBytesProvider { availableBytes }
    )

    @Suppress("DEPRECATION")
    private fun publicRoot(): File =
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            "Nova"
        ).apply { mkdirs() }

    private fun encryptedRoot(): File = File(context.noBackupFilesDir, "vault")

    private fun ciphertext(id: String): File =
        File(File(encryptedRoot(), "files"), "$id.nova")

    private fun seedPublic(name: String, bytes: ByteArray = plaintext): File {
        val file = File(publicRoot(), name).apply {
            writeBytes(bytes)
            createdPublicFiles += this
        }
        return file
    }

    private fun completedTask(id: String, path: String) = DownloadTask(
        id = id,
        title = "Clip $id",
        sourceUrl = "https://cdn.example.com/$id.mp4",
        format = "MP4",
        quality = "1080p",
        totalBytes = plaintext.size.toLong(),
        downloadedBytes = plaintext.size.toLong(),
        status = DownloadStatus.COMPLETED,
        fileName = File(path).name,
        mimeType = "video/mp4",
        destinationPath = path
    )

    private suspend fun seedRow(task: DownloadTask) =
        database.downloadDao().upsert(task.toEntity())

    private suspend fun setUpVault(repo: EncryptedVaultRepository): String {
        val result = repo.setUpVault()
        assertTrue("setup failed: $result", result is VaultSetupResult.Created)
        return (result as VaultSetupResult.Created).recoveryCode
    }

    @Test
    fun setup_creates_the_envelope_unlocks_the_session_and_returns_a_recovery_code() = runTest {
        val repo = repository()

        assertEquals(VaultState.UNINITIALIZED, repo.status().state)
        val code = setUpVault(repo)

        assertEquals(RecoveryCode.CODE_CHARS, RecoveryCode.normalize(code).length)
        assertEquals(VaultState.READY, repo.status().state)
        assertTrue(session.isUnlocked())
        assertTrue(File(encryptedRoot(), "envelope.v1").isFile)
        // The recovery code is display-once: it must not be stored anywhere
        // in plaintext next to the envelope.
        assertFalse(File(encryptedRoot(), "envelope.v1").readText().contains(code))
    }

    @Test
    fun setup_is_refused_without_a_secure_lock_and_creates_nothing() = runTest {
        val repo = repository(secureLock = false)

        val result = repo.setUpVault()

        assertEquals(
            VaultFailureReason.NO_SECURE_LOCK,
            (result as VaultSetupResult.Failed).reason
        )
        assertFalse(File(encryptedRoot(), "envelope.v1").exists())
        assertEquals(VaultState.UNINITIALIZED, repo.status().state)
    }

    @Test
    fun move_encrypts_to_a_new_file_commits_room_and_only_then_deletes_plaintext() = runTest {
        val source = seedPublic("enc-move-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        val originalPath = source.absolutePath

        val result = repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        assertEquals(VaultResult.Success, result)
        assertFalse(File(originalPath).exists())
        val stored = ciphertext("a")
        assertTrue(stored.isFile)
        assertFalse(stored.readBytes().contentEquals(plaintext))
        assertEquals(listOf(originalPath), publisher.removed)

        val row = database.downloadDao().get("a")!!
        assertTrue(row.vaulted)
        assertFalse(row.visibleInDownloads)
        assertEquals(VaultStorageFormat.ENC_V1.name, row.storageFormat)
        assertEquals(plaintext.size.toLong(), row.plaintextSize)
        assertEquals(stored.absolutePath, row.destinationPath)

        val check = File(context.cacheDir, "enc-check-${UUID.randomUUID()}.bin")
        try {
            VaultFileCipher.decrypt(
                session.currentAead()!!,
                stored,
                check,
                VaultFileAad.forFile("a")
            )
            assertArrayEquals(plaintext, check.readBytes())
        } finally {
            check.delete()
        }
    }

    @Test
    fun locked_move_returns_locked_and_the_session_reopens_with_the_keystore() = runTest {
        val source = seedPublic("enc-locked-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        repo.lock()

        assertEquals(
            VaultResult.Locked,
            repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        )
        assertTrue(source.exists())

        assertEquals(VaultUnlockResult.Unlocked(repairedKeystore = false), repo.unlockWithKeystore())
        assertEquals(
            VaultResult.Success,
            repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        )
    }

    @Test
    fun recovery_code_unlocks_and_rewrites_an_unusable_keystore_slot() = runTest {
        val repo = repository()
        val code = setUpVault(repo)
        repo.lock()

        assertEquals(
            VaultUnlockResult.WrongRecoveryCode,
            repo.unlockWithRecoveryCode("WRONG-CODE".toCharArray())
        )

        val result = repo.unlockWithRecoveryCode(code.toCharArray())

        assertEquals(VaultUnlockResult.Unlocked(repairedKeystore = true), result)
        assertTrue(session.isUnlocked())
        repo.lock()
        assertEquals(VaultUnlockResult.Unlocked(repairedKeystore = false), repo.unlockWithKeystore())
    }

    @Test
    fun verify_recovery_code_checks_without_unlocking_the_session() = runTest {
        val repo = repository()
        val code = setUpVault(repo)
        repo.lock()

        assertEquals(VaultRecoveryResult.Verified, repo.verifyRecoveryCode(code.toCharArray()))
        assertFalse("verification must not unlock", session.isUnlocked())
        assertEquals(
            VaultRecoveryResult.WrongCode,
            repo.verifyRecoveryCode("WRONG-CODE".toCharArray())
        )
    }

    @Test
    fun regenerate_recovery_code_replaces_only_the_recovery_slot() = runTest {
        val repo = repository()
        val oldCode = setUpVault(repo)
        val storage = VaultStorage(context)
        val before = requireNotNull(storage.envelope.read())

        val result = repo.regenerateRecoveryCode()

        assertTrue(result is VaultRecoveryResult.Replaced)
        val newCode = (result as VaultRecoveryResult.Replaced).recoveryCode
        assertNotEquals(oldCode, newCode)
        val after = requireNotNull(storage.envelope.read())
        assertArrayEquals(before.keystoreWrappedKeyset, after.keystoreWrappedKeyset)
        assertFalse(before.recoveryWrappedKeyset.contentEquals(after.recoveryWrappedKeyset))

        assertEquals(VaultRecoveryResult.Verified, repo.verifyRecoveryCode(newCode.toCharArray()))
        assertEquals(
            VaultRecoveryResult.WrongCode,
            repo.verifyRecoveryCode(oldCode.toCharArray())
        )

        repo.lock()
        assertEquals(
            VaultUnlockResult.WrongRecoveryCode,
            repo.unlockWithRecoveryCode(oldCode.toCharArray())
        )
        assertTrue(repo.unlockWithRecoveryCode(newCode.toCharArray()) is VaultUnlockResult.Unlocked)
    }

    @Test
    fun regenerate_is_refused_while_locked_and_keeps_the_old_code() = runTest {
        val repo = repository()
        val code = setUpVault(repo)
        repo.lock()

        assertEquals(
            VaultRecoveryResult.Failed(VaultFailureReason.LOCKED),
            repo.regenerateRecoveryCode()
        )
        assertEquals(VaultRecoveryResult.Verified, repo.verifyRecoveryCode(code.toCharArray()))
    }

    @Test
    fun restore_decrypts_back_to_public_storage_and_clears_the_vault_record() = runTest {
        val source = seedPublic("enc-restore-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        val result = repo.restore("a")

        assertEquals(VaultResult.Success, result)
        val restored = File(source.absolutePath)
        assertArrayEquals(plaintext, restored.readBytes())
        assertFalse(ciphertext("a").exists())
        assertEquals(listOf(restored.absolutePath), publisher.scanned)

        val row = database.downloadDao().get("a")!!
        assertFalse(row.vaulted)
        assertTrue(row.visibleInDownloads)
        assertEquals(VaultStorageFormat.PLAIN_V1.name, row.storageFormat)
        assertEquals(0L, row.plaintextSize)
        assertEquals(restored.absolutePath, row.destinationPath)
    }

    @Test
    fun restore_never_overwrites_an_existing_public_file() = runTest {
        val name = "enc-collision-${UUID.randomUUID()}.mp4"
        val source = seedPublic(name)
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        val original = byteArrayOf(9, 9, 9)
        File(source.absolutePath).writeBytes(original)

        val result = repo.restore("a")

        assertEquals(VaultResult.Success, result)
        val row = database.downloadDao().get("a")!!
        assertEquals(name.substringBeforeLast('.') + " (2).mp4", row.fileName)
        assertArrayEquals(original, File(source.absolutePath).readBytes())
        val restored = File(publicRoot(), row.fileName)
        createdPublicFiles += restored
        assertArrayEquals(plaintext, restored.readBytes())
    }

    @Test
    fun failed_restore_removes_public_leftovers_and_keeps_the_ciphertext() = runTest {
        val source = seedPublic("enc-bad-restore-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        val corrupt = ciphertext("a").readBytes()
        corrupt[corrupt.lastIndex] = (corrupt.last() + 1).toByte()
        ciphertext("a").writeBytes(corrupt)

        val result = repo.restore("a")

        assertTrue(result is VaultResult.CopyFailed)
        assertFalse(File(source.absolutePath).exists())
        assertFalse(File(publicRoot(), ".a.nova-restore").exists())
        assertEquals(emptyList<String>(), publisher.scanned)
        assertTrue(ciphertext("a").isFile)
        val row = database.downloadDao().get("a")!!
        assertTrue(row.vaulted)
        assertEquals(VaultStorageFormat.ENC_V1.name, row.storageFormat)
        assertEquals(plaintext.size.toLong(), row.plaintextSize)
        assertEquals(emptyList<File>(), File(encryptedRoot(), "journal").listFiles()?.toList().orEmpty())
    }

    @Test
    fun legacy_plaintext_items_migrate_one_by_one_and_are_counted_until_done() = runTest {
        val legacyDir = File(context.filesDir, "vault").apply { mkdirs() }
        val legacy = File(legacyDir, "legacy.mp4").apply { writeBytes(plaintext) }
        seedRow(
            completedTask("a", legacy.absolutePath).copy(
                vaulted = true,
                visibleInDownloads = false,
                preVaultVisibleInDownloads = true
            )
        )
        val repo = repository()
        assertEquals(1, repo.status().legacyPlainCount)
        setUpVault(repo)

        val result = repo.migrateLegacyItems()

        assertTrue(result.isComplete)
        assertEquals(1, result.migrated)
        assertFalse(legacy.exists())
        assertTrue(ciphertext("a").isFile)
        assertEquals(0, repo.status().legacyPlainCount)
        val row = database.downloadDao().get("a")!!
        assertEquals(VaultStorageFormat.ENC_V1.name, row.storageFormat)
        assertEquals(plaintext.size.toLong(), row.plaintextSize)
        assertTrue(row.vaulted)
        assertFalse(row.visibleInDownloads)
    }

    @Test
    fun legacy_plaintext_items_stay_readable_before_setup() = runTest {
        val legacyDir = File(context.filesDir, "vault").apply { mkdirs() }
        val legacy = File(legacyDir, "legacy.mp4").apply { writeBytes(plaintext) }
        seedRow(
            completedTask("a", legacy.absolutePath).copy(
                vaulted = true,
                visibleInDownloads = false
            )
        )
        val repo = repository()

        assertEquals(VaultState.UNINITIALIZED, repo.status().state)
        assertEquals(VaultResult.Success, repo.restore("a"))
        assertArrayEquals(plaintext, File(publicRoot(), "legacy.mp4").readBytes())
        assertFalse(database.downloadDao().get("a")!!.vaulted)
    }

    @Test
    fun corrupt_envelope_is_broken_and_reset_only() = runTest {
        val repo = repository()
        setUpVault(repo)
        val source = seedPublic("enc-broken-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        repo.lock()
        File(encryptedRoot(), "envelope.v1").writeText("not a NOVAENV1 envelope")

        assertEquals(VaultState.BROKEN, repo.status().state)
        assertEquals(VaultUnlockResult.Failed(VaultFailureReason.BROKEN), repo.unlockWithKeystore())

        assertTrue(repo.resetEncryptedVault())

        assertEquals(VaultState.UNINITIALIZED, repo.status().state)
        assertFalse(File(encryptedRoot(), "envelope.v1").exists())
        assertFalse(ciphertext("a").exists())
        assertNull(database.downloadDao().get("a"))
    }

    @Test
    fun reset_keeps_legacy_plaintext_rows_and_files() = runTest {
        val legacyDir = File(context.filesDir, "vault").apply { mkdirs() }
        val legacy = File(legacyDir, "legacy.mp4").apply { writeBytes(plaintext) }
        seedRow(
            completedTask("legacy", legacy.absolutePath).copy(
                vaulted = true,
                visibleInDownloads = false
            )
        )
        val repo = repository()
        setUpVault(repo)
        File(encryptedRoot(), "envelope.v1").writeText("broken")

        assertTrue(repo.resetEncryptedVault())

        assertTrue(legacy.exists())
        assertTrue(database.downloadDao().get("legacy")!!.vaulted)
        assertEquals(VaultState.UNINITIALIZED, repo.status().state)
        assertEquals(1, repo.status().legacyPlainCount)
    }

    @Test
    fun reconcile_finishes_a_committed_move_whose_plaintext_delete_was_interrupted() = runTest {
        val source = seedPublic("enc-reconcile-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        // Simulate a kill between the Room commit and the plaintext delete:
        // the public source reappears and a journal still names the move.
        File(source.absolutePath).writeBytes(plaintext)
        val storage = VaultStorage(context)
        storage.ensureDirectories()
        val journal = storage.writeJournal(
            "a",
            File(source.absolutePath),
            ciphertext("a"),
            VaultStorage.MODE_ENCRYPT
        )
        assertTrue(journal != null && journal.exists())

        repo.reconcile()

        assertFalse(File(source.absolutePath).exists())
        assertFalse(journal!!.exists())
        assertTrue(ciphertext("a").isFile)
        assertEquals(VaultStorageFormat.ENC_V1.name, database.downloadDao().get("a")!!.storageFormat)
    }

    @Test
    fun reconcile_discards_an_uncommitted_ciphertext_and_keeps_the_plaintext() = runTest {
        val source = seedPublic("enc-uncommitted-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        val storage = VaultStorage(context)
        storage.ensureDirectories()
        val destination = ciphertext("a").apply { writeBytes(byteArrayOf(7, 7, 7)) }
        storage.writeJournal(
            "a",
            File(source.absolutePath),
            destination,
            VaultStorage.MODE_ENCRYPT
        )

        repo.reconcile()

        assertTrue(source.exists())
        assertFalse(destination.exists())
        assertFalse(database.downloadDao().get("a")!!.vaulted)
    }

    @Test
    fun delete_removes_ciphertext_and_row_even_while_locked() = runTest {
        val source = seedPublic("enc-delete-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        repo.lock()

        repo.deleteVaulted("a")

        assertNull(database.downloadDao().get("a"))
        assertFalse(ciphertext("a").exists())
    }

    @Test
    fun locked_restore_returns_locked_without_touching_files() = runTest {
        val source = seedPublic("enc-locked-restore-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        repo.lock()

        assertEquals(VaultResult.Locked, repo.restore("a"))
        assertTrue(ciphertext("a").isFile)
        assertTrue(database.downloadDao().get("a")!!.vaulted)
    }

    @Test
    fun lock_drops_the_keyset_and_every_registered_playback_handle() = runTest {
        val source = seedPublic("enc-playback-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        assertTrue(
            session.registerPlayback(
                taskId = "a",
                ciphertext = ciphertext("a"),
                aad = VaultFileAad.forFile("a"),
                plaintextLength = plaintext.size.toLong()
            )
        )
        assertTrue(session.playbackEntry("a") != null)

        repo.lock()

        assertEquals(com.nova.downloader.core.vault.VaultSessionState.LOCKED, session.state.value)
        assertNull(session.currentAead())
        assertNull(session.playbackEntry("a"))
    }

    @Test
    fun missing_envelope_with_encrypted_rows_is_broken_and_reset_only() = runTest {
        val source = seedPublic("enc-lost-envelope-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        repo.lock()
        File(encryptedRoot(), "envelope.v1").delete()

        assertEquals(VaultState.BROKEN, repo.status().state)
        assertEquals(
            VaultFailureReason.BROKEN,
            (repo.setUpVault() as VaultSetupResult.Failed).reason
        )
        assertFalse(File(encryptedRoot(), "envelope.v1").exists())

        assertTrue(repo.resetEncryptedVault())
        assertNull(database.downloadDao().get("a"))
        assertFalse(ciphertext("a").exists())
        assertEquals(VaultState.UNINITIALIZED, repo.status().state)
    }

    @Test
    fun move_survives_a_media_scanner_failure_after_the_database_commit() = runTest {
        val source = seedPublic("enc-scanner-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        publisher.throwOnRemove = true

        val result = repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        assertEquals(VaultResult.Success, result)
        assertFalse(source.exists())
        assertTrue(ciphertext("a").isFile)
        val row = database.downloadDao().get("a")!!
        assertTrue(row.vaulted)
        assertEquals(VaultStorageFormat.ENC_V1.name, row.storageFormat)
    }

    @Test
    fun restore_survives_a_media_scanner_failure_after_the_database_commit() = runTest {
        val source = seedPublic("enc-restore-scan-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository()
        setUpVault(repo)
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        publisher.throwOnScan = true

        val result = repo.restore("a")

        assertEquals(VaultResult.Success, result)
        assertFalse(ciphertext("a").exists())
        val row = database.downloadDao().get("a")!!
        assertFalse(row.vaulted)
        val restored = File(publicRoot(), row.fileName)
        createdPublicFiles += restored
        assertArrayEquals(plaintext, restored.readBytes())
    }

    @Test
    fun pin_setup_succeeds_without_device_lock_and_encrypts_files() = runTest {
        val source = seedPublic("pin-no-lock-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository(secureLock = false)

        val setup = repo.setUpVaultWithPin("258014".toCharArray())
        assertTrue(setup is VaultSetupResult.Created)
        val recoveryCode = (setup as VaultSetupResult.Created).recoveryCode

        val status = repo.status()
        assertEquals(VaultState.READY, status.state)
        assertEquals(VaultAuthMode.PIN_V2, status.authMode)
        assertTrue(session.isUnlocked())
        assertFalse(File(encryptedRoot(), "envelope.v1").readText().contains(recoveryCode))

        assertEquals(VaultResult.Success, repo.moveToVault(database.downloadDao().get("a")!!.toDomain()))
        repo.lock()
        assertFalse(session.isUnlocked())

        assertTrue(repo.unlockWithPin("258014".toCharArray()) is VaultUnlockResult.Unlocked)
        assertTrue(session.isUnlocked())
        assertEquals(VaultResult.Success, repo.restore("a"))
        val restored = File(source.absolutePath)
        assertArrayEquals(plaintext, restored.readBytes())
    }

    @Test
    fun wrong_pin_enforces_lockout_and_resets_after_cooldown_and_unlock() = runTest {
        var now = 100_000L
        val repo = repository(secureLock = false, clockMillis = { now })
        repo.setUpVaultWithPin("123456".toCharArray())
        repo.lock()

        repeat(4) { attempt ->
            val result = repo.unlockWithPin("000000".toCharArray())
            assertTrue(result is VaultUnlockResult.WrongPin)
            assertEquals(attempt + 1, (result as VaultUnlockResult.WrongPin).failedAttempts)
            assertEquals(0L, result.remainingCooldownMillis)
        }

        val fifth = repo.unlockWithPin("000000".toCharArray()) as VaultUnlockResult.WrongPin
        assertEquals(5, fifth.failedAttempts)
        assertEquals(30_000L, fifth.remainingCooldownMillis)

        val blocked = repo.unlockWithPin("123456".toCharArray())
        assertTrue(blocked is VaultUnlockResult.LockedOut)
        assertFalse(session.isUnlocked())

        now += 30_000L
        assertEquals(VaultUnlockResult.Unlocked(), repo.unlockWithPin("123456".toCharArray()))
        assertEquals(0, repo.pinLockoutStatus().failedAttempts)
    }

    @Test
    fun missing_keystore_on_pin_unlock_asks_for_recovery_without_charging_pin_retries() = runTest {
        val unavailableKey = object : com.nova.downloader.core.vault.crypto.VaultKeyWrapper {
            override val alias: String = com.nova.downloader.core.vault.crypto.VaultCrypto.PIN_KEYSTORE_ALIAS
            override fun isAvailable(): Boolean = false
            override fun wrap(plaintext: ByteArray, aad: ByteArray) = wrapper.wrap(plaintext, aad)
            override fun unwrap(wrapped: com.nova.downloader.core.vault.crypto.WrappedKey, aad: ByteArray) =
                wrapper.unwrap(wrapped, aad)
        }
        val repoSetup = repository(secureLock = false)
        val created = repoSetup.setUpVaultWithPin("654321".toCharArray()) as VaultSetupResult.Created
        repoSetup.lock()

        val repoMissingKs = repository(secureLock = false, keystoreWrapper = unavailableKey)
        assertEquals(VaultUnlockResult.NeedsRecoveryCode, repoMissingKs.unlockWithPin("654321".toCharArray()))
        assertEquals(0, repoMissingKs.pinLockoutStatus().failedAttempts)

        val recovered = repoSetup.unlockWithRecoveryAndResetPin(
            code = created.recoveryCode.toCharArray(),
            newPin = "111222".toCharArray()
        )
        assertEquals(VaultUnlockResult.Unlocked(repairedKeystore = true), recovered)
        repoSetup.lock()
        assertEquals(VaultUnlockResult.Unlocked(), repoSetup.unlockWithPin("111222".toCharArray()))
    }

    @Test
    fun change_pin_and_regenerate_recovery_work_cleanly() = runTest {
        val repo = repository(secureLock = false)
        val created = repo.setUpVaultWithPin("111111".toCharArray()) as VaultSetupResult.Created

        assertEquals(
            VaultPinChangeResult.Changed,
            repo.changePin("111111".toCharArray(), "222222".toCharArray())
        )
        assertEquals(
            VaultRecoveryResult.Verified,
            repo.verifyRecoveryCode(created.recoveryCode.toCharArray())
        )
        val replaced = repo.regenerateRecoveryCodeWithPin("222222".toCharArray())
        assertTrue(replaced is VaultRecoveryResult.Replaced)
        assertEquals(
            VaultRecoveryResult.WrongCode,
            repo.verifyRecoveryCode(created.recoveryCode.toCharArray())
        )
    }

    @Test
    fun upgrade_v1_credential_vault_to_v2_pin_keeps_existing_files_readable() = runTest {
        val source = seedPublic("upgrade-v1-${UUID.randomUUID()}.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = repository(secureLock = true)
        setUpVault(repo)
        assertEquals(VaultResult.Success, repo.moveToVault(database.downloadDao().get("a")!!.toDomain()))
        assertEquals(VaultAuthMode.DEVICE_CREDENTIAL_V1, repo.status().authMode)

        val upgraded = repo.upgradeCredentialVaultToPin("987654".toCharArray())
        assertTrue(upgraded is VaultSetupResult.Created)
        assertEquals(VaultAuthMode.PIN_V2, repo.status().authMode)
        repo.lock()
        assertEquals(VaultUnlockResult.Unlocked(), repo.unlockWithPin("987654".toCharArray()))
        assertEquals(VaultResult.Success, repo.restore("a"))
        assertArrayEquals(plaintext, File(source.absolutePath).readBytes())
    }

    @Test
    fun missing_hmac_mixer_asks_for_recovery_without_charging_pin_retries() = runTest {
        val unavailableMixer = object : com.nova.downloader.core.vault.crypto.VaultPinMixer {
            override val alias: String = com.nova.downloader.core.vault.crypto.VaultCrypto.PIN_HMAC_ALIAS
            override fun isAvailable(): Boolean = false
            override fun mix(pinBytes: ByteArray, context: ByteArray): ByteArray = ByteArray(32)
        }
        val repoSetup = repository(secureLock = false)
        repoSetup.setUpVaultWithPin("654321".toCharArray())
        repoSetup.lock()

        val repoMissingMixer = repository(secureLock = false, pinMixer = unavailableMixer)
        assertEquals(VaultUnlockResult.NeedsRecoveryCode, repoMissingMixer.unlockWithPin("654321".toCharArray()))
        assertEquals(0, repoMissingMixer.pinLockoutStatus().failedAttempts)
    }

    @Test
    fun ten_wrong_pins_escalate_to_l1_or_l2_recovery_and_unlock_with_l1_resets_pin() = runTest {
        var now = 200_000L
        val l1Wrapper = AesGcmTestKeyWrapper(alias = com.nova.downloader.core.vault.crypto.VaultCrypto.L1_KEYSTORE_ALIAS)
        val repo = repository(
            secureLock = true,
            keystoreWithAlias = { requireAuth, alias ->
                if (requireAuth && alias == com.nova.downloader.core.vault.crypto.VaultCrypto.L1_KEYSTORE_ALIAS) l1Wrapper else wrapper
            },
            clockMillis = { now }
        )
        repo.setUpVaultWithPin("123456".toCharArray())
        assertTrue(repo.status().hasL1SystemLock)
        repo.lock()

        repeat(4) { assertTrue(repo.unlockWithPin("000000".toCharArray()) is VaultUnlockResult.WrongPin) }
        assertTrue(repo.unlockWithPin("000000".toCharArray()) is VaultUnlockResult.WrongPin) // 5 (30s)
        now += 30_000L
        assertTrue(repo.unlockWithPin("000000".toCharArray()) is VaultUnlockResult.WrongPin) // 6 (30s)
        now += 30_000L
        assertTrue(repo.unlockWithPin("000000".toCharArray()) is VaultUnlockResult.WrongPin) // 7 (60s)
        now += 60_000L
        assertTrue(repo.unlockWithPin("000000".toCharArray()) is VaultUnlockResult.WrongPin) // 8 (60s)
        now += 60_000L
        assertTrue(repo.unlockWithPin("000000".toCharArray()) is VaultUnlockResult.WrongPin) // 9 (5m)
        now += 300_000L

        assertEquals(VaultUnlockResult.RequiresEscalatedRecovery, repo.unlockWithPin("000000".toCharArray()))
        // Even correct PIN is rejected until L1 or L2 recovery resets it
        assertEquals(VaultUnlockResult.RequiresEscalatedRecovery, repo.unlockWithPin("123456".toCharArray()))

        assertEquals(
            VaultUnlockResult.Unlocked(repairedKeystore = true),
            repo.unlockWithL1AndResetPin("998877".toCharArray())
        )
        assertFalse(repo.pinLockoutStatus().requiresEscalatedRecovery)
        repo.lock()
        assertEquals(VaultUnlockResult.Unlocked(), repo.unlockWithPin("998877".toCharArray()))
    }

    @Test
    fun gallery_import_and_l3_backup_restore_end_to_end_across_fresh_vault() = runTest {
        val repo = repository(secureLock = false)
        val created = repo.setUpVaultWithPin("123123".toCharArray()) as VaultSetupResult.Created

        val photoBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val galleryUri = android.net.Uri.parse("content://nova.gallery.test/photo-1.jpg")
        val shadowResolver = org.robolectric.Shadows.shadowOf(context.contentResolver)
        shadowResolver.registerInputStream(galleryUri, java.io.ByteArrayInputStream(photoBytes))

        val imported = repo.importGalleryMedia(listOf(galleryUri))
        assertEquals(1, imported.imported)
        assertEquals(0, imported.skipped)
        assertEquals(0, imported.failed)
        assertEquals(listOf(galleryUri), imported.committedItems.map { it.uri })
        val row = database.downloadDao().vaultedNow().single()
        assertEquals(VaultStorageFormat.ENC_V1.name, row.storageFormat)
        assertArrayEquals(photoBytes, repo.readDecryptedBytes(row.id))

        val backupOut = java.io.ByteArrayOutputStream()
        val exported = repo.exportEncryptedBackup(backupOut, "123123".toCharArray())
        assertTrue(exported is VaultBackupExportResult.Exported)
        assertEquals(1, (exported as VaultBackupExportResult.Exported).itemCount)

        // Wipe local vault state to simulate a fresh install / new device
        assertTrue(repo.resetEncryptedVault())
        assertEquals(VaultState.UNINITIALIZED, repo.status().state)
        assertTrue(database.downloadDao().vaultedNow().isEmpty())

        val restored = repo.restoreEncryptedBackup(
            input = java.io.ByteArrayInputStream(backupOut.toByteArray()),
            recoveryCode = created.recoveryCode.toCharArray(),
            newPin = "456456".toCharArray()
        )
        assertTrue(restored is VaultBackupRestoreResult.Restored)
        assertEquals(1, (restored as VaultBackupRestoreResult.Restored).itemCount)
        assertEquals(VaultState.READY, repo.status().state)
        assertArrayEquals(photoBytes, repo.readDecryptedBytes(row.id))

        repo.lock()
        assertEquals(VaultUnlockResult.Unlocked(), repo.unlockWithPin("456456".toCharArray()))
        assertEquals(VaultResult.Success, repo.restore(row.id))
        val picturesFile = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "Nova/${database.downloadDao().get(row.id)!!.fileName}"
        )
        createdPublicFiles += picturesFile
        assertArrayEquals(photoBytes, picturesFile.readBytes())
    }

    @Test
    fun batch_50_items_and_duplicate_skip_work_cleanly_with_no_temp_leftovers() = runTest {
        val repo = repository(secureLock = false)
        repo.setUpVaultWithPin("123456".toCharArray())
        val shadowResolver = org.robolectric.Shadows.shadowOf(context.contentResolver)

        val uris = (1..50).map { idx ->
            val uri = android.net.Uri.parse("content://nova.gallery.test/batch-$idx.jpg")
            shadowResolver.registerInputStream(
                uri,
                java.io.ByteArrayInputStream("photo-payload-$idx".toByteArray())
            )
            uri
        }

        val firstBatch = repo.importGalleryMedia(uris)
        assertEquals(50, firstBatch.imported)
        assertEquals(0, firstBatch.skipped)
        assertEquals(0, firstBatch.failed)
        assertEquals(50, database.downloadDao().vaultedNow().size)
        assertTrue(VaultStorage(context).temp.listFiles().orEmpty().isEmpty())

        // Re-importing the exact same content (different URI + same URI) skips all duplicates cleanly
        val dupUri = android.net.Uri.parse("content://nova.gallery.test/reimport-copy-1.jpg")
        shadowResolver.registerInputStream(
            uris.first(),
            java.io.ByteArrayInputStream("photo-payload-1".toByteArray())
        )
        shadowResolver.registerInputStream(
            dupUri,
            java.io.ByteArrayInputStream("photo-payload-1".toByteArray())
        )
        val duplicateRun = repo.importGalleryMedia(listOf(uris.first(), dupUri, dupUri))
        assertEquals(0, duplicateRun.imported)
        assertEquals(3, duplicateRun.skipped)
        assertEquals(
            listOf(
                VaultImportItemStatus.SKIPPED_DUPLICATE,
                VaultImportItemStatus.SKIPPED_DUPLICATE,
                VaultImportItemStatus.SKIPPED_DUPLICATE
            ),
            duplicateRun.itemOutcomes.map { it.status }
        )
        assertEquals(50, database.downloadDao().vaultedNow().size)
    }

    @Test
    fun exif_metadata_heic_raw_survive_encrypt_restore_and_free_space_blocks_4gb_excess() = runTest {
        val repoLowSpace = repository(secureLock = false, availableBytes = 2L * 1024L * 1024L * 1024L)
        repoLowSpace.setUpVaultWithPin("112233".toCharArray())

        val largeUri = android.net.Uri.parse("content://nova.gallery.test/huge-4gb.mp4")
        val cursor = org.robolectric.fakes.RoboCursor().apply {
            setColumnNames(
                listOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE)
            )
            setResults(arrayOf(arrayOf("vacation-4k.mp4", 4_294_967_296L))) // 4 GiB
        }
        val lowSpaceShadow = org.robolectric.Shadows.shadowOf(context.contentResolver)
        lowSpaceShadow.setCursor(largeUri, cursor)

        val blocked = repoLowSpace.importGalleryMedia(listOf(largeUri))
        assertTrue(blocked.insufficientSpace)
        assertEquals(0, blocked.imported)
        assertEquals(1, blocked.failed)
        assertTrue(blocked.requiredBytes > 4_294_967_296L)
        assertTrue(VaultStorage(context).temp.listFiles().orEmpty().isEmpty())

        // EXIF GPS + Camera Model inside JPEG + HEIC + DNG RAW stay verbatim inside ciphertext and restore bit-for-bit
        val repo = repository(secureLock = false)
        val exifPhoto = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte()) +
            "Exif\u0000\u0000Camera:NovaTestPhone;GPS:37.7749N,122.4194W".toByteArray()
        val heicBytes = "ftypheic-sample-payload".toByteArray()
        val rawDngBytes = "II*\u0000RAW-DNG-SENSOR-DATA".toByteArray()

        val u1 = android.net.Uri.parse("content://nova.gallery.test/exif-photo.jpg")
        val u2 = android.net.Uri.parse("content://nova.gallery.test/shot.heic")
        val u3 = android.net.Uri.parse("content://nova.gallery.test/sensor.dng")
        lowSpaceShadow.registerInputStream(u1, java.io.ByteArrayInputStream(exifPhoto))
        lowSpaceShadow.registerInputStream(u2, java.io.ByteArrayInputStream(heicBytes))
        lowSpaceShadow.registerInputStream(u3, java.io.ByteArrayInputStream(rawDngBytes))

        val res = repo.importGalleryMedia(listOf(u1, u2, u3))
        assertEquals(3, res.imported)
        val rows = database.downloadDao().vaultedNow()
        rows.forEach { row ->
            val cipherBytes = File(row.destinationPath).readBytes()
            val cipherText = String(cipherBytes, Charsets.ISO_8859_1)
            assertFalse(cipherText.contains("NovaTestPhone"))
            assertFalse(cipherText.contains("37.7749N"))
        }

        val jpgRow = rows.first { it.fileName.endsWith(".jpg") }
        val dngRow = rows.first { it.fileName.endsWith(".dng") }
        assertTrue(dngRow.mimeType.contains("dng"))
        assertEquals(VaultResult.Success, repo.restore(jpgRow.id))
        val restoredJpg = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "Nova/${database.downloadDao().get(jpgRow.id)!!.fileName}"
        )
        createdPublicFiles += restoredJpg
        assertArrayEquals(exifPhoto, restoredJpg.readBytes())
    }

    @Test
    fun crash_part_cleanup_on_reconcile_and_cancel_mid_import_leave_vault_clean() = runTest {
        val repo = repository(secureLock = false)
        repo.setUpVaultWithPin("654321".toCharArray())

        // Simulate kill -9 leaving an orphan .part file while vault is locked
        val stalePart = VaultStorage(context).partial("killed-mid-import").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(9, 8, 7))
        }
        assertTrue(stalePart.exists())
        repo.lock()

        repo.reconcile()
        assertFalse(stalePart.exists())

        // Simulate user canceling right after item 1 completes
        repo.unlockWithPin("654321".toCharArray())
        val shadow = org.robolectric.Shadows.shadowOf(context.contentResolver)
        val u1 = android.net.Uri.parse("content://nova.gallery.test/cancel-1.jpg")
        val u2 = android.net.Uri.parse("content://nova.gallery.test/cancel-2.mp4")
        shadow.registerInputStream(u1, java.io.ByteArrayInputStream("first-ok".toByteArray()))
        shadow.registerInputStream(u2, java.io.ByteArrayInputStream("second-aborted".toByteArray()))

        var cancelNow = false
        val canceled = repo.importGalleryMedia(
            uris = listOf(u1, u2),
            onProgress = { progress ->
                if (progress.currentIndex == 2) {
                    // Cancel right as item 2 begins after item 1 has committed
                    cancelNow = true
                }
            },
            isCanceled = { cancelNow }
        )
        assertEquals(VaultImportItemStatus.ADDED, canceled.itemOutcomes.first().status)
        assertEquals(VaultImportItemStatus.CANCELED, canceled.itemOutcomes[1].status)
        assertTrue(canceled.canceled)
        assertEquals(listOf(u1), canceled.committedItems.map { it.uri })
        assertEquals(1, database.downloadDao().vaultedNow().size)
        assertTrue(VaultStorage(context).temp.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun encrypted_vault_redacts_room_metadata_when_locked_and_decrypts_on_unlock_and_restore() = runTest {
        val secretTitle = "Confidential Tax Video"
        val secretFile = "confidential-tax-2026.mp4"
        val secretUrl = "https://private.example.com/tax.mp4"
        val source = seedPublic(secretFile)
        seedRow(
            completedTask("meta-1", source.absolutePath).copy(
                title = secretTitle,
                sourceUrl = secretUrl,
                pageUrl = "https://private.example.com/watch",
                fileName = secretFile
            )
        )
        val repo = repository()
        setUpVault(repo)

        assertEquals(VaultResult.Success, repo.moveToVault(database.downloadDao().get("meta-1")!!.toDomain()))

        val dbRow = database.downloadDao().get("meta-1")!!
        assertFalse(dbRow.title.contains("Confidential"))
        assertFalse(dbRow.fileName.contains("confidential"))
        assertEquals("", dbRow.sourceUrl)
        assertNull(dbRow.pageUrl)
        assertTrue(dbRow.fileName.endsWith(".mp4"))

        val metaFile = VaultStorage(context).metadata("meta-1")
        assertTrue(metaFile.isFile)
        val rawMetaText = String(metaFile.readBytes(), Charsets.ISO_8859_1)
        assertFalse(rawMetaText.contains("Confidential"))
        assertFalse(rawMetaText.contains(secretUrl))

        // Locked session cannot decrypt metadata.
        repo.lock()
        assertEquals(dbRow.title, repo.decryptTaskMetadata(listOf(dbRow.toDomain())).single().title)

        // Unlock restores decrypted metadata in memory, and restore() brings it back to Room.
        assertEquals(VaultUnlockResult.Unlocked(), repo.unlockWithKeystore())
        val unlockedTask = repo.decryptTaskMetadata(listOf(dbRow.toDomain())).single()
        assertEquals(secretTitle, unlockedTask.title)
        assertEquals(secretFile, unlockedTask.fileName)
        assertEquals(secretUrl, unlockedTask.sourceUrl)

        assertEquals(VaultResult.Success, repo.restore("meta-1"))
        assertFalse(metaFile.exists())
        val restoredRow = database.downloadDao().get("meta-1")!!
        assertEquals(secretTitle, restoredRow.title)
        assertEquals(secretFile, restoredRow.fileName)
        assertEquals(secretUrl, restoredRow.sourceUrl)
        createdPublicFiles += File(restoredRow.destinationPath)
    }

    private class RecordingPublisher : PublicMediaPublisher {
        val removed = mutableListOf<String>()
        val scanned = mutableListOf<String>()
        var throwOnRemove = false
        var throwOnScan = false

        override fun publish(file: File, title: String, mimeType: String): PublishedMedia? = null

        override fun scan(path: String, mimeType: String?) {
            if (throwOnScan) throw IllegalStateException("scanner unavailable")
            scanned += path
        }

        override fun remove(path: String) {
            if (throwOnRemove) throw IllegalStateException("scanner unavailable")
            removed += path
        }

        override fun updateTitle(path: String, title: String, previousPath: String?) = Unit
    }
}
