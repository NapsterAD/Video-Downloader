package com.nova.downloader

import android.content.Context
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.common.AndroidDownloadFileManager
import com.nova.downloader.core.common.AndroidPublicMediaPublisher
import com.nova.downloader.core.common.DownloadStoragePaths
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * Legacy Android 8.0-9 (API 26-28) publish/subtitle/storage behavior plus
 * content:// URI recognition for custom SAF folders.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 28])
class LegacyStorageAndPublisherTest {

    @Test
    fun `legacy api publishes subtitles into Download Nova folder`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val publisher = AndroidPublicMediaPublisher(context)
        val stageDir = Files.createTempDirectory("nova-sub-stage").toFile()
        val stagedSrt = File(stageDir, "captions.srt").apply {
            writeText("1\n00:00:00,000 --> 00:00:02,000\nHello NOVA\n")
        }

        val published = publisher.publish(stagedSrt, "My Video (English)", "application/x-subrip")
        assertNotNull(published)
        val out = File(published!!.path)
        try {
            assertTrue(out.isFile)
            assertTrue(out.parentFile?.name == "Nova")
            assertEquals(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).name,
                out.parentFile?.parentFile?.name
            )
            assertArrayEquals(stagedSrt.readBytes(), out.readBytes())
        } finally {
            out.delete()
            stageDir.deleteRecursively()
        }
    }

    @Test
    fun `content uri helper and file manager distinguish file paths cleanly`() {
        assertTrue(DownloadStoragePaths.isContentUri("content://com.android.externalstorage.documents/document/1"))
        assertFalse(DownloadStoragePaths.isContentUri("/storage/emulated/0/Movies/Nova/a.mp4"))

        val manager = AndroidDownloadFileManager()
        assertFalse(manager.exists("content://nonexistent/123"))
    }
}
