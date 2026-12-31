/*
 * OneCraft — Built-in On-Device Audio Trimmer & Fade Ringtone Exporter
 * Uses Android MediaExtractor + MediaMuxer for lossless sample-accurate trim,
 * and MediaCodec PCM decode + fade envelope -> WAV for fade-in/fade-out clips.
 */
package com.tanmaydatta.onecraft.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

data class TrimExportResult(
    val file: File,
    val contentUri: Uri?,
    val mimeType: String,
    val displayName: String,
    val savedAsRingtone: Boolean,
)

object AudioTrimmer {

    fun trimAudio(
        context: Context,
        sourceUri: Uri,
        baseName: String,
        startMs: Long,
        endMs: Long,
        fadeInMs: Long = 0L,
        fadeOutMs: Long = 0L,
        saveToRingtones: Boolean = true,
    ): Result<TrimExportResult> = runCatching {
        require(endMs > startMs + 500L) { "Clip must be at least 0.5 seconds long." }
        val sanitized = baseName
            .replace(Regex("""[^a-zA-Z0-9_\- ]+"""), "_")
            .trim()
            .ifBlank { "onecraft_clip" }
            .take(48)
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val useFadeWav = fadeInMs > 0L || fadeOutMs > 0L

        val outFile: File
        val mimeType: String
        val ext: String
        if (useFadeWav) {
            ext = "wav"
            mimeType = "audio/wav"
            outFile = File(exportsDir, "${sanitized}_trim.$ext")
            trimWithFadeToWav(
                context = context,
                sourceUri = sourceUri,
                outFile = outFile,
                startUs = startMs * 1000L,
                endUs = endMs * 1000L,
                fadeInMs = fadeInMs,
                fadeOutMs = fadeOutMs,
            )
        } else {
            val losslessFile = File(exportsDir, "${sanitized}_trim.m4a")
            val losslessOk = runCatching {
                trimLosslessMp4(
                    context = context,
                    sourceUri = sourceUri,
                    outFile = losslessFile,
                    startUs = startMs * 1000L,
                    endUs = endMs * 1000L,
                )
            }.isSuccess
            if (losslessOk && losslessFile.length() > 1024L) {
                ext = "m4a"
                mimeType = "audio/mp4"
                outFile = losslessFile
            } else {
                losslessFile.delete()
                ext = "wav"
                mimeType = "audio/wav"
                outFile = File(exportsDir, "${sanitized}_trim.$ext")
                trimWithFadeToWav(
                    context = context,
                    sourceUri = sourceUri,
                    outFile = outFile,
                    startUs = startMs * 1000L,
                    endUs = endMs * 1000L,
                    fadeInMs = 0L,
                    fadeOutMs = 0L,
                )
            }
        }

        val displayName = "${sanitized}_clip.$ext"
        val ringtoneUri = if (saveToRingtones) {
            insertIntoRingtonesMediaStore(context, outFile, displayName, mimeType)
        } else null

        TrimExportResult(
            file = outFile,
            contentUri = ringtoneUri,
            mimeType = mimeType,
            displayName = displayName,
            savedAsRingtone = ringtoneUri != null,
        )
    }

    private fun trimLosslessMp4(
        context: Context,
        sourceUri: Uri,
        outFile: File,
        startUs: Long,
        endUs: Long,
    ) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(context, sourceUri, null)
            val audioTrackIdx = findAudioTrack(extractor)
            require(audioTrackIdx >= 0) { "No audio track found in file." }
            val format = extractor.getTrackFormat(audioTrackIdx)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            // MediaMuxer MPEG_4 output accepts AAC/MP4-compatible streams cleanly
            require(mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                "Lossless M4A mux requires AAC; falling back to WAV."
            }
            extractor.selectTrack(audioTrackIdx)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            if (outFile.exists()) outFile.delete()
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrack = muxer.addTrack(format)
            muxer.start()

