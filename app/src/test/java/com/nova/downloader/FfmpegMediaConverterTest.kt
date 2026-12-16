package com.nova.downloader

import android.content.Context
import android.media.MediaFormat
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.engine.conversion.ConversionOptions
import com.nova.downloader.engine.conversion.ConversionOutput
import com.nova.downloader.engine.conversion.FfmpegCommandRunner
import com.nova.downloader.engine.conversion.FfmpegExecutionResult
import com.nova.downloader.engine.conversion.FfmpegMediaConverter
import com.nova.downloader.engine.conversion.HdrToneMapRequiredException
import com.nova.downloader.engine.conversion.HybridMediaConverter
import com.nova.downloader.engine.conversion.MediaConversionException
import com.nova.downloader.engine.conversion.MediaConverter
import com.nova.downloader.engine.conversion.MediaProbeSummary
import com.nova.downloader.engine.conversion.isHdrColorTransfer
import com.nova.downloader.engine.muxer.HybridAvMuxer
import com.nova.downloader.engine.muxer.PlatformAvMuxer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FfmpegMediaConverterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class ScriptedFfmpegRunner(
        private val nativeReady: Boolean = true,
        private val probe: MediaProbeSummary = MediaProbeSummary(
            durationMs = 10_000L,
            hasVideo = true,
            hasAudio = true,
            audioCodec = "aac"
        ),
        private val onExecute: (List<String>, File) -> FfmpegExecutionResult = { _, output ->
            output.writeBytes("FFMPEG-BYTES".toByteArray())
            FfmpegExecutionResult(success = true, returnCode = 0)
        }
    ) : FfmpegCommandRunner {
        var fontInitCount = 0
        val recordedCommands = mutableListOf<List<String>>()

        override fun isNativeAvailable(): Boolean = nativeReady

        override fun ensureSubtitleFontDir(context: Context) {
            fontInitCount += 1
        }

        override fun probeMedia(path: String): MediaProbeSummary = probe

        val recordedBlockingCommands = mutableListOf<List<String>>()
        override fun executeBlocking(arguments: Array<String>): FfmpegExecutionResult {
            val list = arguments.toList()
            recordedBlockingCommands += list
            val outputFile = File(list.last())
            return onExecute(list, outputFile)
        }

        override suspend fun execute(
            arguments: Array<String>,
            durationMs: Long,
            onProgress: (Int) -> Unit
        ): FfmpegExecutionResult {
            val list = arguments.toList()
            recordedCommands += list
            onProgress(50)
            val outputFile = File(list.last())
            return onExecute(list, outputFile)
        }
    }

    @Test
    fun mp3Conversion_buildsLameCommandWithBitrateMetadataAndCoverArt() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("mp3-conv")
        val input = File(root, "source.m4a").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val output = File(root, "out.mp3")
        val cover = File(root, "cover.jpg").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())) }
        val runner = ScriptedFfmpegRunner()
        val converter = FfmpegMediaConverter(context, runner)

        val progress = mutableListOf<Int>()
        val result = converter.convert(
            input = input,
            output = output,
            allowedRoot = root,
            profile = OutputProfile.AUDIO_MP3,
            options = ConversionOptions(
                audioBitrateKbps = 320,
                title = "Track One",
                artist = "NOVA Artist",
                coverArtFile = cover
            )
        ) { progress += it }

        assertEquals(OutputProfile.AUDIO_MP3, result.profile)
        assertEquals("audio/mpeg", result.mimeType)
        assertTrue(output.isFile)
        assertTrue(0 in progress && 50 in progress && 100 in progress)

        val args = runner.recordedCommands.single()
        assertTrue(args.contains("-c:a") && args[args.indexOf("-c:a") + 1] == "libmp3lame")
        assertTrue(args.contains("-b:a") && args[args.indexOf("-b:a") + 1] == "320k")
        assertTrue(args.contains("-id3v2_version") && args[args.indexOf("-id3v2_version") + 1] == "3")
        assertTrue(args.contains("attached_pic"))
        assertTrue(args.contains("title=Track One"))
        assertTrue(args.contains("artist=NOVA Artist"))
        assertTrue(args.contains("-f") && args[args.indexOf("-f") + 1] == "mp3")
    }

    @Test
    fun opusConversion_usesLibopus48kHzAndVorbisMetadata() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("opus-conv")
        val input = File(root, "source.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val output = File(root, "out.opus")
        val runner = ScriptedFfmpegRunner()
        val converter = FfmpegMediaConverter(context, runner)

        val result = converter.convert(
            input = input,
            output = output,
            allowedRoot = root,
            profile = OutputProfile.AUDIO_OPUS,
            options = ConversionOptions(
                audioBitrateKbps = 128,
                title = "Opus Mix",
                artist = "Channel"
            )
        )

        assertEquals(OutputProfile.AUDIO_OPUS, result.profile)
        assertEquals("audio/opus", result.mimeType)
        val args = runner.recordedCommands.single()
        assertEquals("libopus", args[args.indexOf("-c:a") + 1])
        assertEquals("128k", args[args.indexOf("-b:a") + 1])
        assertEquals("48000", args[args.indexOf("-ar") + 1])
        assertEquals("opus", args[args.indexOf("-f") + 1])
        assertTrue(args.contains("title=Opus Mix"))
    }

    @Test
    fun burnSubtitles_initializesFontsEscapesPathAndFallsBackToMpeg4OnHardwareFailure() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("burn-sub")
        val input = File(root, "clip.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val output = File(root, "clip-subtitled.mp4")
        val subtitle = File(root, "My 'Caption' [en],1.srt").apply {
            writeText("1\n00:00:00,000 --> 00:00:01,000\nHello")
        }

        val runner = ScriptedFfmpegRunner { args, outFile ->
            val vCodec = args[args.indexOf("-c:v") + 1]
            if (vCodec == "h264_mediacodec") {
                FfmpegExecutionResult(success = false, returnCode = 1, tailLogs = "hw unsupported")
            } else {
                outFile.writeBytes("MPEG4-BURNED".toByteArray())
                FfmpegExecutionResult(success = true, returnCode = 0)
            }
        }
        val converter = FfmpegMediaConverter(context, runner)

        val res = converter.convert(
            input = input,
            output = output,
            allowedRoot = root,
            profile = OutputProfile.COMPATIBLE_MP4,
            options = ConversionOptions(subtitleFile = subtitle)
        )

        assertEquals(1, runner.fontInitCount)
        assertEquals(2, runner.recordedCommands.size)
        assertEquals("h264_mediacodec", runner.recordedCommands[0][runner.recordedCommands[0].indexOf("-c:v") + 1])
        assertEquals("mpeg4", runner.recordedCommands[1][runner.recordedCommands[1].indexOf("-c:v") + 1])

        val vf = runner.recordedCommands[0][runner.recordedCommands[0].indexOf("-vf") + 1]
        assertTrue(vf.contains("subtitles='"))
        assertTrue(vf.contains("Google Sans"))
        assertEquals("MPEG4-BURNED", output.readText())
        assertEquals("video/mp4", res.mimeType)
        assertTrue(
            "Staged subtitle temp file must be cleaned up",
            root.listFiles()?.none { it.name.startsWith(".nova_sub_") } == true
        )
    }

    @Test
    fun hybridConverter_routesAudioOnlyToFfmpegAndFallsBackToMedia3WhenUnavailable() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("hybrid")
        val input = File(root, "in.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        var media3Calls = 0
        val fakeMedia3 = object : MediaConverter {
            override fun isSupported(profile: OutputProfile) = !profile.isAudioOnly || profile == OutputProfile.AUDIO_M4A
            override suspend fun convert(
                input: File,
                output: File,
                allowedRoot: File,
                profile: OutputProfile,
                onProgress: (Int) -> Unit
            ): ConversionOutput {
                media3Calls += 1
                output.writeBytes("MEDIA3".toByteArray())
                return ConversionOutput(output, requireNotNull(profile.outputMimeType), profile, output.length())
            }
        }
        val runner = ScriptedFfmpegRunner()
        val ffmpeg = FfmpegMediaConverter(context, runner)
        val hybrid = HybridMediaConverter(fakeMedia3, ffmpeg)

        // Default M4A -> FFmpeg so an AAC source is copied instead of re-encoded.
        hybrid.convert(input, File(root, "a.m4a"), root, OutputProfile.AUDIO_M4A, ConversionOptions())
        assertEquals(0, media3Calls)
        assertEquals(1, runner.recordedCommands.size)
        val copyArgs = runner.recordedCommands.single()
        assertEquals("copy", copyArgs[copyArgs.indexOf("-c:a") + 1])
        assertFalse(copyArgs.contains("-b:a"))

        // Custom bitrate M4A -> FFmpeg re-encode.
        hybrid.convert(input, File(root, "b.m4a"), root, OutputProfile.AUDIO_M4A, ConversionOptions(audioBitrateKbps = 256))
        assertEquals(2, runner.recordedCommands.size)
        val encodeArgs = runner.recordedCommands.last()
        assertEquals("aac", encodeArgs[encodeArgs.indexOf("-c:a") + 1])
        assertEquals("256k", encodeArgs[encodeArgs.indexOf("-b:a") + 1])

        // MP3 -> FFmpeg.
        hybrid.convert(input, File(root, "c.mp3"), root, OutputProfile.AUDIO_MP3, ConversionOptions())
        assertEquals(3, runner.recordedCommands.size)

        // No native FFmpeg -> Media3 remains the M4A fallback.
        val noNativeRunner = ScriptedFfmpegRunner(nativeReady = false)
        val fallback = HybridMediaConverter(
            fakeMedia3,
            FfmpegMediaConverter(context, noNativeRunner)
        )
        fallback.convert(input, File(root, "d.m4a"), root, OutputProfile.AUDIO_M4A, ConversionOptions())
        assertEquals(1, media3Calls)
        assertEquals(0, noNativeRunner.recordedCommands.size)
    }

    @Test
    fun defaultBitrateAudioExtraction_copiesMatchingSourceCodecWithoutReencoding() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val m4aRoot = tempFolder.newFolder("copy-m4a")
        val m4aRunner = ScriptedFfmpegRunner(
            probe = MediaProbeSummary(hasAudio = true, audioCodec = "aac")
        )
        FfmpegMediaConverter(context, m4aRunner).convert(
            input = File(m4aRoot, "source.mp4").apply { writeBytes(byteArrayOf(1)) },
            output = File(m4aRoot, "out.m4a"),
            allowedRoot = m4aRoot,
            profile = OutputProfile.AUDIO_M4A,
            options = ConversionOptions()
        )
        val m4aArgs = m4aRunner.recordedCommands.single()
        assertEquals("copy", m4aArgs[m4aArgs.indexOf("-c:a") + 1])
        assertFalse(m4aArgs.contains("-b:a"))

        val opusRoot = tempFolder.newFolder("copy-opus")
        val opusRunner = ScriptedFfmpegRunner(
            probe = MediaProbeSummary(hasAudio = true, audioCodec = "opus")
        )
        FfmpegMediaConverter(context, opusRunner).convert(
            input = File(opusRoot, "source.webm").apply { writeBytes(byteArrayOf(1)) },
            output = File(opusRoot, "out.opus"),
            allowedRoot = opusRoot,
            profile = OutputProfile.AUDIO_OPUS,
            options = ConversionOptions()
        )
        val opusArgs = opusRunner.recordedCommands.single()
        assertEquals("copy", opusArgs[opusArgs.indexOf("-c:a") + 1])
        assertFalse(opusArgs.contains("-ar"))

        val mp3Root = tempFolder.newFolder("copy-mp3")
        val mp3Runner = ScriptedFfmpegRunner(
            probe = MediaProbeSummary(hasAudio = true, audioCodec = "mp3")
        )
        FfmpegMediaConverter(context, mp3Runner).convert(
            input = File(mp3Root, "source.mp3").apply { writeBytes(byteArrayOf(1)) },
            output = File(mp3Root, "out.mp3"),
            allowedRoot = mp3Root,
            profile = OutputProfile.AUDIO_MP3,
            options = ConversionOptions()
        )
        val mp3Args = mp3Runner.recordedCommands.single()
        assertEquals("copy", mp3Args[mp3Args.indexOf("-c:a") + 1])
        assertFalse(mp3Args.contains("-b:a"))
        assertTrue(mp3Args.contains("-id3v2_version"))
    }

    @Test
    fun hlsAacCopy_insertsAdtsToAscBitstreamFilterForMpegTsSource() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("copy-mpegts")
        val runner = ScriptedFfmpegRunner(
            probe = MediaProbeSummary(
                hasAudio = true,
                audioCodec = "aac",
                container = "mpegts"
            )
        )
        FfmpegMediaConverter(context, runner).convert(
            input = File(root, "segment.ts").apply { writeBytes(byteArrayOf(1)) },
            output = File(root, "out.m4a"),
            allowedRoot = root,
            profile = OutputProfile.AUDIO_M4A,
            options = ConversionOptions()
        )
        val args = runner.recordedCommands.single()
        assertEquals("copy", args[args.indexOf("-c:a") + 1])
        assertEquals("aac_adtstoasc", args[args.indexOf("-bsf:a") + 1])

        // An MP4 source already carries ASC framing and must not get the filter.
        val mp4Root = tempFolder.newFolder("copy-mp4")
        val mp4Runner = ScriptedFfmpegRunner(
            probe = MediaProbeSummary(
                hasAudio = true,
                audioCodec = "aac",
                container = "mov,mp4,m4a,3gp,3g2,mj2"
            )
        )
        FfmpegMediaConverter(context, mp4Runner).convert(
            input = File(mp4Root, "source.mp4").apply { writeBytes(byteArrayOf(1)) },
            output = File(mp4Root, "out.m4a"),
            allowedRoot = mp4Root,
            profile = OutputProfile.AUDIO_M4A,
            options = ConversionOptions()
        )
        assertFalse(mp4Runner.recordedCommands.single().contains("-bsf:a"))
    }

    @Test
    fun mpegTsVideoRemux_copiesAacWithAdtsFilter() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("video-mpegts")
        val runner = ScriptedFfmpegRunner(
            probe = MediaProbeSummary(
                hasVideo = true,
                hasAudio = true,
                audioCodec = "aac",
                width = 1920,
                height = 1080,
                container = "mpegts"
            )
        )
        FfmpegMediaConverter(context, runner).convert(
            input = File(root, "source.ts").apply { writeBytes(byteArrayOf(1)) },
            output = File(root, "out.mp4"),
            allowedRoot = root,
            profile = OutputProfile.COMPATIBLE_MP4,
            options = ConversionOptions()
        )
        val args = runner.recordedCommands.single()
        assertEquals("copy", args[args.indexOf("-c:a") + 1])
        assertEquals("aac_adtstoasc", args[args.indexOf("-bsf:a") + 1])
    }

    @Test
    fun hdrSource_toneMapsToSdrBeforeScalingAndTagsBt709() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("hdr-tone-map")
        val input = File(root, "hdr.mkv").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val output = File(root, "hdr-sdr.mp4")
        val runner = ScriptedFfmpegRunner(
            probe = MediaProbeSummary(
                durationMs = 30_000L,
                hasVideo = true,
                hasAudio = true,
                audioCodec = "aac",
                width = 3840,
                height = 2160,
                colorTransfer = "smpte2084",
                colorPrimaries = "bt2020",
                pixelFormat = "yuv420p10le",
                bitDepth = 10
            )
        )
        val converter = FfmpegMediaConverter(context, runner)

        converter.convert(
            input = input,
            output = output,
            allowedRoot = root,
            profile = OutputProfile.COMPATIBLE_MP4,
            options = ConversionOptions()
        )

        val args = runner.recordedCommands.single()
        val filters = args[args.indexOf("-vf") + 1]
        assertTrue("HDR must be tone-mapped, not flattened: $filters", filters.contains("tonemap"))
        assertTrue(filters.contains("zscale"))
        assertEquals("bt709", args[args.indexOf("-color_trc") + 1])
        assertEquals("copy", args[args.indexOf("-c:a") + 1])
    }

    @Test
    fun hdrColorTransfer_detectsPqAndHlgButNotSdr() {
        assertTrue(isHdrColorTransfer(MediaFormat.COLOR_TRANSFER_ST2084))
        assertTrue(isHdrColorTransfer(MediaFormat.COLOR_TRANSFER_HLG))
        assertFalse(isHdrColorTransfer(MediaFormat.COLOR_TRANSFER_SDR_VIDEO))
    }

    @Test
    fun hybridConverter_retriesMedia3HdrSourceThroughFfmpegToneMap() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("hdr-hybrid")
        val input = File(root, "hdr.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val output = File(root, "hdr-out.mp4")
        val media3 = object : MediaConverter {
            override fun isSupported(profile: OutputProfile) = true
            override suspend fun convert(
                input: File,
                output: File,
                allowedRoot: File,
                profile: OutputProfile,
                onProgress: (Int) -> Unit
            ): ConversionOutput = throw HdrToneMapRequiredException("HDR source")
        }
        val runner = ScriptedFfmpegRunner(
            probe = MediaProbeSummary(
                hasVideo = true,
                hasAudio = true,
                audioCodec = "aac",
                height = 2160,
                colorTransfer = "smpte2084",
                bitDepth = 10
            )
        )
        val hybrid = HybridMediaConverter(media3, FfmpegMediaConverter(context, runner))

        val result = hybrid.convert(
            input = input,
            output = output,
            allowedRoot = root,
            profile = OutputProfile.COMPATIBLE_MP4,
            options = ConversionOptions()
        )

        assertEquals(OutputProfile.COMPATIBLE_MP4, result.profile)
        val args = runner.recordedCommands.single()
        assertTrue(args[args.indexOf("-vf") + 1].contains("tonemap"))
    }

    @Test
    fun failedExecution_throwsConversionExceptionAndCleansPartial() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("fail-clean")
        val input = File(root, "in.m4a").apply { writeBytes(byteArrayOf(1)) }
        val output = File(root, "out.mp3")
        val runner = ScriptedFfmpegRunner { _, partial ->
            partial.writeBytes("half".toByteArray())
            FfmpegExecutionResult(success = false, returnCode = 255, tailLogs = "encoder error")
        }
        val converter = FfmpegMediaConverter(context, runner)

        val failed = runCatching {
            converter.convert(input, output, root, OutputProfile.AUDIO_MP3, ConversionOptions())
        }.exceptionOrNull()

        assertTrue(failed is MediaConversionException)
        assertFalse(output.exists())
        assertTrue(root.listFiles()?.none { it.name.contains(".nova.part.") } == true)
    }

    @Test
    fun video4kConversion_scalesVideoBitrateAndHybridMuxerFallsBackToFfmpegCopy() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("uhd-mux")
        val input = File(root, "uhd.webm").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val output = File(root, "uhd_out.mp4")

        val uhdRunner = ScriptedFfmpegRunner(
            probe = MediaProbeSummary(
                durationMs = 60_000L,
                hasVideo = true,
                hasAudio = true,
                audioCodec = "aac",
                width = 3840,
                height = 2160
            )
        )
        val converter = FfmpegMediaConverter(context, uhdRunner)
        converter.convert(
            input = input,
            output = output,
            allowedRoot = root,
            profile = OutputProfile.EFFICIENT_MP4,
            options = ConversionOptions(audioBitrateKbps = 256)
        )

        val encodeArgs = uhdRunner.recordedCommands.single()
        assertEquals("12000k", encodeArgs[encodeArgs.indexOf("-b:v") + 1])

        // HybridAvMuxer falls back to FFmpeg `-c copy` when PlatformAvMuxer rejects tracks.
        val vFile = File(root, "v_2160.webm").apply { writeBytes(byteArrayOf(9, 8, 7)) }
        val aFile = File(root, "a_160.opus").apply { writeBytes(byteArrayOf(6, 5, 4)) }
        val muxOut = File(root, "merged_4k.mp4")
        val muxErr = HybridAvMuxer(PlatformAvMuxer(), uhdRunner).merge(
            videoPath = vFile.absolutePath,
            audioPath = aFile.absolutePath,
            outputPath = muxOut.absolutePath
        )

        assertEquals(null, muxErr)
        assertTrue(muxOut.isFile)
        val muxArgs = uhdRunner.recordedBlockingCommands.single()
        assertEquals("copy", muxArgs[muxArgs.indexOf("-c") + 1])
    }

    @Test
    fun mp3VbrConversion_usesLameQualityAndExtendedAlbumTags() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = tempFolder.newFolder("mp3-vbr")
        val input = File(root, "source.m4a").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val output = File(root, "vbr.mp3")
        val runner = ScriptedFfmpegRunner()
        val converter = FfmpegMediaConverter(context, runner)

        val result = converter.convert(
            input = input,
            output = output,
            allowedRoot = root,
            profile = OutputProfile.AUDIO_MP3,
            options = ConversionOptions(
                audioBitrateKbps = com.nova.downloader.engine.conversion.ConversionBitrates.VBR_V0,
                title = "Blinding Lights",
                artist = "The Weeknd",
                album = "After Hours",
                releaseYear = "2020",
                trackNumber = 9
            )
        )

        assertEquals(OutputProfile.AUDIO_MP3, result.profile)
        val args = runner.recordedCommands.single()
        assertFalse("VBR mode must not force -b:a", args.contains("-b:a"))
        assertEquals("0", args[args.indexOf("-q:a") + 1])
        assertTrue(args.contains("album=After Hours"))
        assertTrue(args.contains("date=2020"))
        assertTrue(args.contains("track=9"))
    }
}
