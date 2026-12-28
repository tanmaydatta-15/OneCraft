package com.tanmaydatta.onecraft.downloader

import android.content.Context
import com.tanmaydatta.onecraft.data.local.AudioFormatPref
import com.tanmaydatta.onecraft.data.local.PreferredVideoFormatPref
import com.tanmaydatta.onecraft.data.local.VideoCodecPreference
import com.tanmaydatta.onecraft.data.local.YtDlpChannelPref
import com.tanmaydatta.onecraft.data.model.DownloadFormatPreset
import com.tanmaydatta.onecraft.data.model.DownloadStage
import com.tanmaydatta.onecraft.data.model.Mp3BitrateOption
import com.tanmaydatta.onecraft.data.model.VideoContainerOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class YtDlpOutput(
    val file: File,
    val title: String?,
    val artist: String?,
    val extension: String,
    val isVideo: Boolean,
    val audioFile: File? = null,
    val subtitleFile: File? = null,
    val thumbnailFile: File? = null,
    val channelAvatarUrl: String? = null
)

data class YtDlpDirectStreams(
    val title: String?,
    val artist: String?,
    val durationSec: Long,
    val videoUrl: String?,
    val videoExtension: String?,
    val videoHeaders: Map<String, String>,
    val videoCodecBadge: String?,
    val audioUrl: String?,
    val audioExtension: String?,
    val audioHeaders: Map<String, String>,
    val audioCodecBadge: String? = null,
    val thumbnailUrl: String? = null,
    val channelAvatarUrl: String? = null
)

data class TransferProgress(
    val fraction: Float,
    val speedLabel: String? = null,
    val etaLabel: String? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val stage: DownloadStage = DownloadStage.DOWNLOADING,
    val statusMessage: String? = null
)

/**
 * Slim-build shim retaining pure selector/formatting helpers after removing the bundled
 * yt-dlp / Python / FFmpeg native libraries. Stream extraction and downloads run through
 * [NewPipeEngine] and [ChunkedDownloadEngine].
 */
class YtDlpEngine(private val context: Context) {

    companion object {
        const val DEFAULT_EXTRACT_TIMEOUT_MS = 35_000L
        const val DEFAULT_DOWNLOAD_TIMEOUT_MS = 180_000L
        const val DEFAULT_UPDATE_TIMEOUT_MS = 45_000L
        const val DEFAULT_COMPANION_TIMEOUT_MS = 90_000L

        private const val SLIM_BUILD_MESSAGE =
            "yt-dlp runtime is not bundled in this slim build — using NewPipe Extractor & direct chunked downloads."

        @Volatile
        var lastInitError: String? = null
            private set

        suspend fun ensureGlobalInitialized(context: Context): Result<Boolean> = withContext(Dispatchers.IO) {
            lastInitError = SLIM_BUILD_MESSAGE
            Result.failure(UnsupportedOperationException(SLIM_BUILD_MESSAGE))
        }

        internal fun tokenizeCommandFlags(raw: String): List<String> {
            val tokens = mutableListOf<String>()
            val current = StringBuilder()
            var quoteChar: Char? = null
            for (ch in raw.trim()) {
                when {
                    quoteChar != null -> {
                        if (ch == quoteChar) quoteChar = null
                        else current.append(ch)
                    }
                    ch == '"' || ch == '\'' -> quoteChar = ch
                    ch.isWhitespace() -> {
                        if (current.isNotEmpty()) {
                            tokens += current.toString()
                            current.clear()
                        }
                    }
                    else -> current.append(ch)
                }
            }
            if (current.isNotEmpty()) tokens += current.toString()
            return tokens
        }

        internal fun buildFormatSelector(
            preset: DownloadFormatPreset,
            maxVideoHeightPx: Int,
            preferredVideoFormat: PreferredVideoFormatPref,
            preferredCodec: VideoCodecPreference = VideoCodecPreference.AUTO,
            container: VideoContainerOption = VideoContainerOption.MP4,
            audioFormat: AudioFormatPref = AudioFormatPref.NOT_SPECIFIED
        ): String {
            if (!preset.isVideo) {
                return when (audioFormat) {
                    AudioFormatPref.OPUS -> "bestaudio[acodec^=opus]/bestaudio[ext=webm]/bestaudio/best"
                    AudioFormatPref.M4A -> "bestaudio[ext=m4a]/bestaudio/best"
                    else -> "bestaudio/best"
                }
            }
            val height = maxVideoHeightPx.coerceAtLeast(360)
            // Parenthesize audio alternatives so '/' never splits '+' into an audio-only fallback.
            // Prefer Opus audio when saving MKV or preserving H.265 (HEVC) + Opus without transcoding.
            val preferOpusAudio = container != VideoContainerOption.MP4 ||
                audioFormat == AudioFormatPref.OPUS ||
                (preferredCodec == VideoCodecPreference.HEVC && audioFormat != AudioFormatPref.M4A)
            val audioSel = if (preferOpusAudio) {
                "(ba[acodec^=opus]/ba)"
            } else {
                "(ba[acodec^=mp4a]/ba[ext=m4a]/ba)"
            }
            val codecSelector = when (preferredCodec) {
                VideoCodecPreference.AV1 -> "bv*[height<=${height}][vcodec^=av01]+$audioSel/"
                VideoCodecPreference.VP9 -> "bv*[height<=${height}][vcodec^=vp9]+$audioSel/bv*[height<=${height}][vcodec^=vp09]+$audioSel/"
                VideoCodecPreference.HEVC ->
                    "bv*[height<=${height}][vcodec^=hev1]+$audioSel/" +
                        "bv*[height<=${height}][vcodec^=hvc1]+$audioSel/" +
                        "bv*[height<=${height}][vcodec^=hevc]+$audioSel/" +
                        "bv*[height<=${height}][vcodec^=h265]+$audioSel/"
                VideoCodecPreference.H264 -> "bv*[height<=${height}][vcodec^=avc1]+$audioSel/"
                VideoCodecPreference.AUTO -> ""
            }
            return if (preferredVideoFormat == PreferredVideoFormatPref.LEGACY && preferredCodec == VideoCodecPreference.AUTO) {
                "bv*[height<=${height}][vcodec^=avc1]+(ba[acodec^=mp4a]/ba)/" +
                    "bv*[height<=${height}][ext=mp4]+(ba[ext=m4a]/ba)/" +
                    "b[height<=${height}][ext=mp4]/" +
                    "bv*[height<=${height}]+ba/b[height<=${height}]/best"
            } else {
                "${codecSelector}bv*[height<=${height}]+$audioSel/b[height<=${height}]/bv*+ba/best"
            }
        }

        internal fun buildSeparateVideoAudioSelector(
            maxVideoHeightPx: Int,
            preferredVideoFormat: PreferredVideoFormatPref,
            preferredCodec: VideoCodecPreference = VideoCodecPreference.AUTO,
            container: VideoContainerOption = VideoContainerOption.MP4,
            audioFormat: AudioFormatPref = AudioFormatPref.NOT_SPECIFIED
        ): String {
            val height = maxVideoHeightPx.coerceAtLeast(360)
            val preferOpusAudio = container != VideoContainerOption.MP4 ||
                audioFormat == AudioFormatPref.OPUS ||
                (preferredCodec == VideoCodecPreference.HEVC && audioFormat != AudioFormatPref.M4A)
            val audioOnlySel = if (preferOpusAudio) {
                "ba[acodec^=opus]/ba"
            } else {
                "ba[acodec^=mp4a]/ba[ext=m4a]/ba"
            }
            val videoOnlySel = when (preferredCodec) {
                VideoCodecPreference.AV1 -> "bv[height<=${height}][vcodec^=av01]/bv[height<=${height}]"
                VideoCodecPreference.VP9 -> "bv[height<=${height}][vcodec^=vp9]/bv[height<=${height}][vcodec^=vp09]/bv[height<=${height}]"
                VideoCodecPreference.HEVC ->
                    "bv[height<=${height}][vcodec^=hev1]/" +
                        "bv[height<=${height}][vcodec^=hvc1]/" +
                        "bv[height<=${height}][vcodec^=hevc]/" +
                        "bv[height<=${height}][vcodec^=h265]/" +
                        "bv[height<=${height}]"
                VideoCodecPreference.H264 -> "bv[height<=${height}][vcodec^=avc1]/bv[height<=${height}]"
                VideoCodecPreference.AUTO -> {
                    if (preferredVideoFormat == PreferredVideoFormatPref.LEGACY) {
                        "bv[height<=${height}][vcodec^=avc1]/bv[height<=${height}][ext=mp4]/bv[height<=${height}]"
                    } else {
                        "bv[height<=${height}]"
                    }
                }
            }
            return "$videoOnlySel,$audioOnlySel"
        }

        internal fun formatEtaSeconds(etaSec: Long): String? {
            if (etaSec <= 0L || etaSec > 86_400L) return null
            val mins = etaSec / 60L
            val secs = etaSec % 60L
            return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
        }
    }

