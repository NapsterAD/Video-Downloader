package com.nova.downloader.core.model

/**
 * Why a failed task failed, derived from the persisted error text plus the
 * task's own shape (adaptive stream / merge / conversion). The failed-row UI
 * uses this to offer the right primary action instead of a blind Retry:
 *
 * - [NETWORK] / [HTTP] / [MANIFEST] / [MERGE] / [UNKNOWN] → Retry is useful.
 * - [STORAGE] → free space first; retrying without space cannot succeed.
 * - [JUNK] → the response is not playable media; remove it, retry won't help.
 *
 * Pure and string-based on purpose: the classification must be unit-testable
 * and must also work for rows written by older app versions that only stored
 * the raw error message.
 */
enum class FailureKind {
    NETWORK,
    HTTP,
    MANIFEST,
    MERGE,
    JUNK,
    STORAGE,
    UNKNOWN;

    /** True when retrying the same request can plausibly succeed. */
    val retryable: Boolean
        get() = this != STORAGE && this != JUNK

    companion object {
        fun from(task: DownloadTask): FailureKind {
            if (task.status != DownloadStatus.FAILED) return UNKNOWN
            val raw = task.error.orEmpty().lowercase()
            val code = task.errorCode.orEmpty().lowercase()
            val text = "$raw $code"

            // Storage first: a disk-full failure can also mention the file or
            // the stream, so it must win over the content classifiers.
            if (text.hasAny(
                    "no space left", "enospc", "insufficient storage", "disk full",
                    "read-only file system", "erofs", "eacces", "permission denied",
                    "not writable", "storage full"
                )
            ) return STORAGE

            if (text.hasAny(
                    "not a media", "not media", "content-type", "content type",
                    "html response", "unexpected html", "too small", "junk",
                    "invalid media", "unsupported content", "not supported media"
                )
            ) return JUNK

            // Merge/transcode failures can happen after an adaptive download
            // completed, so this check must run before the manifest classifier.
            if (text.hasAny(
                    "merge", "mux", "concat", "transcod", "convert", "transformer",
                    "ffmpeg", "audio track"
                )
            ) return MERGE

            // An adaptive task's failure is usually the manifest/segment layer,
            // even when the exception text itself is generic.
            if (task.adaptiveStreamKind != null ||
                text.hasAny(
                    "manifest", "playlist", "m3u8", "mpd", "segment", "variant",
                    "hls", "dash"
                )
            ) return MANIFEST

            // Explicit HTTP status or an HTTP-layer exception.
            val httpContext = text.contains("http") || text.contains("status") ||
                text.contains("response")
            if ((httpContext && HTTP_STATUS.containsMatchIn(text)) || text.hasAny(
                    "http 4", "http 5", "status code", "response code",
                    "forbidden", "not found", "gone", "too many requests"
                )
            ) return HTTP

            if (text.hasAny(
                    "timeout", "timed out", "unknownhost", "unable to resolve",
                    "connect", "socket", "network", "offline", "ssl", "handshake",
                    "interrupted", "connection reset", "broken pipe"
                )
            ) return NETWORK

            return UNKNOWN
        }

        private val HTTP_STATUS = Regex("""\b(4\d{2}|5\d{2})\b""")

        private fun String.hasAny(vararg needles: String): Boolean =
            needles.any { contains(it) }
    }
}
