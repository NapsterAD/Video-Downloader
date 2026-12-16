package com.nova.downloader

import com.nova.downloader.core.vault.FileVaultPinLockout
import com.nova.downloader.core.vault.VaultPinLockoutStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VaultPinLockoutTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `escalates cooldowns after 5 failures and hard locks at 10 attempts until recovery`() {
        var now = 10_000_000L
        val file = File(tempFolder.newFolder("vault"), "pin_lockout.properties")
        val lockout = FileVaultPinLockout(file) { now }

        assertEquals(0, lockout.status().failedAttempts)
        assertFalse(lockout.status().isLockedOut)
        assertFalse(lockout.status().requiresEscalatedRecovery)
        assertEquals(VaultPinLockoutStatus.FREE_ATTEMPTS_BEFORE_WAIT, lockout.status().attemptsUntilNextWait)
        assertEquals(VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY, lockout.status().attemptsRemainingBeforeEscalation)

        repeat(4) { step ->
            val st = lockout.recordFailure()
            assertEquals(step + 1, st.failedAttempts)
            assertEquals(0L, st.remainingCooldownMillis)
            assertFalse(st.isLockedOut)
            assertFalse(st.requiresEscalatedRecovery)
        }

        // 5th wrong PIN triggers 30s cooldown
        val fifth = lockout.recordFailure()
        assertEquals(5, fifth.failedAttempts)
        assertEquals(30_000L, fifth.remainingCooldownMillis)
        assertTrue(fifth.isLockedOut)
        assertFalse(fifth.requiresEscalatedRecovery)

        // Persists across fresh instances
        val reloaded = FileVaultPinLockout(file) { now }
        assertEquals(5, reloaded.status().failedAttempts)
        assertEquals(30_000L, reloaded.status().remainingCooldownMillis)

        now += 30_000L
        assertFalse(reloaded.status().isLockedOut)

        // Escalates at 7 (60s), 9 (5m), and hard-locks at 10
        lockout.recordFailure() // 6 -> 30s
        val seventh = lockout.recordFailure() // 7 -> 60s
        assertEquals(60_000L, seventh.remainingCooldownMillis)
        now += 60_000L
        lockout.recordFailure() // 8 -> 60s
        val ninth = lockout.recordFailure() // 9 -> 5m
        assertEquals(300_000L, ninth.remainingCooldownMillis)
        assertFalse(ninth.requiresEscalatedRecovery)
        now += 300_000L

        val tenth = lockout.recordFailure() // 10 -> escalated hard lock
        assertEquals(10, tenth.failedAttempts)
        assertEquals(0L, tenth.remainingCooldownMillis)
        assertEquals(0, tenth.attemptsRemainingBeforeEscalation)
        assertTrue(tenth.requiresEscalatedRecovery)
        assertTrue(tenth.isLockedOut)

        // Even advancing wall clock does NOT clear the 10-attempt escalation
        now += 86_400_000L
        val afterDay = FileVaultPinLockout(file) { now }.status()
        assertTrue(afterDay.requiresEscalatedRecovery)
        assertTrue(afterDay.isLockedOut)

        lockout.recordSuccess()
        val afterSuccess = lockout.status()
        assertEquals(0, afterSuccess.failedAttempts)
        assertFalse(afterSuccess.isLockedOut)
        assertFalse(afterSuccess.requiresEscalatedRecovery)
    }

    @Test
    fun `wall clock rollback never shortens an active lockout`() {
        var now = 50_000_000L
        val file = File(tempFolder.newFolder("vault-rollback"), "pin_lockout.properties")
        val lockout = FileVaultPinLockout(file) { now }

        repeat(5) { lockout.recordFailure() }
        assertTrue(lockout.status().isLockedOut)

        now -= 20_000_000L
        val underRollback = lockout.status()
        assertTrue(underRollback.isLockedOut)
        assertEquals(30_000L, underRollback.remainingCooldownMillis)
    }
}
