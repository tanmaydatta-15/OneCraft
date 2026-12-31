package com.tanmaydatta.onecraft.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

/**
 * Offline synthesized dual-track crossfade previewer using built-in Android AudioTrack.
 * Blends Chord A (warm A-minor pad) into Chord B (bright C-major pad) over [crossfadeSeconds].
 */
object CrossfadePreviewPlayer {

    suspend fun playPreview(
        crossfadeSeconds: Int,
        onProgress: (fraction: Float, label: String) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val sampleRate = 22050
        val cfSec = crossfadeSeconds.coerceIn(0, 12)
        val leadInSec = 1.2f
        val overlapSec = if (cfSec == 0) 0f else cfSec.toFloat().coerceAtMost(6f)
        val tailSec = 1.2f
        val totalSec = leadInSec + overlapSec + tailSec
        val totalSamples = (totalSec * sampleRate).toInt()
        val leadInSamples = (leadInSec * sampleRate).toInt()
        val overlapSamples = (overlapSec * sampleRate).toInt()

        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(2048)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return@withContext

        try {
            track.play()
            val chunk = ShortArray(1024)
            var idx = 0
            var lastReportedStep = -1

            // Track A: A3 (220), C4 (261.63), E4 (329.63)
            // Track B: C4 (261.63), E4 (329.63), G4 (392.00)
            while (idx < totalSamples && isActive) {
                val count = minOf(chunk.size, totalSamples - idx)
                for (i in 0 until count) {
                    val s = idx + i
                    val t = s.toDouble() / sampleRate.toDouble()

                    val (gainA, gainB) = when {
                        s < leadInSamples -> 1f to 0f
                        overlapSamples == 0 -> 0f to 1f
                        s < leadInSamples + overlapSamples -> {
                            val p = (s - leadInSamples).toFloat() / overlapSamples.toFloat()
                            val smoothA = kotlin.math.cos(p * PI * 0.5).toFloat()
                            val smoothB = kotlin.math.sin(p * PI * 0.5).toFloat()
                            smoothA to smoothB
                        }
                        else -> 0f to 1f
                    }

                    // Soft edge envelope to prevent clicks at start/end
                    val startEnv = (s.toFloat() / (sampleRate * 0.08f)).coerceIn(0f, 1f)
                    val endEnv = ((totalSamples - s).toFloat() / (sampleRate * 0.12f)).coerceIn(0f, 1f)
                    val env = startEnv * endEnv * 0.28f

                    val sampleA = (
                        sin(2.0 * PI * 220.0 * t) +
                            0.7 * sin(2.0 * PI * 261.63 * t) +
                            0.5 * sin(2.0 * PI * 329.63 * t)
                        ) / 2.2

                    val sampleB = (
                        sin(2.0 * PI * 261.63 * t) +
                            0.7 * sin(2.0 * PI * 329.63 * t) +
                            0.5 * sin(2.0 * PI * 392.00 * t)
                        ) / 2.2

                    val mixed = (sampleA * gainA + sampleB * gainB) * env
                    chunk[i] = (mixed * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                }
                track.write(chunk, 0, count)
                idx += count

                val frac = (idx.toFloat() / totalSamples.toFloat()).coerceIn(0f, 1f)
                val step = (frac * 20).toInt()
                if (step != lastReportedStep) {
                    lastReportedStep = step
                    val label = when {
                        idx < leadInSamples -> "Track A"
                        overlapSamples == 0 -> "Track B (instant cut)"
                        idx < leadInSamples + overlapSamples -> "Crossfading A → B (${cfSec}s setting)"
                        else -> "Track B"
                    }
                    withContext(Dispatchers.Main) {
                        onProgress(frac, label)
                    }
                }
            }
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }
}
