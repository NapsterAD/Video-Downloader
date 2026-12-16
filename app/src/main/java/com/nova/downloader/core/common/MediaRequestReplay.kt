package com.nova.downloader.core.common

import com.nova.downloader.core.model.MediaRequestData
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.util.Locale

/**
 * Applies a bounded browser-observed media request without allowing a page to
 * override transport-owned headers. Custom credentials are replayed only to
 * the original origin; redirects remain subject to OkHttp's own credential
 * stripping rules.
 */
object MediaRequestReplay {
    private val forbiddenHeaders = setOf(
        "connection",
        "content-length",
        "cookie",
        "host",
        "origin",
        "proxy-authorization",
        "range",
        "referer",
        "transfer-encoding",
        "user-agent"
    )

    private val supportedMethods = setOf("GET", "POST", "PUT", "PATCH", "DELETE")

    fun apply(
        builder: Request.Builder,
        requestUrl: String,
        sourceUrl: String,
        data: MediaRequestData?,
        includeMethodAndBody: Boolean
    ): Request.Builder {
        if (data == null || !sameOrigin(requestUrl, sourceUrl)) return builder

        data.headers.entries.take(MAX_HEADERS).forEach { (rawName, rawValue) ->
            val name = rawName.trim()
            val value = rawValue.trim()
            if (isAllowedHeader(name, value)) builder.header(name, value)
        }

        if (!includeMethodAndBody) return builder
        val method = data.method.trim().uppercase(Locale.US).takeIf { it in supportedMethods } ?: "GET"
        val body = data.body?.take(MAX_BODY_CHARS)
        val requestBody = when {
            method == "GET" -> null
            body != null -> body.toRequestBody(
                data.headers.entries.firstOrNull { it.key.equals("Content-Type", true) }
                    ?.value
                    ?.take(MAX_HEADER_VALUE_CHARS)
                    ?.toMediaTypeOrNull()
            )
            // POST/PUT/PATCH require a non-null RequestBody in OkHttp.
            method == "POST" || method == "PUT" || method == "PATCH" -> ByteArray(0).toRequestBody(null)
            else -> null
        }
        return builder.method(method, requestBody)
    }

    fun sanitize(data: MediaRequestData?): MediaRequestData? {
        data ?: return null
        val method = data.method.trim().uppercase(Locale.US).takeIf { it in supportedMethods } ?: "GET"
        val body = data.body?.take(MAX_BODY_CHARS)
        val headers = buildMap {
            data.headers.entries.take(MAX_HEADERS).forEach { (name, value) ->
                val cleanName = name.trim()
                val cleanValue = value.trim()
                if (isAllowedHeader(cleanName, cleanValue)) put(cleanName, cleanValue)
            }
        }
        return MediaRequestData(method, body, headers).takeUnless { it.isPlainGet }
    }

    fun sameOrigin(first: String, second: String): Boolean {
        val a = runCatching { URI(first) }.getOrNull() ?: return false
        val b = runCatching { URI(second) }.getOrNull() ?: return false
        return a.scheme.equals(b.scheme, true) &&
            a.host.equals(b.host, true) &&
            effectivePort(a) == effectivePort(b)
    }

    private fun effectivePort(uri: URI): Int = when {
        uri.port >= 0 -> uri.port
        uri.scheme.equals("https", true) -> 443
        else -> 80
    }

    private fun isAllowedHeader(name: String, value: String): Boolean {
        if (name.isBlank() || value.isBlank()) return false
        if (name.length > MAX_HEADER_NAME_CHARS || value.length > MAX_HEADER_VALUE_CHARS) return false
        if (!HEADER_NAME.matches(name)) return false
        return name.lowercase(Locale.US) !in forbiddenHeaders
    }

    private val HEADER_NAME = Regex("^[A-Za-z0-9!#$%&'*+.^_`|~-]+$")
    const val MAX_HEADERS = 16
    const val MAX_HEADER_NAME_CHARS = 64
    const val MAX_HEADER_VALUE_CHARS = 2_048
    const val MAX_BODY_CHARS = 65_536
}
