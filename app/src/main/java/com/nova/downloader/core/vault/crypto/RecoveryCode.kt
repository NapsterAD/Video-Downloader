package com.nova.downloader.core.vault.crypto

import java.security.SecureRandom

/**
 * Generated recovery code: 160 bits encoded as 32 Crockford Base32 characters,
 * shown as eight groups of four (`XXXX-XXXX-...`).
 *
 * Crockford's alphabet excludes I, L, O and U to reduce transcription errors.
 * Decoding also accepts lowercase and maps I/L to 1, O to 0 and U to V. There
 * is no separate check digit: a mistyped but decodable code simply fails the
 * AES-GCM tag check on the wrapped keyset.
 *
 * The code is the *default* recovery secret in v2. A custom passphrase remains
 * an advanced option because human passphrases are usually the weaker input.
 */
object RecoveryCode {

    const val CODE_BYTES = 20
    const val CODE_CHARS = 32

    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun generate(random: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(CODE_BYTES).also(random::nextBytes)

    /** Encodes exactly 20 bytes; output includes the four-character groups. */
    fun encode(bytes: ByteArray): String {
        require(bytes.size == CODE_BYTES) { "Recovery code must be 20 bytes" }
        val raw = StringBuilder(CODE_CHARS)
        var buffer = 0
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                raw.append(ALPHABET[(buffer ushr bits) and 0x1F])
            }
        }
        check(bits == 0) { "20 bytes must pack into whole 5-bit symbols" }
        check(raw.length == CODE_CHARS)
        return raw.chunked(4).joinToString("-")
    }

    /**
     * Decodes a displayed code, tolerating case, spaces and hyphens.
     * A [CharArray] overload avoids creating a String for the secret.
     *
     * @throws VaultFormatException when the text is not a 32-symbol code or
     * contains a character outside Crockford's alphabet.
     */
    fun decode(text: String): ByteArray = decodeSymbols(normalizeChars(text.toCharArray()))

    fun decode(text: CharArray): ByteArray = decodeSymbols(normalizeChars(text))

    /** Uppercase, strip separators, apply Crockford's ambiguous-character map. */
    fun normalize(text: String): String = String(normalizeChars(text.toCharArray()))

    private fun decodeSymbols(normalized: CharArray): ByteArray {
        val output = ByteArray(CODE_BYTES)
        var outIndex = 0
        var buffer = 0
        var bits = 0
        for (character in normalized) {
            val index = ALPHABET.indexOf(character)
            if (index < 0) {
                throw VaultFormatException("Recovery code contains an invalid symbol")
            }
            buffer = (buffer shl 5) or index
            bits += 5
            if (bits >= 8) {
                bits -= 8
                output[outIndex++] = ((buffer ushr bits) and 0xFF).toByte()
            }
        }
        if (outIndex != CODE_BYTES || bits != 0) {
            throw VaultFormatException("Recovery code has an invalid length")
        }
        return output
    }

    private fun normalizeChars(text: CharArray): CharArray {
        val output = CharArray(CODE_CHARS)
        var count = 0
        for (raw in text) {
            val character = raw.uppercaseChar()
            when {
                character in '0'..'9' || character in 'A'..'Z' -> {
                    if (count == CODE_CHARS) {
                        throw VaultFormatException("Recovery code is too long")
                    }
                    output[count++] = when (character) {
                        'I', 'L' -> '1'
                        'O' -> '0'
                        'U' -> 'V'
                        else -> character
                    }
                }

                character == '-' || character == ' ' || character == '\t' ||
                    character == '\n' || character == '\r' -> Unit

                else -> throw VaultFormatException(
                    "Recovery code contains an unsupported character"
                )
            }
        }
        if (count != CODE_CHARS) {
            throw VaultFormatException("Recovery code must contain 32 symbols")
        }
        return output
    }
}
