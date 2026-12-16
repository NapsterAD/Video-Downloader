package com.nova.downloader.core.common

/**
 * Tiny quote-aware JSON helpers for page/API payloads that must be parsed
 * without a JSON library (the app's unit tests run on the plain JVM, and the
 * Android `org.json` stubs are unusable there). Only what the engine needs:
 * balanced object scanning + scalar field lookup — never full document parse.
 */
object MiniJson {

    /**
     * Every balanced `{…}` literal at top level, quote-aware (braces inside
     * strings are ignored). Handles nested objects — a flat regex cannot.
     */
    fun objectLiterals(text: String): List<String> {
        val out = ArrayList<String>()
        var depth = 0
        var start = -1
        var inString = false
        var escaped = false
        for ((index, c) in text.withIndex()) {
            if (escaped) { escaped = false; continue }
            when {
                inString && c == '\\' -> escaped = true
                c == '"' -> inString = !inString
                !inString && c == '{' -> {
                    if (depth == 0) start = index
                    depth++
                }
                !inString && c == '}' -> {
                    depth--
                    if (depth == 0 && start >= 0) {
                        out.add(text.substring(start, index + 1))
                        start = -1
                    }
                }
            }
        }
        return out
    }

    /** Raw string value of `"field":"…"`, or null. No escape interpretation. */
    fun stringField(objectText: String, field: String): String? =
        Regex("\"${Regex.escape(field)}\"\\s*:\\s*\"([^\"]*)\"").find(objectText)?.groupValues?.get(1)

    /** Numeric value of `"field":123`, or null. */
    fun intField(objectText: String, field: String): Long? =
        Regex("\"${Regex.escape(field)}\"\\s*:\\s*(-?\\d+)").find(objectText)
            ?.groupValues?.get(1)?.toLongOrNull()
}
