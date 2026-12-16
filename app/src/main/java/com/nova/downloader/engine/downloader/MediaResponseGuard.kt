package com.nova.downloader.engine.downloader

import java.util.Locale

/**
 * Pure classification of response content types that prove the server sent a
 * web page instead of media (login walls, expired links, soft 404s). A null
 * or unknown content type is allowed through — the guard only rejects types
 * that clearly mean "document".
 */
object MediaResponseGuard {

    fun isJunkContentType(contentType: String?): Boolean {
        if (contentType.isNullOrBlank()) return false
        val mime = contentType.substringBefore(';').trim().lowercase(Locale.US)
        return mime == "text/html" || mime == "application/json" ||
            mime == "application/xhtml+xml" || mime == "text/javascript" ||
            mime == "application/javascript"
    }

    /** Error copy kept next to the classification so call sites stay honest. */
    const val JUNK_MESSAGE: String =
        "Server returned a web page, not media (login or expired link)"
}
