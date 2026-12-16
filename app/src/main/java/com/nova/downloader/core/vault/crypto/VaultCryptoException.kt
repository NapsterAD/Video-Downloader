package com.nova.downloader.core.vault.crypto

/**
 * Base type for every failure the vault crypto layer can report.
 *
 * These exceptions never contain key material, recovery codes or passphrases.
 * Callers should map them to user-facing copy without echoing [message].
 */
sealed class VaultCryptoException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

/** Tink or the platform crypto provider could not be initialised. */
class VaultInitializationException(
    message: String,
    cause: Throwable? = null
) : VaultCryptoException(message, cause)

/** The envelope bytes are not a valid NOVAENV1 envelope. */
class VaultFormatException(
    message: String,
    cause: Throwable? = null
) : VaultCryptoException(message, cause)

/**
 * A wrapper (Keystore key or recovery secret) was present but could not
 * authenticate the wrapped keyset. The recovery secret is wrong, or the
 * envelope was modified.
 */
class VaultAuthenticationException(
    message: String = "Vault key authentication failed",
    cause: Throwable? = null
) : VaultCryptoException(message, cause)

/**
 * The Keystore key is missing, permanently invalidated, or needs a fresh
 * device-credential confirmation. The recovery code is the fallback.
 */
class VaultKeyUnavailableException(
    message: String,
    cause: Throwable? = null
) : VaultCryptoException(message, cause)
