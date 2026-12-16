package com.nova.downloader

import android.view.WindowManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VaultSecurityInstrumentedTest {

    @get:Rule
    val compose = createAndroidComposeRule<VaultSecurityTestActivity>()

    @Test
    fun vault_setsSecureFlag_andClearsItOnExit() {
        compose.waitUntil(5_000) { secureFlag() }
        assertEquals(true, secureFlag())

        compose.runOnUiThread { compose.activity.hideVault() }
        compose.waitUntil(5_000) { !secureFlag() }
        assertEquals(false, secureFlag())
    }

    private fun secureFlag(): Boolean =
        compose.activity.window.attributes.flags
            .and(WindowManager.LayoutParams.FLAG_SECURE) != 0
}
