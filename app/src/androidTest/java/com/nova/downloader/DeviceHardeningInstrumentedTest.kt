package com.nova.downloader

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFprobeKit
import com.nova.downloader.core.common.AndroidPublicMediaPublisher
import com.nova.downloader.core.common.BrowsingData
import com.nova.downloader.core.media.CoverArt
import com.nova.downloader.core.media.IsoBmffMetadataTagger
import com.nova.downloader.core.media.IsoBmffTagUpdate
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.vault.crypto.AndroidKeystorePinMixer
import com.nova.downloader.core.vault.crypto.VaultCrypto
import com.nova.downloader.core.vault.crypto.VaultItemMetadata
import com.nova.downloader.core.vault.crypto.VaultKeyWrapper
import com.nova.downloader.core.vault.crypto.VaultMetadataStore
import com.nova.downloader.core.vault.crypto.WrappedKey
import com.nova.downloader.engine.conversion.AndroidFfmpegCommandRunner
import com.nova.downloader.engine.conversion.ConversionOptions
import com.nova.downloader.engine.conversion.FfmpegMediaConverter
import com.nova.downloader.engine.downloader.DownloadRecoveryJobService
import com.nova.downloader.feature.library.loadThumbnail
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed instrumentation verification on connected devices:
 * - Android JobScheduler persistence and cancellation ([DownloadRecoveryJobService])
 * - Tink StreamingAead + VaultMetadataStore encrypted sidecar round-trip
 * - WebView private-session cookie/storage wipe
 */
@RunWith(AndroidJUnit4::class)
class DeviceHardeningInstrumentedTest {

    private class MemoryAesWrapper : VaultKeyWrapper {
        override val alias: String = "test.device.wrapper"
        private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        override fun isAvailable(): Boolean = true
        override fun wrap(plaintext: ByteArray, aad: ByteArray): WrappedKey {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(aad)
            return WrappedKey(cipher.doFinal(plaintext), cipher.iv)
        }
        override fun unwrap(wrapped: WrappedKey, aad: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, wrapped.nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(wrapped.ciphertext)
        }
        override fun deleteKey() = Unit
    }

    @Test
    fun jobScheduler_registersAndCancelsRecoveryJobOnDevice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scheduler = context.getSystemService(JobScheduler::class.java)
        assertNotNull(scheduler)
        scheduler.cancel(DownloadRecoveryJobService.JOB_ID)

        try {
            DownloadRecoveryJobService.syncSchedule(context, hasPending = true, wifiOnly = true)
            val unmetered = scheduler.allPendingJobs.firstOrNull {
                it.id == DownloadRecoveryJobService.JOB_ID
            }
            assertNotNull(unmetered)
            assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, unmetered!!.networkType)
            assertTrue(unmetered.isPersisted)

