package com.nova.downloader

import com.nova.downloader.feature.library.loadThumbnail
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Fallback proofs for the platform-only decoder: unusable input always resolves
 * to `null` — the caller's tinted square + glyph — instead of throwing while a
 * list is being flung. No image-loading library is involved.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VideoThumbnailLoaderTest {

    @Test
    fun audio_keeps_its_music_note_instead_of_decoding() = runTest {
        assertNull(loadThumbnail("/nova/media/song.mp3", "audio/mpeg"))
    }

    @Test
    fun blank_path_returns_null() = runTest {
        assertNull(loadThumbnail("", "video/mp4"))
    }

    @Test
    fun missing_video_file_returns_null_instead_of_throwing() = runTest {
        assertNull(loadThumbnail("/nova/no/such/video.mp4", "video/mp4"))
    }
}
