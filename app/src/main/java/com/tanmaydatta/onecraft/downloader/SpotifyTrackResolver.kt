/*
 * OneCraft — Account-Free Spotify Link & Search Resolver
 * Resolves Spotify track/album/playlist links via public Spotify oEmbed & embed metadata
 * and plain-text queries via iTunes Search + yt-dlp. Zero WebView, zero spotidown scraping.
 */
package com.tanmaydatta.onecraft.downloader

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import com.tanmaydatta.onecraft.data.model.MediaSource
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.metadata.AutoTagEngine
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class SpotifyResultKind {
    TRACK,
    ALBUM,
    PLAYLIST,
    SEARCH,
}

sealed class TaggingOutcome {
    data object Tagged : TaggingOutcome()
    data class Skipped(val reason: String) : TaggingOutcome()
}

@Immutable
data class SpotifyDownloadItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String? = null,
    val previewAudioUrl: String? = null,
    val durationMs: Long = 0L,
    val spotifyUrl: String? = null,
    val youtubeUrl: String? = null,
    val warningMessage: String? = null,
) {
    val searchQuery: String
        get() = listOf(title, artist)
            .filter { it.isNotBlank() && !it.equals("Spotify", ignoreCase = true) }
            .joinToString(" ")
            .ifBlank { title }
}

@Immutable
data class SpotifyResolutionResult(
    val kind: SpotifyResultKind,
    val headerTitle: String,
    val headerSubtitle: String,
    val coverUrl: String?,
    val items: List<SpotifyDownloadItem>,
    val warningMessage: String? = null,
)

object SpotifyTrackResolver {

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
    private const val RESOLVE_TIMEOUT_MS = 15_000L
    private const val DOWNLOAD_URL_TIMEOUT_MS = 20_000L
    private const val COVER_ART_TIMEOUT_MS = 30_000L
    private const val AUTOTAG_TIMEOUT_MS = 60_000L
    const val RESOLVE_ERROR_FALLBACK = "Could not resolve link — try a Spotify URL or song name"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(14, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    internal fun deduplicateItems(items: List<SpotifyDownloadItem>): List<SpotifyDownloadItem> {
        val seenIds = HashSet<String>()
        val seenKeys = HashSet<String>()
        return items.filter { item ->
            val normId = item.id.trim().lowercase()
            val normKey = "${item.title.trim().lowercase()}|${item.artist.trim().lowercase()}"
            val idNew = normId.isBlank() || seenIds.add(normId)
            val keyNew = normKey == "|" || seenKeys.add(normKey)
            idNew && keyNew
        }
    }

    internal fun isYouTubeUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("youtube.com/") ||
            lower.contains("youtu.be/") ||
            lower.contains("music.youtube.com/")
    }

