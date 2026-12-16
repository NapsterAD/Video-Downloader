package com.nova.downloader.feature.vault

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.app.RemoteAction
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.vault.VaultImportItemOutcome
import com.nova.downloader.core.vault.VaultImportItemStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class VaultGalleryDeleterTest {

    private fun sampleItem(uri: Uri, mimeType: String = "image/jpeg") = VaultImportItemOutcome(
        uri = uri,
        displayName = "sample.jpg",
        status = VaultImportItemStatus.ADDED,
        taskId = "task-1",
        mimeType = mimeType
    )

    @Test
    @Config(sdk = [28])
    fun `api 28 requests write permission when missing and deletes when granted`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val items = listOf(sampleItem(Uri.parse("content://media/external/images/media/10")))

        assertEquals(
            VaultGalleryDeleter.Preparation.NeedsLegacyWritePermission,
            VaultGalleryDeleter.prepare(context, items)
        )

        val app = Shadows.shadowOf(context as android.app.Application)
        app.grantPermissions(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        val withPerm = VaultGalleryDeleter.prepare(context, items)
        assertEquals(VaultGalleryDeleter.Preparation.Completed(deleted = 1, skippedOrFailed = 0), withPerm)
    }

    @Test
    @Config(sdk = [29])
    fun `api 29 prompts RecoverableSecurityException and keeps file if user denies consent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uri = Uri.parse("content://nova.api29.test/images/99")
        val item = sampleItem(uri)
        val throwingProvider = object : android.content.ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?
            ) = null

            override fun getType(uri: Uri) = "image/jpeg"
            override fun insert(uri: Uri, values: android.content.ContentValues?) = null
            override fun update(
                uri: Uri,
                values: android.content.ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?
            ) = 0

            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
                val pi = PendingIntent.getActivity(
                    context,
                    0,
                    Intent("test.action"),
                    PendingIntent.FLAG_IMMUTABLE
                )
                val action = RemoteAction(
                    Icon.createWithContentUri("content://icon"),
                    "Delete",
                    "Delete item",
                    pi
                )
                throw RecoverableSecurityException(SecurityException("Need user consent"), "Allow delete", action)
            }
        }
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("nova.api29.test", throwingProvider)

        val prep = VaultGalleryDeleter.prepare(context, listOf(item))
        assertTrue(prep is VaultGalleryDeleter.Preparation.LaunchSystemConfirm)
        val confirm = prep as VaultGalleryDeleter.Preparation.LaunchSystemConfirm
        assertEquals(VaultGalleryDeleter.Strategy.API29_RECOVERABLE, confirm.strategy)

        // User denies confirmation -> original is NOT deleted (0 deleted, 1 kept -> honest fallback)
        val afterDeny = VaultGalleryDeleter.continueApi29Queue(
            context = context,
            remainingQueue = confirm.remainingQueue,
            consentGranted = false,
            deletedSoFar = confirm.deletedSoFar,
            skippedSoFar = confirm.skippedOrFailedSoFar
        )
        assertEquals(VaultGalleryDeleter.Preparation.RequiresManualGalleryDelete, afterDeny)
    }

    @Test
    @Config(sdk = [33])
    fun `api 33 maps photo picker URI cleanly and falls back safely when createDeleteRequest rejects`() {
        val pickerPhoto = Uri.parse(
            "content://media/picker/0/com.android.providers.media.photopicker/media/4242"
        )
        val mappedPhoto = VaultGalleryDeleter.extractStandardMediaStoreUri(pickerPhoto, "image/jpeg")
        assertEquals(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI.buildUpon().appendPath("4242").build(),
            mappedPhoto
        )

        val pickerVideo = Uri.parse(
            "content://media/picker_get_content/0/com.android.providers.media.photopicker/media/777"
        )
        val mappedVideo = VaultGalleryDeleter.extractStandardMediaStoreUri(pickerVideo, "video/mp4")
        assertEquals(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI.buildUpon().appendPath("777").build(),
            mappedVideo
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val result = VaultGalleryDeleter.prepare(context, listOf(sampleItem(pickerPhoto)))
        assertTrue(
            result is VaultGalleryDeleter.Preparation.LaunchSystemConfirm ||
                result == VaultGalleryDeleter.Preparation.RequiresManualGalleryDelete
        )
    }
}
