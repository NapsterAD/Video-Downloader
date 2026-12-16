package com.nova.downloader.feature.vault

import com.google.crypto.tink.StreamingAead
import com.nova.downloader.AesGcmTestKeyWrapper
import com.nova.downloader.FakeDownloadRepository
import com.nova.downloader.FakeVaultAdmin
import com.nova.downloader.FakeVaultRepository
import com.nova.downloader.R
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.model.VaultStorageFormat
import com.nova.downloader.core.vault.VaultAuthMode
import com.nova.downloader.core.vault.VaultPendingMoves
import com.nova.downloader.core.vault.VaultResult
import com.nova.downloader.core.vault.VaultSession
import com.nova.downloader.core.vault.VaultSetupResult
import com.nova.downloader.core.vault.VaultState
import com.nova.downloader.core.vault.VaultUnlockResult
import com.nova.downloader.core.vault.crypto.VaultCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Library→Vault hand-off: the Library records the task id when the vault is
 * locked or not set up, and the Vault completes the move once its session
 * unlocks. These tests drive the ViewModel with the real [VaultSession] and a
 * scripted [FakeVaultAdmin].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VaultViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    /** One real keyset is enough; every test only needs a non-null primitive. */
    private val aead: StreamingAead by lazy {
        val created = VaultCrypto.create(AesGcmTestKeyWrapper())
        VaultCrypto.openWithRecovery(
            created.envelope,
            requireNotNull(created.recoveryCode).toCharArray()
        )
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        VaultPendingMoves.clear(PENDING_ID)
    }

    @Test
    fun `pending move runs after unlock and clears the hand-off`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository().apply { seed(completedTask(PENDING_ID)) }
        val vault = FakeVaultRepository(repo)
        val session = VaultSession()
        VaultPendingMoves.set(PENDING_ID)

        val vm = VaultViewModel(repo, vault, FakeVaultAdmin(), session)
        runCurrent()
        assertEquals(PENDING_ID, VaultPendingMoves.peek())
        assertTrue(vault.movedIds.isEmpty())

        session.unlock(aead)
        runCurrent()
        runCurrent()

        assertEquals(listOf(PENDING_ID), vault.movedIds)
        assertEquals(true, repo.snapshot().first { it.id == PENDING_ID }.vaulted)
        assertNull(VaultPendingMoves.peek())
        assertEquals(R.string.vault_moved_done, vm.message.value)
        assertTrue(vm.vaultingIds.value.isEmpty())
    }

    @Test
    fun `failed pending move clears the slot and reports the failure`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository().apply { seed(completedTask(PENDING_ID)) }
        val vault = FakeVaultRepository(repo).apply {
            moveResult = VaultResult.CopyFailed("disk full")
        }
        val session = VaultSession()
        VaultPendingMoves.set(PENDING_ID)

        val vm = VaultViewModel(repo, vault, FakeVaultAdmin(), session)
        runCurrent()
        session.unlock(aead)
        runCurrent()
        runCurrent()

        assertNull(VaultPendingMoves.peek())
        assertEquals(R.string.vault_move_failed, vm.message.value)
        assertEquals(false, repo.snapshot().first { it.id == PENDING_ID }.vaulted)
    }

    @Test
    fun `missing row clears the slot without attempting a move`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository()
        val vault = FakeVaultRepository(repo)
        val session = VaultSession()
        VaultPendingMoves.set(PENDING_ID)

        val vm = VaultViewModel(repo, vault, FakeVaultAdmin(), session)
        runCurrent()
        session.unlock(aead)
        runCurrent()
        runCurrent()

        assertNull(VaultPendingMoves.peek())
        assertTrue(vault.movedIds.isEmpty())
        assertNull(vm.message.value)
    }

    /**
     * The player hides share/rename/delete and applies FLAG_SECURE from
     * [LibraryItem.inVault], not from the storage format: legacy PLAIN_V1
     * vault rows must stay private too.
     */
    @Test
    fun `vault rows are handed to the player as private items`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository().apply {
            seed(completedTask(PENDING_ID).copy(vaulted = true))
        }
        val vm = VaultViewModel(
            repo,
            FakeVaultRepository(repo),
            FakeVaultAdmin(),
            VaultSession()
        )
        backgroundScope.launch { vm.items.collect { } }
        runCurrent()

        val item = vm.items.value.single { it.id == PENDING_ID }
        assertTrue(item.inVault)
        assertEquals(VaultStorageFormat.PLAIN_V1, item.storageFormat)
    }

    @Test
    fun `setup recovery ack defers pending move until confirmed`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository().apply { seed(completedTask(PENDING_ID)) }
        val vault = FakeVaultRepository(repo)
        val session = VaultSession()
        VaultPendingMoves.set(PENDING_ID)

        val admin = FakeVaultAdmin(state = VaultState.UNINITIALIZED)
        val vm = VaultViewModel(repo, vault, admin, session)
        runCurrent()

        // Unlock happens inside setup, while recovery dialog stays visible
        vm.setUpVaultWithPin("123456".toCharArray())
        session.unlock(aead)
        runCurrent()

        assertTrue(vm.recoveryCode.value != null)
        assertTrue(vault.movedIds.isEmpty())
        assertEquals(PENDING_ID, VaultPendingMoves.peek())

        vm.acknowledgeRecoveryCode()
        runCurrent()
        runCurrent()

        assertNull(vm.recoveryCode.value)
        assertEquals(listOf(PENDING_ID), vault.movedIds)
        assertNull(VaultPendingMoves.peek())
    }

    @Test
    fun `cancelPendingMoveIfLocked drops stale handoff when backing out`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository().apply { seed(completedTask(PENDING_ID)) }
        val vault = FakeVaultRepository(repo)
        val session = VaultSession()
        val admin = FakeVaultAdmin(state = VaultState.READY).apply { unlocked = false }
        VaultPendingMoves.set(PENDING_ID)

        val vm = VaultViewModel(repo, vault, admin, session)
        runCurrent()
        vm.cancelPendingMoveIfLocked()

        assertNull(VaultPendingMoves.peek())
        assertTrue(vault.movedIds.isEmpty())
    }

    @Test
    fun `wrong pin updates remaining attempts and counts down lockout`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository()
        val vault = FakeVaultRepository(repo)
        val session = VaultSession()
        val admin = FakeVaultAdmin().apply {
            pinUnlockResult = VaultUnlockResult.WrongPin(
                failedAttempts = 5,
                remainingCooldownMillis = 3_000L,
                attemptsUntilNextWait = 1
            )
        }
        val vm = VaultViewModel(repo, vault, admin, session)
        runCurrent()

        vm.unlockWithPin("000000".toCharArray())
        runCurrent()

        assertEquals(5, vm.pinFeedback.value.wrongAttempts)
        assertEquals(3, vm.pinFeedback.value.lockoutSecondsRemaining)

        advanceTimeBy(2_100L)
        assertEquals(1, vm.pinFeedback.value.lockoutSecondsRemaining)

        advanceTimeBy(1_100L)
        assertEquals(0, vm.pinFeedback.value.lockoutSecondsRemaining)
    }

    @Test
    fun `ten failed PINs mark escalated recovery required until L1 unlock resets PIN`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository()
        val vault = FakeVaultRepository(repo)
        val session = VaultSession()
        val admin = FakeVaultAdmin(authMode = VaultAuthMode.PIN_V2, hasL1SystemLock = true).apply {
            pinUnlockResult = VaultUnlockResult.RequiresEscalatedRecovery
        }
        val vm = VaultViewModel(repo, vault, admin, session)
        runCurrent()

        vm.unlockWithPin("000000".toCharArray())
        runCurrent()

        assertTrue(vm.pinFeedback.value.requiresEscalatedRecovery)
        assertEquals(0, vm.pinFeedback.value.attemptsRemainingBeforeEscalation)

        vm.unlockWithL1AndResetPin("246810".toCharArray())
        runCurrent()

        assertEquals(1, admin.unlockL1Calls)
        assertEquals(false, vm.pinFeedback.value.requiresEscalatedRecovery)
    }

    @Test
    fun `image preview decodes in-memory bytes and clears cleanly`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository()
        val vault = FakeVaultRepository(repo)
        val session = VaultSession().apply { unlock(aead) }
        val photoBytes = byteArrayOf(1, 2, 3, 4)
        val admin = FakeVaultAdmin(authMode = VaultAuthMode.PIN_V2).apply {
            decryptedPreviewBytes = photoBytes
        }
        val vm = VaultViewModel(repo, vault, admin, session)
        runCurrent()

        val item = LibraryItem(
            id = "img-1",
            title = "Photo",
            fileName = "photo.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 4L,
            inVault = true
        )
        vm.openImagePreview(item)
        runCurrent()
        assertEquals(item, vm.imagePreview.value?.item)

        vm.closeImagePreview()
        assertNull(vm.imagePreview.value)
    }

    @Test
    fun `system picker stop-lock suppression keeps session unlocked interactively and locks on background`() =
        runTest(dispatcher) {
            val session = VaultSession().apply { unlock(aead) }
            session.suppressNextStopLock(durationMillis = 60_000L)

            // Interactive system Photo Picker / SAF stop keeps session unlocked
            assertEquals(false, session.onHostStopped(isInteractive = true))
            assertTrue(session.isUnlocked())

            // Returning clears suppression; subsequent stop locks immediately
            session.clearStopLockSuppression()
            assertEquals(true, session.onHostStopped(isInteractive = true))
            assertEquals(false, session.isUnlocked())

            // Screen off (non-interactive) ALWAYS locks immediately even if suppressed
            session.unlock(aead)
            session.suppressNextStopLock(durationMillis = 60_000L)
            assertEquals(true, session.onHostStopped(isInteractive = false))
            assertEquals(false, session.isUnlocked())
        }

    private fun completedTask(id: String) = DownloadTask(
        id = id,
        title = "Pending move",
        sourceUrl = "https://cdn.example.com/$id",
        format = "MP4",
        quality = "1080p",
        totalBytes = 10,
        downloadedBytes = 10,
        status = DownloadStatus.COMPLETED,
        destinationPath = "/downloads/$id"
    )

    private companion object {
        const val PENDING_ID = "pending-a"
    }
}
