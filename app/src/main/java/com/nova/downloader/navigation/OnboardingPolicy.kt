package com.nova.downloader.navigation

/**
 * Null means DataStore has not answered yet. Waiting for a real value avoids
 * showing onboarding to users who already completed it.
 */
internal fun shouldOpenFirstRunGuide(
    setupGuideCompleted: Boolean?,
    firstRunEligible: Boolean,
    alreadyHandledThisProcess: Boolean
): Boolean =
    firstRunEligible &&
        setupGuideCompleted == false &&
        !alreadyHandledThisProcess
