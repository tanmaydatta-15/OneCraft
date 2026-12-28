package com.tanmaydatta.onecraft.downloader

import android.content.Context
import com.tanmaydatta.onecraft.converter.FfmpegKitEngine
import com.tanmaydatta.onecraft.data.local.AudioFormatPref
import com.tanmaydatta.onecraft.data.local.PreferredVideoFormatPref
import com.tanmaydatta.onecraft.data.local.VideoCodecPreference
import com.tanmaydatta.onecraft.data.model.AudioTargetFormat
import com.tanmaydatta.onecraft.data.model.DownloadFormatPreset
import com.tanmaydatta.onecraft.data.model.DownloadStage
import com.tanmaydatta.onecraft.data.model.Mp3BitrateOption
import com.tanmaydatta.onecraft.data.model.VideoContainerOption
import com.tanmaydatta.onecraft.diagnostics.DeviceCapabilityInspector
import com.tanmaydatta.onecraft.nativecore.OneCraftCoreBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

enum class ExtractionRoute(val badge: String) {
    NEWPIPE_FAST("NewPipe"),
    YTDLP_UNIVERSAL("yt-dlp"),
    DIRECT_STREAM("Direct")
}

data class HybridDownloadRequest(
    val taskId: String,
    val url: String,
    val workDir: File,
    val preset: DownloadFormatPreset,
    val maxVideoHeightPx: Int,
    val preferredVideoFormat: PreferredVideoFormatPref,
    val preferredCodec: VideoCodecPreference,
    val videoContainer: VideoContainerOption,
    val audioFormat: AudioFormatPref,
    val mp3Bitrate: Mp3BitrateOption,
    val embedMetadata: Boolean,
    val embedSubtitles: Boolean,
    val saveThumbnail: Boolean,
    val restrictFilenames: Boolean,
    val customCommandFlags: String?,
    val parallelStreams: Int = ChunkedDownloadEngine.DEFAULT_STREAMS,
)

data class HybridDownloadOutput(
    val file: File,
    val title: String?,
    val artist: String?,
    val extension: String,
    val isVideo: Boolean,
    val route: ExtractionRoute,
    val codecBadge: String?,
    val thumbnailFile: File? = null,
    val durationMs: Long = 0L,
    val channelAvatarUrl: String? = null
)

class HybridExtractionRouter private constructor(private val context: Context) {

    companion object {
        internal const val PARALLEL_CONNECTIONS = 8
        private const val MIN_PARALLEL_BYTES = 512_000L
        internal const val MAX_RANGE_SLICE_BYTES = 4L * 1024L * 1024L // 4 MB slices bypass YouTube/CDN single-stream throttling
        private const val STREAM_BUFFER_BYTES = 256 * 1024
        private const val AUDIO_CONVERT_TIMEOUT_SEC = 75L
        private const val MUX_TIMEOUT_SEC = 120L
        private const val THUMBNAIL_TIMEOUT_MS = 15_000L
        private const val HLS_TIMEOUT_SEC = 180L

        private val DIRECT_MEDIA_EXTENSIONS = setOf(
            "mp4", "mkv", "webm", "mp3", "opus", "m4a", "flac", "ogg", "wav", "m3u8"
        )

        @Volatile
        private var instance: HybridExtractionRouter? = null

        fun getInstance(context: Context): HybridExtractionRouter {
            return instance ?: synchronized(this) {
                instance ?: HybridExtractionRouter(context.applicationContext).also { instance = it }
            }
        }

        fun isDirectStreamUrl(rawUrl: String): Boolean {
            val classified = UniversalLinkRouter.classify(rawUrl)
            if (classified.kind == LinkRouteKind.DIRECT_FILE) return true
            val clean = rawUrl.substringBefore('?').substringBefore('#').lowercase()
            val ext = clean.substringAfterLast('.', "")
            return ext in DIRECT_MEDIA_EXTENSIONS
        }

        internal fun planParallelChunks(totalBytes: Long, maxSliceBytes: Long = MAX_RANGE_SLICE_BYTES): List<LongRange> =
            OneCraftCoreBridge.planParallelChunks(totalBytes, maxSliceBytes) {
                if (totalBytes <= 0L) emptyList()
                else {
                    val sliceSize = minOf(
                        maxSliceBytes,
                        maxOf(512L * 1024L, (totalBytes + PARALLEL_CONNECTIONS - 1) / PARALLEL_CONNECTIONS)
                    )
                    val ranges = mutableListOf<LongRange>()
                    var start = 0L
                    while (start < totalBytes) {
                        val end = minOf(totalBytes - 1L, start + sliceSize - 1L)
                        ranges += start..end
                        start = end + 1L
                    }
                    ranges
                }
            }

        /**
         * Preserves H.265 (HEVC) video + Opus audio without transcoding by routing to `.mkv`
         * (`-map 0:v:0 -map 1:a:0 -c:v copy -c:a copy`), so Opus plays natively in Media3 ExoPlayer.
         */
        internal fun resolveOutputContainer(
            requestedContainer: VideoContainerOption,
            preset: DownloadFormatPreset,
            videoCodecBadge: String?,
            audioCodecBadge: String?,
            audioExtension: String? = null
        ): VideoContainerOption {
            val resolvedName = OneCraftCoreBridge.resolveOutputContainerName(
                requested = requestedContainer.name,
                presetExt = preset.extension,
                videoCodec = videoCodecBadge,
                audioCodec = audioCodecBadge,
                audioExt = audioExtension
            ) {
                if (preset.extension.equals("mkv", ignoreCase = true) || requestedContainer == VideoContainerOption.MKV) {
                    VideoContainerOption.MKV.name
                } else {
                    val isHevcVideo = videoCodecBadge.equals("HEVC", ignoreCase = true) ||
                        videoCodecBadge.equals("H.265", ignoreCase = true)
                    val isOpusAudio = audioCodecBadge.equals("OPUS", ignoreCase = true) ||
                        audioExtension.equals("opus", ignoreCase = true) ||
                        audioExtension.equals("webm", ignoreCase = true)
                    if (isHevcVideo && isOpusAudio) VideoContainerOption.MKV.name else requestedContainer.name
                }
            }
            return runCatching { VideoContainerOption.valueOf(resolvedName) }.getOrDefault(requestedContainer)
        }
    }

