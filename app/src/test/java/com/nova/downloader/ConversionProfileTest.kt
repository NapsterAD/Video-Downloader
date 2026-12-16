package com.nova.downloader

import com.nova.downloader.core.model.OutputProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversionProfileTest {

    @Test
    fun `compatible video profile is truthful AVC AAC MP4`() {
        val profile = OutputProfile.COMPATIBLE_MP4
        assertEquals("mp4", profile.outputExtension)
        assertEquals("video/mp4", profile.outputMimeType)
        assertFalse(profile.name.contains("MP3"))
    }

    @Test
    fun `audio profile publishes M4A rather than pretending to be MP3`() {
        val profile = OutputProfile.AUDIO_M4A
        assertEquals("m4a", profile.outputExtension)
        assertEquals("audio/mp4", profile.outputMimeType)
        assertTrue(profile.name.contains("M4A"))
        assertTrue(profile.isAudioOnly)
    }

    @Test
    fun `mp3 and opus profiles expose honest containers and mimes`() {
        assertEquals("mp3", OutputProfile.AUDIO_MP3.outputExtension)
        assertEquals("audio/mpeg", OutputProfile.AUDIO_MP3.outputMimeType)
        assertTrue(OutputProfile.AUDIO_MP3.isAudioOnly)

        assertEquals("opus", OutputProfile.AUDIO_OPUS.outputExtension)
        assertEquals("audio/opus", OutputProfile.AUDIO_OPUS.outputMimeType)
        assertTrue(OutputProfile.AUDIO_OPUS.isAudioOnly)
    }
}