    private val appContext = context.applicationContext

    suspend fun ensureInitialized(): Result<Boolean> = ensureGlobalInitialized(appContext)

    fun isFfmpegAvailable(): Boolean = true

    suspend fun getVersionLabel(): String = withContext(Dispatchers.IO) {
        "NewPipe Extractor + Media3 (Slim Build)"
    }

    suspend fun updateYtDlp(
        channel: YtDlpChannelPref = YtDlpChannelPref.STABLE
    ): Result<String> = withContext(Dispatchers.IO) {
        Result.failure(UnsupportedOperationException(SLIM_BUILD_MESSAGE))
    }

    fun cancel(processId: String) {
        // No bundled yt-dlp subprocess to terminate in slim build.
    }

    suspend fun extractDirectStreams(
        url: String,
        preset: DownloadFormatPreset,
        maxVideoHeightPx: Int,
        preferredVideoFormat: PreferredVideoFormatPref,
        preferredCodec: VideoCodecPreference,
        videoContainer: VideoContainerOption,
        audioFormat: AudioFormatPref,
        timeoutMs: Long = DEFAULT_EXTRACT_TIMEOUT_MS
    ): Result<YtDlpDirectStreams> = withContext(Dispatchers.IO) {
        Result.failure(
            UnsupportedOperationException(
                "yt-dlp is not bundled in this slim build — use direct links or NewPipe-supported sites (YouTube, YT Music, SoundCloud, Bandcamp)."
            )
        )
    }

    suspend fun downloadMedia(
        processId: String,
        url: String,
        workDir: File,
        preset: DownloadFormatPreset,
        maxVideoHeightPx: Int,
        preferredVideoFormat: PreferredVideoFormatPref,
        preferredCodec: VideoCodecPreference,
        videoContainer: VideoContainerOption,
        audioFormat: AudioFormatPref,
        mp3Bitrate: Mp3BitrateOption,
        embedMetadata: Boolean,
        embedSubtitles: Boolean,
        saveThumbnail: Boolean,
        restrictFilenames: Boolean,
        customCommandFlags: String?,
        onProgress: (TransferProgress) -> Unit
    ): Result<YtDlpOutput> = withContext(Dispatchers.IO) {
        Result.failure(UnsupportedOperationException(SLIM_BUILD_MESSAGE))
    }
}
