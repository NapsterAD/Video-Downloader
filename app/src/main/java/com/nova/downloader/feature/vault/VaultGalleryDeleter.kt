package com.nova.downloader.feature.vault

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.nova.downloader.core.vault.VaultImportItemOutcome

/**
 * Coordinates user-approved permanent deletion of original gallery items ONLY
 * after the corresponding item has been verified and committed to Vault.
 *
 * - API 30+ (`R+`): uses `MediaStore.createDeleteRequest` (NEVER `createTrashRequest`).
 *   If Photo Picker URIs are rejected by `createDeleteRequest`, first attempts
 *   mapping verified local picker row IDs and otherwise falls back cleanly to
 *   prompting manual Gallery deletion.
 * - API 29 (`Q`): deletes directly and catches `RecoverableSecurityException`
 *   to request user confirmation item-by-item.
 * - API 26-28 (`< Q`): requires `WRITE_EXTERNAL_STORAGE` runtime permission,
 *   then deletes directly via `ContentResolver.delete`.
 */
object VaultGalleryDeleter {

    enum class Strategy { MEDIA_STORE_BATCH, API29_RECOVERABLE }

    sealed interface Preparation {
        data class LaunchSystemConfirm(
            val intentSender: IntentSender,
            val strategy: Strategy,
            val remainingQueue: List<VaultImportItemOutcome>,
            val deletedSoFar: Int,
            val skippedOrFailedSoFar: Int
        ) : Preparation

        data class Completed(
            val deleted: Int,
            val skippedOrFailed: Int
        ) : Preparation

        data object NeedsLegacyWritePermission : Preparation
        data object RequiresManualGalleryDelete : Preparation
    }

    fun prepare(
        context: Context,
        items: List<VaultImportItemOutcome>
    ): Preparation {
        if (items.isEmpty()) return Preparation.Completed(deleted = 0, skippedOrFailed = 0)
        val resolver = context.contentResolver

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return prepareApi30Plus(resolver, items)
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            return processApi29Queue(resolver, items, deletedSoFar = 0, skippedSoFar = 0)
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return Preparation.NeedsLegacyWritePermission
        }
        var deleted = 0
        var failed = 0
        items.forEach { item ->
            val ok = runCatching { resolver.delete(item.uri, null, null) > 0 }.getOrDefault(false)
            if (ok) deleted++ else failed++
        }
        return if (deleted == 0 && failed > 0) {
            Preparation.RequiresManualGalleryDelete
        } else {
            Preparation.Completed(deleted = deleted, skippedOrFailed = failed)
        }
    }

    fun continueApi29Queue(
        context: Context,
        remainingQueue: List<VaultImportItemOutcome>,
        consentGranted: Boolean,
        deletedSoFar: Int,
        skippedSoFar: Int
    ): Preparation {
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.Q) {
            return Preparation.Completed(deleted = deletedSoFar, skippedOrFailed = skippedSoFar)
        }
        if (remainingQueue.isEmpty()) {
            return Preparation.Completed(deleted = deletedSoFar, skippedOrFailed = skippedSoFar)
        }
        val resolver = context.contentResolver
        val head = remainingQueue.first()
        val tail = remainingQueue.drop(1)
        var nextDeleted = deletedSoFar
        var nextSkipped = skippedSoFar
        if (consentGranted) {
            val ok = runCatching { resolver.delete(head.uri, null, null) > 0 }.getOrDefault(false)
            if (ok) nextDeleted++ else nextSkipped++
        } else {
            nextSkipped++
        }
        return processApi29Queue(resolver, tail, nextDeleted, nextSkipped)
    }

    private fun prepareApi30Plus(
        resolver: ContentResolver,
        items: List<VaultImportItemOutcome>
    ): Preparation {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return Preparation.RequiresManualGalleryDelete
        }
        val rawUris = items.map { it.uri }
        val directPending = runCatching {
            MediaStore.createDeleteRequest(resolver, rawUris)
        }.getOrNull()
        if (directPending != null) {
            return Preparation.LaunchSystemConfirm(
                intentSender = directPending.intentSender,
                strategy = Strategy.MEDIA_STORE_BATCH,
                remainingQueue = items,
                deletedSoFar = 0,
                skippedOrFailedSoFar = 0
            )
        }
        val mappedUris = items.mapNotNull { extractStandardMediaStoreUri(it.uri, it.mimeType) }
        if (mappedUris.isNotEmpty()) {
            val mappedPending = runCatching {
                MediaStore.createDeleteRequest(resolver, mappedUris)
            }.getOrNull()
            if (mappedPending != null) {
                return Preparation.LaunchSystemConfirm(
                    intentSender = mappedPending.intentSender,
                    strategy = Strategy.MEDIA_STORE_BATCH,
                    remainingQueue = items,
                    deletedSoFar = 0,
                    skippedOrFailedSoFar = 0
                )
            }
        }
        return Preparation.RequiresManualGalleryDelete
    }

    private fun processApi29Queue(
        resolver: ContentResolver,
        queue: List<VaultImportItemOutcome>,
        deletedSoFar: Int,
        skippedSoFar: Int
    ): Preparation {
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.Q) {
            return Preparation.Completed(deletedSoFar, skippedSoFar)
        }
        var deleted = deletedSoFar
        var skipped = skippedSoFar
        for (index in queue.indices) {
            val item = queue[index]
            try {
                val count = resolver.delete(item.uri, null, null)
                if (count > 0) deleted++ else skipped++
            } catch (error: RecoverableSecurityException) {
                return Preparation.LaunchSystemConfirm(
                    intentSender = error.userAction.actionIntent.intentSender,
                    strategy = Strategy.API29_RECOVERABLE,
                    remainingQueue = queue.drop(index),
                    deletedSoFar = deleted,
                    skippedOrFailedSoFar = skipped
                )
            } catch (_: SecurityException) {
                skipped++
            } catch (_: Exception) {
                skipped++
            }
        }
        return if (deleted == 0 && skipped > 0) {
            Preparation.RequiresManualGalleryDelete
        } else {
            Preparation.Completed(deleted = deleted, skippedOrFailed = skipped)
        }
    }

    /**
     * Converts standard Android Photo Picker URIs such as
     * `content://media/picker/0/com.android.providers.media.photopicker/media/<id>`
     * or `content://media/picker_get_content/.../media/<id>` into a standard
     * `MediaStore` row URI if `<id>` is numeric. Never uses trash APIs.
     */
    internal fun extractStandardMediaStoreUri(uri: Uri, mimeType: String?): Uri? {
        if (uri.authority != MediaStore.AUTHORITY) return if (uri.scheme == "content") uri else null
        val segments = uri.pathSegments
        val first = segments.firstOrNull()
        if (first != "picker" && first != "picker_get_content") {
            return uri
        }
        val mediaId = segments.lastOrNull()?.toLongOrNull() ?: return null
        val collection = when {
            mimeType?.startsWith("video/", ignoreCase = true) == true ->
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else ->
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        return ContentUris.withAppendedId(collection, mediaId)
    }
}
