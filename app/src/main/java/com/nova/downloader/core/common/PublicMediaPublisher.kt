package com.nova.downloader.core.common

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.nova.downloader.core.datastore.SettingsDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** A file that now lives in the public Nova media folder. */
data class PublishedMedia(val path: String, val fileName: String)

/**
 * Publishes a finished download into the shared media collections so Gallery,
 * Photos and other apps can see it.
 *
 * The engine keeps downloading into app-specific staging (workers need
 * `.part` sidecars and atomic renames, which scoped storage does not allow in
 * a public folder). On completion the finished bytes are copied into
 * `Movies/Nova` (video) or `Music/Nova` (audio) and the staging copy is
 * removed by the caller.
 */
interface PublicMediaPublisher {
    /**
     * Copies [file] into the public Nova folder and returns its public
     * identity, or null when publishing is unavailable (for example the
     * legacy storage permission was not granted).
     */
    fun publish(file: File, title: String, mimeType: String): PublishedMedia?

    /** Re-indexes an existing public file after a move/restore. */
    fun scan(path: String, mimeType: String? = null)

    /** Drops a public file's MediaStore row after a rename or delete. */
    fun remove(path: String)

    /**
     * Best-effort TITLE update after an in-place rename.
     *
     * Android 13+ MediaProvider treats TITLE as insert-time metadata and
     * ignores post-publish updates, but the filesystem rename already keeps
     * DISPLAY_NAME (what Gallery shows) in sync. [previousPath] covers the
     * window where MediaStore has not yet rewritten its DATA column.
     */
    fun updateTitle(path: String, title: String, previousPath: String? = null)
}

@Singleton
class AndroidPublicMediaPublisher : PublicMediaPublisher {
    private val context: Context
    private val settings: SettingsDataStore?

    @Inject
    constructor(
        @ApplicationContext context: Context,
        settings: SettingsDataStore
    ) {
        this.context = context
        this.settings = settings
    }

    constructor(context: Context) {
        this.context = context
        this.settings = null
    }

