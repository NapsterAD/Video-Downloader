package com.nova.downloader

import com.nova.downloader.navigation.shouldOpenFirstRunGuide
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingPolicyTest {

    @Test
    fun waitsForPersistedValueBeforeOpening() {
        assertFalse(
            shouldOpenFirstRunGuide(
                setupGuideCompleted = null,
                firstRunEligible = true,
                alreadyHandledThisProcess = false
            )
        )
    }

    @Test
    fun opensOnlyForAnUnhandledIncompleteGuide() {
        assertTrue(
            shouldOpenFirstRunGuide(
                setupGuideCompleted = false,
                firstRunEligible = true,
                alreadyHandledThisProcess = false
            )
        )
        assertFalse(
            shouldOpenFirstRunGuide(
                setupGuideCompleted = false,
                firstRunEligible = true,
                alreadyHandledThisProcess = true
            )
        )
        assertFalse(
            shouldOpenFirstRunGuide(
                setupGuideCompleted = true,
                firstRunEligible = true,
                alreadyHandledThisProcess = false
            )
        )
        assertFalse(
            shouldOpenFirstRunGuide(
                setupGuideCompleted = false,
                firstRunEligible = false,
                alreadyHandledThisProcess = false
            )
        )
    }
}
