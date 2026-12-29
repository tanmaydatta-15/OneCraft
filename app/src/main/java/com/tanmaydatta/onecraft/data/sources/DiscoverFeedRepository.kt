package com.tanmaydatta.onecraft.data.sources

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

@Immutable
data class DiscoverTrack(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val source: MusicSourceKind,
    val sourceUrl: String?,
    val durationMs: Long = 0L,
)

@Immutable
data class DiscoverShelf(
    val id: String,
    val title: String,
    val source: MusicSourceKind,
    val tracks: List<DiscoverTrack>,
    val isLiveApi: Boolean = false,
)

@Immutable
data class DiscoverFeedState(
    val shelves: List<DiscoverShelf> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isOffline: Boolean = false,
    val lastUpdatedMs: Long = 0L,
    val errorMessage: String? = null,
)

/**
 * Zero-config public music charts feed inspired by NepoTune.
 * Works immediately on first launch without login or API keys:
 *  - Trending on YouTube Music via NewPipe Extractor (device locale country code)
 *  - Top on Apple Music via public RSS charts (no key required)
 *  - Popular / Spotify Charts via user Spotify token if configured, else public iTunes/chart fallback
 *
 * Caches shelves locally with a 30-minute TTL and enforces a 10s per-source timeout so one
 * failing source never blocks the other two.
 */
