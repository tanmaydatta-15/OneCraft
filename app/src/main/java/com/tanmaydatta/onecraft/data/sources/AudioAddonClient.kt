package com.tanmaydatta.onecraft.data.sources

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@Immutable
data class AddonStreamResult(
    val url: String,
    val format: String = "opus",
    val bitrateKbps: Int = 160,
    val headers: Map<String, String> = emptyMap(),
)

/**
 * Optional HTTPS audio source add-on contract allowing users to plug in custom catalog/stream
 * endpoints later while keeping OneCraft's core app lean and zero-login.
 */
interface AudioAddonClient {
    val name: String
    val baseUrl: String

    suspend fun healthCheck(): Result<Boolean>
    suspend fun search(query: String, limit: Int = 15): Result<List<OnlineMusicTrack>>
    suspend fun resolveStream(trackId: String): Result<AddonStreamResult>
}

class HttpsAudioAddonClient(
    override val name: String,
    rawBaseUrl: String,
    private val apiKey: String = "",
) : AudioAddonClient {

    override val baseUrl: String = rawBaseUrl.trim().trimEnd('/')

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private fun validateHttpsBase(): String {
        val uri = runCatching { URI(baseUrl) }.getOrNull()
            ?: throw IllegalArgumentException("Invalid add-on URL.")
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            throw IllegalArgumentException("Audio add-on endpoints must use https://.")
        }
        if (uri.host.isNullOrBlank()) {
            throw IllegalArgumentException("Audio add-on URL is missing a host.")
        }
        return baseUrl
    }

    private fun requestFor(url: String): Request {
        val b = Request.Builder().url(url).header("Accept", "application/json")
        if (apiKey.isNotBlank()) b.header("Authorization", "Bearer $apiKey")
        return b.build()
    }

    override suspend fun healthCheck(): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val base = validateHttpsBase()
            client.newCall(requestFor("$base/health")).execute().use { it.isSuccessful }
        }
    }

    override suspend fun search(query: String, limit: Int): Result<List<OnlineMusicTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = validateHttpsBase()
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            client.newCall(requestFor("$base/search?q=$q&limit=${limit.coerceIn(1, 50)}")).execute().use { resp ->
                if (!resp.isSuccessful) error("Add-on HTTP ${resp.code}")
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return@use emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val title = obj.optString("title").trim()
                        if (title.isBlank()) continue
                        add(
                            OnlineMusicTrack(
                                id = obj.optString("id"),
                                title = title,
                                artist = obj.optString("artist").ifBlank { name },
                                album = obj.optString("album"),
                                artworkUrl = obj.optString("artworkUrl").takeIf { it.isNotBlank() },
                                durationMs = obj.optLong("durationMs", 0L),
                                source = MusicSourceKind.YOUTUBE_MUSIC,
                                sourceUrl = obj.optString("streamUrl").takeIf { it.startsWith("https://") } ?: "",
                            )
                        )
                    }
                }
            }
        }
    }

    override suspend fun resolveStream(trackId: String): Result<AddonStreamResult> = withContext(Dispatchers.IO) {
        runCatching {
            val base = validateHttpsBase()
            val id = URLEncoder.encode(trackId, "UTF-8")
            client.newCall(requestFor("$base/stream?id=$id")).execute().use { resp ->
                if (!resp.isSuccessful) error("Add-on stream HTTP ${resp.code}")
                val obj = JSONObject(resp.body?.string().orEmpty())
                val streamUrl = obj.optString("url")
                if (!streamUrl.startsWith("https://")) error("Add-on returned a non-HTTPS stream URL")
                AddonStreamResult(
                    url = streamUrl,
                    format = obj.optString("format", "opus"),
                    bitrateKbps = obj.optInt("bitrateKbps", 160),
                )
            }
        }
    }
}
