package com.tanmaydatta.onecraft.downloader

import com.tanmaydatta.onecraft.data.local.AudioFormatPref
import com.tanmaydatta.onecraft.data.local.VideoCodecPreference
import com.tanmaydatta.onecraft.data.model.VideoContainerOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class OkHttpNewPipeDownloader(
    private val client: OkHttpClient
) : Downloader() {

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val headersBuilder = Headers.Builder()
        request.headers().forEach { (key, values) ->
            values.forEach { value ->
                headersBuilder.add(key, value)
            }
        }
        val body = request.dataToSend()?.toRequestBody(null)
        val okRequest = okhttp3.Request.Builder()
            .url(request.url())
            .headers(headersBuilder.build())
            .method(request.httpMethod(), body)
            .build()

        client.newCall(okRequest).execute().use { okResponse ->
            if (okResponse.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            val bodyString = okResponse.body?.string().orEmpty()
            return Response(
                okResponse.code,
                okResponse.message,
                okResponse.headers.toMultimap(),
                bodyString,
                okResponse.request.url.toString()
            )
        }
    }
}

data class NewPipeExtractedStream(
    val title: String,
    val uploader: String,
    val serviceName: String,
    val durationSec: Long,
    val videoUrl: String?,
    val videoExtension: String?,
    val videoCodecBadge: String?,
    val audioUrl: String?,
    val audioExtension: String?,
    val audioCodecBadge: String?,
    val audioItag: Int? = null,
    val audioBitrateKbps: Int = 0,
    val muxedFallbackUrl: String?,
    val subtitleUrl: String?,
    val thumbnailUrl: String? = null,
    val channelAvatarUrl: String? = null
)

