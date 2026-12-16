package com.nova.downloader.core.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

object DownloadStoragePaths {
    fun isContentUri(path: String): Boolean = path.startsWith("content://")

    fun exists(context: Context?, path: String): Boolean {
        if (path.isBlank()) return false
        if (!isContentUri(path)) return File(path).exists()
        val resolver = context?.contentResolver ?: return false
        return runCatching {
            resolver.query(
                Uri.parse(path),
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { it.moveToFirst() } ?: false
        }.getOrDefault(false)
    }

    fun resolveDisplayName(context: Context?, uri: Uri): String? {
        val resolver = context?.contentResolver ?: return null
        return runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}

/** File operations for completed downloads, kept behind an interface for tests. */
interface DownloadFileManager {
    fun delete(path: String): Boolean
    fun exists(path: String): Boolean

    /**
     * Renames a finished file on disk, keeping its extension and choosing a
     * non-colliding name. Returns null when the file no longer exists or the
     * rename fails, so the caller can keep the old path.
     */
    fun rename(path: String, requestedName: String): RenamedFile?

    /** App-owned POSIX workspace for scoped-storage-safe FFmpeg conversions. */
    fun conversionWorkspace(): File? = null

    /** Copies a SAF `content://` document (e.g. `.srt` subtitle) to an app-owned temp file. */
    fun copyContentUriToTemp(
        uriString: String,
        maxBytes: Long = Long.MAX_VALUE,
        targetExt: String? = null
    ): File? = null
}

/** New on-disk identity after a successful rename. */
data class RenamedFile(val fileName: String, val path: String)

class AndroidDownloadFileManager : DownloadFileManager {
    private val context: Context?
    private val media: PublicMediaPublisher

    @Inject
    constructor(
        @ApplicationContext context: Context,
        media: PublicMediaPublisher
    ) {
        this.context = context
        this.media = media
    }

    /** JVM unit tests use the filesystem only; production gets the publisher. */
    constructor(media: PublicMediaPublisher) {
        this.context = null
        this.media = media
    }

    constructor() : this(NoopPublicMediaPublisher)

    override fun delete(path: String): Boolean {
        if (DownloadStoragePaths.isContentUri(path)) {
            val resolver = context?.contentResolver ?: return false
            val uri = Uri.parse(path)
            val deleted = runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false) ||
                runCatching { resolver.delete(uri, null, null) > 0 }.getOrDefault(false)
            return deleted
        }
        val deleted = runCatching { File(path).delete() }.getOrDefault(false)
        if (deleted) media.remove(path)
        return deleted
    }

    override fun exists(path: String): Boolean = DownloadStoragePaths.exists(context, path)

    override fun rename(path: String, requestedName: String): RenamedFile? {
        if (DownloadStoragePaths.isContentUri(path)) {
            val resolver = context?.contentResolver ?: return null
            val uri = Uri.parse(path)
            val currentName = DownloadStoragePaths.resolveDisplayName(context, uri)
            val extension = currentName?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() }
            val stem = requestedName.substringBeforeLast('.', requestedName)
            val base = UrlValidator.safeFileName(
                stem.ifBlank { currentName?.substringBeforeLast('.', currentName) ?: "NOVA download" }
            )
            if (base.isBlank()) return null
            val targetName = extension?.let { "$base.$it" } ?: base
            val renamedUri = runCatching {
                DocumentsContract.renameDocument(resolver, uri, targetName)
            }.getOrNull() ?: return null
            return RenamedFile(targetName, renamedUri.toString())
        }
        val old = File(path)
        if (!old.exists()) return null
        val extension = old.extension.takeIf { it.isNotBlank() }
        // The user edits the title, not the container: a typed ".mp4" is
        // stripped so the final name has exactly one, real extension.
        val stem = requestedName.substringBeforeLast('.', requestedName)
        val base = UrlValidator.safeFileName(stem.ifBlank { old.nameWithoutExtension })
        if (base.isBlank()) return null

        val parent = old.parentFile ?: return null
        var candidate = File(parent, extension?.let { "$base.$it" } ?: base)
        var suffix = 2
        while (candidate.exists() && candidate.absolutePath != old.absolutePath) {
            val name = extension?.let { "$base ($suffix).$it" } ?: "$base ($suffix)"
            candidate = File(parent, name)
            suffix++
        }
        if (candidate.absolutePath == old.absolutePath) {
            return RenamedFile(old.name, old.absolutePath)
        }
        return if (old.renameTo(candidate)) {
            // The rename itself keeps DISPLAY_NAME (what Gallery and the share
            // sheet read) current. Drop a stale row if the provider still
            // points at the old path, re-index the new one, and refresh TITLE
            // where the platform allows it.
            media.remove(old.absolutePath)
            media.scan(candidate.absolutePath)
            media.updateTitle(candidate.absolutePath, requestedName, old.absolutePath)
            RenamedFile(candidate.name, candidate.absolutePath)
        } else {
            null
        }
    }