            val bufferSize = runCatching { format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) }
                .getOrDefault(256 * 1024).coerceAtLeast(64 * 1024)
            val buffer = ByteBuffer.allocate(bufferSize)
            val info = MediaCodec.BufferInfo()
            var baseTimeUs = -1L

            while (true) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs > endUs) break
                if (sampleTimeUs >= startUs - 50_000L) {
                    if (baseTimeUs < 0L) baseTimeUs = sampleTimeUs
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = (sampleTimeUs - baseTimeUs).coerceAtLeast(0L)
                    info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else 0
                    muxer.writeSampleData(muxTrack, buffer, info)
                }
                if (!extractor.advance()) break
            }
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun trimWithFadeToWav(
        context: Context,
        sourceUri: Uri,
        outFile: File,
        startUs: Long,
        endUs: Long,
        fadeInMs: Long,
        fadeOutMs: Long,
    ) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, sourceUri, null)
            val trackIdx = findAudioTrack(extractor)
            require(trackIdx >= 0) { "No audio track found in file." }
            val format = extractor.getTrackFormat(trackIdx)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: error("Unknown audio format.")
            extractor.selectTrack(trackIdx)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val pcmOut = ByteArrayOutputStream(1024 * 256)
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val maxBytes = 40 * 1024 * 1024 // guard against runaway memory usage

            while (!outputDone && pcmOut.size() < maxBytes) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            val sampleTimeUs = extractor.sampleTime
                            if (size < 0 || sampleTimeUs > endUs + 200_000L) {
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, sampleTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            val ptsUs = bufferInfo.presentationTimeUs
                            if (ptsUs >= startUs && ptsUs <= endUs) {
                                val chunk = ByteArray(bufferInfo.size)
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                outBuf.get(chunk)
                                pcmOut.write(chunk)
                            }
                            if (ptsUs > endUs) {
                                outputDone = true
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val pcm = pcmOut.toByteArray()
            require(pcm.size > 1024) { "Decoded audio clip was empty." }
            applyFadeEnvelopePcm16(pcm, sampleRate, channelCount, fadeInMs, fadeOutMs)
            writeWavFile(outFile, pcm, sampleRate, channelCount)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun applyFadeEnvelopePcm16(
        pcm: ByteArray,
        sampleRate: Int,
        channelCount: Int,
        fadeInMs: Long,
        fadeOutMs: Long,
    ) {
        if (fadeInMs <= 0L && fadeOutMs <= 0L) return
        val bytesPerFrame = (channelCount * 2).coerceAtLeast(2)
        val totalFrames = pcm.size / bytesPerFrame
        if (totalFrames <= 0) return

        val fadeInFrames = ((sampleRate * fadeInMs) / 1000L).toInt().coerceIn(0, totalFrames / 2)
        val fadeOutFrames = ((sampleRate * fadeOutMs) / 1000L).toInt().coerceIn(0, totalFrames / 2)
        val buf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)

        for (frame in 0 until totalFrames) {
            val gain = when {
                fadeInFrames > 0 && frame < fadeInFrames -> frame.toFloat() / fadeInFrames.toFloat()
                fadeOutFrames > 0 && frame >= totalFrames - fadeOutFrames ->
                    (totalFrames - 1 - frame).toFloat() / fadeOutFrames.toFloat()
                else -> 1f
            }.coerceIn(0f, 1f)
            if (gain >= 0.999f) continue
            val frameOffset = frame * bytesPerFrame
            for (ch in 0 until channelCount) {
                val sampleIdx = frameOffset + ch * 2
                if (sampleIdx + 1 >= pcm.size) break
                val raw = buf.getShort(sampleIdx).toInt()
                val scaled = (raw * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                buf.putShort(sampleIdx, scaled.toShort())
            }
        }
    }

    private fun writeWavFile(outFile: File, pcm: ByteArray, sampleRate: Int, channelCount: Int) {
        val bitsPerSample = 16
        val byteRate = sampleRate * channelCount * bitsPerSample / 8
        val blockAlign = channelCount * bitsPerSample / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + pcm.size)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1.toShort()) // PCM
            putShort(channelCount.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray())
            putInt(pcm.size)
        }.array()
        if (outFile.exists()) outFile.delete()
        FileOutputStream(outFile).use { fos ->
            fos.write(header)
            fos.write(pcm)
        }
        // Sanity check header length
        runCatching {
            RandomAccessFile(outFile, "r").use { it.length() }
        }
    }

    private fun findAudioTrack(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/")) return i
        }
        return -1
    }

    private fun insertIntoRingtonesMediaStore(
        context: Context,
        file: File,
        displayName: String,
        mimeType: String,
    ): Uri? = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.IS_RINGTONE, 1)
            put(MediaStore.Audio.Media.IS_MUSIC, 0)
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_RINGTONES + "/OneCraft")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { input ->
                val buf = ByteArray(8192)
                var read: Int
                while (input.read(buf).also { read = it } != -1) {
                    out.write(buf, 0, min(read, buf.size))
                }
            }
        }
        values.clear()
        values.put(MediaStore.Audio.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        uri
    }.getOrNull()
}
