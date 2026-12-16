package com.nova.downloader.core.vault

import android.app.KeyguardManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Whether this device can gate a credential-bound Keystore key.
 *
 * Encrypted-vault setup is refused without a secure keyguard: a time-bound
 * auth-bound key has nothing to authenticate against, and offering setup
 * anyway would be a lock that does not lock. Legacy PLAIN_V1 files stay
 * readable in that state, exactly as they were before B1.
 */
fun interface VaultSecureLock {
    fun isSecure(): Boolean
}

class AndroidVaultSecureLock @Inject constructor(
    @param:ApplicationContext private val context: Context
) : VaultSecureLock {
    override fun isSecure(): Boolean = runCatching {
        (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)
            ?.isKeyguardSecure == true
    }.getOrDefault(false)
}