    /**
     * Cheap client-side validation executed before showing any loading spinner or starting
     * network/extractor work. Returns a user-readable error message, or null if valid.
     */
    internal fun validateUserInput(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) {
            return "Enter a song name or paste a Spotify or YouTube link."
        }
        val lower = trimmed.lowercase()
        if (lower.startsWith("spotify:")) {
            val parts = trimmed.split(':').filter { it.isNotBlank() }
            if (parts.size < 3) {
                return "That Spotify URI looks incomplete. Paste a full track, album, or playlist link."
            }
            return null
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            val host = runCatching { java.net.URI(trimmed).host }.getOrNull()
            if (host.isNullOrBlank() || !host.contains('.')) {
                return "That URL looks invalid. Paste a complete http:// or https:// link."
            }
            return null
        }
        if (Regex("""^[a-zA-Z]{2,10}://""").containsMatchIn(trimmed)) {
            return "Unsupported link scheme. Use an https:// Spotify/YouTube link or search by song name."
        }
        return null
    }

    suspend fun resolveInput(
        context: Context,
        rawInput: String,
    ): Result<SpotifyResolutionResult> = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        validateUserInput(trimmed)?.let { msg ->
            return@withContext Result.failure(IllegalArgumentException(msg))
        }
        try {
            val result = withTimeout(RESOLVE_TIMEOUT_MS) {
                val extractedUrl = extractUrl(trimmed)
                if (extractedUrl != null) {
                    val classified = UniversalLinkRouter.classify(extractedUrl)
                    when (classified.kind) {
                        LinkRouteKind.SPOTIFY -> {
                            val normalized = normalizeSpotifyUrl(classified.normalizedUrl.ifBlank { extractedUrl })
                            val (type, id) = parseSpotifyTypeAndId(normalized)
                            when (type) {
                                "track" -> resolveTrackUrl(normalized, id)
                                "album" -> resolveCollectionUrl(normalized, "album", id, SpotifyResultKind.ALBUM)
                                "playlist" -> resolveCollectionUrl(normalized, "playlist", id, SpotifyResultKind.PLAYLIST)
                                else -> resolveTrackUrl(normalized, id)
                            }
                        }
                        LinkRouteKind.YOUTUBE_MEDIA -> resolveDirectYtDlpLink(context, classified.normalizedUrl.ifBlank { extractedUrl })
                        LinkRouteKind.APPLE_MUSIC -> {
                            val slug = classified.normalizedUrl
                                .substringAfter("/album/", "")
                                .substringBefore('/')
                                .replace('-', ' ')
                                .ifBlank { classified.normalizedUrl.substringAfterLast('/').substringBefore('?') }
                            resolveTextSearch(context, slug)
                        }
                        LinkRouteKind.DIRECT_FILE -> {
                            val url = classified.normalizedUrl.ifBlank { extractedUrl }
                            val title = url.substringBefore('?').substringAfterLast('/').substringBeforeLast('.').ifBlank { "Direct media" }
                            SpotifyResolutionResult(
                                kind = SpotifyResultKind.TRACK,
                                headerTitle = title,
                                headerSubtitle = classified.host ?: "Direct download",
                                coverUrl = null,
                                items = listOf(
                                    SpotifyDownloadItem(
                                        id = "direct_${url.hashCode()}",
                                        title = title,
                                        artist = classified.host ?: "Direct link",
                                        youtubeUrl = url,
                                    )
                                ),
                            )
                        }
                        LinkRouteKind.SOCIAL_MEDIA -> {
                            val host = classified.host ?: "this site"
                            throw IllegalStateException(
                                "$host links require login or an external runtime that isn't bundled in OneCraft. Paste a YouTube, YouTube Music, Spotify, SoundCloud, or direct media URL instead."
                            )
                        }
                        LinkRouteKind.UNSUPPORTED -> {
                            if (isDirectMediaPageUrl(extractedUrl)) {
                                resolveDirectYtDlpLink(context, classified.normalizedUrl.ifBlank { extractedUrl })
                            } else {
                                throw IllegalStateException(
                                    classified.reason
                                        ?: "Unsupported link (${classified.host ?: "unknown"}). Paste a YouTube, Spotify, or direct audio/video URL, or search by song name."
                                )
                            }
                        }
                    }
                } else {
                    resolveTextSearch(context, trimmed)
                }
            }
            Result.success(result.copy(items = deduplicateItems(result.items)))
        } catch (_: TimeoutCancellationException) {
            Result.failure(IllegalStateException(RESOLVE_ERROR_FALLBACK))
        } catch (t: Throwable) {
            val msg = t.message?.takeIf { it.isNotBlank() } ?: RESOLVE_ERROR_FALLBACK
            Result.failure(IllegalStateException(msg, t))
        }
    }

    suspend fun resolveDownloadableUrl(
        context: Context,
        item: SpotifyDownloadItem,
    ): Result<String> = withContext(Dispatchers.IO) {
        item.youtubeUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?.let { return@withContext Result.success(it) }

        try {
            val url = withTimeout(DOWNLOAD_URL_TIMEOUT_MS) {
                val extractor = ServiceList.YouTube.getSearchExtractor(
                    "${item.searchQuery} audio",
                    listOf("videos"),
                    "",
                )
                extractor.fetchPage()
                val info = SearchInfo.getInfo(extractor)
                val firstUrl = info.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .firstOrNull { !it.url.isNullOrBlank() }
                    ?.url
                    ?: error("No matching audio stream found for \"${item.title}\"")
                firstUrl
            }
            Result.success(url)
        } catch (_: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Timed out finding audio stream — try again"))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun autoTagDownloadedTrack(
        context: Context,
        item: SpotifyDownloadItem,
        outputUriString: String,
    ): TaggingOutcome = withContext(Dispatchers.IO) {
        try {
            val outcome = withTimeoutOrNull(AUTOTAG_TIMEOUT_MS) {
                val uri = Uri.parse(outputUriString)
                val track = MediaTrack(
                    id = "sp_${item.id}",
                    title = item.title,
                    artist = item.artist,
                    album = item.album,
                    durationMs = item.durationMs,
                    uriString = uri.toString(),
                    mediaType = MediaType.AUDIO,
                    mimeType = "audio/mpeg",
                    source = MediaSource.LOCAL,
                    artworkUriString = item.artworkUrl?.takeIf { it.isNotBlank() },
                    dateAdded = System.currentTimeMillis(),
                )
                AutoTagEngine.autoTagAndEmbed(
                    context = context.applicationContext,
                    track = track,
                    saveToFile = true,
                )
            }
            if (outcome == null) TaggingOutcome.Skipped("Auto-tag timed out after ${AUTOTAG_TIMEOUT_MS / 1000L}s")
            else TaggingOutcome.Tagged
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            TaggingOutcome.Skipped(t.message ?: "Auto-tag failed")
        }
    }

    private fun extractUrl(input: String): String? {
        if (input.startsWith("spotify:", ignoreCase = true)) return input
        return Regex("""https?://[^\s<>"']+""").find(input)?.value
    }

    private fun isSpotifyLink(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("open.spotify.com/") ||
            lower.contains("spotify.link/") ||
            lower.startsWith("spotify:")
    }

    private fun isDirectMediaPageUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("youtube.com/") ||
            lower.contains("youtu.be/") ||
            lower.contains("music.youtube.com/") ||
            lower.contains("soundcloud.com/")
    }

    private fun normalizeSpotifyUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("spotify:", ignoreCase = true)) {
            val parts = trimmed.split(":")
            if (parts.size >= 3) {
                return "https://open.spotify.com/${parts[1]}/${parts[2]}"
            }
        }
        val clean = trimmed.substringBefore("?").substringBefore("#")
        if (clean.contains("spotify.link/", ignoreCase = true)) {
            val resolved = runCatching {
                val req = Request.Builder().url(clean).header("User-Agent", USER_AGENT).build()
                httpClient.newCall(req).execute().use { resp ->
                    resp.request.url.toString().substringBefore("?").substringBefore("#")
                }
            }.getOrNull()
            if (!resolved.isNullOrBlank()) return resolved
        }
        return clean
    }

    private fun parseSpotifyTypeAndId(url: String): Pair<String, String> {
        val match = Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?(track|album|playlist)/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(url)
        return if (match != null) {
            match.groupValues[1].lowercase() to match.groupValues[2]
        } else {
            "track" to url.substringAfterLast('/').ifBlank { "unknown" }
        }
    }

    private suspend fun resolveTrackUrl(cleanUrl: String, id: String): SpotifyResolutionResult {
        val resolved = UniversalLinkResolvers.resolveSpotifyPublic(cleanUrl).getOrThrow()
        var title = resolved.title
        var artist = resolved.artist
        var artwork = resolved.artworkUrl
        var previewUrl = resolved.previewAudioUrl
        var durationMs = 0L

        val embedJson = fetchEmbedEntityJson("track", id)
        if (embedJson != null) {
            title = embedJson.optString("name").ifBlank { embedJson.optString("title", title) }.ifBlank { title }
            val artistsArr = embedJson.optJSONArray("artists")
            if (artistsArr != null && artistsArr.length() > 0) {
                val names = (0 until artistsArr.length())
                    .mapNotNull { artistsArr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }
                if (names.isNotEmpty()) artist = names.joinToString(", ")
            }
            if (artwork.isNullOrBlank()) {
                artwork = extractCoverUrl(embedJson)
            }
            if (previewUrl.isNullOrBlank()) {
                previewUrl = embedJson.optJSONObject("audioPreview")?.optString("url")?.takeIf { it.isNotBlank() }
            }
            durationMs = embedJson.optLong("duration", 0L).coerceAtLeast(0L)
        }

        // Fallback to iTunes preview if Spotify embed omitted a 30s preview URL
        if (previewUrl.isNullOrBlank() && title.isNotBlank() && !title.equals("Spotify Track", true)) {
            val previewMatch = searchItunes("$title $artist", limit = 1).firstOrNull()
            if (previewMatch != null) {
                previewUrl = previewMatch.previewAudioUrl
                if (artwork.isNullOrBlank()) artwork = previewMatch.artworkUrl
                if (durationMs == 0L) durationMs = previewMatch.durationMs
            }
        }

        val item = SpotifyDownloadItem(
            id = id,
            title = title,
            artist = artist,
            artworkUrl = artwork,
            previewAudioUrl = previewUrl,
            durationMs = durationMs,
            spotifyUrl = cleanUrl,
            warningMessage = if (previewUrl.isNullOrBlank()) "30s preview unavailable — Download Opus still works" else null,
        )
        return SpotifyResolutionResult(
            kind = SpotifyResultKind.TRACK,
            headerTitle = title,
            headerSubtitle = artist,
            coverUrl = artwork,
            items = listOf(item),
        )
    }

    private suspend fun resolveCollectionUrl(
        cleanUrl: String,
        type: String,
        id: String,
        kind: SpotifyResultKind,
    ): SpotifyResolutionResult {
        var headerTitle = if (kind == SpotifyResultKind.ALBUM) "Spotify Album" else "Spotify Playlist"
        var headerSubtitle = "Spotify"
        var coverUrl: String? = null
        val items = mutableListOf<SpotifyDownloadItem>()

        // oEmbed gives reliable title & cover art
        runCatching {
            val oembedUrl = "https://open.spotify.com/oembed?url=${URLEncoder.encode(cleanUrl, "UTF-8")}"
            val req = Request.Builder().url(oembedUrl).header("User-Agent", USER_AGENT).build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    headerTitle = json.optString("title", headerTitle).ifBlank { headerTitle }
                    coverUrl = json.optString("thumbnail_url").takeIf { it.isNotBlank() }
                }
            }
        }

        val entity = fetchEmbedEntityJson(type, id)
        if (entity != null) {
            headerTitle = entity.optString("name").ifBlank { entity.optString("title", headerTitle) }.ifBlank { headerTitle }
            headerSubtitle = entity.optString("subtitle").ifBlank { headerSubtitle }
            if (coverUrl.isNullOrBlank()) coverUrl = extractCoverUrl(entity)

            val trackList = entity.optJSONArray("trackList")
            if (trackList != null) {
                for (i in 0 until trackList.length()) {
                    val t = trackList.optJSONObject(i) ?: continue
                    val tTitle = t.optString("title").ifBlank { t.optString("name") }.ifBlank { continue }
                    val tArtist = t.optString("subtitle").replace('\u00A0', ' ').trim().ifBlank { headerSubtitle }
                    val tUri = t.optString("uri")
                    val tId = tUri.substringAfterLast(':').ifBlank { "${id}_$i" }
                    val tPreview = t.optJSONObject("audioPreview")?.optString("url")?.takeIf { it.isNotBlank() }
                    val tDur = t.optLong("duration", 0L).coerceAtLeast(0L)
                    items += SpotifyDownloadItem(
                        id = tId,
                        title = tTitle,
                        artist = tArtist,
                        album = if (kind == SpotifyResultKind.ALBUM) headerTitle else "",
                        artworkUrl = coverUrl,
                        previewAudioUrl = tPreview,
                        durationMs = tDur,
                        spotifyUrl = if (tUri.startsWith("spotify:track:")) {
                            "https://open.spotify.com/track/$tId"
                        } else cleanUrl,
                    )
                }
            }
        }

        val warning = if (items.isEmpty()) {
            "No individual tracks were exposed by this link's public embed. Try searching the title above."
        } else null

        val subtitle = if (items.isNotEmpty()) {
            val label = if (kind == SpotifyResultKind.ALBUM) "Album" else "Playlist"
            "$label • ${items.size} track${if (items.size == 1) "" else "s"}"
        } else {
            headerSubtitle
        }

        return SpotifyResolutionResult(
            kind = kind,
            headerTitle = headerTitle,
            headerSubtitle = subtitle,
            coverUrl = coverUrl,
            items = items,
            warningMessage = warning,
        )
    }

    private suspend fun resolveDirectYtDlpLink(
        context: Context,
        url: String,
    ): SpotifyResolutionResult {
        val info = StreamInfo.getInfo(ServiceList.YouTube, url)
        val title = info.name?.ifBlank { "Audio Track" } ?: "Audio Track"
        val artist = info.uploaderName?.ifBlank { "Online Audio" } ?: "Online Audio"
        val thumb = info.thumbnails.maxByOrNull { it.height }?.url?.takeIf { it.isNotBlank() }
        val durMs = (info.duration.coerceAtLeast(0L) * 1000L)
        val id = info.id?.ifBlank { "url_${url.hashCode()}" } ?: "url_${url.hashCode()}"
        val preview = withTimeoutOrNull(3_000L) {
            runCatching { searchItunes("$title $artist", limit = 1).firstOrNull()?.previewAudioUrl }.getOrNull()
        }

        val item = SpotifyDownloadItem(
            id = id,
            title = title,
            artist = artist,
            artworkUrl = thumb,
            previewAudioUrl = preview,
            durationMs = durMs,
            youtubeUrl = url,
            warningMessage = if (preview.isNullOrBlank()) "No 30s preview available — ready to download Opus" else null,
        )
        return SpotifyResolutionResult(
            kind = SpotifyResultKind.TRACK,
            headerTitle = title,
            headerSubtitle = artist,
            coverUrl = thumb,
            items = listOf(item),
        )
    }

    private suspend fun resolveTextSearch(
        context: Context,
        query: String,
    ): SpotifyResolutionResult = coroutineScope {
        val itunesDeferred = async { runCatching { searchItunes(query, limit = 10) }.getOrDefault(emptyList()) }
        val ytdlpDeferred = async { runCatching { searchYtDlp(context, query, limit = 8) }.getOrDefault(emptyList()) }

        val itunesItems = itunesDeferred.await()
        val ytdlpItems = ytdlpDeferred.await()

        val merged = if (itunesItems.isNotEmpty()) {
            // Pair each iTunes item (crisp cover + 30s preview) with a matching yt-dlp watch URL if found
            itunesItems.map { itunes ->
                val normTitle = itunes.title.lowercase()
                val match = ytdlpItems.firstOrNull { yt ->
                    yt.title.lowercase().contains(normTitle) ||
                        normTitle.contains(yt.title.lowercase().take(12))
                }
                if (match != null) itunes.copy(youtubeUrl = match.youtubeUrl) else itunes
            }
        } else {
            ytdlpItems
        }

        val first = merged.firstOrNull()
        val warning = if (merged.isEmpty()) {
            "No results found for \"$query\". Try adding the artist name or pasting a Spotify link."
        } else null

        SpotifyResolutionResult(
            kind = SpotifyResultKind.SEARCH,
            headerTitle = "Search result for: $query",
            headerSubtitle = if (merged.isEmpty()) "0 matches" else "${merged.size} result${if (merged.size == 1) "" else "s"} ready",
            coverUrl = first?.artworkUrl,
            items = merged,
            warningMessage = warning,
        )
    }

    private fun searchItunes(query: String, limit: Int): List<SpotifyDownloadItem> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "https://itunes.apple.com/search?media=music&entity=song&limit=$limit&term=$encoded"
        val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            val results = JSONObject(body).optJSONArray("results") ?: JSONArray()
            buildList {
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
                    val title = obj.optString("trackName").ifBlank { continue }
                    val artist = obj.optString("artistName").ifBlank { "Unknown Artist" }
                    val album = obj.optString("collectionName")
                    val art = obj.optString("artworkUrl100")
                        .takeIf { it.isNotBlank() }
                        ?.replace("100x100bb", "600x600bb")
                    val preview = obj.optString("previewUrl").takeIf { it.isNotBlank() }
                    val durMs = obj.optLong("trackTimeMillis", 0L).coerceAtLeast(0L)
                    val id = obj.optLong("trackId", (title + artist).hashCode().toLong()).toString()
                    add(
                        SpotifyDownloadItem(
                            id = id,
                            title = title,
                            artist = artist,
                            album = album,
                            artworkUrl = art,
                            previewAudioUrl = preview,
                            durationMs = durMs,
                        )
                    )
                }
            }
        }
    }

    private fun searchYtDlp(context: Context, query: String, limit: Int): List<SpotifyDownloadItem> =
        runCatching {
            val extractor = ServiceList.YouTube.getSearchExtractor(query, listOf("videos"), "")
            extractor.fetchPage()
            val info = SearchInfo.getInfo(extractor)
            info.relatedItems
                .filterIsInstance<StreamInfoItem>()
                .take(limit)
                .mapNotNull { item ->
                    val url = item.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val id = Regex("""(?:v=|youtu\.be/|/shorts/)([A-Za-z0-9_-]{8,16})""")
                        .find(url)?.groupValues?.getOrNull(1)
                        ?: url.hashCode().toString()
                    val title = item.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val uploader = item.uploaderName?.ifBlank { "Audio" } ?: "Audio"
                    val durMs = (item.duration.coerceAtLeast(0L) * 1000L)
                    val thumb = item.thumbnails.maxByOrNull { it.height }?.url?.takeIf { it.isNotBlank() }
                        ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
                    SpotifyDownloadItem(
                        id = id,
                        title = title,
                        artist = uploader,
                        artworkUrl = thumb,
                        durationMs = durMs,
                        youtubeUrl = url,
                    )
                }
        }.getOrDefault(emptyList())

    private fun fetchEmbedEntityJson(type: String, id: String): JSONObject? = runCatching {
        val embedUrl = "https://open.spotify.com/embed/$type/$id"
        val req = Request.Builder().url(embedUrl).header("User-Agent", USER_AGENT).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val html = resp.body?.string().orEmpty()
            val match = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
                .find(html) ?: return@runCatching null
            val root = JSONObject(match.groupValues[1])
            root.optJSONObject("props")
                ?.optJSONObject("pageProps")
                ?.optJSONObject("state")
                ?.optJSONObject("data")
                ?.optJSONObject("entity")
        }
    }.getOrNull()

    private fun extractCoverUrl(entity: JSONObject): String? {
        val visual = entity.optJSONObject("visualIdentity")
        val images = visual?.optJSONArray("image")
        if (images != null && images.length() > 0) {
            val best = images.optJSONObject(images.length() - 1)?.optString("url")
            if (!best.isNullOrBlank()) return best
        }
        val coverArt = entity.optJSONObject("coverArt")?.optJSONArray("sources")
        if (coverArt != null && coverArt.length() > 0) {
            val best = coverArt.optJSONObject(coverArt.length() - 1)?.optString("url")
            if (!best.isNullOrBlank()) return best
        }
        return null
    }
}
