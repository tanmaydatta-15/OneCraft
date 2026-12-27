package com.tanmaydatta.onecraft.converter

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.tanmaydatta.onecraft.data.model.AudioTargetFormat
import com.tanmaydatta.onecraft.data.model.VideoContainerOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure AndroidX Media3 / MediaMuxer / MediaExtractor media engine.
 * Replaces bundled yt-dlp / FFmpeg binaries completely so no libpython.zip.so,
 * libffmpeg.zip.so, or res/raw/ytdlp ships inside the APK.
 */
object Media3MediaEngine {

    private const val COPY_BUFFER_BYTES = 1024 * 1024
    private val activeTransformers = ConcurrentHashMap<String, Transformer>()
    private val cancelledTasks = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var appContext: Context? = null

    fun attachContext(context: Context) {
        appContext = context.applicationContext
    }

    fun cancelTask(taskId: String) {
        cancelledTasks.add(taskId)
        activeTransformers.remove(taskId)?.let { transformer ->
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                runCatching { transformer.cancel() }
            }
        }
    }

    internal fun normalizeCodecBadge(rawCodec: String): String {
        val c = rawCodec.lowercase()
        return when {
            c.contains("av01") || c.contains("av1") || c.contains("svtav1") -> "AV1"
            c.contains("hevc") || c.contains("h265") || c.contains("hev1") || c.contains("hvc1") -> "HEVC"
            c.contains("vp9") || c.contains("vp09") -> "VP9"
            c.contains("vp8") -> "VP8"
            c.contains("avc") || c.contains("h264") -> "H.264"
            c.contains("opus") -> "OPUS"
            c.contains("vorbis") -> "OGG"
            c.contains("flac") -> "FLAC"
            c.contains("mp3") || c.contains("mpeg") || c.contains("lame") -> "MP3"
            c.contains("mp4a") || c.contains("aac") -> "AAC"
            else -> rawCodec.substringAfterLast('/').uppercase()
        }
    }

    fun probeMedia(file: File): ProbedMediaInfo {
        if (!file.exists() || file.length() <= 0L) return ProbedMediaInfo()
        var durationMs = 0L
        var width = 0
        var height = 0
        var bitrateBps = 0L
        var sampleRateHz = 0
        var channelCount = 0
        var videoBadge: String? = null
        var audioBadge: String? = null
        val container = file.extension.lowercase().ifBlank { null }

        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(file.absolutePath)
            durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            width = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            bitrateBps = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
        } finally {
            runCatching { mmr.release() }
        }

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
                if (durationMs <= 0L && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                    durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000L
                }
                when {
                    mime.startsWith("video/") && videoBadge == null -> {
                        videoBadge = normalizeCodecBadge(mime)
                        if (width <= 0 && fmt.containsKey(MediaFormat.KEY_WIDTH)) {
                            width = fmt.getInteger(MediaFormat.KEY_WIDTH)
                        }
                        if (height <= 0 && fmt.containsKey(MediaFormat.KEY_HEIGHT)) {
                            height = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                        }
                    }
                    mime.startsWith("audio/") && audioBadge == null -> {
                        audioBadge = normalizeCodecBadge(mime)
                        if (sampleRateHz <= 0 && fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRateHz = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (channelCount <= 0 && fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { extractor.release() }
        }

        return ProbedMediaInfo(
            durationMs = durationMs,
            videoCodecBadge = videoBadge,
            audioCodecBadge = audioBadge,
            containerFormat = container,
            width = width,
            height = height,
            bitrateBps = bitrateBps,
            sampleRateHz = sampleRateHz,
            channelCount = channelCount
        )
    }

    /**
     * Lossless MediaMuxer mux for adaptive MP4/M4A (H.264/HEVC + AAC) or WebM (VP9/AV1 + Opus).
     * Validates input/output files, rethrows CancellationException, and cleans up temp output on error.
     */
    suspend fun muxStreams(
        taskId: String,
        videoFile: File,
        audioFile: File,
        outputFile: File,
        container: VideoContainerOption,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        cancelledTasks.remove(taskId)
        try {
            if (!videoFile.isFile || videoFile.length() <= 0L) {
                return@withContext Result.failure(IllegalArgumentException("Video input file is missing or empty"))
            }
            if (!audioFile.isFile || audioFile.length() <= 0L) {
                return@withContext Result.failure(IllegalArgumentException("Audio input file is missing or empty"))
            }
            if (cancelledTasks.contains(taskId)) {
                return@withContext Result.failure(IllegalStateException("Cancelled"))
            }
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            val muxFormat = when (container) {
                VideoContainerOption.WEBM -> MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
                else -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            }

            val videoExtractor = MediaExtractor()
            val audioExtractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            var muxerStarted = false

            try {
                videoExtractor.setDataSource(videoFile.absolutePath)
                audioExtractor.setDataSource(audioFile.absolutePath)

                val vTrackIdx = findTrackIndex(videoExtractor, "video/")
                val aTrackIdx = findTrackIndex(audioExtractor, "audio/")
                if (vTrackIdx < 0) error("No video track found in input stream")
                if (aTrackIdx < 0) error("No audio track found in input stream")

                videoExtractor.selectTrack(vTrackIdx)
                audioExtractor.selectTrack(aTrackIdx)

                val vFormat = videoExtractor.getTrackFormat(vTrackIdx)
                val aFormat = audioExtractor.getTrackFormat(aTrackIdx)
                val totalDurUs = maxOf(
                    if (vFormat.containsKey(MediaFormat.KEY_DURATION)) vFormat.getLong(MediaFormat.KEY_DURATION) else 0L,
                    if (aFormat.containsKey(MediaFormat.KEY_DURATION)) aFormat.getLong(MediaFormat.KEY_DURATION) else 0L
                )

                muxer = MediaMuxer(outputFile.absolutePath, muxFormat)
                val outVideoTrack = muxer.addTrack(vFormat)
                val outAudioTrack = muxer.addTrack(aFormat)
                muxer.start()
                muxerStarted = true

                val buffer = ByteBuffer.allocate(COPY_BUFFER_BYTES)
                val bufferInfo = MediaCodec.BufferInfo()

                copyTrackSamples(taskId, videoExtractor, muxer, outVideoTrack, buffer, bufferInfo) { ptsUs ->
                    if (totalDurUs > 0L) onProgress(((ptsUs.toDouble() / totalDurUs.toDouble()) * 0.65).toFloat().coerceIn(0f, 0.65f))
                }
                copyTrackSamples(taskId, audioExtractor, muxer, outAudioTrack, buffer, bufferInfo) { ptsUs ->
                    if (totalDurUs > 0L) onProgress((0.65 + (ptsUs.toDouble() / totalDurUs.toDouble()) * 0.35).toFloat().coerceIn(0.65f, 0.99f))
                }
            } finally {
                if (muxerStarted) {
                    runCatching { muxer?.stop() }
                }
                runCatching { muxer?.release() }
                runCatching { videoExtractor.release() }
                runCatching { audioExtractor.release() }
            }

            if (!outputFile.exists() || outputFile.length() <= 0L) {
                runCatching { outputFile.delete() }
                error("Muxed output file was empty")
            }
            onProgress(1f)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            runCatching { outputFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { outputFile.delete() }
            Result.failure(t)
        } finally {
            cancelledTasks.remove(taskId)
        }
    }

    /**
     * Extracts or transcodes audio to AAC (.m4a) using AndroidX Media3 Transformer.
     * Validates input/output files, rethrows CancellationException, and cleans up temp output on failure.
     */
    @OptIn(UnstableApi::class)
    suspend fun convertOrExtractAudio(
        taskId: String,
        inputFile: File,
        outputFile: File,
        @Suppress("UNUSED_PARAMETER") targetFormat: AudioTargetFormat = AudioTargetFormat.M4A,
        context: Context? = appContext,
        onProgress: (Float) -> Unit = {}
    ): Result<File> {
        cancelledTasks.remove(taskId)
        if (!inputFile.isFile || inputFile.length() <= 0L) {
            return Result.failure(IllegalArgumentException("Audio input file is missing or empty"))
        }
        val ctx = context?.applicationContext ?: appContext
            ?: return Result.failure(IllegalStateException("Application context not initialized"))

        return try {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            // Fast lossless path: remux audio track directly if already AAC/M4A
            val srcExt = inputFile.extension.lowercase()
            if (outputFile.extension.lowercase() in setOf("m4a", "mp4") && srcExt in setOf("m4a", "mp4")) {
                val remuxRes = remuxAudioOnly(taskId, inputFile, outputFile)
                if (remuxRes.isSuccess) {
                    onProgress(1f)
                    return remuxRes
                }
            }

            runAudioTransformerOnMain(taskId, ctx, inputFile, outputFile, onProgress)

            if (!outputFile.exists() || outputFile.length() <= 0L) {
                runCatching { outputFile.delete() }
                return Result.failure(IllegalStateException("Converted audio output file is empty"))
            }
            onProgress(1f)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            runCatching { outputFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { outputFile.delete() }
            Result.failure(t)
        } finally {
            cancelledTasks.remove(taskId)
        }
    }

    private suspend fun remuxAudioOnly(
        taskId: String,
        inputFile: File,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            extractor.setDataSource(inputFile.absolutePath)
            val aIdx = findTrackIndex(extractor, "audio/")
            if (aIdx < 0) error("No audio track found")
            extractor.selectTrack(aIdx)
            val fmt = extractor.getTrackFormat(aIdx)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
            if (!mime.contains("mp4a") && !mime.contains("aac")) {
                error("Source audio is not AAC ($mime)")
            }
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outIdx = muxer.addTrack(fmt)
            muxer.start()
            muxerStarted = true
            copyTrackSamples(taskId, extractor, muxer, outIdx, ByteBuffer.allocate(COPY_BUFFER_BYTES), MediaCodec.BufferInfo()) {}
            if (!outputFile.exists() || outputFile.length() <= 0L) {
                runCatching { outputFile.delete() }
                error("Audio remux output was empty")
            }
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            runCatching { outputFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { outputFile.delete() }
            Result.failure(t)
        } finally {
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun runAudioTransformerOnMain(
        taskId: String,
        context: Context,
        inputFile: File,
        outputFile: File,
        onProgress: (Float) -> Unit
    ) = withContext(Dispatchers.Main) {
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(inputFile)))
            .setRemoveVideo(true)
            .build()

        var finished = false
        var exportError: Throwable? = null

        val transformer = Transformer.Builder(context)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    finished = true
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    exportError = exportException
                    finished = true
                }
            })
            .build()

        activeTransformers[taskId] = transformer
        try {
            transformer.start(edited, outputFile.absolutePath)
            val holder = ProgressHolder()
            while (!finished) {
                if (cancelledTasks.contains(taskId)) {
                    runCatching { transformer.cancel() }
                    throw CancellationException("Cancelled")
                }
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress((holder.progress / 100f).coerceIn(0f, 0.99f))
                }
                delay(200L)
            }
            exportError?.let { throw it }
        } catch (ce: CancellationException) {
            runCatching { transformer.cancel() }
            throw ce
        } finally {
            activeTransformers.remove(taskId, transformer)
        }
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
            if (mime.startsWith(mimePrefix)) return i
        }
        return -1
    }

    private fun copyTrackSamples(
        taskId: String,
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        outTrackIndex: Int,
        buffer: ByteBuffer,
        info: MediaCodec.BufferInfo,
        onPtsUs: (Long) -> Unit
    ) {
        var lastReportPts = -1L
        while (true) {
            if (cancelledTasks.contains(taskId)) {
                throw CancellationException("Cancelled")
            }
            buffer.clear()
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break
            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
            info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                MediaCodec.BUFFER_FLAG_KEY_FRAME
            } else 0
            muxer.writeSampleData(outTrackIndex, buffer, info)
            if (info.presentationTimeUs - lastReportPts >= 500_000L) {
                lastReportPts = info.presentationTimeUs
                onPtsUs(info.presentationTimeUs)
            }
            extractor.advance()
        }
    }
}
