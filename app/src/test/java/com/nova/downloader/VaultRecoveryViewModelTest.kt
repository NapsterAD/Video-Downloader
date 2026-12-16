package com.nova.downloader

import com.nova.downloader.core.vault.VaultFailureReason
import com.nova.downloader.core.vault.VaultRecoveryResult
import com.nova.downloader.core.vault.VaultSession
import com.nova.downloader.feature.vault.VaultRecoveryCheck
import com.nova.downloader.feature.vault.VaultViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Recovery manage actions are deliberately separate from unlock: checking a
 * saved code must never unlock, and regeneration must only publish the new
 * display-once code after the admin proved the envelope.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VaultRecoveryViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeDownloadRepository
    private lateinit var vault: FakeVaultRepository
    private lateinit var admin: FakeVaultAdmin
    private lateinit var session: VaultSession

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository = FakeDownloadRepository()
        vault = FakeVaultRepository(repository)
        admin = FakeVaultAdmin()
        session = VaultSession()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = VaultViewModel(repository, vault, admin, session)

    @Test
    fun verify_reports_success_and_wipes_the_typed_code() = runTest {
        val viewModel = vm()
        val code = "ABCD-EFGH-IJKL".toCharArray()

        viewModel.verifyRecoveryCode(code)
        advanceUntilIdle()

        assertEquals(VaultRecoveryCheck.VERIFIED, viewModel.recoveryCheck.value)
        assertEquals(1, admin.verifyCalls)
        assertArrayEquals(CharArray(code.size), code)
    }

    @Test
    fun verify_reports_a_wrong_code_without_unlocking() = runTest {
        admin.verifyResult = VaultRecoveryResult.WrongCode
        admin.unlocked = false
        val viewModel = vm()

        viewModel.verifyRecoveryCode("WRONG".toCharArray())
        advanceUntilIdle()

        assertEquals(VaultRecoveryCheck.WRONG, viewModel.recoveryCheck.value)
        assertEquals(false, admin.unlocked)
        assertEquals(false, session.isUnlocked())
    }

    @Test
    fun verify_reports_an_io_failure_distinctly() = runTest {
        admin.verifyResult = VaultRecoveryResult.Failed(VaultFailureReason.IO)
        val viewModel = vm()

        viewModel.verifyRecoveryCode("ANY".toCharArray())
        advanceUntilIdle()

        assertEquals(VaultRecoveryCheck.FAILED, viewModel.recoveryCheck.value)
    }

    @Test
    fun verify_clears_the_code_even_when_an_action_is_already_running() = runTest {
        val viewModel = vm()
        viewModel.verifyRecoveryCode("FIRST".toCharArray())

        val second = "SECOND".toCharArray()
        viewModel.verifyRecoveryCode(second)

        assertArrayEquals(CharArray(second.size), second)
        assertEquals(0, admin.verifyCalls)
        advanceUntilIdle()
        assertEquals(1, admin.verifyCalls)
    }

    @Test
    fun unlock_clears_the_code_even_when_an_action_is_already_running() = runTest {
        val viewModel = vm()
        viewModel.unlockWithRecovery("FIRST".toCharArray())

        val second = "SECOND".toCharArray()
        viewModel.unlockWithRecovery(second)

        assertArrayEquals(CharArray(second.size), second)
    }

    @Test
    fun regenerate_publishes_the_new_display_once_code() = runTest {
        admin.regenerateResult = VaultRecoveryResult.Replaced("NEW-RECOVERY-CODE")
        val viewModel = vm()

        viewModel.regenerateRecoveryCode()
        advanceUntilIdle()

        assertEquals("NEW-RECOVERY-CODE", viewModel.recoveryCode.value)
        assertEquals(1, admin.regenerateCalls)
    }

    @Test
    fun failed_regeneration_shows_no_code_and_keeps_the_previous_one_hidden() = runTest {
        admin.regenerateResult = VaultRecoveryResult.Failed(VaultFailureReason.LOCKED)
        val viewModel = vm()

        viewModel.regenerateRecoveryCode()
        advanceUntilIdle()

        assertNull(viewModel.recoveryCode.value)
        assertEquals(1, admin.regenerateCalls)
    }
}
