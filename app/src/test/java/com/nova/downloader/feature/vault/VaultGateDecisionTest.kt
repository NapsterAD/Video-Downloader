package com.nova.downloader.feature.vault

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The vault must never pretend to be locked on a device with no secure screen
 * lock: that state renders the explicit "vault stays open" note instead.
 */
class VaultGateDecisionTest {

    @Test
    fun no_biometric_and_no_secure_keyguard_is_unprotected() {
        assertEquals(
            VaultGate.UNPROTECTED,
            vaultGateDecision(biometricAvailable = false, secureKeyguard = false)
        )
    }

    @Test
    fun secure_keyguard_is_locked_without_biometrics() {
        assertEquals(
            VaultGate.LOCKED,
            vaultGateDecision(biometricAvailable = false, secureKeyguard = true)
        )
    }

    @Test
    fun enrolled_biometrics_are_locked() {
        assertEquals(
            VaultGate.LOCKED,
            vaultGateDecision(biometricAvailable = true, secureKeyguard = false)
        )
    }
}
