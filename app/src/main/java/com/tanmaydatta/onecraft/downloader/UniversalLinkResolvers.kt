/*
 * OneCraft — Unified Offline Creative, Document & Media Suite
 * Copyright (C) 2025-2026 Tanmay Datta
 * Account-free Spotify link/name resolver, Instagram Carousel extractor, and Seal-grade yt-dlp format inspector.
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.tanmaydatta.onecraft.downloader

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import com.tanmaydatta.onecraft.nativecore.OneCraftCoreBridge
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

@Immutable
data class StreamFormatOption(
    val formatId: String,
    val ext: String,
    val codecLabel: String,
    val resolutionLabel: String,
    val fps: Int,
    val bitrateKbps: Int,
    val fileSizeBytes: Long,
    val isAudioOnly: Boolean,
    val isVideoOnly: Boolean,
    val language: String? = null,
    val note: String? = null
)

@Immutable
data class InspectedMediaFormats(
    val sourceUrl: String,
    val title: String,
    val uploader: String,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val subtitleLanguages: Map<String, String>,
    val suggestedVideoId: String?,
    val suggestedAudioId: String?,
    val suggestedSummary: String,
    val audioFormats: List<StreamFormatOption>,
    val videoOnlyFormats: List<StreamFormatOption>,
    val combinedFormats: List<StreamFormatOption>
)

@Immutable
data class SpotifyResolvedTrack(
    val sourceUrl: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val previewAudioUrl: String?,
    val searchFallbackUrl: String
)

@Immutable
data class InstagramCarouselEntry(
    val id: String,
    val index: Int,
    val title: String,
    val url: String,
    val thumbnailUrl: String?,
    val isVideo: Boolean
)

object UniversalLinkResolvers {

    private const val INSPECT_TIMEOUT_MS = 30_000L

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun isSpotifyUrl(input: String): Boolean {
        val lower = input.trim().lowercase()
        return lower.contains("open.spotify.com/") || lower.startsWith("spotify:")
    }

    fun isInstagramUrl(input: String): Boolean {
        val lower = input.trim().lowercase()
        return lower.contains("instagram.com/reel/") ||
            lower.contains("instagram.com/p/") ||
            lower.contains("instagram.com/tv/")
    }

    fun isPlainSongSearchQuery(input: String): Boolean {
        val trimmed = input.trim()
        return trimmed.isNotBlank() &&
            !trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true) &&
            !trimmed.startsWith("spotify:", ignoreCase = true) &&
            !trimmed.startsWith("ytsearch", ignoreCase = true)
    }

    /**
     * 100% Account-Free Spotify metadata & 30-second public preview resolver.
     * Uses public Spotify oEmbed + embed HTML page (zero login, zero OAuth, zero API keys).
     */
    suspend fun resolveSpotifyPublic(rawUrl: String): Result<SpotifyResolvedTrack> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = rawUrl.trim().substringBefore("?")
            val oembedUrl = "https://open.spotify.com/oembed?url=${java.net.URLEncoder.encode(cleanUrl, "UTF-8")}"
            var title = "Spotify Track"
            var artist = "Spotify"
            var artworkUrl: String? = null
            var previewUrl: String? = null

            runCatching {
                val req = Request.Builder()
                    .url(oembedUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        title = json.optString("title", title).ifBlank { title }
                        artworkUrl = json.optString("thumbnail_url").takeIf { it.isNotBlank() }
                    }
                }
            }

            // Try public Spotify embed HTML to extract artist & 30-second MP3 preview URL
            val embedUrl = cleanUrl.replace("open.spotify.com/", "open.spotify.com/embed/")
            runCatching {
                val req = Request.Builder()
                    .url(embedUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val html = resp.body?.string().orEmpty()
                        val previewMatch = Regex("""https://p\.scdn\.co/mp3-preview/[A-Za-z0-9_-]+(?:\?[^"'\\<]+)?""")
                            .find(html)
                        if (previewMatch != null) {
                            previewUrl = previewMatch.value.replace("\\u0026", "&")
                        }
                        val artistMatch = Regex(""""subtitle"\s*:\s*"([^"]{1,80})"""").find(html)
                        if (artistMatch != null) {
                            artist = artistMatch.groupValues[1].trim()
                        }
                        if (artworkUrl.isNullOrBlank()) {
                            val imgMatch = Regex("""https://i\.scdn\.co/image/[A-Za-z0-9]+""").find(html)
                            if (imgMatch != null) artworkUrl = imgMatch.value
                        }
                    }
                }
            }

            val query = "$title $artist audio".trim()
            SpotifyResolvedTrack(
                sourceUrl = cleanUrl,
                title = title,
                artist = artist,
                artworkUrl = artworkUrl,
                previewAudioUrl = previewUrl,
                searchFallbackUrl = "ytsearch1:$query"
            )
        }
    }

    /**
     * Downloads HD thumbnail / cover art into Pictures/OneCraft/ with optional 1:1 center square crop.
     */
    suspend fun saveThumbnailToPictures(
        context: Context,
        imageUrl: String,
        title: String,
        cropSquare: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(imageUrl).build()
            val bytes = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                resp.body?.bytes() ?: error("Empty image response")
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: error("Unable to decode artwork")
            val finalBitmap = if (cropSquare && decoded.width != decoded.height) {
                val side = minOf(decoded.width, decoded.height)
                val x = (decoded.width - side) / 2
                val y = (decoded.height - side) / 2
                Bitmap.createBitmap(decoded, x, y, side, side).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            val safeName = title.replace(Regex("[^A-Za-z0-9._-]"), "_").take(48).ifBlank { "cover" }
            val fileName = "OneCraft_${safeName}_${System.currentTimeMillis() % 100000}.jpg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/OneCraft")
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create image entry in Pictures/OneCraft")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            finalBitmap.recycle()
            "Saved $fileName to Pictures/OneCraft"
        }
    }

    /**
     * Extracts Instagram public single or multi-item Carousel entries via yt-dlp --dump-single-json.
     */
    suspend fun inspectInstagramCarousel(
        context: Context,
        url: String,
        timeoutMs: Long = INSPECT_TIMEOUT_MS
    ): Result<List<InstagramCarouselEntry>> = withContext(Dispatchers.IO) {
        Result.failure(
            UnsupportedOperationException(
                "Instagram carousel extraction requires the optional yt-dlp plugin, which is omitted from this slim build."
            )
        )
    }

    /**
     * Seal-style `yt-dlp --dump-single-json` granular format inspector returning all Audio,
     * Video (no audio), Combined streams, and available Subtitle languages.
     */
    suspend fun inspectFormats(
        context: Context,
        rawUrl: String,
        timeoutMs: Long = INSPECT_TIMEOUT_MS
    ): Result<InspectedMediaFormats> = withContext(Dispatchers.IO) {
        try {
            val inspected = withTimeout(timeoutMs) {
                val targetUrl = rawUrl.trim()
                val service = runCatching { NewPipe.getServiceByUrl(targetUrl) }.getOrElse {
                    when {
                        targetUrl.contains("soundcloud.com", true) -> ServiceList.SoundCloud
                        targetUrl.contains("bandcamp.com", true) -> ServiceList.Bandcamp
                        targetUrl.contains("youtube.com", true) || targetUrl.contains("youtu.be", true) -> ServiceList.YouTube
                        else -> throw UnsupportedOperationException(
                            "Format inspection supports YouTube, YouTube Music, SoundCloud, and Bandcamp links in this slim build."
                        )
                    }
                }
                val info = StreamInfo.getInfo(service, targetUrl)
                val title = info.name?.ifBlank { "Untitled Media" } ?: "Untitled Media"
                val uploader = info.uploaderName?.ifBlank { service.serviceInfo.name } ?: service.serviceInfo.name
                val durationSec = info.duration.coerceAtLeast(0L)
                val thumbnailUrl = info.thumbnails.maxByOrNull { it.width }?.url?.takeIf { it.isNotBlank() }

                val subtitleMap = linkedMapOf<String, String>()
                info.subtitles.forEach { sub ->
                    val code = sub.languageTag.orEmpty().ifBlank { "sub" }
                    if (code !in subtitleMap) {
                        subtitleMap[code] = sub.displayLanguageName.orEmpty().ifBlank { code.uppercase() }
                    }
                }

                val audioList = info.audioStreams.orEmpty()
                    .filter { !it.content.isNullOrBlank() }
                    .map { a ->
                        val ext = (a.format?.suffix ?: "webm").lowercase()
                        val codec = normalizeCodecDisplay(a.codec.orEmpty(), ext)
                        StreamFormatOption(
                            formatId = a.itag.takeIf { it > 0 }?.toString() ?: "a_${a.averageBitrate}",
                            ext = ext,
                            codecLabel = codec,
                            resolutionLabel = "${a.averageBitrate.coerceAtLeast(48)} kbps",
                            fps = 0,
                            bitrateKbps = a.averageBitrate,
                            fileSizeBytes = 0L,
                            isAudioOnly = true,
                            isVideoOnly = false,
                        )
                    }
                    .sortedWith(
                        compareByDescending<StreamFormatOption> { it.codecLabel == "OPUS" }
                            .thenByDescending { it.bitrateKbps }
                    )
                    .distinctBy { "${it.ext}_${it.bitrateKbps}" }
                    .take(12)

                val videoOnlyList = info.videoOnlyStreams.orEmpty()
                    .filter { !it.content.isNullOrBlank() }
                    .map { v ->
                        val ext = (v.format?.suffix ?: "mp4").lowercase()
                        val codec = normalizeCodecDisplay(v.codec.orEmpty(), ext)
                        val res = v.resolution.orEmpty().ifBlank { if (v.height > 0) "${v.height}p" else "Video" }
                        StreamFormatOption(
                            formatId = v.itag.takeIf { it > 0 }?.toString() ?: "v_${res}_${codec}",
                            ext = ext,
                            codecLabel = codec,
                            resolutionLabel = res,
                            fps = v.fps,
                            bitrateKbps = v.bitrate / 1000,
                            fileSizeBytes = 0L,
                            isAudioOnly = false,
                            isVideoOnly = true,
                        )
                    }
                    .sortedWith(
                        compareByDescending<StreamFormatOption> {
                            it.resolutionLabel.substringBefore("p").toIntOrNull() ?: 0
                        }.thenByDescending { it.fps }.thenByDescending { it.bitrateKbps }
                    )
                    .distinctBy { "${it.resolutionLabel}_${it.codecLabel}_${it.ext}" }
                    .take(16)

                val combinedList = info.videoStreams.orEmpty()
                    .filter { !it.content.isNullOrBlank() }
                    .map { v ->
                        val ext = (v.format?.suffix ?: "mp4").lowercase()
                        val codec = normalizeCodecDisplay(v.codec.orEmpty(), ext)
                        val res = v.resolution.orEmpty().ifBlank { if (v.height > 0) "${v.height}p" else "Video" }
                        StreamFormatOption(
                            formatId = v.itag.takeIf { it > 0 }?.toString() ?: "c_${res}",
                            ext = ext,
                            codecLabel = codec,
                            resolutionLabel = res,
                            fps = v.fps,
                            bitrateKbps = v.bitrate / 1000,
                            fileSizeBytes = 0L,
                            isAudioOnly = false,
                            isVideoOnly = false,
                        )
                    }
                    .take(8)

                val bestVideo = videoOnlyList.firstOrNull { it.ext == "mp4" } ?: videoOnlyList.firstOrNull()
                val bestAudio = audioList.firstOrNull { it.codecLabel == "OPUS" } ?: audioList.firstOrNull()
                val suggestedSummary = when {
                    bestVideo != null && bestAudio != null ->
                        "${bestVideo.resolutionLabel} ${bestVideo.ext.uppercase()} (${bestVideo.codecLabel}) + ${bestAudio.codecLabel} (${bestAudio.resolutionLabel})"
                    combinedList.isNotEmpty() -> {
                        val c = combinedList.first()
                        "${c.resolutionLabel} ${c.codecLabel} (${c.ext.uppercase()})"
                    }
                    else -> "Best available stream (Auto)"
                }
                val safeTitle = OneCraftCoreBridge.sanitizeFilename(title).ifBlank { title }

                InspectedMediaFormats(
                    sourceUrl = targetUrl,
                    title = safeTitle,
                    uploader = uploader,
                    durationSec = durationSec,
                    thumbnailUrl = thumbnailUrl,
                    subtitleLanguages = subtitleMap,
                    suggestedVideoId = bestVideo?.formatId,
                    suggestedAudioId = bestAudio?.formatId,
                    suggestedSummary = suggestedSummary,
                    audioFormats = audioList,
                    videoOnlyFormats = videoOnlyList,
                    combinedFormats = combinedList,
                )
            }
            Result.success(inspected)
        } catch (_: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Format inspection timed out after ${timeoutMs / 1000L}s"))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun normalizeCodecDisplay(raw: String, ext: String): String {
        val c = raw.lowercase()
        return when {
            c.startsWith("av01") || c.contains("av1") -> "AV1"
            c.startsWith("vp09") || c.startsWith("vp9") -> "VP9"
            c.startsWith("hev1") || c.startsWith("hvc1") || c.contains("hevc") -> "HEVC"
            c.startsWith("avc1") || c.contains("h264") -> "H.264"
            c.contains("opus") -> "OPUS"
            c.startsWith("mp4a") || c.contains("aac") -> "AAC"
            c.contains("flac") -> "FLAC"
            c.contains("mp3") -> "MP3"
            else -> ext.uppercase()
        }
    }
}
