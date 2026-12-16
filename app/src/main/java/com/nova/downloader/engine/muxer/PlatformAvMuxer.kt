package com.nova.downloader.engine.muxer

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import javax.inject.Inject

/**
 * Platform [AvMuxer]: stream-copy muxing with MediaExtractor/MediaMuxer, no
 * re-encoding and no external dependency. Track selection prefers codecs the
 * platform muxer handles (AVC/HEVC + AAC/MP3); tracks without the codec
 * config data the muxer requires are skipped rather than crashing it.
 *
 * Approach informed by Grabbit's MIT-licensed AvMuxer; implemented for NOVA's
 * file-based (non-FD) pipeline with strict release handling.
 */
class PlatformAvMuxer @Inject constructor() : AvMuxer {

    private class Track(val extractor: MediaExtractor, val index: Int, val format: MediaFormat)

    private fun openTrack(path: String, mimePrefix: String): Track? {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(path)
        } catch (e: Exception) {
            ex.release()
            return null
        }
        for (i in 0 until ex.trackCount) {
            val format = ex.getTrackFormat(i)
            if (format.getString(MediaFormat.KEY_MIME)?.startsWith(mimePrefix) == true) {
                ex.selectTrack(i)
                return Track(ex, i, format)
            }
        }
        ex.release()
        return null
    }

    override fun merge(videoPath: String, audioPath: String, outputPath: String): String? {
        val video = openTrack(videoPath, "video/")
            ?: return "no video track in downloaded video file"
        val audio = try {
            openTrack(audioPath, "audio/")
        } catch (e: Exception) {
            video.extractor.release()
            return "audio file unreadable: ${e.message}"
        }
        if (audio == null) {
            video.extractor.release()
            return "no audio track in downloaded audio file"
        }

        val isWebm = video.format.getString(MediaFormat.KEY_MIME) == "video/webm" ||
            audio.format.getString(MediaFormat.KEY_MIME) == "audio/webm"
        val muxer = try {
            MediaMuxer(
                outputPath,
                if (isWebm) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
                else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            )
        } catch (e: Exception) {
            video.extractor.release(); audio.extractor.release()
            return "cannot create output file: ${e.message}"
        }

        try {
            val videoOut = muxer.addTrack(video.format)
            val audioOut = muxer.addTrack(audio.format)
            runCatching {
                if (video.format.containsKey("rotation-degrees")) {
                    muxer.setOrientationHint(video.format.getInteger("rotation-degrees"))
                }
            }
            muxer.start()
            copyTrack(video, muxer, videoOut)
            copyTrack(audio, muxer, audioOut)
            muxer.stop()
            return null
        } catch (e: Exception) {
            File(outputPath).delete()
            return "mux error: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            runCatching { muxer.release() }
            video.extractor.release()
            audio.extractor.release()
        }
    }

    override fun remuxToMp4(inputPath: String, outputPath: String): Boolean {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(inputPath)
        } catch (e: Exception) {
            ex.release()
            return false
        }
        val muxer = try {
            MediaMuxer(outputPath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (e: Exception) {
            ex.release()
            return false
        }
        try {
            val trackMap = HashMap<Int, Int>()
            for (i in 0 until ex.trackCount) {
                val format = ex.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                val mp4Safe = mime == "video/avc" || mime == "video/hevc" ||
                    mime == "audio/mp4a-latm" || mime == "audio/mpeg"
                if (!mp4Safe) continue
                // Formats read out of MPEG-TS often lack the codec config blob
                // (csd); MediaMuxer cannot write an AVC/AAC track without it.
                if (mime.startsWith("video/") && !format.containsKey("csd-0")) continue
                if (mime == "audio/mp4a-latm" && !format.containsKey("csd-0")) continue
                ex.selectTrack(i)
                trackMap[i] = muxer.addTrack(format)
            }
            val hasVideo = trackMap.keys.any {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("video/")
            }
            if (trackMap.isEmpty() || !hasVideo) return false

            muxer.start()
            val buffer = ByteBuffer.allocateDirect(2 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val size = ex.readSampleData(buffer, 0)
                if (size < 0) break
                val outIndex = trackMap[ex.sampleTrackIndex]
                if (outIndex != null) {
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = ex.sampleTime
                    info.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else 0
                    muxer.writeSampleData(outIndex, buffer, info)
                }
                ex.advance()
            }
            muxer.stop()
            return true
        } catch (e: Exception) {
            return false
        } finally {
            runCatching { muxer.release() }
            ex.release()
        }
    }

    override fun extractAudio(inputPath: String, outputPath: String): Boolean {
        val audio = openTrack(inputPath, "audio/") ?: return false
        val muxer = try {
            MediaMuxer(outputPath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (e: Exception) {
            audio.extractor.release()
            return false
        }
        try {
            val outIndex = muxer.addTrack(audio.format)
            muxer.start()
            copyTrack(audio, muxer, outIndex)
            muxer.stop()
            return true
        } catch (e: Exception) {
            File(outputPath).delete()
            return false
        } finally {
            runCatching { muxer.release() }
            audio.extractor.release()
        }
    }

    private fun copyTrack(track: Track, muxer: MediaMuxer, outIndex: Int) {
        val buffer = ByteBuffer.allocateDirect(2 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        while (true) {
            val size = track.extractor.readSampleData(buffer, 0)
            if (size < 0) break
            info.offset = 0
            info.size = size
            info.presentationTimeUs = track.extractor.sampleTime
            info.flags = if (track.extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                MediaCodec.BUFFER_FLAG_KEY_FRAME
            } else 0
            muxer.writeSampleData(outIndex, buffer, info)
            track.extractor.advance()
        }
    }
}
