package com.nova.downloader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import com.nova.downloader.feature.vault.VaultSecureWindowEffect

/** Debug-only host for the Vault window-security instrumentation contract. */
class VaultSecurityTestActivity : ComponentActivity() {
    private val showVault = mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { if (showVault.value) VaultSecureWindowEffect() }
    }

    fun hideVault() {
        showVault.value = false
    }
}