class NewPipeEngine(
    private val sharedClient: OkHttpClient? = null
) {

    companion object {
        const val DEFAULT_EXTRACT_TIMEOUT_MS = 30_000L

        private val YOUTUBE_SHORTS_REGEX = Regex("""(?:youtube\.com|music\.youtube\.com)/shorts/([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)
        private val YOUTUBE_BE_REGEX = Regex("""youtu\.be/([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)
        private val YOUTUBE_EMBED_REGEX = Regex("""youtube\.com/(?:embed|live)/([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)
        private val YOUTUBE_WATCH_ID_REGEX = Regex("""[?&]v=([A-Za-z0-9_-]{6,})""")

        fun normalizeMediaUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            YOUTUBE_SHORTS_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { id ->
                return "https://www.youtube.com/watch?v=$id"
            }
            YOUTUBE_BE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { id ->
                return "https://www.youtube.com/watch?v=$id"
            }
            YOUTUBE_EMBED_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { id ->
                return "https://www.youtube.com/watch?v=$id"
            }
            return trimmed
        }

        fun canonicalDedupKey(rawUrl: String): String {
            val norm = normalizeMediaUrl(rawUrl)
            if (norm.contains("youtube.com/", ignoreCase = true)) {
                YOUTUBE_WATCH_ID_REGEX.find(norm)?.groupValues?.getOrNull(1)?.let { id ->
                    return "yt:$id"
                }
            }
            return norm.substringBefore('#').trimEnd('/').lowercase()
        }

        fun formatEtaSeconds(seconds: Long): String? {
            if (seconds <= 0L || seconds > 86_400L) return null
            val h = seconds / 3600L
            val m = (seconds % 3600L) / 60L
            val s = seconds % 60L
            return when {
                h > 0L -> String.format("%dh %02dm", h, m)
                m > 0L -> String.format("%dm %02ds", m, s)
                else -> "${s}s"
            }
        }
    }

    private val initMutex = Mutex()

    @Volatile
    private var initialized = false

    private val httpClient: OkHttpClient by lazy {
        sharedClient ?: OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun ensureInitialized(): Result<Boolean> = withContext(Dispatchers.IO) {
        if (initialized) return@withContext Result.success(true)
        initMutex.withLock {
            if (initialized) return@withContext Result.success(true)
            try {
                NewPipe.init(
                    OkHttpNewPipeDownloader(httpClient),
                    com.tanmaydatta.onecraft.data.sources.RegionResolver.localization(),
                    com.tanmaydatta.onecraft.data.sources.RegionResolver.contentCountry(),
                )
                initialized = true
                Result.success(true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
    }

    fun isFastPathUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase()
        return lower.contains("youtube.com/") ||
            lower.contains("youtu.be/") ||
            lower.contains("music.youtube.com/") ||
            lower.contains("soundcloud.com/") ||
            lower.contains("bandcamp.com/") ||
            lower.contains("peertube") ||
            lower.contains("framatube.org/") ||
            lower.contains("tilvids.com/")
    }

    suspend fun extractStream(
        url: String,
        audioOnly: Boolean,
        maxVideoHeightPx: Int,
        preferredCodec: VideoCodecPreference,
        preferredContainer: VideoContainerOption,
        preferredAudioFormat: AudioFormatPref,
        includeSubtitles: Boolean,
        timeoutMs: Long = DEFAULT_EXTRACT_TIMEOUT_MS
    ): Result<NewPipeExtractedStream> = withContext(Dispatchers.IO) {
        ensureInitialized().onFailure { return@withContext Result.failure(it) }
        try {
            val extracted = withTimeout(timeoutMs) {
                val service = runCatching { NewPipe.getServiceByUrl(url) }.getOrElse {
                    when {
                        url.contains("soundcloud.com", true) -> ServiceList.SoundCloud
                        url.contains("bandcamp.com", true) -> ServiceList.Bandcamp
                        url.contains("youtube.com", true) || url.contains("youtu.be", true) -> ServiceList.YouTube
                        else -> error("URL not supported by NewPipeExtractor fast path")
                    }
                }

                val info = StreamInfo.getInfo(service, url)
                val title = info.name?.takeIf { it.isNotBlank() } ?: "OneCraft Media"
                val uploader = info.uploaderName?.takeIf { it.isNotBlank() } ?: service.serviceInfo.name

                val audioStreams = info.audioStreams.orEmpty().filter { !it.content.isNullOrBlank() }
            val preferOpus = preferredAudioFormat == AudioFormatPref.OPUS ||
                preferredAudioFormat == AudioFormatPref.NOT_SPECIFIED ||
                (!audioOnly && preferredContainer != VideoContainerOption.MP4)

            val bestAudio = selectBestAudioStream(audioStreams, preferOpus)

            val subtitleUrl = if (includeSubtitles) {
                info.subtitles.orEmpty()
                    .firstOrNull { !it.content.isNullOrBlank() }
                    ?.content
            } else null

            val bestThumbUrl = info.thumbnails.orEmpty()
                .maxByOrNull { it.width }
                ?.url
                ?.takeIf { it.isNotBlank() }

            val bestAvatarUrl = info.uploaderAvatars.orEmpty()
                .maxByOrNull { it.width }
                ?.url
                ?.takeIf { it.isNotBlank() }

            val extractedRes = if (audioOnly) {
                val chosenAudio = bestAudio ?: error("No audio stream extracted by NewPipeExtractor")
                val ext = inferAudioExt(chosenAudio)
                val badge = inferAudioCodecBadge(chosenAudio)
                com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger.updateStream(
                    title = title,
                    source = "NewPipe (${service.serviceInfo.name})",
                    container = ext,
                    codec = badge,
                    itag = chosenAudio.itag.takeIf { it > 0 },
                    bitrateKbps = chosenAudio.averageBitrate.coerceAtLeast(0),
                )
                com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger.log(
                    "NewPipe",
                    "Selected $badge/$ext · itag=${chosenAudio.itag} · ${chosenAudio.averageBitrate} kbps · '$title'"
                )
                NewPipeExtractedStream(
                    title = title,
                    uploader = uploader,
                    serviceName = service.serviceInfo.name,
                    durationSec = info.duration.coerceAtLeast(0L),
                    videoUrl = null,
                    videoExtension = null,
                    videoCodecBadge = null,
                    audioUrl = chosenAudio.content,
                    audioExtension = ext,
                    audioCodecBadge = badge,
                    audioItag = chosenAudio.itag.takeIf { it > 0 },
                    audioBitrateKbps = chosenAudio.averageBitrate.coerceAtLeast(0),
                    muxedFallbackUrl = null,
                    subtitleUrl = subtitleUrl,
                    thumbnailUrl = bestThumbUrl,
                    channelAvatarUrl = bestAvatarUrl
                )
            } else {
                val videoOnly = info.videoOnlyStreams.orEmpty().filter { !it.content.isNullOrBlank() }
                val muxed = info.videoStreams.orEmpty().filter { !it.content.isNullOrBlank() }

                // Prefer muxed MP4 (itag 22 720p -> itag 18 360p -> highest <= maxHeight) so zero FFmpeg is needed
                val muxedMp4 = muxed.filter {
                    val fmt = it.format?.suffix.orEmpty().lowercase()
                    fmt == "mp4" || it.itag == 22 || it.itag == 18
                }.ifEmpty { muxed }
                val bestMuxed = muxedMp4.firstOrNull { it.itag == 22 && (maxVideoHeightPx <= 0 || maxVideoHeightPx >= 720) }
                    ?: muxedMp4
                        .filter { parseHeight(it) in 1..(if (maxVideoHeightPx > 0) maxVideoHeightPx else Int.MAX_VALUE) }
                        .maxByOrNull { parseHeight(it) }
                    ?: muxedMp4.firstOrNull { it.itag == 18 }
                    ?: muxedMp4.maxByOrNull { parseHeight(it) }

                // For 1080p+ without FFmpeg, pick H.264/HEVC MP4 video-only + M4A/AAC audio-only for native MediaMuxer
                val mp4CompatibleVideo = videoOnly.filter {
                    val ext = it.format?.suffix.orEmpty().lowercase()
                    val codec = it.codec.orEmpty().lowercase()
                    (ext == "mp4" || codec.contains("avc") || codec.contains("h264") || codec.contains("hev") || codec.contains("hvc"))
                }
                val aacCompatibleAudio = audioStreams.filter {
                    val raw = "${it.codec.orEmpty()} ${it.format?.name.orEmpty()} ${it.format?.suffix.orEmpty()}".lowercase()
                    raw.contains("mp4a") || raw.contains("aac") || raw.contains("m4a")
                }.maxByOrNull { it.averageBitrate }

                val wantsHighResMux = maxVideoHeightPx >= 1080 || maxVideoHeightPx <= 0
                val bestAdaptiveMp4 = if (wantsHighResMux && mp4CompatibleVideo.isNotEmpty() && aacCompatibleAudio != null) {
                    selectBestVideoStream(
                        streams = mp4CompatibleVideo,
                        maxHeight = if (maxVideoHeightPx > 0) maxVideoHeightPx else 1080,
                        preferredCodec = if (preferredCodec == VideoCodecPreference.VP9 || preferredCodec == VideoCodecPreference.AV1) VideoCodecPreference.H264 else preferredCodec
                    )
                } else null

                if (bestAdaptiveMp4 != null && aacCompatibleAudio != null && parseHeight(bestAdaptiveMp4) > (bestMuxed?.let { parseHeight(it) } ?: 0)) {
                    com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger.log(
                        "NewPipe",
                        "Selected adaptive MP4 ${parseHeight(bestAdaptiveMp4)}p + M4A for native MediaMuxer · '$title'"
                    )
                    NewPipeExtractedStream(
                        title = title,
                        uploader = uploader,
                        serviceName = service.serviceInfo.name,
                        durationSec = info.duration.coerceAtLeast(0L),
                        videoUrl = bestAdaptiveMp4.content,
                        videoExtension = "mp4",
                        videoCodecBadge = inferVideoCodecBadge(bestAdaptiveMp4),
                        audioUrl = aacCompatibleAudio.content,
                        audioExtension = "m4a",
                        audioCodecBadge = "AAC",
                        audioItag = aacCompatibleAudio.itag.takeIf { it > 0 },
                        audioBitrateKbps = aacCompatibleAudio.averageBitrate.coerceAtLeast(0),
                        muxedFallbackUrl = bestMuxed?.content,
                        subtitleUrl = subtitleUrl,
                        thumbnailUrl = bestThumbUrl,
                        channelAvatarUrl = bestAvatarUrl
                    )
                } else if (bestMuxed != null) {
                    com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger.log(
                        "NewPipe",
                        "Selected muxed MP4 ${parseHeight(bestMuxed)}p (itag=${bestMuxed.itag}) · '$title'"
                    )
                    NewPipeExtractedStream(
                        title = title,
                        uploader = uploader,
                        serviceName = service.serviceInfo.name,
                        durationSec = info.duration.coerceAtLeast(0L),
                        videoUrl = bestMuxed.content,
                        videoExtension = "mp4",
                        videoCodecBadge = inferVideoCodecBadge(bestMuxed),
                        audioUrl = null,
                        audioExtension = null,
                        audioCodecBadge = "AAC",
                        muxedFallbackUrl = bestMuxed.content,
                        subtitleUrl = subtitleUrl,
                        thumbnailUrl = bestThumbUrl,
                        channelAvatarUrl = bestAvatarUrl
                    )
                } else {
                    error("No playable MP4 video stream available (will not fall back to audio-only).")
                }
            }
            extractedRes
            }
            Result.success(extracted)
        } catch (_: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Stream extraction timed out after ${timeoutMs / 1000L}s"))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun selectBestVideoStream(
        streams: List<VideoStream>,
        maxHeight: Int,
        preferredCodec: VideoCodecPreference
    ): VideoStream? {
        if (streams.isEmpty()) return null
        val bounded = streams.filter { parseHeight(it) in 1..maxHeight }.ifEmpty { streams }
        val codecFiltered = when (preferredCodec) {
            VideoCodecPreference.AV1 -> bounded.filter { isCodecMatch(it, "av01", "av1") }
            VideoCodecPreference.VP9 -> bounded.filter { isCodecMatch(it, "vp9", "vp09") }
            VideoCodecPreference.HEVC -> bounded.filter { isCodecMatch(it, "hev1", "hvc1", "hevc", "h265") }
            VideoCodecPreference.H264 -> bounded.filter { isCodecMatch(it, "avc1", "h264") }
            VideoCodecPreference.AUTO -> emptyList()
        }.ifEmpty { bounded }

        return codecFiltered.maxWithOrNull(
            compareBy<VideoStream> { parseHeight(it) }
                .thenBy { it.fps }
                .thenBy { it.bitrate }
        )
    }

    private fun selectBestAudioStream(
        streams: List<AudioStream>,
        preferOpus: Boolean
    ): AudioStream? {
        if (streams.isEmpty()) return null
        if (preferOpus) {
            val opusItagPriority = listOf(251, 250, 249)
            for (targetItag in opusItagPriority) {
                streams.firstOrNull { it.itag == targetItag }?.let { return it }
            }
            val opusStreams = streams.filter {
                val codec = (it.codec.orEmpty() + " " + it.format?.name.orEmpty()).lowercase()
                codec.contains("opus") || codec.contains("webm")
            }
            if (opusStreams.isNotEmpty()) {
                return opusStreams.maxByOrNull { it.averageBitrate }
            }
        }
        val m4aStreams = streams.filter {
            val codec = (it.codec.orEmpty() + " " + it.format?.name.orEmpty()).lowercase()
            codec.contains("mp4a") || codec.contains("m4a") || codec.contains("aac")
        }.ifEmpty { streams }
        return m4aStreams.maxByOrNull { it.averageBitrate }
    }

    private fun parseHeight(stream: VideoStream): Int {
        if (stream.height > 0) return stream.height
        val res = stream.resolution.orEmpty()
        return Regex("""(\d{3,4})p""").find(res)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun isCodecMatch(stream: VideoStream, vararg tokens: String): Boolean {
        val raw = "${stream.codec.orEmpty()} ${stream.format?.mimeType.orEmpty()}".lowercase()
        return tokens.any { raw.contains(it) }
    }

    private fun inferVideoCodecBadge(stream: VideoStream): String {
        val raw = "${stream.codec.orEmpty()} ${stream.format?.mimeType.orEmpty()}".lowercase()
        return when {
            raw.contains("av01") || raw.contains("av1") -> "AV1"
            raw.contains("vp9") || raw.contains("vp09") -> "VP9"
            raw.contains("hev") || raw.contains("hvc") || raw.contains("265") -> "HEVC"
            raw.contains("avc") || raw.contains("264") -> "H.264"
            else -> "VIDEO"
        }
    }

    private fun inferAudioExt(stream: AudioStream): String {
        val raw = "${stream.codec.orEmpty()} ${stream.format?.suffix.orEmpty()}".lowercase()
        return when {
            raw.contains("opus") -> "opus"
            raw.contains("mp3") -> "mp3"
            raw.contains("flac") -> "flac"
            raw.contains("webm") -> "webm"
            else -> "m4a"
        }
    }

    private fun inferAudioCodecBadge(stream: AudioStream): String {
        val raw = "${stream.codec.orEmpty()} ${stream.format?.name.orEmpty()}".lowercase()
        return when {
            raw.contains("opus") -> "OPUS"
            raw.contains("flac") -> "FLAC"
            raw.contains("mp3") -> "MP3"
            else -> "AAC"
        }
    }
}
