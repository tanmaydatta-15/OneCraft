package com.tanmaydatta.onecraft.downloader

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Zero-FFmpeg on-device MP4 remuxer using Android's built-in [MediaExtractor] and [MediaMuxer].
 * Copies encoded H.264/HEVC video and AAC/M4A audio samples directly into a single playable `.mp4`.
 */
object NativeMediaMuxer {
    private const val BUFFER_SIZE = 1024 * 1024 // 1 MB sample buffer

    fun muxMp4(
        videoFile: File,
        audioFile: File,
        outputFile: File,
        onProgress: (Float) -> Unit = {},
    ): Result<File> = runCatching {
        require(videoFile.exists() && videoFile.length() > 0L) { "Video input file is empty" }
        require(audioFile.exists() && audioFile.length() > 0L) { "Audio input file is empty" }
        if (outputFile.exists()) outputFile.delete()

        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null

        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            val videoTrackIdx = findTrackIndex(videoExtractor, "video/")
                ?: error("No video track found in ${videoFile.name}")
            val audioTrackIdx = findTrackIndex(audioExtractor, "audio/")
                ?: error("No audio track found in ${audioFile.name}")

            val videoFormat = videoExtractor.getTrackFormat(videoTrackIdx)
            val audioFormat = audioExtractor.getTrackFormat(audioTrackIdx)

            val videoMime = videoFormat.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
            val audioMime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
            require(videoMime.contains("avc") || videoMime.contains("hevc") || videoMime.contains("mp4v")) {
                "Video codec $videoMime is not directly muxable into MP4 without FFmpeg"
            }
            require(audioMime.contains("mp4a") || audioMime.contains("aac")) {
                "Audio codec $audioMime is not directly muxable into MP4 without FFmpeg"
            }

            videoExtractor.selectTrack(videoTrackIdx)
            audioExtractor.selectTrack(audioTrackIdx)

            val videoDurationUs = if (videoFormat.containsKey(MediaFormat.KEY_DURATION)) {
                videoFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            } else {
                1L
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideoTrack = muxer.addTrack(videoFormat)
            val outAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(BUFFER_SIZE)
            val bufferInfo = MediaCodec.BufferInfo()

            // Copy video samples (0% -> 65%)
            copySamples(
                extractor = videoExtractor,
                muxer = muxer,
                outputTrack = outVideoTrack,
                buffer = buffer,
                bufferInfo = bufferInfo,
                durationUs = videoDurationUs,
                onFraction = { f -> onProgress((f * 0.65f).coerceIn(0f, 0.65f)) },
            )

            // Copy audio samples (65% -> 98%)
            copySamples(
                extractor = audioExtractor,
                muxer = muxer,
                outputTrack = outAudioTrack,
                buffer = buffer,
                bufferInfo = bufferInfo,
                durationUs = videoDurationUs,
                onFraction = { f -> onProgress((0.65f + f * 0.33f).coerceIn(0.65f, 0.98f)) },
            )

            muxer.stop()
            onProgress(1f)
        } catch (t: Throwable) {
            runCatching { if (outputFile.exists()) outputFile.delete() }
            throw t
        } finally {
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }

        check(outputFile.exists() && outputFile.length() > 0L) { "Muxed MP4 output is empty" }
        outputFile
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix, ignoreCase = true)) return i
        }
        return null
    }

    private fun copySamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        outputTrack: Int,
        buffer: ByteBuffer,
        bufferInfo: MediaCodec.BufferInfo,
        durationUs: Long,
        onFraction: (Float) -> Unit,
    ) {
        var lastEmitMs = 0L
        while (true) {
            buffer.clear()
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break
            bufferInfo.offset = 0
            bufferInfo.size = sampleSize
            bufferInfo.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
            bufferInfo.flags = extractor.sampleFlags
            muxer.writeSampleData(outputTrack, buffer, bufferInfo)
            val now = System.currentTimeMillis()
            if (now - lastEmitMs > 180L) {
                lastEmitMs = now
                onFraction((bufferInfo.presentationTimeUs.toFloat() / durationUs.toFloat()).coerceIn(0f, 1f))
            }
            extractor.advance()
        }
    }
}
