package com.nova.downloader.engine.muxer

/**
 * Stream-copy muxing seam backed by the platform MediaExtractor/MediaMuxer.
 * Implementations must not re-encode; every operation either copies sample
 * data or fails without damaging its inputs.
 *
 * Callers always keep a fallback: a failed remux keeps the original MPEG-TS
 * file, a failed merge fails the task honestly rather than saving a broken
 * file.
 */
interface AvMuxer {

    /**
     * Merge a video-only file with an audio-only file into one MP4/WebM.
     * Returns null on success, otherwise a human-readable error.
     */
    fun merge(videoPath: String, audioPath: String, outputPath: String): String?

    /**
     * Re-container a downloaded MPEG-TS (HLS) file into a standard MP4 so it
     * plays everywhere and shows proper metadata. Returns false when the codec
     * set is not MP4-safe — the caller keeps the .ts file.
     */
    fun remuxToMp4(inputPath: String, outputPath: String): Boolean

    /**
     * Copy the audio track of a media file into a standalone audio file
     * (MP4/M4A). Returns false when there is no (muxable) audio track.
     */
    fun extractAudio(inputPath: String, outputPath: String): Boolean
}
