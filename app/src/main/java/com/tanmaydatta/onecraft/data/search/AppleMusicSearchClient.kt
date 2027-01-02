package com.tanmaydatta.onecraft.data.search

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AppleMusicTrack(
    val trackId: Long,
    val trackName: String,
    val artistName: String,
    val collectionName: String,
    val artworkUrl100: String,
    val artworkUrl600: String,
    val trackTimeMillis: Long,
    val previewUrl: String,
    val trackViewUrl: String,
)

/**
 * Public, no-key iTunes Search API client for the "Apple Music" Search tab.
 * Includes a lightweight country fallback so regional tracks appear naturally.
 */
object AppleMusicSearchClient {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    suspend fun searchSongs(
        query: String,
        countryCode: String? = null,
        limit: Int = 25,
    ): Result<List<AppleMusicTrack>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())
        runCatching {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val region = (countryCode?.takeIf { it.length == 2 }
                ?: Locale.getDefault().country.takeIf { it.length == 2 }
                ?: "IN").uppercase(Locale.US)
            val url = "https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=$limit&country=$region"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "OneCraft/1.0 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Apple Music search returned HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                parseResults(body)
            }
        }
    }

    internal fun parseResults(jsonBody: String): List<AppleMusicTrack> {
        if (jsonBody.isBlank()) return emptyList()
        val root = JSONObject(jsonBody)
        val arr = root.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<AppleMusicTrack>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val trackName = o.optString("trackName").trim()
            if (trackName.isEmpty()) continue
            val art100 = o.optString("artworkUrl100").trim()
            val art600 = art100.replace("100x100bb", "600x600bb")
                .replace("100x100", "600x600")
            out += AppleMusicTrack(
                trackId = o.optLong("trackId", i.toLong()),
                trackName = trackName,
                artistName = o.optString("artistName").trim().ifEmpty { "Unknown Artist" },
                collectionName = o.optString("collectionName").trim(),
                artworkUrl100 = art100,
                artworkUrl600 = art600.ifBlank { art100 },
                trackTimeMillis = o.optLong("trackTimeMillis", 0L),
                previewUrl = o.optString("previewUrl").trim(),
                trackViewUrl = o.optString("trackViewUrl").trim(),
            )
        }
        return out
    }
}

/**
 * Local file-backed recent Google search queries (`filesDir/google_search_history.json`).
 * Zero Room migrations, zero Firebase.
 */
object LocalGoogleSearchHistoryStore {
    private const val FILE_NAME = "google_search_history.json"
    private const val MAX_ITEMS = 12

    fun load(context: Context): List<String> = runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf(String::isNotEmpty) }
    }.getOrDefault(emptyList())

    fun add(context: Context, query: String): List<String> {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return load(context)
        val next = (listOf(cleaned) + load(context).filterNot { it.equals(cleaned, ignoreCase = true) })
            .take(MAX_ITEMS)
        save(context, next)
        return next
    }

    fun remove(context: Context, query: String): List<String> {
        val next = load(context).filterNot { it.equals(query, ignoreCase = true) }
        save(context, next)
        return next
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }

    private fun save(context: Context, items: List<String>) {
        runCatching {
            val arr = JSONArray()
            items.forEach { arr.put(it) }
            val file = File(context.filesDir, FILE_NAME)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString())
                tmp.delete()
            }
        }
    }

    fun buildGoogleSearchUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return "https://www.google.com/search?q=$encoded"
    }
}