object DiscoverFeedRepository {
    private const val PREFS_NAME = "onecraft_discover_feed_cache"
    private const val KEY_CACHE_RAW = "shelves_raw_v1"
    private const val KEY_LAST_UPDATED = "last_updated_ms"
    private const val CACHE_TTL_MS = 30L * 60L * 1000L // 30 minutes
    private const val SOURCE_TIMEOUT_MS = 10_000L
    private const val USER_AGENT = "OneCraft/1.0 (Android)"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private const val KEY_CACHED_REGION = "cached_region_v1"

    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null
    private val _state = MutableStateFlow(DiscoverFeedState())
    val state: StateFlow<DiscoverFeedState> = _state.asStateFlow()

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            loadCache()
        }
    }

    fun invalidateForRegionChange() {
        prefs?.edit()?.remove(KEY_CACHE_RAW)?.remove(KEY_LAST_UPDATED)?.remove(KEY_CACHED_REGION)?.apply()
        _state.value = _state.value.copy(lastUpdatedMs = 0L)
    }

    fun isCacheStale(nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = _state.value.lastUpdatedMs
        return last <= 0L || (nowMs - last) > CACHE_TTL_MS || _state.value.shelves.isEmpty()
    }

    suspend fun refreshIfStale(config: MusicApiConfig = MusicApiConfig()) {
        if (isCacheStale()) {
            refresh(config = config, force = false)
        }
    }

    suspend fun refresh(
        config: MusicApiConfig = MusicApiConfig(),
        force: Boolean = true,
    ): DiscoverFeedState = withContext(Dispatchers.IO) {
        val current = _state.value
        val country = RegionResolver.resolve(appContext)
        val cachedRegion = prefs?.getString(KEY_CACHED_REGION, null)
        if (!force && !isCacheStale() && cachedRegion == country) return@withContext current

        _state.value = current.copy(
            isLoading = current.shelves.isEmpty() || (cachedRegion != null && cachedRegion != country),
            isRefreshing = true,
            errorMessage = null,
        )

        val (ytShelf, appleShelf, spotifyShelf) = coroutineScope {
            val ytDeferred = async {
                if (!config.youtubeMusicEnabled) null
                else withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                    runCatching { fetchYouTubeTrending(country) }
                        .onFailure { com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger.log("Discover:YTM", it.message ?: "failed", true) }
                        .getOrNull()
                }
            }
            val appleDeferred = async {
                withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                    runCatching { fetchAppleMusicCharts(country, config.appleMusicToken) }
                        .onFailure { com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger.log("Discover:Apple", it.message ?: "failed", true) }
                        .getOrNull()
                }
            }
            val spotifyDeferred = async {
                withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                    runCatching { fetchSpotifyChartsOrFallback(country, config.spotifyAccessToken) }
                        .onFailure { com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger.log("Discover:Charts", it.message ?: "failed", true) }
                        .getOrNull()
                }
            }
            Triple(ytDeferred.await(), appleDeferred.await(), spotifyDeferred.await())
        }

        val fresh = listOfNotNull(ytShelf, appleShelf, spotifyShelf).filter { it.tracks.isNotEmpty() }
        if (fresh.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val updated = DiscoverFeedState(
                shelves = fresh,
                isLoading = false,
                isRefreshing = false,
                isOffline = false,
                lastUpdatedMs = now,
                errorMessage = null,
            )
            _state.value = updated
            saveCache(fresh, now, country)
            com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger.log(
                "Discover",
                "Loaded ${fresh.size} shelves (${fresh.sumOf { it.tracks.size }} tracks) for region $country"
            )
            updated
        } else {
            val fallback = _state.value.copy(
                isLoading = false,
                isRefreshing = false,
                isOffline = true,
                errorMessage = "Offline — showing saved music",
            )
            _state.value = fallback
            com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger.log("Discover", "Offline fallback for region $country", true)
            fallback
        }
    }

    private fun fetchYouTubeTrending(countryCode: String): DiscoverShelf {
        val extractor = ServiceList.YouTube.kioskList.getExtractorById("trending_music", null)
            ?: ServiceList.YouTube.kioskList.defaultKioskExtractor
        extractor.forceContentCountry(ContentCountry(countryCode))
        extractor.forceLocalization(RegionResolver.localization(appContext, countryCode))
        extractor.fetchPage()
        val tracks = extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .take(20)
            .map { item ->
                val thumb = item.thumbnails.maxByOrNull { it.height }?.url
                DiscoverTrack(
                    id = "yt:${item.url.substringAfter("v=", item.url.hashCode().toString()).substringBefore('&')}",
                    title = item.name.orEmpty(),
                    artist = item.uploaderName.orEmpty().ifBlank { "YouTube Music" },
                    artworkUrl = thumb,
                    source = MusicSourceKind.YOUTUBE_MUSIC,
                    sourceUrl = item.url,
                    durationMs = item.duration.coerceAtLeast(0L) * 1000L,
                )
            }
            .filter { it.title.isNotBlank() }
        return DiscoverShelf(
            id = "discover_ytm",
            title = "Trending on YouTube Music",
            source = MusicSourceKind.YOUTUBE_MUSIC,
            tracks = tracks,
            isLiveApi = true,
        )
    }

    private fun fetchAppleMusicCharts(countryCode: String, developerToken: String): DiscoverShelf {
        val cc = countryCode.lowercase(Locale.US)
        if (developerToken.isNotBlank()) {
            val apiUrl = "https://api.music.apple.com/v1/catalog/$cc/charts?types=songs&limit=20"
            val req = Request.Builder()
                .url(apiUrl)
                .header("Authorization", "Bearer $developerToken")
                .header("User-Agent", USER_AGENT)
                .build()
            val apiTracks = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val data = root.optJSONObject("results")
                        ?.optJSONArray("songs")
                        ?.optJSONObject(0)
                        ?.optJSONArray("data")
                        ?: return@use emptyList()
                    buildList {
                        for (i in 0 until data.length()) {
                            val obj = data.optJSONObject(i) ?: continue
                            val attr = obj.optJSONObject("attributes") ?: continue
                            val artTpl = attr.optJSONObject("artwork")?.optString("url").orEmpty()
                            val art = artTpl.replace("{w}", "400").replace("{h}", "400").takeIf { it.isNotBlank() }
                            add(
                                DiscoverTrack(
                                    id = "am:${obj.optString("id")}",
                                    title = attr.optString("name"),
                                    artist = attr.optString("artistName"),
                                    artworkUrl = art,
                                    source = MusicSourceKind.APPLE_MUSIC,
                                    sourceUrl = attr.optString("url").takeIf { it.isNotBlank() },
                                    durationMs = attr.optLong("durationInMillis", 0L),
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
            if (apiTracks.isNotEmpty()) {
                return DiscoverShelf(
                    id = "discover_apple",
                    title = "Top on Apple Music",
                    source = MusicSourceKind.APPLE_MUSIC,
                    tracks = apiTracks,
                    isLiveApi = true,
                )
            }
        }

        // Public, no-key-required Apple Music RSS Charts feed
        val rssUrl = "https://rss.applemarketingtools.com/api/v2/$cc/music/most-played/25/songs.json"
        val req = Request.Builder().url(rssUrl).header("User-Agent", USER_AGENT).build()
        val tracks = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                // Retry global US chart if regional chart is unavailable
                val usReq = Request.Builder()
                    .url("https://rss.applemarketingtools.com/api/v2/us/music/most-played/25/songs.json")
                    .header("User-Agent", USER_AGENT)
                    .build()
                httpClient.newCall(usReq).execute().use { usResp ->
                    if (!usResp.isSuccessful) return@use emptyList()
                    parseAppleRssJson(usResp.body?.string().orEmpty())
                }
            } else {
                parseAppleRssJson(resp.body?.string().orEmpty())
            }
        }
        return DiscoverShelf(
            id = "discover_apple",
            title = "Top on Apple Music",
            source = MusicSourceKind.APPLE_MUSIC,
            tracks = tracks,
            isLiveApi = false,
        )
    }

    private fun parseAppleRssJson(body: String): List<DiscoverTrack> {
        val results = JSONObject(body).optJSONObject("feed")?.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val title = obj.optString("name").trim()
                if (title.isBlank()) continue
                add(
                    DiscoverTrack(
                        id = "am:${obj.optString("id", i.toString())}",
                        title = title,
                        artist = obj.optString("artistName").trim().ifBlank { "Apple Music" },
                        artworkUrl = obj.optString("artworkUrl100").replace("100x100", "400x400").takeIf { it.isNotBlank() },
                        source = MusicSourceKind.APPLE_MUSIC,
                        sourceUrl = obj.optString("url").takeIf { it.isNotBlank() },
                    )
                )
            }
        }
    }

    private fun fetchSpotifyChartsOrFallback(countryCode: String, accessToken: String): DiscoverShelf {
        if (accessToken.isNotBlank()) {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/browse/new-releases?country=${countryCode.uppercase(Locale.US)}&limit=16")
                .header("Authorization", "Bearer $accessToken")
                .header("User-Agent", USER_AGENT)
                .build()
            val spTracks = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val items = JSONObject(resp.body?.string().orEmpty())
                        .optJSONObject("albums")
                        ?.optJSONArray("items")
                        ?: return@use emptyList()
                    buildList {
                        for (i in 0 until items.length()) {
                            val obj = items.optJSONObject(i) ?: continue
                            val artistsArr = obj.optJSONArray("artists")
                            val artist = (0 until (artistsArr?.length() ?: 0))
                                .mapNotNull { artistsArr?.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }
                                .joinToString(", ")
                            val art = obj.optJSONArray("images")?.optJSONObject(0)?.optString("url")?.takeIf { it.isNotBlank() }
                            add(
                                DiscoverTrack(
                                    id = "sp:${obj.optString("id")}",
                                    title = obj.optString("name"),
                                    artist = artist.ifBlank { "Spotify" },
                                    artworkUrl = art,
                                    source = MusicSourceKind.SPOTIFY,
                                    sourceUrl = obj.optJSONObject("external_urls")?.optString("spotify")?.takeIf { it.isNotBlank() },
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
            if (spTracks.isNotEmpty()) {
                return DiscoverShelf(
                    id = "discover_spotify",
                    title = "Popular / Spotify Charts",
                    source = MusicSourceKind.SPOTIFY,
                    tracks = spTracks,
                    isLiveApi = true,
                )
            }
        }

        // Zero-secret fallback: public iTunes top hits query matching current popular charts
        val enc = URLEncoder.encode("top hits 2025 2026", "UTF-8")
        val req = Request.Builder()
            .url("https://itunes.apple.com/search?term=$enc&media=music&entity=song&country=${countryCode.lowercase(Locale.US)}&limit=18")
            .header("User-Agent", USER_AGENT)
            .build()
        val fallbackTracks = runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@use emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val title = obj.optString("trackName").trim()
                        if (title.isBlank()) continue
                        add(
                            DiscoverTrack(
                                id = "sp:${obj.optLong("trackId", i.toLong())}",
                                title = title,
                                artist = obj.optString("artistName").trim().ifBlank { "Top Hits" },
                                artworkUrl = obj.optString("artworkUrl100").replace("100x100", "400x400").takeIf { it.isNotBlank() },
                                source = MusicSourceKind.SPOTIFY,
                                sourceUrl = null, // matched via NewPipe on play/download
                                durationMs = obj.optLong("trackTimeMillis", 0L),
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())

        return DiscoverShelf(
            id = "discover_spotify",
            title = "Popular / Spotify Charts",
            source = MusicSourceKind.SPOTIFY,
            tracks = fallbackTracks,
            isLiveApi = false,
        )
    }

    private fun saveCache(shelves: List<DiscoverShelf>, timestampMs: Long, regionCode: String) {
        val sp = prefs ?: return
        val encoded = shelves.joinToString("\u001C") { shelf ->
            val tracksEnc = shelf.tracks.joinToString("\u001D") { t ->
                listOf(
                    t.id,
                    t.title.replace("\u001E", " "),
                    t.artist.replace("\u001E", " "),
                    t.artworkUrl.orEmpty(),
                    t.source.name,
                    t.sourceUrl.orEmpty(),
                    t.durationMs.toString(),
                ).joinToString("\u001E")
            }
            listOf(shelf.id, shelf.title, shelf.source.name, shelf.isLiveApi.toString(), tracksEnc).joinToString("\u001F")
        }
        sp.edit()
            .putString(KEY_CACHE_RAW, encoded)
            .putLong(KEY_LAST_UPDATED, timestampMs)
            .putString(KEY_CACHED_REGION, regionCode)
            .apply()
    }

    private fun loadCache() {
        val sp = prefs ?: return
        val raw = sp.getString(KEY_CACHE_RAW, null) ?: return
        val ts = sp.getLong(KEY_LAST_UPDATED, 0L)
        if (raw.isBlank()) return
        val shelves = runCatching {
            raw.split("\u001C").mapNotNull { shelfRaw ->
                val spParts = shelfRaw.split("\u001F", limit = 5)
                if (spParts.size < 5) return@mapNotNull null
                val src = runCatching { MusicSourceKind.valueOf(spParts[2]) }.getOrDefault(MusicSourceKind.YOUTUBE_MUSIC)
                val tracks = spParts[4].split("\u001D").mapNotNull { trRaw ->
                    val tp = trRaw.split("\u001E")
                    if (tp.size < 7) return@mapNotNull null
                    DiscoverTrack(
                        id = tp[0],
                        title = tp[1],
                        artist = tp[2],
                        artworkUrl = tp[3].takeIf { it.isNotBlank() },
                        source = runCatching { MusicSourceKind.valueOf(tp[4]) }.getOrDefault(src),
                        sourceUrl = tp[5].takeIf { it.isNotBlank() },
                        durationMs = tp[6].toLongOrNull() ?: 0L,
                    )
                }
                if (tracks.isEmpty()) null else DiscoverShelf(
                    id = spParts[0],
                    title = spParts[1],
                    source = src,
                    tracks = tracks,
                    isLiveApi = spParts[3].toBooleanStrictOrNull() ?: false,
                )
            }
        }.getOrDefault(emptyList())
        if (shelves.isNotEmpty()) {
            _state.value = DiscoverFeedState(
                shelves = shelves,
                isLoading = false,
                isRefreshing = false,
                isOffline = false,
                lastUpdatedMs = ts,
            )
        }
    }
}
