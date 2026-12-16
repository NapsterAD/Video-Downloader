package com.nova.downloader.engine.muxer

import com.nova.downloader.engine.conversion.FfmpegCommandRunner
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Composite [AvMuxer]: uses Android [PlatformAvMuxer] first for fast zero-copy
 * H.264/HEVC+AAC muxing and automatically falls back to FFmpeg `-c copy`
 * stream-copy muxing for 4K VP9/AV1/WebM/Opus streams that `MediaMuxer` declines.
 */
@Singleton
class HybridAvMuxer @Inject constructor(
    private val platform: PlatformAvMuxer,
    private val ffmpeg: FfmpegCommandRunner
) : AvMuxer {

    override fun merge(videoPath: String, audioPath: String, outputPath: String): String? {
        val platformError = platform.merge(videoPath, audioPath, outputPath)
        if (platformError == null) return null
        if (!ffmpeg.isNativeAvailable()) return platformError

        val outFile = File(outputPath)
        val parent = outFile.parentFile ?: return platformError
        val ext = outFile.extension.lowercase(Locale.ROOT).ifBlank { "mp4" }
        val tempOut = File(parent, ".${outFile.nameWithoutExtension}.${UUID.randomUUID()}.mux.part.$ext")

        return try {
            val args = buildList {
                add("-y")
                add("-i"); add(videoPath)
                add("-i"); add(audioPath)
                add("-map"); add("0:v:0")
                add("-map"); add("1:a:0")
                add("-c"); add("copy")
                if (ext == "mp4" || ext == "m4v" || ext == "mov") {
                    add("-movflags"); add("+faststart")
                    add("-f"); add("mp4")
                } else if (ext == "webm") {
                    add("-f"); add("webm")
                }
                add(tempOut.absolutePath)
            }.toTypedArray()

            val result = ffmpeg.executeBlocking(args)
            if (result.success && tempOut.isFile && tempOut.length() > 0L) {
                moveReplace(tempOut, outFile)
                null
            } else {
                tempOut.delete()
                val detail = result.tailLogs.trim().takeLast(200)
                if (detail.isNotBlank()) "FFmpeg mux failed: $detail" else platformError
            }
        } catch (e: Exception) {
            tempOut.delete()
            platformError
        }
    }

    override fun remuxToMp4(inputPath: String, outputPath: String): Boolean {
        if (platform.remuxToMp4(inputPath, outputPath)) return true
        if (!ffmpeg.isNativeAvailable()) return false

        val outFile = File(outputPath)
        val parent = outFile.parentFile ?: return false
        val tempOut = File(parent, ".${outFile.nameWithoutExtension}.${UUID.randomUUID()}.remux.part.mp4")

        return try {
            val args = arrayOf(
                "-y",
                "-i", inputPath,
                "-map", "0:v:0",
                "-map", "0:a?",
                "-c", "copy",
                "-movflags", "+faststart",
                "-f", "mp4",
                tempOut.absolutePath
            )
            val result = ffmpeg.executeBlocking(args)
            if (result.success && tempOut.isFile && tempOut.length() > 0L) {
                moveReplace(tempOut, outFile)
                true
            } else {
                tempOut.delete()
                false
            }
        } catch (_: Exception) {
            tempOut.delete()
            false
        }
    }

    override fun extractAudio(inputPath: String, outputPath: String): Boolean {
        if (platform.extractAudio(inputPath, outputPath)) return true
        if (!ffmpeg.isNativeAvailable()) return false

        val outFile = File(outputPath)
        val parent = outFile.parentFile ?: return false
        val tempOut = File(parent, ".${outFile.nameWithoutExtension}.${UUID.randomUUID()}.audio.part.m4a")

        return try {
            val args = arrayOf(
                "-y",
                "-i", inputPath,
                "-vn",
                "-map", "0:a:0",
                "-c:a", "copy",
                "-movflags", "+faststart",
                "-f", "mp4",
                tempOut.absolutePath
            )
            val result = ffmpeg.executeBlocking(args)
            if (result.success && tempOut.isFile && tempOut.length() > 0L) {
                moveReplace(tempOut, outFile)
                true
            } else {
                tempOut.delete()
                false
            }
        } catch (_: Exception) {
            tempOut.delete()
            false
        }
    }

    private fun moveReplace(src: File, dst: File) {
        try {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
