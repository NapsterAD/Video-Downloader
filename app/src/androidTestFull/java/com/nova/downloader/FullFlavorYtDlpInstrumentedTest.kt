package com.nova.downloader

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFprobeKit
import com.nova.downloader.engine.extraction.RealYtDlpGateway
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Full-flavor device verification ensuring `youtubedl-android` initializes its
 * embedded Python + yt-dlp + QuickJS runtime cleanly alongside NOVA's LGPL
 * `ffmpeg-kit-full` native binaries without `.so` collisions.
 */
@RunWith(AndroidJUnit4::class)
class FullFlavorYtDlpInstrumentedTest {

    @Test
    fun realYtDlpGateway_initializesCleanlyAlongsideFfmpegKitOnDevice() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val gateway = RealYtDlpGateway(context)
        val version = gateway.version()
        assertTrue(
            "Expected initialized yt-dlp version on device, got '$version'",
            !version.isNullOrBlank()
        )
        // Confirm FFmpegKit / FFprobeKit native libraries remain healthy in the same process.
        val probeSession = FFprobeKit.execute("-version")
        assertTrue(
            "FFprobeKit must remain functional alongside youtubedl-android",
            probeSession.returnCode.isValueSuccess
        )
    }
}
