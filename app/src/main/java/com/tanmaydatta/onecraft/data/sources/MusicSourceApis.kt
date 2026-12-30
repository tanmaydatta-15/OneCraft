package com.tanmaydatta.onecraft.data.sources

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class MusicSourceKind(val label: String) {
    LOCAL("Local"),
    YOUTUBE_MUSIC("YouTube Music"),
    YOUTUBE("YouTube"),
    SPOTIFY("Spotify"),
    APPLE_MUSIC("Apple Music"),
}

data class OnlineMusicTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String? = null,
    val durationMs: Long = 0L,
    val source: MusicSourceKind,
    val sourceUrl: String,
    val previewUrl: String? = null,
    val isVideo: Boolean = false,
    val isDownloaded: Boolean = false,
    val localTrackId: String? = null,
)

data class MusicApiConfig(
    val appleMusicToken: String = "",
    val spotifyClientId: String = "",
    val spotifyAccessToken: String = "",
    val youtubeMusicEnabled: Boolean = true,
)

/**
 * Unified music source client for Apple Music, Spotify, and YouTube Music.
 * Uses user-provided tokens from Settings/DataStore with zero hardcoded secrets,
 * and gracefully falls back to public catalog endpoints when tokens are blank.
 */
object MusicSourceApis {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    suspend fun searchAll(
        query: String,
        config: MusicApiConfig,
        limitPerSource: Int = 6,
    ): List<OnlineMusicTrack> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        val results = mutableListOf<OnlineMusicTrack>()
        if (config.youtubeMusicEnabled) {
            results += searchYouTubeMusic(trimmed, limitPerSource)
        }
        results += searchAppleMusicOrItunes(trimmed, config.appleMusicToken, limitPerSource)
        if (config.spotifyAccessToken.isNotBlank()) {
            results += searchSpotify(trimmed, config.spotifyAccessToken, limitPerSource)
        }
        results
    }

    private val nonMusicNoiseRegex = Regex(
        """\b(vlog|reaction|podcast|interview|full\s+movie|trailer|live\s+stream|livestream|q&a|unboxing|gameplay|walkthrough)\b""",
        RegexOption.IGNORE_CASE,
    )

    suspend fun searchYouTubeMusic(query: String, limit: Int = 8): List<OnlineMusicTrack> =
        withContext(Dispatchers.IO) {
            val fromMusicSongs = runCatching {
                val extractor = ServiceList.YouTube.getSearchExtractor(
                    query,
                    listOf("music_songs"),
                    "",
                )
                extractor.fetchPage()
                val info = SearchInfo.getInfo(extractor)
                info.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .filter { !it.isShortFormContent && it.duration != -1L }
                    .take(limit)
                    .map { item ->
                        val url = item.url.orEmpty()
                        val videoId = extractYouTubeId(url) ?: url.hashCode().toString()
                        val thumb = item.thumbnails.maxByOrNull { it.height }?.url
                        OnlineMusicTrack(
                            id = "yt:$videoId",
                            title = item.name.orEmpty().ifBlank { "Untitled" },
                            artist = item.uploaderName.orEmpty().ifBlank { "YouTube Music" },
                            artworkUrl = thumb,
                            durationMs = (item.duration.coerceAtLeast(0L)) * 1000L,
                            source = MusicSourceKind.YOUTUBE_MUSIC,
                            sourceUrl = url,
                            isVideo = false,
                        )
                    }
            }.getOrDefault(emptyList())
            if (fromMusicSongs.isNotEmpty()) return@withContext fromMusicSongs

            runCatching {
                val extractor = ServiceList.YouTube.getSearchExtractor(
                    query,
                    listOf("videos"),
                    "",
                )
                extractor.fetchPage()
                val info = SearchInfo.getInfo(extractor)
                info.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .filter { item ->
                        val title = item.name.orEmpty()
                        val durSec = item.duration
                        durSec in 1L..720L &&
                            !item.isShortFormContent &&
                            !nonMusicNoiseRegex.containsMatchIn(title)
                    }
                    .take(limit)
                    .map { item ->
                        val url = item.url.orEmpty()
                        val videoId = extractYouTubeId(url) ?: url.hashCode().toString()
                        val thumb = item.thumbnails.maxByOrNull { it.height }?.url
                        OnlineMusicTrack(
                            id = "yt:$videoId",
                            title = item.name.orEmpty().ifBlank { "Untitled" },
                            artist = item.uploaderName.orEmpty().ifBlank { "YouTube" },
                            artworkUrl = thumb,
                            durationMs = (item.duration.coerceAtLeast(0L)) * 1000L,
                            source = MusicSourceKind.YOUTUBE,
                            sourceUrl = url,
                            isVideo = true,
                        )
                    }
            }.getOrDefault(emptyList())
        }

    suspend fun searchAppleMusicOrItunes(
        query: String,
        developerToken: String,
        limit: Int = 8,
    ): List<OnlineMusicTrack> = withContext(Dispatchers.IO) {
        val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrDefault(query)
        if (developerToken.isNotBlank()) {
            val apiResult = runCatching {
                val req = Request.Builder()
                    .url("https://api.music.apple.com/v1/catalog/us/search?term=$encoded&types=songs&limit=$limit")
                    .header("Authorization", "Bearer ${developerToken.trim()}")
                    .header("User-Agent", "OneCraft/1.0")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    val body = resp.body?.string().orEmpty()
                    parseAppleMusicCatalogJson(body)
                }
            }.getOrDefault(emptyList())
            if (apiResult.isNotEmpty()) return@withContext apiResult
        }

        // Public iTunes Search fallback when Apple Music token is not configured
        runCatching {
            val req = Request.Builder()
                .url("https://itunes.apple.com/search?term=$encoded&entity=song&limit=$limit")
                .header("User-Agent", "OneCraft/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val body = resp.body?.string().orEmpty()
                parseItunesSearchJson(body)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun searchSpotify(
        query: String,
        accessToken: String,
        limit: Int = 8,
    ): List<OnlineMusicTrack> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext emptyList()
        val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrDefault(query)
        runCatching {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/search?q=$encoded&type=track&limit=$limit")
                .header("Authorization", "Bearer ${accessToken.trim()}")
                .header("User-Agent", "OneCraft/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val body = resp.body?.string().orEmpty()
                parseSpotifySearchJson(body)
            }
        }.getOrDefault(emptyList())
    }

    private fun parseAppleMusicCatalogJson(json: String): List<OnlineMusicTrack> {
        val root = JSONObject(json)
        val data = root.optJSONObject("results")?.optJSONObject("songs")?.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<OnlineMusicTrack>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optString("id")
            val attrs = item.optJSONObject("attributes") ?: continue
            val title = attrs.optString("name").ifBlank { continue }
            val artist = attrs.optString("artistName").ifBlank { "Unknown artist" }
            val album = attrs.optString("albumName")
            val url = attrs.optString("url")
            val art = attrs.optJSONObject("artwork")?.optString("url")
                ?.replace("{w}", "600")
                ?.replace("{h}", "600")
            val preview = attrs.optJSONArray("previews")?.optJSONObject(0)?.optString("url")?.takeIf { it.isNotBlank() }
            out += OnlineMusicTrack(
                id = "am:$id",
                title = title,
                artist = artist,
                album = album,
                artworkUrl = art,
                durationMs = attrs.optLong("durationInMillis", 0L),
                source = MusicSourceKind.APPLE_MUSIC,
                sourceUrl = url.ifBlank { "https://music.apple.com/search?term=${URLEncoder.encode("$title $artist", "UTF-8")}" },
                previewUrl = preview,
            )
        }
        return out
    }

    private fun parseItunesSearchJson(json: String): List<OnlineMusicTrack> {
        val arr = JSONObject(json).optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<OnlineMusicTrack>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val trackId = item.optString("trackId")
            val title = item.optString("trackName").ifBlank { continue }
            val artist = item.optString("artistName").ifBlank { "Unknown artist" }
            val album = item.optString("collectionName")
            val art = item.optString("artworkUrl100").takeIf { it.isNotBlank() }
                ?.replace("100x100bb", "600x600bb")
            val trackUrl = item.optString("trackViewUrl")
            out += OnlineMusicTrack(
                id = "am:$trackId",
                title = title,
                artist = artist,
                album = album,
                artworkUrl = art,
                durationMs = item.optLong("trackTimeMillis", 0L),
                source = MusicSourceKind.APPLE_MUSIC,
                sourceUrl = trackUrl.ifBlank { "https://music.apple.com/search?term=${URLEncoder.encode("$title $artist", "UTF-8")}" },
                previewUrl = item.optString("previewUrl").takeIf { it.isNotBlank() },
            )
        }
        return out
    }

    private fun parseSpotifySearchJson(json: String): List<OnlineMusicTrack> {
        val items = JSONObject(json).optJSONObject("tracks")?.optJSONArray("items") ?: return emptyList()
        val out = mutableListOf<OnlineMusicTrack>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val id = item.optString("id")
            val title = item.optString("name").ifBlank { continue }
            val artistsArr = item.optJSONArray("artists")
            val artists = buildList {
                if (artistsArr != null) {
                    for (j in 0 until artistsArr.length()) {
                        artistsArr.optJSONObject(j)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
            }.joinToString(", ").ifBlank { "Unknown artist" }
            val albumObj = item.optJSONObject("album")
            val album = albumObj?.optString("name").orEmpty()
            val art = albumObj?.optJSONArray("images")?.optJSONObject(0)?.optString("url")?.takeIf { it.isNotBlank() }
            val externalUrl = item.optJSONObject("external_urls")?.optString("spotify")
                ?.takeIf { it.isNotBlank() }
                ?: "https://open.spotify.com/track/$id"
            out += OnlineMusicTrack(
                id = "sp:$id",
                title = title,
                artist = artists,
                album = album,
                artworkUrl = art,
                durationMs = item.optLong("duration_ms", 0L),
                source = MusicSourceKind.SPOTIFY,
                sourceUrl = externalUrl,
                previewUrl = item.optString("preview_url").takeIf { it.isNotBlank() && it != "null" },
            )
        }
        return out
    }

    private fun extractYouTubeId(url: String): String? {
        val regex = Regex("""(?:v=|youtu\.be/|/shorts/|/embed/)([A-Za-z0-9_-]{11})""")
        return regex.find(url)?.groupValues?.getOrNull(1)
    }
}