            DownloadRecoveryJobService.syncSchedule(context, hasPending = false, wifiOnly = true)
            assertNull(
                scheduler.allPendingJobs.firstOrNull { it.id == DownloadRecoveryJobService.JOB_ID }
            )
        } finally {
            scheduler.cancel(DownloadRecoveryJobService.JOB_ID)
        }
    }

    @Test
    fun vaultMetadataStore_encryptsWithHardwarePinEnvelopeOnDevice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.noBackupFilesDir, "device-vault-test-${UUID.randomUUID()}").apply {
            mkdirs()
        }
        val mixerAlias = "nova.test.pin.hmac.${UUID.randomUUID()}"
        val mixer = AndroidKeystorePinMixer(mixerAlias)
        try {
            val wrapper = MemoryAesWrapper()
            val pin = "246810".toCharArray()
            val created = VaultCrypto.createWithPin(
                keystore = wrapper,
                pin = pin,
                pinMixer = mixer,
                l1Keystore = null,
                l1Optional = true
            )
            val aead = VaultCrypto.openWithPin(created.envelope, pin, wrapper, mixer)
            val metaFile = File(dir, "task-hw.meta")
            val tmpFile = File(dir, "task-hw.meta.tmp")

            VaultMetadataStore.write(
                streamingAead = aead,
                destination = metaFile,
                tempFile = tmpFile,
                taskId = "task-hw",
                metadata = VaultItemMetadata(
                    title = "Hardware Vault Secret",
                    fileName = "secret-hardware.mp4",
                    sourceUrl = "https://vault.test/secret.mp4",
                    pageUrl = "https://vault.test/watch",
                    mimeType = "video/mp4"
                )
            )

            assertTrue(metaFile.isFile)
            val diskText = String(metaFile.readBytes(), Charsets.ISO_8859_1)
            assertFalse(diskText.contains("Hardware Vault Secret"))
            assertFalse(diskText.contains("vault.test"))

            val decrypted = VaultMetadataStore.read(aead, metaFile, "task-hw")
            assertNotNull(decrypted)
            assertEquals("Hardware Vault Secret", decrypted!!.title)
            assertEquals("secret-hardware.mp4", decrypted.fileName)
            assertEquals("https://vault.test/secret.mp4", decrypted.sourceUrl)
        } finally {
            runCatching { mixer.deleteKey() }
            dir.deleteRecursively()
        }
    }

    @Test
    fun privateSessionClear_removesWebViewCookiesWithoutDestroyingTab() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        lateinit var webView: WebView
        instrumentation.runOnMainSync {
            webView = WebView(context)
            val cookies = CookieManager.getInstance()
            cookies.setAcceptCookie(true)
            cookies.setCookie("https://nova-private.test", "session=secret123")
            cookies.flush()
        }

        val ok = runBlocking { BrowsingData.clearPrivateSession(context, listOf(webView)) }
        assertTrue(ok)
        val after = CookieManager.getInstance().getCookie("https://nova-private.test").orEmpty()
        assertTrue(after.isBlank())

        instrumentation.runOnMainSync { webView.destroy() }
    }

    @Test
    fun isoBmffTagger_embedsTagsAndCoverArtReadableByHardwareRetriever() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "nova-tagger-hw-${UUID.randomUUID()}").apply { mkdirs() }
        val m4aFile = File(dir, "hardware-test.m4a")
        try {
            // Mux a genuine Android AAC audio container with zero initial metadata.
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44_100, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
                setByteBuffer("csd-0", ByteBuffer.wrap(byteArrayOf(0x12, 0x08)))
            }
            val muxer = MediaMuxer(m4aFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val trackIndex = muxer.addTrack(format)
            muxer.start()
            val silentAacFrame = byteArrayOf(0x21, 0x10, 0x04, 0x60, 0x8C.toByte(), 0x1C)
            val info = MediaCodec.BufferInfo().apply {
                offset = 0
                size = silentAacFrame.size
                presentationTimeUs = 0L
                flags = MediaCodec.BUFFER_FLAG_KEY_FRAME
            }
            muxer.writeSampleData(trackIndex, ByteBuffer.wrap(silentAacFrame), info)
            info.presentationTimeUs = 23_220L
            muxer.writeSampleData(trackIndex, ByteBuffer.wrap(silentAacFrame), info)
            muxer.stop()
            muxer.release()

            val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(255, 110, 48))
            }
            val coverBytes = ByteArrayOutputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out))
                bitmap.recycle()
                out.toByteArray()
            }

            assertTrue(
                IsoBmffMetadataTagger.writeTags(
                    file = m4aFile,
                    update = IsoBmffTagUpdate(
                        title = "NOVA Hardware Track",
                        artist = "NOVA Artist",
                        tool = "NOVA",
                        coverArt = CoverArt(coverBytes, CoverArt.Format.JPEG)
                    )
                )
            )

            // Verify real Android Stagefright MediaMetadataRetriever parses tags, audio track & artwork.
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(m4aFile.absolutePath)
                assertEquals("NOVA Hardware Track", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
                assertEquals("NOVA Artist", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
                assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                val art = retriever.embeddedPicture
                assertNotNull("Expected embedded covr picture from MediaMetadataRetriever", art)
                val decoded = BitmapFactory.decodeByteArray(art!!, 0, art.size)
                assertNotNull(decoded)
                assertEquals(64, decoded!!.width)
                assertEquals(64, decoded.height)
                decoded.recycle()
            } finally {
                retriever.release()
            }

            // Also verify NOVA's audio thumbnail loader decodes the embedded picture.
            val thumb = runBlocking { loadThumbnail(m4aFile.absolutePath, "audio/mp4", context) }
            assertNotNull("VideoThumbnailLoader must expose embedded M4A cover art", thumb)
            assertEquals(64, thumb!!.width)

            // Rename update preserves artist and cover artwork.
            assertTrue(
                IsoBmffMetadataTagger.writeTags(
                    file = m4aFile,
                    update = IsoBmffTagUpdate(title = "Renamed On Device")
                )
            )
            val afterRename = MediaMetadataRetriever()
            try {
                afterRename.setDataSource(m4aFile.absolutePath)
                assertEquals("Renamed On Device", afterRename.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
                assertEquals("NOVA Artist", afterRename.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
                assertNotNull(afterRename.embeddedPicture)
            } finally {
                afterRename.release()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun ffmpegKit_encodesTrueMp3OpusAndBurnsSubtitlesOnDevice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "nova-ffmpeg-hw-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val runner = AndroidFfmpegCommandRunner(context)
            assertTrue("Native FFmpegKit libraries must be loaded", runner.isNativeAvailable())
            val converter = FfmpegMediaConverter(context, runner)
            assertTrue(converter.isSupported(OutputProfile.AUDIO_MP3))
            assertTrue(converter.isSupported(OutputProfile.AUDIO_OPUS))

            // 1. Mux real Android AAC audio for MP3 / Opus transcodes
            val aacInput = File(dir, "input.m4a")
            val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44_100, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
                setByteBuffer("csd-0", ByteBuffer.wrap(byteArrayOf(0x12, 0x08)))
            }
            val aMuxer = MediaMuxer(aacInput.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val aTrack = aMuxer.addTrack(audioFormat)
            aMuxer.start()
            val frame = byteArrayOf(0x21, 0x10, 0x04, 0x60, 0x8C.toByte(), 0x1C)
            val aInfo = MediaCodec.BufferInfo()
            for (i in 0 until 15) {
                aInfo.set(0, frame.size, i * 23_220L, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                aMuxer.writeSampleData(aTrack, ByteBuffer.wrap(frame), aInfo)
            }
            aMuxer.stop()
            aMuxer.release()

            val coverFile = File(dir, "cover.jpg")
            Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(30, 144, 255))
                coverFile.outputStream().use { compress(Bitmap.CompressFormat.JPEG, 90, it) }
                recycle()
            }

            // 2. Encode true MP3 with custom bitrate, ID3 metadata & attached cover art
            val mp3Out = File(dir, "output.mp3")
            runBlocking {
                converter.convert(
                    input = aacInput,
                    output = mp3Out,
                    allowedRoot = dir,
                    profile = OutputProfile.AUDIO_MP3,
                    options = ConversionOptions(
                        audioBitrateKbps = 320,
                        title = "True MP3 Track",
                        artist = "NOVA Studio",
                        coverArtFile = coverFile
                    )
                )
            }
            assertTrue(mp3Out.isFile && mp3Out.length() > 0L)
            val mp3Info = FFprobeKit.getMediaInformation(mp3Out.absolutePath).mediaInformation
            assertNotNull(mp3Info)
            assertEquals("mp3", mp3Info!!.streams.first { it.type == "audio" }.codec)
            val mp3Ret = MediaMetadataRetriever()
            try {
                mp3Ret.setDataSource(mp3Out.absolutePath)
                assertEquals("True MP3 Track", mp3Ret.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
                assertEquals("NOVA Studio", mp3Ret.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
                assertNotNull("Expected ID3v2 APIC cover art in MP3", mp3Ret.embeddedPicture)
            } finally {
                mp3Ret.release()
            }

            // 3. Encode true Opus (160 kbps) + verify Scoped Storage MediaStore publish compatibility
            val opusOut = File(dir, "output.opus")
            runBlocking {
                converter.convert(
                    input = aacInput,
                    output = opusOut,
                    allowedRoot = dir,
                    profile = OutputProfile.AUDIO_OPUS,
                    options = ConversionOptions(
                        audioBitrateKbps = 160,
                        title = "True Opus Track",
                        artist = "NOVA Studio"
                    )
                )
            }
            assertTrue(opusOut.isFile && opusOut.length() > 0L)
            val opusInfo = FFprobeKit.getMediaInformation(opusOut.absolutePath).mediaInformation
            assertNotNull(opusInfo)
            assertEquals("opus", opusInfo!!.streams.first { it.type == "audio" }.codec)
            val opusRet = MediaMetadataRetriever()
            try {
                opusRet.setDataSource(opusOut.absolutePath)
                assertEquals("yes", opusRet.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
            } finally {
                opusRet.release()
            }
            val publisher = AndroidPublicMediaPublisher(context)
            val publishedOpus = publisher.publish(opusOut, "HW Opus Publish Test", "audio/opus")
            assertNotNull("PublicMediaPublisher must handle .opus on device", publishedOpus)
            publisher.remove(publishedOpus!!.path)
            File(publishedOpus.path).delete()

            // 4. Encode a dark 320x240 H.264 MP4 and burn large bright .srt captions using bundled fonts
            val blackVideo = File(dir, "black-src.mp4")
            encodeSolidBlackMp4(blackVideo, width = 320, height = 240, frameCount = 20)
            val srtFile = File(dir, "captions.srt").apply {
                writeText("1\n00:00:00,000 --> 00:00:05,000\nNOVA SUBTITLES TEST\n")
            }
            val burnedMp4 = File(dir, "burned.mp4")
            runBlocking {
                converter.convert(
                    input = blackVideo,
                    output = burnedMp4,
                    allowedRoot = dir,
                    profile = OutputProfile.COMPATIBLE_MP4,
                    options = ConversionOptions(subtitleFile = srtFile)
                )
            }
            assertTrue(burnedMp4.isFile && burnedMp4.length() > 0L)
            val burnedRet = MediaMetadataRetriever()
            try {
                burnedRet.setDataSource(burnedMp4.absolutePath)
                val frameBmp = burnedRet.getFrameAtTime(250_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: burnedRet.getFrameAtTime(0L)
                assertNotNull(frameBmp)
                var brightPixels = 0
                val pixels = IntArray(frameBmp!!.width * frameBmp.height)
                frameBmp.getPixels(pixels, 0, frameBmp.width, 0, 0, frameBmp.width, frameBmp.height)
                for (px in pixels) {
                    if (Color.red(px) > 150 && Color.green(px) > 150 && Color.blue(px) > 150) {
                        brightPixels++
                    }
                }
                frameBmp.recycle()
                assertTrue(
                    "Expected rendered white subtitle pixels onto dark video (found $brightPixels)",
                    brightPixels > 25
                )
            } finally {
                burnedRet.release()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun distributionFlavor_enforcesStrictYtDlpBinarySeparation() {
        val loadedYtDl = runCatching {
            Class.forName("com.yausername.youtubedl_android.YoutubeDL")
        }.getOrNull()
        if (BuildConfig.FULL_EXTRACTION_ENABLED) {
            assertNotNull("full flavor must include youtubedl-android", loadedYtDl)
        } else {
            assertNull("play flavor must exclude Python/yt-dlp binaries", loadedYtDl)
        }
    }

    private fun encodeSolidBlackMp4(dest: File, width: Int, height: Int, frameCount: Int) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 400_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 15)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = encoder.createInputSurface()
        encoder.start()

        val muxer = MediaMuxer(dest.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        var firstPtsUs = -1L
        val bufferInfo = MediaCodec.BufferInfo()

        fun drain(endOfStream: Boolean) {
            if (endOfStream) encoder.signalEndOfInputStream()
            while (true) {
                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)!!
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && bufferInfo.size > 0 && muxerStarted) {
                            if (firstPtsUs < 0L) firstPtsUs = bufferInfo.presentationTimeUs
                            bufferInfo.presentationTimeUs = (bufferInfo.presentationTimeUs - firstPtsUs).coerceAtLeast(0L)
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) break
                }
            }
        }

        for (i in 0 until frameCount) {
            val canvas: Canvas = inputSurface.lockCanvas(null)
            canvas.drawColor(Color.BLACK)
            inputSurface.unlockCanvasAndPost(canvas)
            drain(false)
            Thread.sleep(40)
        }
        drain(true)

        encoder.stop()
        encoder.release()
        inputSurface.release()
        muxer.stop()
        muxer.release()
    }
}