    override fun conversionWorkspace(): File? = context?.let { ctx ->
        (ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: ctx.cacheDir).apply { mkdirs() }
    }

    override fun copyContentUriToTemp(
        uriString: String,
        maxBytes: Long,
        targetExt: String?
    ): File? {
        val ctx = context ?: return null
        if (!DownloadStoragePaths.isContentUri(uriString)) {
            val plain = File(uriString)
            if (!plain.isFile || plain.length() > maxBytes) return null
            val workspace = conversionWorkspace() ?: return plain
            val ext = (targetExt ?: plain.extension).ifBlank { "tmp" }
            val dest = File(workspace, ".nova-copy-${UUID.randomUUID()}.$ext")
            return runCatching {
                plain.copyTo(dest, overwrite = true)
                dest
            }.getOrElse {
                dest.delete()
                null
            }
        }
        val uri = Uri.parse(uriString)
        val workspace = conversionWorkspace() ?: return null
        val displayExt = DownloadStoragePaths.resolveDisplayName(ctx, uri)
            ?.substringAfterLast('.', "")
            ?.takeIf { it.isNotBlank() && it.length <= 8 }
        val ext = (targetExt ?: displayExt).orEmpty().ifBlank { "tmp" }
        val dest = File(workspace, ".nova-uri-${UUID.randomUUID()}.$ext")
        return runCatching {
            val resolver = ctx.contentResolver
            resolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) {
                            dest.delete()
                            return null
                        }
                        output.write(buf, 0, read)
                    }
                }
            } ?: return null
            dest.takeIf { it.isFile && it.length() > 0L }
        }.getOrElse {
            dest.delete()
            null
        }
    }
}

/** No-op publisher for unit tests that only exercise the filesystem. */
object NoopPublicMediaPublisher : PublicMediaPublisher {
    override fun publish(file: File, title: String, mimeType: String): PublishedMedia? = null
    override fun scan(path: String, mimeType: String?) = Unit
    override fun remove(path: String) = Unit
    override fun updateTitle(path: String, title: String, previousPath: String?) = Unit
}

/** Shares a downloaded file through a system chooser using a scoped content URI. */
object FileSharing {
    fun shareIntent(context: Context, path: String, mimeType: String): Intent? {
        if (DownloadStoragePaths.isContentUri(path)) {
            val uri = Uri.parse(path)
            val label = DownloadStoragePaths.resolveDisplayName(context, uri) ?: "NOVA download"
            return Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, label)
                clipData = android.content.ClipData.newUri(context.contentResolver, "NOVA download", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.let { Intent.createChooser(it, "Share file") }
        }
        val file = runCatching { File(path).canonicalFile }.getOrNull() ?: return null
        if (!file.exists()) return null
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return null

        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            clipData = android.content.ClipData.newUri(context.contentResolver, "NOVA download", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.let { Intent.createChooser(it, "Share file") }
    }
}
