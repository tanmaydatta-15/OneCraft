package com.tanmaydatta.onecraft.data.sources

import com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

data class ExternalResolvedMedia(
    val directUrl: String,
    val filename: String = "",
    val isAudio: Boolean = false,
)

/**
 * Optional client for user-configured self-hosted Cobalt-compatible HTTPS JSON resolvers.
 * Keeps OneCraft completely slim without bundling yt-dlp or FFmpeg binaries.
 */
object ExternalMediaResolver {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .callTimeout(22, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun resolve(
        resolverEndpoint: String,
        targetMediaUrl: String,
        audioOnly: Boolean = false,
    ): Result<ExternalResolvedMedia> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = resolverEndpoint.trim().trimEnd('/')
            val uri = runCatching { URI(cleanBase) }.getOrNull()
                ?: throw IllegalArgumentException("Invalid External Resolver URL.")
            if (!uri.scheme.equals("https", ignoreCase = true)) {
                throw IllegalArgumentException("External Resolver URL must start with https://")
            }

            val payload = JSONObject().apply {
                put("url", targetMediaUrl.trim())
                if (audioOnly) put("downloadMode", "audio")
            }.toString()

            val request = Request.Builder()
                .url(cleanBase)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("User-Agent", "OneCraft/1.0 (Android)")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { resp ->
                PlaybackReportLogger.updateStream(
                    source = "External Resolver",
                    httpStatus = resp.code,
                    urlHost = uri.host.orEmpty(),
                )
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    PlaybackReportLogger.log("ExtResolver", "HTTP ${resp.code} from ${uri.host}", isError = true)
                    error("External resolver returned HTTP ${resp.code}")
                }
                val root = JSONObject(body)
                val direct = root.optString("url").takeIf { it.startsWith("https://") }
                    ?: root.optJSONArray("picker")?.let { arr ->
                        (0 until arr.length())
                            .mapNotNull { arr.optJSONObject(it)?.optString("url") }
                            .firstOrNull { it.startsWith("https://") }
                    }
                    ?: error(root.optString("text").ifBlank { "Resolver did not return a direct media URL." })

                val filename = root.optString("filename").orEmpty()
                PlaybackReportLogger.log("ExtResolver", "Resolved direct URL (${if (audioOnly) "audio" else "video"})")
                ExternalResolvedMedia(
                    directUrl = direct,
                    filename = filename,
                    isAudio = audioOnly || direct.lowercase().contains(".mp3") || direct.lowercase().contains(".m4a") || direct.lowercase().contains(".opus"),
                )
            }
        }
    }
}