    private val streamClient: OkHttpClient by lazy {
        val highThroughputDispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 20 // Default OkHttp limit is 5, which severely throttles parallel Range + A/V chunks
        }
        OkHttpClient.Builder()
            .dispatcher(highThroughputDispatcher)
            .connectionPool(ConnectionPool(32, 5, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val newPipeEngine by lazy { NewPipeEngine(streamClient) }
    private val chunkedEngine by lazy { ChunkedDownloadEngine(streamClient) }
    val ytDlpEngine = YtDlpEngine(context)
    private val legacyResolver = MediaUrlResolver()

    private val cancelledTasks = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val pausedTasks = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    suspend fun initializeEngines() = withContext(Dispatchers.IO) {
        coroutineScope {
            val np = async { runCatching { newPipeEngine.ensureInitialized() } }
            val yt = async { runCatching { ytDlpEngine.ensureInitialized() } }
            val ff = async { runCatching { FfmpegKitEngine.ensureInitialized() } }
            awaitAll(np, yt, ff)
        }
    }

    fun isPaused(taskId: String): Boolean = pausedTasks.contains(taskId)

    private fun isHalted(taskId: String): Boolean =
        cancelledTasks.contains(taskId) || pausedTasks.contains(taskId)

    fun pause(taskId: String) {
        pausedTasks.add(taskId)
        ytDlpEngine.cancel(taskId)
        ytDlpEngine.cancel("${taskId}_mux")
        ytDlpEngine.cancel("${taskId}_aud")
        ytDlpEngine.cancel("${taskId}_r2")
        ytDlpEngine.cancel("${taskId}_r2_mux")
        ytDlpEngine.cancel("${taskId}_r2_aud")
        FfmpegKitEngine.cancelTask(taskId)
    }

    fun cancel(taskId: String) {
        pausedTasks.remove(taskId)
        cancelledTasks.add(taskId)
        ytDlpEngine.cancel(taskId)
        ytDlpEngine.cancel("${taskId}_mux")
        ytDlpEngine.cancel("${taskId}_aud")
        ytDlpEngine.cancel("${taskId}_r2")
        ytDlpEngine.cancel("${taskId}_r2_mux")
        ytDlpEngine.cancel("${taskId}_r2_aud")
        FfmpegKitEngine.cancelTask(taskId)
    }

    suspend fun execute(
        req: HybridDownloadRequest,
        onRouteSelected: (ExtractionRoute) -> Unit,
        onProgress: (TransferProgress) -> Unit
    ): Result<HybridDownloadOutput> = withContext(Dispatchers.IO) {
        cancelledTasks.remove(req.taskId)
        pausedTasks.remove(req.taskId)
        if (!req.workDir.exists()) req.workDir.mkdirs()

        // Resolve AUTO codec using hardware capability inspector
        val effectiveCodec = if (req.preferredCodec == VideoCodecPreference.AUTO) {
            runCatching { DeviceCapabilityInspector.recommendedAutoVideoCodec(context) }
                .getOrDefault(VideoCodecPreference.H264)
        } else {
            req.preferredCodec
        }

        val effectiveContainer = when {
            req.preset.extension == "mkv" -> VideoContainerOption.MKV
            else -> req.videoContainer
        }

        // Sanitize & classify incoming link (strips si/igsh/utm_* tracking params, rejects non-HTTP(S))
        val classified = UniversalLinkRouter.classify(req.url)
        val cleanReq = if (classified.normalizedUrl.startsWith("http")) {
            req.copy(url = classified.normalizedUrl)
        } else {
            return@withContext Result.failure(
                IllegalArgumentException(classified.reason ?: "Only http:// and https:// URLs are supported.")
            )
        }

        // Route 3 (Direct Stream fast check): raw .mp4/.mkv/.webm/.mp3/.opus/.m4a/.flac/.zip/.apk/.pdf URLs via ChunkedDownloadEngine
        if (cleanReq.customCommandFlags.isNullOrBlank() &&
            (classified.kind == LinkRouteKind.DIRECT_FILE || isDirectStreamUrl(cleanReq.url))
        ) {
            onRouteSelected(ExtractionRoute.DIRECT_STREAM)
            onProgress(TransferProgress(0.03f, "Connecting", null, stage = DownloadStage.RESOLVING, statusMessage = "Probing direct stream…"))
            val ext = classified.fileExtension?.takeIf { it.isNotBlank() }
                ?: cleanReq.url.substringBefore('?').substringAfterLast('.', "bin").take(8)
            val targetFile = File(cleanReq.workDir, "${cleanReq.taskId}.$ext")
            val chunkedRes = runCatching {
                chunkedEngine.download(
                    url = cleanReq.url,
                    destination = targetFile,
                    requestedStreams = cleanReq.parallelStreams.coerceIn(1, 8),
                    onProgress = { snap ->
                        val frac = if (snap.totalBytes > 0L) {
                            (snap.downloadedBytes.toFloat() / snap.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0.1f
                        val speedLabel = if (snap.speedBytesPerSec > 0L) {
                            val mbps = snap.speedBytesPerSec / (1024.0 * 1024.0)
                            String.format(java.util.Locale.US, "%.1f MB/s · %dx", mbps, snap.activeStreams.coerceAtLeast(1))
                        } else "Downloading"
                        val etaText = snap.etaSeconds?.let { "${it}s" }
                        onProgress(
                            TransferProgress(
                                fraction = frac,
                                speedLabel = speedLabel,
                                etaLabel = etaText,
                                downloadedBytes = snap.downloadedBytes,
                                totalBytes = snap.totalBytes,
                                stage = DownloadStage.DOWNLOADING,
                                statusMessage = "Downloading (${snap.activeStreams.coerceAtLeast(1)} streams)…",
                            )
                        )
                    },
                )
            }
            if (chunkedRes.isSuccess) {
                val outFile = chunkedRes.getOrThrow()
                val lowerExt = outFile.extension.lowercase()
                val isVideo = lowerExt in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v")
                return@withContext Result.success(
                    HybridDownloadOutput(
                        file = outFile,
                        title = outFile.nameWithoutExtension,
                        artist = classified.host,
                        extension = lowerExt,
                        isVideo = isVideo,
                        route = ExtractionRoute.DIRECT_STREAM,
                        codecBadge = lowerExt.uppercase().ifBlank { "FILE" },
                    )
                )
            }
            val directRes = downloadDirectStream(cleanReq, effectiveContainer, onProgress)
            if (directRes.isSuccess) return@withContext directRes
        }

        // Route 1 (Primary): NewPipeExtractor + multi-connection parallel Range download
        if (cleanReq.customCommandFlags.isNullOrBlank() &&
            (classified.kind == LinkRouteKind.YOUTUBE_MEDIA || newPipeEngine.isFastPathUrl(cleanReq.url))
        ) {
            onRouteSelected(ExtractionRoute.NEWPIPE_FAST)
            var lastProgress = 0f
            val trackingProgress: (TransferProgress) -> Unit = { p ->
                if (p.fraction >= lastProgress || p.stage == DownloadStage.DOWNLOADING) {
                    lastProgress = maxOf(lastProgress, p.fraction)
                    onProgress(p)
                } else if (lastProgress <= 0.05f) {
                    onProgress(p)
                }
            }
            onProgress(TransferProgress(0.03f, "Resolving", null, stage = DownloadStage.RESOLVING, statusMessage = "Resolving stream (NewPipe)…"))
            var fastRes = executeNewPipeFastPath(cleanReq, effectiveCodec, effectiveContainer, trackingProgress)
            if (fastRes.isSuccess) return@withContext fastRes

            if (!isHalted(req.taskId)) {
                // Retry the same NewPipe path directly without resetting progress to 4% or falling back to removed yt-dlp
                onProgress(
                    TransferProgress(
                        fraction = lastProgress.coerceAtLeast(0.05f),
                        speedLabel = "Retrying stream…",
                        stage = DownloadStage.DOWNLOADING,
                        statusMessage = "Connection interrupted — retrying with resume offset…",
                    )
                )
                kotlinx.coroutines.delay(900L)
                if (!isHalted(req.taskId)) {
                    fastRes = executeNewPipeFastPath(cleanReq, effectiveCodec, effectiveContainer, trackingProgress)
                    if (fastRes.isSuccess) return@withContext fastRes
                }
            }

            if (isHalted(req.taskId)) {
                val reason = if (pausedTasks.contains(req.taskId)) "Paused" else "Cancelled"
                return@withContext Result.failure(IllegalStateException(reason))
            }

            val err = fastRes.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                ?: "NewPipe could not complete this stream download. Tap Retry to resume."
            return@withContext Result.failure(IllegalStateException(err, fastRes.exceptionOrNull()))
        }

        if (isHalted(req.taskId)) {
            val reason = if (pausedTasks.contains(req.taskId)) "Paused" else "Cancelled"
            return@withContext Result.failure(IllegalStateException(reason))
        }

        // Reject social/unsupported URLs immediately with a helpful message instead of confusing yt-dlp fallback
        if (classified.kind == LinkRouteKind.SOCIAL_MEDIA) {
            return@withContext Result.failure(
                IllegalStateException(
                    "${classified.host ?: "This site"} requires login or an external runtime that isn't bundled in OneCraft."
                )
            )
        }

        // Non-NewPipe/non-direct fallback (retains Route 2B/3 for any custom plugin compatibility)
        onRouteSelected(ExtractionRoute.DIRECT_STREAM)
        onProgress(TransferProgress(0.04f, "Resolving", null, stage = DownloadStage.RESOLVING, statusMessage = "Trying direct resolver…"))
        val directFallback = executeLegacyFallback(req, effectiveContainer, onProgress)
        if (directFallback.isSuccess) return@withContext directFallback
        return@withContext Result.failure(
            IllegalStateException(
                directFallback.exceptionOrNull()?.message
                    ?: classified.reason
                    ?: "This URL isn't supported yet. Use YouTube, YouTube Music, Spotify, SoundCloud, or a direct media link."
            )
        )

        // Legacy Route 2B kept unreachable for binary diff minimization
        @Suppress("UNREACHABLE_CODE")
        val ytRes = ytDlpEngine.downloadMedia(
            processId = req.taskId,
            url = req.url,
            workDir = req.workDir,
            preset = req.preset,
            maxVideoHeightPx = req.maxVideoHeightPx,
            preferredVideoFormat = req.preferredVideoFormat,
            preferredCodec = effectiveCodec,
            videoContainer = effectiveContainer,
            audioFormat = req.audioFormat,
            mp3Bitrate = req.mp3Bitrate,
            embedMetadata = req.embedMetadata,
            embedSubtitles = req.embedSubtitles,
            saveThumbnail = req.saveThumbnail,
            restrictFilenames = req.restrictFilenames,
            customCommandFlags = req.customCommandFlags,
            onProgress = onProgress
        )
        if (ytRes.isSuccess) {
            val ytOut = ytRes.getOrThrow()
            if (!req.preset.isVideo && req.customCommandFlags.isNullOrBlank()) {
                val targetAudioFormat = resolveTargetAudioFormat(req.preset, req.audioFormat)
                val curExt = ytOut.extension.lowercase()
                val alreadyMatches = curExt == targetAudioFormat.ext ||
                    (targetAudioFormat == AudioTargetFormat.M4A && curExt == "mp4")
                val finalFile = if (!alreadyMatches) {
                    val convertedOut = File(req.workDir, "yt_audio_${req.taskId}.${targetAudioFormat.ext}")
                    onProgress(
                        TransferProgress(
                            fraction = 0.84f,
                            speedLabel = "Converting",
                            stage = DownloadStage.PROCESSING,
                            statusMessage = "Converting to ${targetAudioFormat.ext.uppercase()}…"
                        )
                    )
                    runFfmpegWithTimeout(req.taskId, AUDIO_CONVERT_TIMEOUT_SEC) {
                        FfmpegKitEngine.convertOrExtractAudio(
                            taskId = req.taskId,
                            inputFile = ytOut.file,
                            outputFile = convertedOut,
                            targetFormat = targetAudioFormat,
                            mp3Bitrate = req.mp3Bitrate,
                            title = if (req.embedMetadata) ytOut.title else null,
                            artist = if (req.embedMetadata) ytOut.artist else null,
                            timeoutSeconds = AUDIO_CONVERT_TIMEOUT_SEC
                        ) { frac ->
                            onProgress(
                                TransferProgress(
                                    fraction = 0.84f + frac * 0.12f,
                                    speedLabel = "Converting",
                                    stage = DownloadStage.PROCESSING,
                                    statusMessage = "Converting to ${targetAudioFormat.ext.uppercase()}…"
                                )
                            )
                        }
                    }.getOrElse { err ->
                        runCatching { convertedOut.delete() }
                        throw IllegalStateException("Audio conversion failed: ${err.message ?: "FFmpeg error"}", err)
                    }
                } else {
                    ytOut.file
                }
                val outExt = finalFile.extension.lowercase().ifBlank { targetAudioFormat.ext }
                val probedDur = FfmpegKitEngine.probeMedia(finalFile).durationMs
                return@withContext Result.success(
                    HybridDownloadOutput(
                        file = finalFile,
                        title = ytOut.title,
                        artist = ytOut.artist,
                        extension = outExt,
                        isVideo = false,
                        route = ExtractionRoute.YTDLP_UNIVERSAL,
                        codecBadge = outExt.uppercase(),
                        thumbnailFile = ytOut.thumbnailFile,
                        durationMs = probedDur
                    )
                )
            }
            if (ytOut.isVideo && ytOut.audioFile != null) {
                val videoProbe = FfmpegKitEngine.probeMedia(ytOut.file)
                val audioProbe = FfmpegKitEngine.probeMedia(ytOut.audioFile)
                val resolvedVideoBadge = videoProbe.videoCodecBadge
                    ?: if (effectiveCodec != VideoCodecPreference.AUTO) effectiveCodec.shortBadge else null
                val muxContainer = resolveOutputContainer(
                    requestedContainer = effectiveContainer,
                    preset = req.preset,
                    videoCodecBadge = resolvedVideoBadge,
                    audioCodecBadge = audioProbe.audioCodecBadge,
                    audioExtension = ytOut.audioFile.extension
                )
                val muxedOut = File(req.workDir, "yt_muxed_${req.taskId}.${muxContainer.ext}")
                onProgress(
                    TransferProgress(
                        fraction = 0.84f,
                        speedLabel = "Muxing ${muxContainer.ext.uppercase()}",
                        stage = DownloadStage.PROCESSING,
                        statusMessage = "Merging video and audio…"
                    )
                )
                val muxed = runFfmpegWithTimeout(req.taskId, MUX_TIMEOUT_SEC) {
                    FfmpegKitEngine.muxStreams(
                        taskId = req.taskId,
                        videoFile = ytOut.file,
                        audioFile = ytOut.audioFile,
                        outputFile = muxedOut,
                        container = muxContainer,
                        subtitleFile = ytOut.subtitleFile,
                        thumbnailFile = if (req.saveThumbnail) ytOut.thumbnailFile else null,
                        title = if (req.embedMetadata) ytOut.title else null,
                        artist = if (req.embedMetadata) ytOut.artist else null,
                        expectedDurationMs = maxOf(videoProbe.durationMs, audioProbe.durationMs),
                        timeoutSeconds = MUX_TIMEOUT_SEC
                    ) { frac ->
                        onProgress(
                            TransferProgress(
                                fraction = 0.84f + frac * 0.12f,
                                speedLabel = "Muxing ${muxContainer.ext.uppercase()}",
                                stage = DownloadStage.PROCESSING,
                                statusMessage = "Merging video and audio…"
                            )
                        )
                    }
                }.getOrThrow()
                val probed = FfmpegKitEngine.probeMedia(muxed)
                val badge = probed.videoCodecBadge ?: resolvedVideoBadge ?: muxContainer.ext.uppercase()
                return@withContext Result.success(
                    HybridDownloadOutput(
                        file = muxed,
                        title = ytOut.title,
                        artist = ytOut.artist,
                        extension = muxContainer.ext,
                        isVideo = true,
                        route = ExtractionRoute.YTDLP_UNIVERSAL,
                        codecBadge = badge,
                        thumbnailFile = ytOut.thumbnailFile,
                        durationMs = maxOf(probed.durationMs, maxOf(videoProbe.durationMs, audioProbe.durationMs)),
                        channelAvatarUrl = ytOut.channelAvatarUrl
                    )
                )
            }
            var finalVideoFile = ytOut.file
            var finalExt = ytOut.extension
            if (ytOut.isVideo && req.customCommandFlags.isNullOrBlank()) {
                val probe = FfmpegKitEngine.probeMedia(finalVideoFile)
                val targetContainer = resolveOutputContainer(
                    requestedContainer = effectiveContainer,
                    preset = req.preset,
                    videoCodecBadge = probe.videoCodecBadge,
                    audioCodecBadge = probe.audioCodecBadge,
                    audioExtension = finalExt
                )
                if (targetContainer == VideoContainerOption.MKV && !finalExt.equals("mkv", ignoreCase = true)) {
                    val mkvOut = File(req.workDir, "yt_mkv_${req.taskId}.mkv")
                    onProgress(
                        TransferProgress(
                            fraction = 0.86f,
                            speedLabel = "Remuxing MKV",
                            stage = DownloadStage.PROCESSING,
                            statusMessage = "Remuxing to MKV…"
                        )
                    )
                    val mkvRes = runFfmpegWithTimeout(req.taskId, MUX_TIMEOUT_SEC) {
                        FfmpegKitEngine.remuxContainer(
                            taskId = req.taskId,
                            inputFile = finalVideoFile,
                            outputFile = mkvOut,
                            targetContainer = VideoContainerOption.MKV,
                            expectedDurationMs = probe.durationMs,
                            timeoutSeconds = MUX_TIMEOUT_SEC
                        ) { frac ->
                            onProgress(
                                TransferProgress(
                                    fraction = 0.86f + frac * 0.10f,
                                    speedLabel = "Remuxing MKV",
                                    stage = DownloadStage.PROCESSING,
                                    statusMessage = "Remuxing to MKV…"
                                )
                            )
                        }
                    }
                    if (mkvRes.isSuccess) {
                        finalVideoFile = mkvRes.getOrThrow()
                        finalExt = "mkv"
                    }
                } else if (targetContainer == VideoContainerOption.MP4) {
                    val needsMp4Remux = !finalExt.equals("mp4", ignoreCase = true) ||
                        (probe.audioCodecBadge != null && probe.audioCodecBadge != "AAC")
                    if (needsMp4Remux) {
                        val remuxedOut = File(req.workDir, "yt_mp4_${req.taskId}.mp4")
                        onProgress(
                            TransferProgress(
                                fraction = 0.86f,
                                speedLabel = "Encoding AAC MP4",
                                stage = DownloadStage.PROCESSING,
                                statusMessage = "Finalizing MP4 container…"
                            )
                        )
                        val remuxRes = runFfmpegWithTimeout(req.taskId, MUX_TIMEOUT_SEC) {
                            FfmpegKitEngine.remuxContainer(
                                taskId = req.taskId,
                                inputFile = finalVideoFile,
                                outputFile = remuxedOut,
                                targetContainer = VideoContainerOption.MP4,
                                expectedDurationMs = probe.durationMs,
                                timeoutSeconds = MUX_TIMEOUT_SEC
                            ) { frac ->
                                onProgress(
                                    TransferProgress(
                                        fraction = 0.86f + frac * 0.10f,
                                        speedLabel = "Encoding AAC MP4",
                                        stage = DownloadStage.PROCESSING,
                                        statusMessage = "Finalizing MP4 container…"
                                    )
                                )
                            }
                        }
                        if (remuxRes.isSuccess) {
                            finalVideoFile = remuxRes.getOrThrow()
                            finalExt = "mp4"
                        }
                    }
                }
            }
            val badge = if (effectiveCodec != VideoCodecPreference.AUTO && ytOut.isVideo) {
                effectiveCodec.shortBadge
            } else {
                finalExt.uppercase()
            }
            val finalProbeDur = FfmpegKitEngine.probeMedia(finalVideoFile).durationMs
            return@withContext Result.success(
                HybridDownloadOutput(
                    file = finalVideoFile,
                    title = ytOut.title,
                    artist = ytOut.artist,
                    extension = finalExt,
                    isVideo = ytOut.isVideo,
                    route = ExtractionRoute.YTDLP_UNIVERSAL,
                    codecBadge = badge,
                    thumbnailFile = ytOut.thumbnailFile,
                    durationMs = finalProbeDur
                )
            )
        }

        if (isHalted(req.taskId)) {
            val reason = if (pausedTasks.contains(req.taskId)) "Paused" else "Cancelled"
            return@withContext Result.failure(IllegalStateException(reason))
        }

        // Route 3 Fallback: Pure-Kotlin resolver + parallel Range downloader + FFmpegKit mux
        onRouteSelected(ExtractionRoute.DIRECT_STREAM)
        onProgress(TransferProgress(0.04f, "Fallback", null, stage = DownloadStage.RESOLVING, statusMessage = "Trying direct resolver fallback…"))
        val fallbackRes = executeLegacyFallback(req, effectiveContainer, onProgress)
        if (fallbackRes.isSuccess) return@withContext fallbackRes

        val msg = ytRes.exceptionOrNull()?.message
            ?: fallbackRes.exceptionOrNull()?.message
            ?: YtDlpEngine.lastInitError
            ?: "All extraction routes failed for this URL"
        Result.failure(IllegalStateException(msg))
    }

    private suspend fun executeYtDlpAcceleratedPath(
        req: HybridDownloadRequest,
        effectiveCodec: VideoCodecPreference,
        effectiveContainer: VideoContainerOption,
        onProgress: (TransferProgress) -> Unit
    ): Result<HybridDownloadOutput> {
        return try {
            onProgress(
                TransferProgress(
                    fraction = 0.03f,
                    speedLabel = "Resolving streams",
                    stage = DownloadStage.RESOLVING,
                    statusMessage = "Resolving streams (yt-dlp)…"
                )
            )
            val streams = ytDlpEngine.extractDirectStreams(
                url = req.url,
                preset = req.preset,
                maxVideoHeightPx = req.maxVideoHeightPx,
                preferredVideoFormat = req.preferredVideoFormat,
                preferredCodec = effectiveCodec,
                videoContainer = effectiveContainer,
                audioFormat = req.audioFormat
            ).getOrThrow()

            val targetAudioFormat = resolveTargetAudioFormat(req.preset, req.audioFormat)

            if (!req.preset.isVideo) {
                val audioUrl = streams.audioUrl ?: error("No direct audio URL")
                val rawAudio = File(req.workDir, "yt_accel_audio_${req.taskId}.${streams.audioExtension ?: "m4a"}")
                downloadFileAccelerated(req.taskId, audioUrl, streams.audioHeaders, rawAudio) { tp ->
                    onProgress(tp.copy(fraction = 0.06f + tp.fraction * 0.74f, stage = DownloadStage.DOWNLOADING))
                }.getOrThrow()

                val rawExt = rawAudio.extension.lowercase()
                val alreadyMatches = rawExt == targetAudioFormat.ext ||
                    (targetAudioFormat == AudioTargetFormat.M4A && rawExt == "mp4")
                val finalAudio = if (!alreadyMatches) {
                    onProgress(
                        TransferProgress(
                            fraction = 0.81f,
                            speedLabel = "Converting to ${targetAudioFormat.ext.uppercase()}",
                            stage = DownloadStage.PROCESSING,
                            statusMessage = "Converting to ${targetAudioFormat.ext.uppercase()}…"
                        )
                    )
                    val out = File(req.workDir, "yt_accel_final_${req.taskId}.${targetAudioFormat.ext}")
                    runFfmpegWithTimeout(req.taskId, AUDIO_CONVERT_TIMEOUT_SEC) {
                        FfmpegKitEngine.convertOrExtractAudio(
                            taskId = req.taskId,
                            inputFile = rawAudio,
                            outputFile = out,
                            targetFormat = targetAudioFormat,
                            mp3Bitrate = req.mp3Bitrate,
                            title = if (req.embedMetadata) streams.title else null,
                            artist = if (req.embedMetadata) streams.artist else null,
                            expectedDurationMs = streams.durationSec * 1000L,
                            timeoutSeconds = AUDIO_CONVERT_TIMEOUT_SEC
                        ) { frac ->
                            onProgress(
                                TransferProgress(
                                    fraction = 0.81f + frac * 0.16f,
                                    speedLabel = "Converting",
                                    stage = DownloadStage.PROCESSING,
                                    statusMessage = "Converting to ${targetAudioFormat.ext.uppercase()}…"
                                )
                            )
                        }
                    }.getOrElse { err ->
                        runCatching { out.delete() }
                        throw IllegalStateException("Audio conversion failed: ${err.message ?: "FFmpeg error"}", err)
                    }
                } else {
                    rawAudio
                }
                onProgress(
                    TransferProgress(
                        fraction = 0.96f,
                        speedLabel = "Saving",
                        stage = DownloadStage.SAVING,
                        statusMessage = "Fetching cover art…"
                    )
                )
                val thumbFile = if (req.saveThumbnail && !streams.thumbnailUrl.isNullOrBlank()) {
                    downloadThumbnailTimed(req.workDir, req.taskId, streams.thumbnailUrl)
                } else null

                return Result.success(
                    HybridDownloadOutput(
                        file = finalAudio,
                        title = streams.title,
                        artist = streams.artist,
                        extension = targetAudioFormat.ext,
                        isVideo = false,
                        route = ExtractionRoute.YTDLP_UNIVERSAL,
                        codecBadge = targetAudioFormat.ext.uppercase(),
                        thumbnailFile = thumbFile,
                        durationMs = streams.durationSec * 1000L
                    )
                )
            }

            val videoUrl = streams.videoUrl ?: error("No direct video URL")
            val rawVideo = File(req.workDir, "yt_accel_video_${req.taskId}.${streams.videoExtension ?: "mp4"}")

            if (streams.audioUrl != null) {
                val rawAudio = File(req.workDir, "yt_accel_audio_${req.taskId}.${streams.audioExtension ?: "m4a"}")
                var videoFrac = 0f
                var audioFrac = 0f
                var latestSpeed: String? = null
                var latestEta: String? = null
                val progressLock = Any()

                fun emitCombined() {
                    synchronized(progressLock) {
                        val combined = (videoFrac * 0.78f + audioFrac * 0.22f).coerceIn(0f, 1f)
                        onProgress(
                            TransferProgress(
                                fraction = 0.05f + combined * 0.79f,
                                speedLabel = latestSpeed,
                                etaLabel = latestEta,
                                stage = DownloadStage.DOWNLOADING
                            )
                        )
                    }
                }

                coroutineScope {
                    val vJob = async(Dispatchers.IO) {
                        downloadFileAccelerated(req.taskId, videoUrl, streams.videoHeaders, rawVideo) { tp ->
                            synchronized(progressLock) {
                                videoFrac = tp.fraction
                                if (!tp.speedLabel.isNullOrBlank()) latestSpeed = tp.speedLabel
                                if (!tp.etaLabel.isNullOrBlank()) latestEta = tp.etaLabel
                            }
                            emitCombined()
                        }.getOrThrow()
                    }
                    val aJob = async(Dispatchers.IO) {
                        downloadFileAccelerated(req.taskId, streams.audioUrl, streams.audioHeaders, rawAudio) { tp ->
                            synchronized(progressLock) {
                                audioFrac = tp.fraction
                            }
                            emitCombined()
                        }.getOrThrow()
                    }
                    awaitAll(vJob, aJob)
                }

                val videoBadge = streams.videoCodecBadge ?: FfmpegKitEngine.probeMedia(rawVideo).videoCodecBadge
                val audioBadge = streams.audioCodecBadge ?: FfmpegKitEngine.probeMedia(rawAudio).audioCodecBadge
                val muxContainer = resolveOutputContainer(
                    requestedContainer = effectiveContainer,
                    preset = req.preset,
                    videoCodecBadge = videoBadge,
                    audioCodecBadge = audioBadge,
                    audioExtension = rawAudio.extension
                )
                onProgress(
                    TransferProgress(
                        fraction = 0.84f,
                        speedLabel = "Muxing ${muxContainer.ext.uppercase()}",
                        stage = DownloadStage.PROCESSING,
                        statusMessage = "Merging video and audio…"
                    )
                )
                val thumbFile = if (req.saveThumbnail && !streams.thumbnailUrl.isNullOrBlank()) {
                    downloadThumbnailTimed(req.workDir, req.taskId, streams.thumbnailUrl)
                } else null
                val muxedOut = File(req.workDir, "yt_accel_muxed_${req.taskId}.${muxContainer.ext}")
                val muxed = runFfmpegWithTimeout(req.taskId, MUX_TIMEOUT_SEC) {
                    FfmpegKitEngine.muxStreams(
                        taskId = req.taskId,
                        videoFile = rawVideo,
                        audioFile = rawAudio,
                        outputFile = muxedOut,
                        container = muxContainer,
                        thumbnailFile = thumbFile,
                        title = if (req.embedMetadata) streams.title else null,
                        artist = if (req.embedMetadata) streams.artist else null,
                        expectedDurationMs = streams.durationSec * 1000L,
                        timeoutSeconds = MUX_TIMEOUT_SEC
                    ) { frac ->
                        onProgress(
                            TransferProgress(
                                fraction = 0.84f + frac * 0.14f,
                                speedLabel = "Muxing ${muxContainer.ext.uppercase()}",
                                stage = DownloadStage.PROCESSING,
                                statusMessage = "Merging video and audio…"
                            )
                        )
                    }
                }.getOrThrow()

                Result.success(
                    HybridDownloadOutput(
                        file = muxed,
                        title = streams.title,
                        artist = streams.artist,
                        extension = muxContainer.ext,
                        isVideo = true,
                        route = ExtractionRoute.YTDLP_UNIVERSAL,
                        codecBadge = videoBadge ?: muxContainer.ext.uppercase(),
                        thumbnailFile = thumbFile,
                        durationMs = streams.durationSec * 1000L,
                        channelAvatarUrl = streams.channelAvatarUrl
                    )
                )
            } else {
                downloadFileAccelerated(req.taskId, videoUrl, streams.videoHeaders, rawVideo) { tp ->
                    onProgress(tp.copy(fraction = 0.05f + tp.fraction * 0.85f, stage = DownloadStage.DOWNLOADING))
                }.getOrThrow()
                var finalFile = rawVideo
                var outExt = rawVideo.extension.lowercase().ifBlank { effectiveContainer.ext }
                val probe = FfmpegKitEngine.probeMedia(rawVideo)
                val targetContainer = resolveOutputContainer(
                    requestedContainer = effectiveContainer,
                    preset = req.preset,
                    videoCodecBadge = streams.videoCodecBadge ?: probe.videoCodecBadge,
                    audioCodecBadge = streams.audioCodecBadge ?: probe.audioCodecBadge,
                    audioExtension = outExt
                )
                if (targetContainer == VideoContainerOption.MKV && outExt != "mkv") {
                    val mkvOut = File(req.workDir, "yt_accel_mkv_${req.taskId}.mkv")
                    onProgress(
                        TransferProgress(
                            fraction = 0.90f,
                            speedLabel = "Remuxing MKV",
                            stage = DownloadStage.PROCESSING,
                            statusMessage = "Remuxing to MKV…"
                        )
                    )
                    val mkvRes = runFfmpegWithTimeout(req.taskId, MUX_TIMEOUT_SEC) {
                        FfmpegKitEngine.remuxContainer(
                            taskId = req.taskId,
                            inputFile = rawVideo,
                            outputFile = mkvOut,
                            targetContainer = VideoContainerOption.MKV,
                            expectedDurationMs = streams.durationSec * 1000L,
                            timeoutSeconds = MUX_TIMEOUT_SEC
                        ) { frac ->
                            onProgress(
                                TransferProgress(
                                    fraction = 0.90f + frac * 0.08f,
                                    speedLabel = "Remuxing MKV",
                                    stage = DownloadStage.PROCESSING,
                                    statusMessage = "Remuxing to MKV…"
                                )
                            )
                        }
                    }
                    if (mkvRes.isSuccess) {
                        finalFile = mkvRes.getOrThrow()
                        outExt = "mkv"
                    }
                } else if (targetContainer == VideoContainerOption.MP4) {
                    val needsMp4Remux = outExt != "mp4" || (probe.audioCodecBadge != null && probe.audioCodecBadge != "AAC")
                    if (needsMp4Remux) {
                        val remuxedOut = File(req.workDir, "yt_accel_mp4_${req.taskId}.mp4")
                        onProgress(
                            TransferProgress(
                                fraction = 0.90f,
                                speedLabel = "Encoding AAC MP4",
                                stage = DownloadStage.PROCESSING,
                                statusMessage = "Finalizing MP4 container…"
                            )
                        )
                        val remuxRes = runFfmpegWithTimeout(req.taskId, MUX_TIMEOUT_SEC) {
                            FfmpegKitEngine.remuxContainer(
                                taskId = req.taskId,
                                inputFile = rawVideo,
                                outputFile = remuxedOut,
                                targetContainer = VideoContainerOption.MP4,
                                expectedDurationMs = streams.durationSec * 1000L,
                                timeoutSeconds = MUX_TIMEOUT_SEC
                            ) { frac ->
                                onProgress(
                                    TransferProgress(
                                        fraction = 0.90f + frac * 0.08f,
                                        speedLabel = "Encoding AAC MP4",
                                        stage = DownloadStage.PROCESSING,
                                        statusMessage = "Finalizing MP4 container…"
                                    )
                                )
                            }
                        }
                        if (remuxRes.isSuccess) {
                            finalFile = remuxRes.getOrThrow()
                            outExt = "mp4"
                        }
                    }
                }
                val thumbFile = if (req.saveThumbnail && !streams.thumbnailUrl.isNullOrBlank()) {
                    downloadThumbnailTimed(req.workDir, req.taskId, streams.thumbnailUrl)
                } else null
                Result.success(
                    HybridDownloadOutput(
                        file = finalFile,
                        title = streams.title,
                        artist = streams.artist,
                        extension = outExt,
                        isVideo = true,
                        route = ExtractionRoute.YTDLP_UNIVERSAL,
                        codecBadge = streams.videoCodecBadge ?: probe.videoCodecBadge ?: outExt.uppercase(),
                        thumbnailFile = thumbFile,
                        durationMs = maxOf(streams.durationSec * 1000L, probe.durationMs)
                    )
                )
            }
        } catch (ce: CancellationException) {
            FfmpegKitEngine.cancelTask(req.taskId)
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun executeNewPipeFastPath(
        req: HybridDownloadRequest,
        effectiveCodec: VideoCodecPreference,
        effectiveContainer: VideoContainerOption,
        onProgress: (TransferProgress) -> Unit
    ): Result<HybridDownloadOutput> {
        return try {
            val extracted = newPipeEngine.extractStream(
                url = req.url,
                audioOnly = !req.preset.isVideo,
                maxVideoHeightPx = req.maxVideoHeightPx,
                preferredCodec = effectiveCodec,
                preferredContainer = effectiveContainer,
                preferredAudioFormat = req.audioFormat,
                includeSubtitles = req.embedSubtitles
            ).getOrThrow()

            val targetAudioFormat = resolveTargetAudioFormat(req.preset, req.audioFormat)

            if (!req.preset.isVideo) {
                val audioUrl = extracted.audioUrl ?: error("No audio URL returned")
                val rawAudio = File(req.workDir, "np_audio_${req.taskId}.${extracted.audioExtension ?: "webm"}")
                downloadFileAccelerated(req.taskId, audioUrl, emptyMap(), rawAudio) { tp ->
                    onProgress(tp.copy(fraction = 0.06f + tp.fraction * 0.74f, stage = DownloadStage.DOWNLOADING))
                }.getOrThrow()

                val rawExt = rawAudio.extension.lowercase()
                val alreadyMatches = rawExt == targetAudioFormat.ext ||
                    (targetAudioFormat == AudioTargetFormat.M4A && rawExt == "mp4")
                val finalAudio = if (!alreadyMatches) {
                    onProgress(
                        TransferProgress(
                            fraction = 0.81f,
                            speedLabel = "Converting to ${targetAudioFormat.ext.uppercase()}",
                            stage = DownloadStage.PROCESSING,
                            statusMessage = "Converting to ${targetAudioFormat.ext.uppercase()}…"
                        )
                    )
                    val out = File(req.workDir, "np_final_${req.taskId}.${targetAudioFormat.ext}")
                    runFfmpegWithTimeout(req.taskId, AUDIO_CONVERT_TIMEOUT_SEC) {
                        FfmpegKitEngine.convertOrExtractAudio(
                            taskId = req.taskId,
                            inputFile = rawAudio,
                            outputFile = out,
                            targetFormat = targetAudioFormat,
                            mp3Bitrate = req.mp3Bitrate,
                            title = if (req.embedMetadata) extracted.title else null,
                            artist = if (req.embedMetadata) extracted.uploader else null,
                            expectedDurationMs = extracted.durationSec * 1000L,
                            timeoutSeconds = AUDIO_CONVERT_TIMEOUT_SEC
                        ) { frac ->
                            onProgress(
                                TransferProgress(
                                    fraction = 0.81f + frac * 0.16f,
                                    speedLabel = "Converting",
                                    stage = DownloadStage.PROCESSING,
                                    statusMessage = "Converting to ${targetAudioFormat.ext.uppercase()}…"
                                )
                            )
                        }
                    }.getOrElse { err ->
                        runCatching { out.delete() }
                        throw IllegalStateException("Audio conversion failed: ${err.message ?: "FFmpeg error"}", err)
                    }
                } else {
                    rawAudio
                }
                onProgress(
                    TransferProgress(
                        fraction = 0.96f,
                        speedLabel = "Saving",
                        stage = DownloadStage.SAVING,
                        statusMessage = "Fetching cover art…"
                    )
                )
                val thumbFile = if (req.saveThumbnail && !extracted.thumbnailUrl.isNullOrBlank()) {
                    downloadThumbnailTimed(req.workDir, req.taskId, extracted.thumbnailUrl)
                } else null

                return Result.success(
                    HybridDownloadOutput(
                        file = finalAudio,
                        title = extracted.title,
                        artist = extracted.uploader,
                        extension = targetAudioFormat.ext,
                        isVideo = false,
                        route = ExtractionRoute.NEWPIPE_FAST,
                        codecBadge = targetAudioFormat.ext.uppercase(),
                        thumbnailFile = thumbFile,
                        durationMs = extracted.durationSec * 1000L,
                        channelAvatarUrl = extracted.channelAvatarUrl
                    )
                )
            }

            // Video flow: download video, companion audio, and optional subtitle CONCURRENTLY
            val videoUrl = extracted.videoUrl ?: extracted.muxedFallbackUrl ?: error("No video URL returned")
            val rawVideo = File(req.workDir, "np_video_${req.taskId}.${extracted.videoExtension ?: "mp4"}")

            if (extracted.audioUrl != null) {
                val rawAudio = File(req.workDir, "np_audio_${req.taskId}.${extracted.audioExtension ?: "webm"}")
                var videoFrac = 0f
                var audioFrac = 0f
                var latestSpeed: String? = null
                var latestEta: String? = null
                val progressLock = Any()

                fun emitCombined() {
                    synchronized(progressLock) {
                        val combined = (videoFrac * 0.78f + audioFrac * 0.22f).coerceIn(0f, 1f)
                        onProgress(
                            TransferProgress(
                                fraction = 0.05f + combined * 0.79f,
                                speedLabel = latestSpeed,
                                etaLabel = latestEta,
                                stage = DownloadStage.DOWNLOADING
                            )
                        )
                    }
                }

                val subFile = coroutineScope {
                    val videoJob = async(Dispatchers.IO) {
                        downloadFileAccelerated(req.taskId, videoUrl, emptyMap(), rawVideo) { tp ->
                            synchronized(progressLock) {
                                videoFrac = tp.fraction
                                if (!tp.speedLabel.isNullOrBlank()) latestSpeed = tp.speedLabel
                                if (!tp.etaLabel.isNullOrBlank()) latestEta = tp.etaLabel
                            }
                            emitCombined()
                        }.getOrThrow()
                    }
                    val audioJob = async(Dispatchers.IO) {
                        downloadFileAccelerated(req.taskId, extracted.audioUrl, emptyMap(), rawAudio) { tp ->
                            synchronized(progressLock) {
                                audioFrac = tp.fraction
                            }
                            emitCombined()
                        }.getOrThrow()
                    }
                    val subJob = async(Dispatchers.IO) {
                        extracted.subtitleUrl?.let { subUrl ->
                            val sf = File(req.workDir, "np_sub_${req.taskId}.vtt")
                            if (downloadFileSingleStream(req.taskId, subUrl, emptyMap(), sf) {}.isSuccess) sf else null
                        }
                    }
                    videoJob.await()
                    audioJob.await()
                    subJob.await()
                }

                val muxContainer = resolveOutputContainer(
                    requestedContainer = effectiveContainer,
                    preset = req.preset,
                    videoCodecBadge = extracted.videoCodecBadge,
                    audioCodecBadge = extracted.audioCodecBadge,
                    audioExtension = rawAudio.extension
                )
                onProgress(
                    TransferProgress(
                        fraction = 0.84f,
                        speedLabel = "Muxing ${muxContainer.ext.uppercase()}",
                        stage = DownloadStage.PROCESSING,
                        statusMessage = "Merging video and audio…"
                    )
                )
                val thumbFile = if (req.saveThumbnail && !extracted.thumbnailUrl.isNullOrBlank()) {
                    downloadThumbnailTimed(req.workDir, req.taskId, extracted.thumbnailUrl)
                } else null
                val muxedOut = File(req.workDir, "np_muxed_${req.taskId}.${muxContainer.ext}")
                val muxed = runFfmpegWithTimeout(req.taskId, MUX_TIMEOUT_SEC) {
                    FfmpegKitEngine.muxStreams(
                        taskId = req.taskId,
                        videoFile = rawVideo,
                        audioFile = rawAudio,
                        outputFile = muxedOut,
                        container = muxContainer,
                        subtitleFile = subFile,
                        thumbnailFile = thumbFile,
                        title = if (req.embedMetadata) extracted.title else null,
                        artist = if (req.embedMetadata) extracted.uploader else null,
                        expectedDurationMs = extracted.durationSec * 1000L,
                        timeoutSeconds = MUX_TIMEOUT_SEC
                    ) { frac ->
                        onProgress(
                            TransferProgress(
                                fraction = 0.84f + frac * 0.14f,
                                speedLabel = "Muxing ${muxContainer.ext.uppercase()}",
                                stage = DownloadStage.PROCESSING,
                                statusMessage = "Merging video and audio…"
                            )
                        )
                    }
                }.getOrThrow()

                val badge = extracted.videoCodecBadge ?: muxContainer.ext.uppercase()
                Result.success(
                    HybridDownloadOutput(
                        file = muxed,
                        title = extracted.title,
                        artist = extracted.uploader,
                        extension = muxContainer.ext,
                        isVideo = true,
                        route = ExtractionRoute.NEWPIPE_FAST,
                        codecBadge = badge,
                        thumbnailFile = thumbFile,
                        durationMs = extracted.durationSec * 1000L,
                        channelAvatarUrl = extracted.channelAvatarUrl
                    )
                )
            } else {
                downloadFileAccelerated(req.taskId, videoUrl, emptyMap(), rawVideo) { tp ->
                    onProgress(tp.copy(fraction = 0.05f + tp.fraction * 0.90f, stage = DownloadStage.DOWNLOADING))
                }.getOrThrow()
                val outExt = rawVideo.extension.lowercase().ifBlank { effectiveContainer.ext }
                onProgress(
                    TransferProgress(
                        fraction = 0.96f,
                        speedLabel = "Saving",
                        stage = DownloadStage.SAVING,
                        statusMessage = "Fetching cover art…"
                    )
                )
                val thumbFile = if (req.saveThumbnail && !extracted.thumbnailUrl.isNullOrBlank()) {
                    downloadThumbnailTimed(req.workDir, req.taskId, extracted.thumbnailUrl)
                } else null
                Result.success(
                    HybridDownloadOutput(
                        file = rawVideo,
                        title = extracted.title,
                        artist = extracted.uploader,
                        extension = outExt,
                        isVideo = true,
                        route = ExtractionRoute.NEWPIPE_FAST,
                        codecBadge = extracted.videoCodecBadge ?: outExt.uppercase(),
                        thumbnailFile = thumbFile,
                        durationMs = extracted.durationSec * 1000L,
                        channelAvatarUrl = extracted.channelAvatarUrl
                    )
                )
            }
        } catch (ce: CancellationException) {
            FfmpegKitEngine.cancelTask(req.taskId)
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun downloadDirectStream(
        req: HybridDownloadRequest,
        effectiveContainer: VideoContainerOption,
        onProgress: (TransferProgress) -> Unit
    ): Result<HybridDownloadOutput> {
        return runCatching {
            val clean = req.url.substringBefore('?').substringBefore('#')
            val ext = clean.substringAfterLast('.', "mp4").lowercase()
            val baseName = clean.substringAfterLast('/').substringBeforeLast('.').ifBlank { "OneCraft_Stream" }

            if (ext == "m3u8") {
                val outFile = File(req.workDir, "hls_${req.taskId}.${effectiveContainer.ext}")
                val remuxed = FfmpegKitEngine.remuxHlsToFile(
                    taskId = req.taskId,
                    hlsUrl = req.url,
                    outputFile = outFile,
                    container = effectiveContainer
                ) { frac ->
                    onProgress(TransferProgress(0.1f + frac * 0.85f, "HLS Stream", null))
                }.getOrThrow()
                return@runCatching HybridDownloadOutput(
                    file = remuxed,
                    title = baseName,
                    artist = "HLS Direct",
                    extension = effectiveContainer.ext,
                    isVideo = true,
                    route = ExtractionRoute.DIRECT_STREAM,
                    codecBadge = effectiveContainer.ext.uppercase()
                )
            }

            val dest = File(req.workDir, "direct_${req.taskId}.$ext")
            downloadFileAccelerated(req.taskId, req.url, emptyMap(), dest, onProgress).getOrThrow()
            val isVideo = ext in setOf("mp4", "mkv", "webm", "mov")
            HybridDownloadOutput(
                file = dest,
                title = baseName,
                artist = "Direct Stream",
                extension = ext,
                isVideo = isVideo,
                route = ExtractionRoute.DIRECT_STREAM,
                codecBadge = ext.uppercase()
            )
        }
    }

    private suspend fun executeLegacyFallback(
        req: HybridDownloadRequest,
        effectiveContainer: VideoContainerOption,
        onProgress: (TransferProgress) -> Unit
    ): Result<HybridDownloadOutput> {
        return runCatching {
            val resolved = legacyResolver.resolve(
                rawUrl = req.url,
                preferAudio = !req.preset.isVideo,
                maxVideoHeightPx = req.maxVideoHeightPx
            ).getOrThrow()

            val primaryFile = File(req.workDir, "fb_primary_${req.taskId}.${resolved.extension.ifBlank { "mp4" }}")

            if (resolved.companionAudioUrl != null && req.preset.isVideo) {
                val audioFile = File(req.workDir, "fb_audio_${req.taskId}.m4a")
                coroutineScope {
                    val vJob = async(Dispatchers.IO) {
                        downloadFileAccelerated(req.taskId, resolved.primaryUrl, resolved.headers, primaryFile) { tp ->
                            onProgress(tp.copy(fraction = 0.08f + tp.fraction * 0.72f))
                        }.getOrThrow()
                    }
                    val aJob = async(Dispatchers.IO) {
                        downloadFileAccelerated(
                            req.taskId,
                            resolved.companionAudioUrl,
                            resolved.companionAudioHeaders.ifEmpty { resolved.headers },
                            audioFile
                        ) {}.getOrThrow()
                    }
                    awaitAll(vJob, aJob)
                }
                val muxed = File(req.workDir, "fb_muxed_${req.taskId}.${effectiveContainer.ext}")
                val out = FfmpegKitEngine.muxStreams(
                    taskId = req.taskId,
                    videoFile = primaryFile,
                    audioFile = audioFile,
                    outputFile = muxed,
                    container = effectiveContainer,
                    title = resolved.title,
                    artist = resolved.artist
                ) { frac ->
                    onProgress(TransferProgress(0.84f + frac * 0.14f, "Muxing", null))
                }.getOrThrow()
                return@runCatching HybridDownloadOutput(
                    file = out,
                    title = resolved.title,
                    artist = resolved.artist,
                    extension = effectiveContainer.ext,
                    isVideo = true,
                    route = ExtractionRoute.DIRECT_STREAM,
                    codecBadge = effectiveContainer.ext.uppercase()
                )
            }

            downloadFileAccelerated(req.taskId, resolved.primaryUrl, resolved.headers, primaryFile) { tp ->
                onProgress(tp.copy(fraction = 0.08f + tp.fraction * 0.87f))
            }.getOrThrow()

            HybridDownloadOutput(
                file = primaryFile,
                title = resolved.title,
                artist = resolved.artist,
                extension = resolved.extension.ifBlank { if (req.preset.isVideo) "mp4" else "m4a" },
                isVideo = req.preset.isVideo,
                route = ExtractionRoute.DIRECT_STREAM,
                codecBadge = resolved.extension.uppercase().ifBlank { "MEDIA" }
            )
        }
    }

    private fun resolveTargetAudioFormat(
        preset: DownloadFormatPreset,
        audioPref: AudioFormatPref
    ): AudioTargetFormat = when (preset) {
        DownloadFormatPreset.AUDIO_OPUS_HIGH -> AudioTargetFormat.OPUS
        DownloadFormatPreset.AUDIO_MP3_STANDARD -> AudioTargetFormat.MP3
        DownloadFormatPreset.AUDIO_FLAC_LOSSLESS -> AudioTargetFormat.FLAC
        else -> when (audioPref) {
            AudioFormatPref.OPUS,
            AudioFormatPref.NOT_SPECIFIED -> AudioTargetFormat.OPUS
            AudioFormatPref.MP3 -> AudioTargetFormat.MP3
            AudioFormatPref.FLAC -> AudioTargetFormat.FLAC
            AudioFormatPref.M4A -> AudioTargetFormat.M4A
        }
    }

    private suspend fun <T> runFfmpegWithTimeout(
        taskId: String,
        timeoutSeconds: Long,
        block: suspend () -> Result<T>
    ): Result<T> {
        val wallTimeoutMs = (timeoutSeconds + 10L) * 1000L
        return try {
            withTimeout(wallTimeoutMs) {
                block()
            }
        } catch (_: TimeoutCancellationException) {
            FfmpegKitEngine.cancelTask(taskId)
            Result.failure(IllegalStateException("Media processing timed out after ${timeoutSeconds}s"))
        } catch (ce: CancellationException) {
            FfmpegKitEngine.cancelTask(taskId)
            throw ce
        }
    }

    private suspend fun downloadThumbnailTimed(workDir: File, taskId: String, thumbUrl: String): File? {
        return try {
            withTimeoutOrNull(THUMBNAIL_TIMEOUT_MS) {
                downloadThumbnailToWorkDir(workDir, taskId, thumbUrl)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private fun downloadThumbnailToWorkDir(workDir: File, taskId: String, thumbUrl: String): File? {
        return runCatching {
            val dest = File(workDir, "thumb_${taskId}.jpg")
            val req = Request.Builder().url(thumbUrl).build()
            streamClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                if (bytes.size < 256) return null
                dest.writeBytes(bytes)
                dest
            }
        }.getOrNull()
    }

    /**
     * High-speed multi-connection Range chunk downloader.
     * Probes total length + byte-range support; downloads 8 parallel 4 MB slices into
     * a pre-allocated RandomAccessFile via thread-safe positional FileChannel.write().
     * Automatically falls back to fast 256 KB single-stream download when Range is unsupported.
     */
    private suspend fun downloadFileAccelerated(
        taskId: String,
        url: String,
        headers: Map<String, String>,
        destFile: File,
        onProgress: (TransferProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val probe = probeRangeSupport(url, headers)
        if (probe != null && probe.supportsRanges && probe.totalBytes >= MIN_PARALLEL_BYTES) {
            val multiRes = downloadParallelRanges(taskId, url, headers, destFile, probe.totalBytes, onProgress)
            if (multiRes.isSuccess) return@withContext multiRes
            if (isHalted(taskId)) return@withContext multiRes
            runCatching { destFile.delete() }
        }
        downloadFileSingleStream(taskId, url, headers, destFile, onProgress)
    }

    private data class RangeProbe(val totalBytes: Long, val supportsRanges: Boolean)

    private fun probeRangeSupport(url: String, headers: Map<String, String>): RangeProbe? {
        return runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-0")
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            streamClient.newCall(reqBuilder.build()).execute().use { resp ->
                val cType = resp.header("Content-Type").orEmpty().lowercase()
                if (cType.contains("text/html") || cType.contains("application/xhtml")) {
                    return null
                }
                if (resp.code == 206) {
                    // Content-Range: bytes 0-0/12345678
                    val cr = resp.header("Content-Range").orEmpty()
                    val total = cr.substringAfter('/', "").trim().toLongOrNull() ?: -1L
                    if (total > 0L) return RangeProbe(total, supportsRanges = true)
                }
                val acceptRanges = resp.header("Accept-Ranges").orEmpty().contains("bytes", ignoreCase = true)
                val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                if (len > 0L && acceptRanges) RangeProbe(len, supportsRanges = true) else null
            }
        }.getOrNull()
    }

    private suspend fun downloadParallelRanges(
        taskId: String,
        url: String,
        headers: Map<String, String>,
        destFile: File,
        totalBytes: Long,
        onProgress: (TransferProgress) -> Unit
    ): Result<File> = runCatching {
        val chunks = planParallelChunks(totalBytes)
        val checkpointFile = File(destFile.parentFile, "${destFile.name}.chunks")
        val completedStarts = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
        if (destFile.exists() && destFile.length() == totalBytes && checkpointFile.exists()) {
            runCatching {
                checkpointFile.readLines().forEach { line ->
                    line.trim().toLongOrNull()?.let { completedStarts.add(it) }
                }
            }
        } else {
            runCatching { checkpointFile.delete() }
        }
        val remainingChunks = chunks.filter { it.first !in completedStarts }
        val preDownloaded = chunks.filter { it.first in completedStarts }.sumOf { it.last - it.first + 1L }

        val queue = ConcurrentLinkedQueue(remainingChunks)
        val downloadedBytes = AtomicLong(preDownloaded)
        val startTimeMs = System.currentTimeMillis()
        val lastReportMs = AtomicLong(startTimeMs)
        val failedFlag = AtomicBoolean(false)

        if (preDownloaded > 0L) {
            onProgress(
                TransferProgress(
                    fraction = (preDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f),
                    speedLabel = "Resuming",
                    etaLabel = null,
                    downloadedBytes = preDownloaded,
                    totalBytes = totalBytes
                )
            )
        }

        RandomAccessFile(destFile, "rw").use { raf ->
            raf.setLength(totalBytes)
            val channel = raf.channel

            coroutineScope {
                val workerCount = minOf(PARALLEL_CONNECTIONS, remainingChunks.size.coerceAtLeast(1))
                val jobs = (0 until workerCount).map {
                    async(Dispatchers.IO) {
                        val buf = ByteArray(STREAM_BUFFER_BYTES)
                        while (!failedFlag.get() && !isHalted(taskId)) {
                            val range = queue.poll() ?: break
                            var attempt = 0
                            var chunkOk = false
                            while (attempt < 3 && !chunkOk && !failedFlag.get() && !isHalted(taskId)) {
                                attempt++
                                try {
                                    val reqBuilder = Request.Builder()
                                        .url(url)
                                        .header("Range", "bytes=${range.first}-${range.last}")
                                    headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                                    streamClient.newCall(reqBuilder.build()).execute().use { resp ->
                                        if (resp.code != 206) {
                                            failedFlag.set(true)
                                            error("Expected HTTP 206 for range ${range.first}-${range.last}, got HTTP ${resp.code}")
                                        }
                                        val body = resp.body ?: error("Empty range body")
                                        var pos = range.first
                                        body.byteStream().use { input ->
                                            while (true) {
                                                if (isHalted(taskId) || failedFlag.get()) {
                                                    error(if (pausedTasks.contains(taskId)) "Paused" else "Cancelled")
                                                }
                                                val read = input.read(buf)
                                                if (read <= 0) break
                                                val bb = ByteBuffer.wrap(buf, 0, read)
                                                while (bb.hasRemaining()) {
                                                    pos += channel.write(bb, pos)
                                                }
                                                val done = downloadedBytes.addAndGet(read.toLong())
                                                val now = System.currentTimeMillis()
                                                val prev = lastReportMs.get()
                                                if (now - prev >= 180L && lastReportMs.compareAndSet(prev, now)) {
                                                    val elapsedSec = ((now - startTimeMs) / 1000.0).coerceAtLeast(0.1)
                                                    val bps = (done - preDownloaded).coerceAtLeast(0L) / elapsedSec
                                                    val speedStr = formatSpeed(bps)
                                                    val etaStr = if (totalBytes > done && bps > 100.0) {
                                                        YtDlpEngine.formatEtaSeconds(((totalBytes - done) / bps).toLong())
                                                    } else null
                                                    val frac = (done.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                                                    onProgress(TransferProgress(frac, speedStr, etaStr, done, totalBytes))
                                                }
                                            }
                                        }
                                    }
                                    completedStarts.add(range.first)
                                    synchronized(checkpointFile) {
                                        runCatching { checkpointFile.appendText("${range.first}\n") }
                                    }
                                    chunkOk = true
                                } catch (e: Throwable) {
                                    if (attempt >= 3 || isHalted(taskId)) {
                                        failedFlag.set(true)
                                        throw e
                                    }
                                }
                            }
                        }
                    }
                }
                jobs.awaitAll()
            }
        }

        if (pausedTasks.contains(taskId)) {
            error("Paused")
        }
        if (cancelledTasks.contains(taskId)) {
            runCatching { destFile.delete(); checkpointFile.delete() }
            error("Cancelled")
        }
        if (!destFile.exists() || destFile.length() < totalBytes * 0.98) {
            error("Incomplete parallel download")
        }
        runCatching { checkpointFile.delete() }
        onProgress(TransferProgress(1f, downloadedBytes = totalBytes, totalBytes = totalBytes))
        destFile
    }

    private fun downloadFileSingleStream(
        taskId: String,
        url: String,
        headers: Map<String, String>,
        destFile: File,
        onProgress: (TransferProgress) -> Unit
    ): Result<File> {
        return runCatching {
            val existingBytes = if (destFile.exists() && destFile.length() > 0L) destFile.length() else 0L
            val reqBuilder = Request.Builder().url(url)
            headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }
            streamClient.newCall(reqBuilder.build()).execute().use { resp ->
                val isResumed206 = resp.code == 206 && existingBytes > 0L
                if (!resp.isSuccessful && resp.code != 206) {
                    if (resp.code == 416 && existingBytes > 0L) {
                        onProgress(TransferProgress(1f, downloadedBytes = existingBytes, totalBytes = existingBytes))
                        return@runCatching destFile
                    }
                    error("Stream server returned HTTP ${resp.code}")
                }
                val cType = resp.header("Content-Type").orEmpty().lowercase()
                if (cType.contains("text/html") || cType.contains("application/xhtml")) {
                    error("Stream URL returned HTML instead of media")
                }
                val body = resp.body ?: error("Empty stream response")
                val baseOffset = if (isResumed206) existingBytes else 0L
                val remainingLen = body.contentLength()
                val total = if (remainingLen > 0L) baseOffset + remainingLen else -1L
                val buf = ByteArray(STREAM_BUFFER_BYTES)
                var downloaded = baseOffset
                val startTimeMs = System.currentTimeMillis()
                var lastReportMs = startTimeMs

                body.byteStream().use { input ->
                    FileOutputStream(destFile, isResumed206).use { output ->
                        while (true) {
                            if (isHalted(taskId)) {
                                error(if (pausedTasks.contains(taskId)) "Paused" else "Cancelled")
                            }
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportMs >= 220L) {
                                lastReportMs = now
                                val elapsedSec = ((now - startTimeMs) / 1000.0).coerceAtLeast(0.1)
                                val bytesPerSec = (downloaded - baseOffset).coerceAtLeast(0L) / elapsedSec
                                val speedStr = formatSpeed(bytesPerSec)
                                val etaStr = if (total > downloaded && bytesPerSec > 100.0) {
                                    YtDlpEngine.formatEtaSeconds(((total - downloaded) / bytesPerSec).toLong())
                                } else null
                                val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 0.99f) else 0.45f
                                onProgress(TransferProgress(frac, speedStr, etaStr, downloaded, total.coerceAtLeast(0L)))
                            }
                        }
                    }
                }
            }
            if (!destFile.exists() || destFile.length() <= 0L) {
                error("Downloaded stream file was empty")
            }
            val finalSize = destFile.length()
            onProgress(TransferProgress(1f, downloadedBytes = finalSize, totalBytes = finalSize))
            destFile
        }
    }

    private fun formatSpeed(bytesPerSec: Double): String = when {
        bytesPerSec >= 1_048_576.0 -> String.format("%.1f MB/s", bytesPerSec / 1_048_576.0)
        bytesPerSec >= 1_024.0 -> String.format("%.0f KB/s", bytesPerSec / 1_024.0)
        else -> "${bytesPerSec.toInt()} B/s"
    }
}