    override fun publish(file: File, title: String, mimeType: String): PublishedMedia? {
        if (!file.isFile || file.length() <= 0L) return null
        val customTreeUri = runCatching {
            settings?.let { runBlocking(Dispatchers.IO) { it.settings.first().customDownloadTreeUri } }
        }.getOrNull().orEmpty()
        if (customTreeUri.isNotBlank()) {
            runCatching { publishToCustomTree(file, title, mimeType, customTreeUri) }
                .getOrNull()?.let { return it }
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                publishScoped(file, title, mimeType)
            } else {
                publishLegacy(file, title, mimeType)
            }
        }.getOrNull()
    }

    private fun publishToCustomTree(
        file: File,
        title: String,
        mimeType: String,
        treeUriString: String
    ): PublishedMedia? {
        val treeUri = Uri.parse(treeUriString)
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val family = mediaFamily(mimeType)
        val displayName = displayNameFor(file, title, family)
        val resolver = context.contentResolver
        val createdUri = DocumentsContract.createDocument(resolver, parentDocUri, mimeType, displayName)
            ?: return null
        try {
            resolver.openOutputStream(createdUri)?.use { output ->
                file.inputStream().buffered(BUFFER_BYTES).use { input ->
                    input.copyTo(output)
                }
            } ?: throw IOException("Document output stream unavailable")
            return PublishedMedia(path = createdUri.toString(), fileName = displayName)
        } catch (failure: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
            throw failure
        }
    }

    override fun scan(path: String, mimeType: String?) {
        if (path.isBlank() || !File(path).isFile) return
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(path),
                mimeType?.let { arrayOf(it) },
                null
            )
        }
    }

    override fun remove(path: String) {
        if (path.isBlank()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                removeScoped(path)
            } else {
                // The scanner also forgets rows whose file no longer exists.
                MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
            }
        }
    }

    override fun updateTitle(path: String, title: String, previousPath: String?) {
        if (path.isBlank() || title.isBlank()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                updateTitleScoped(path, title, previousPath)
            } else {
                // Legacy MediaStore derives TITLE from the file name on scan.
                MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @Suppress("DEPRECATION")
    private fun updateTitleScoped(path: String, title: String, previousPath: String?) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.TITLE, title)
        }
        // A rename is visible to the filesystem before MediaStore rewrites its
        // DATA column, so match either path. TITLE itself is a best-effort
        // update: Android 13+ ignores it after insert.
        val moved = !previousPath.isNullOrBlank() && previousPath != path
        val where = if (moved) {
            "${MediaStore.MediaColumns.DATA} IN (?, ?)"
        } else {
            "${MediaStore.MediaColumns.DATA} = ?"
        }
        val args = if (moved) arrayOf(path, previousPath) else arrayOf(path)
        val collections = listOf(
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        )
        val resolver = context.contentResolver
        collections.forEach { uri ->
            resolver.update(uri, values, where, args)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @Suppress("DEPRECATION")
    private fun removeScoped(path: String) {
        val resolver = context.contentResolver
        val where = "${MediaStore.MediaColumns.DATA} = ?"
        val args = arrayOf(path)
        listOf(
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        ).forEach { uri ->
            resolver.delete(uri, where, args)
        }
    }

    /** MediaStore owns the row; the returned DATA path stays usable by File APIs. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun publishScoped(file: File, title: String, mimeType: String): PublishedMedia? {
        val family = mediaFamily(mimeType)
        val collection = when (family) {
            MediaFamily.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            MediaFamily.IMAGE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            MediaFamily.DOCUMENT -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            MediaFamily.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val folder = relativeFolder(family)
        val displayName = displayNameFor(file, title, family)
        val metadataTitle = title.ifBlank { file.nameWithoutExtension }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.TITLE, metadataTitle)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val uri = try {
            resolver.insert(collection, values)
        } catch (iae: IllegalArgumentException) {
            if (mimeType.equals("audio/opus", ignoreCase = true)) {
                values.put(MediaStore.MediaColumns.MIME_TYPE, "audio/ogg")
                resolver.insert(collection, values)
            } else {
                throw iae
            }
        } ?: return null
        try {
            resolver.openOutputStream(uri)?.use { output ->
                file.inputStream().buffered(BUFFER_BYTES).use { input ->
                    input.copyTo(output)
                }
            } ?: throw IOException("MediaStore returned no output stream")
            resolver.update(
                uri,
                ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                    put(MediaStore.MediaColumns.TITLE, metadataTitle)
                },
                null,
                null
            )
            return identityOf(uri, family)
        } catch (failure: Throwable) {
            // A half-written pending row must not survive a failed publish.
            runCatching { resolver.delete(uri, null, null) }
            throw failure
        }
    }

    /** API 26-28: public Movies/Music/Pictures plus a media scan, guarded by WRITE permission. */
    private fun publishLegacy(file: File, title: String, mimeType: String): PublishedMedia? {
        val family = mediaFamily(mimeType)
        val folder = File(publicRoot(family), NOVA_FOLDER)
        if (!folder.isDirectory && !folder.mkdirs()) return null
        val target = uniqueFile(folder, displayNameFor(file, title, family))
        file.inputStream().buffered(BUFFER_BYTES).use { input ->
            target.outputStream().buffered(BUFFER_BYTES).use { output ->
                input.copyTo(output)
            }
        }
        if (target.length() != file.length()) {
            target.delete()
            return null
        }
        scan(target.absolutePath, mimeType)
        return PublishedMedia(path = target.absolutePath, fileName = target.name)
    }

    private fun identityOf(uri: Uri, family: MediaFamily): PublishedMedia? {
        val projection = arrayOf(
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME
        )
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val data = cursor.getString(0)
            val displayName = cursor.getString(1)
            if (!data.isNullOrBlank()) {
                return PublishedMedia(path = data, fileName = File(data).name)
            }
            // A few OEM providers hide DATA; the collection path plus the
            // provider-chosen DISPLAY_NAME is still the real public file.
            if (!displayName.isNullOrBlank()) {
                val folder = File(publicRoot(family), NOVA_FOLDER)
                val path = File(folder, displayName).absolutePath
                return PublishedMedia(path = path, fileName = displayName)
            }
        }
        return null
    }

    private fun uniqueFile(folder: File, displayName: String): File {
        val direct = File(folder, displayName)
        if (!direct.exists()) return direct
        val extension = direct.extension
        val stem = direct.nameWithoutExtension.ifBlank { "NOVA download" }
        var suffix = 2
        while (true) {
            val name = if (extension.isBlank()) "$stem ($suffix)" else "$stem ($suffix).$extension"
            val candidate = File(folder, name)
            if (!candidate.exists()) return candidate
            suffix++
        }
    }

    /**
     * The file name Gallery shows. The video title wins over the URL-derived
     * staging name, but an already-typed media extension is not duplicated.
     */
    private fun displayNameFor(file: File, title: String, family: MediaFamily): String {
        val defaultExt = when (family) {
            MediaFamily.AUDIO -> "m4a"
            MediaFamily.IMAGE -> "jpg"
            MediaFamily.DOCUMENT -> "srt"
            MediaFamily.VIDEO -> "mp4"
        }
        val extension = file.extension.ifBlank { defaultExt }
        val typedExtension = title.substringAfterLast('.', "").lowercase()
        val rawStem = if (typedExtension in MEDIA_EXTENSIONS) {
            title.substringBeforeLast('.')
        } else {
            title
        }
        val stem = UrlValidator.safeFileName(rawStem).ifBlank { file.nameWithoutExtension }
        return if (extension.isBlank()) stem else "$stem.$extension"
    }

    private enum class MediaFamily { VIDEO, AUDIO, IMAGE, DOCUMENT }

    private fun mediaFamily(mimeType: String): MediaFamily = when {
        mimeType.startsWith("audio/", ignoreCase = true) -> MediaFamily.AUDIO
        mimeType.startsWith("image/", ignoreCase = true) -> MediaFamily.IMAGE
        mimeType.startsWith("text/", ignoreCase = true) ||
            mimeType.contains("subrip", ignoreCase = true) ||
            mimeType.contains("ttml", ignoreCase = true) -> MediaFamily.DOCUMENT
        else -> MediaFamily.VIDEO
    }

    private fun relativeFolder(family: MediaFamily): String = when (family) {
        MediaFamily.AUDIO -> Environment.DIRECTORY_MUSIC + "/" + NOVA_FOLDER
        MediaFamily.IMAGE -> Environment.DIRECTORY_PICTURES + "/" + NOVA_FOLDER
        MediaFamily.DOCUMENT -> Environment.DIRECTORY_DOWNLOADS + "/" + NOVA_FOLDER
        MediaFamily.VIDEO -> Environment.DIRECTORY_MOVIES + "/" + NOVA_FOLDER
    }

    @Suppress("DEPRECATION")
    private fun publicRoot(family: MediaFamily): File = Environment.getExternalStoragePublicDirectory(
        when (family) {
            MediaFamily.AUDIO -> Environment.DIRECTORY_MUSIC
            MediaFamily.IMAGE -> Environment.DIRECTORY_PICTURES
            MediaFamily.DOCUMENT -> Environment.DIRECTORY_DOWNLOADS
            MediaFamily.VIDEO -> Environment.DIRECTORY_MOVIES
        }
    )

    private companion object {
        const val NOVA_FOLDER = "Nova"
        const val BUFFER_BYTES = 1 shl 20
        val MEDIA_EXTENSIONS = setOf(
            "mp4", "m4v", "mov", "mkv", "webm", "3gp", "ts",
            "m4a", "mp3", "opus", "ogg", "aac", "flac", "wav",
            "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "avif",
            "dng", "arw", "cr2", "cr3", "nef", "raf", "rw2", "orf", "pef", "srw",
            "srt", "vtt", "ttml"
        )
    }
}
