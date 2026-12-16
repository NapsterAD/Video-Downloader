package com.nova.downloader.engine.browser

import android.content.Context
import android.os.Environment
import android.util.Base64
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.downloader.DownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Native sink for the user-triggered MediaRecorder fallback on blob/MSE pages. */
@Singleton
class MseRecordingManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: DownloadRepository
) {
    private data class Session(
        val id: String,
        val title: String,
        val pageUrl: String,
        val mimeType: String,
        val part: File,
        val target: File,
        val output: FileOutputStream,
        var bytes: Long = 0L
    )

    private val sessions = ConcurrentHashMap<String, Session>()

    /** Process death cannot resume a MediaRecorder bridge; remove its stale parts. */
    fun cleanupStaleParts() {
        val root = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            ?: File(context.filesDir, "downloads")
        root.listFiles { file -> file.name.endsWith(RECORDING_PART_SUFFIX) }
            .orEmpty()
            .forEach { it.delete() }
    }

    suspend fun start(id: String, title: String, pageUrl: String, mimeType: String) {
        if (!ID.matches(id) || sessions.containsKey(id)) return
        val root = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            ?: File(context.filesDir, "downloads")
        root.mkdirs()
        val base = UrlValidator.safeFileName(title.ifBlank { "Browser recording" })
        val extension = when {
            mimeType.contains("webm", true) -> "webm"
            mimeType.contains("mp4", true) -> "mp4"
            else -> "mkv"
        }
        val target = uniqueFile(root, base, extension)
        val part = File(target.parentFile, "${target.name}.recording.part")
        val session = Session(
            id = id,
            title = title.ifBlank { "Browser recording" },
            pageUrl = pageUrl,
            mimeType = mimeType.takeIf { it.startsWith("video/") || it.startsWith("audio/") }
                ?: "video/webm",
            part = part,
            target = target,
            output = FileOutputStream(part, false)
        )
        sessions[id] = session
    }

    suspend fun append(id: String, encoded: String) {
        val session = sessions[id] ?: return
        if (encoded.length > MAX_BASE64_CHARS) {
            abort(id)
            return
        }
        val bytes = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull() ?: return
        if (bytes.isEmpty() || bytes.size > MAX_CHUNK_BYTES) return
        synchronized(session) {
            if (session.bytes + bytes.size > MAX_RECORDING_BYTES) {
                throw IllegalStateException("Recording reached the 4 GiB safety limit")
            }
            session.output.write(bytes)
            session.bytes += bytes.size
        }
    }

    suspend fun finish(id: String): DownloadTask? {
        val session = sessions.remove(id) ?: return null
        synchronized(session) {
            runCatching { session.output.fd.sync() }
            session.output.close()
        }
        if (session.bytes <= 0L || !session.part.renameTo(session.target)) {
            session.part.delete()
            return null
        }
        val now = System.currentTimeMillis()
        val task = DownloadTask(
            id = "record-$now-${id.take(12)}",
            title = session.title,
            sourceUrl = session.pageUrl,
            resolvedUrl = session.pageUrl,
            pageUrl = session.pageUrl,
            format = session.target.extension,
            quality = "Recorded",
            totalBytes = session.bytes,
            downloadedBytes = session.bytes,
            status = DownloadStatus.COMPLETED,
            fileName = session.target.name,
            mimeType = session.mimeType,
            destinationPath = session.target.absolutePath,
            createdAt = now,
            updatedAt = now
        )
        return if (runCatching { repository.upsert(task) }.isSuccess) {
            task
        } else {
            // Do not leave a finished file with no Library owner.
            session.target.delete()
            null
        }
    }

    fun abort(id: String) {
        val session = sessions.remove(id) ?: return
        synchronized(session) { runCatching { session.output.close() } }
        session.part.delete()
    }

    private fun uniqueFile(root: File, base: String, extension: String): File {
        var candidate = File(root, "$base.$extension")
        var suffix = 2
        while (candidate.exists() || File(root, "${candidate.name}.recording.part").exists()) {
            candidate = File(root, "$base ($suffix).$extension")
            suffix++
        }
        return candidate
    }

    private companion object {
        val ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        const val MAX_CHUNK_BYTES = 48 * 1024
        const val MAX_BASE64_CHARS = 70_000
        const val MAX_RECORDING_BYTES = 4L * 1024L * 1024L * 1024L
        const val RECORDING_PART_SUFFIX = ".recording.part"
    }
}
