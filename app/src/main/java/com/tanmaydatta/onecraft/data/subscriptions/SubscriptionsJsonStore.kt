package com.tanmaydatta.onecraft.data.subscriptions

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@Immutable
data class SubscribedChannel(
    val id: String,
    val name: String,
    val avatarUrl: String? = null,
    val handle: String? = null,
    val source: String = SOURCE_LOCAL,
    val addedAtMs: Long = System.currentTimeMillis(),
) {
    val channelUrl: String
        get() = when {
            !handle.isNullOrBlank() && handle.startsWith("http", ignoreCase = true) -> handle
            !handle.isNullOrBlank() -> "https://www.youtube.com/${if (handle.startsWith("@")) handle else "@$handle"}"
            id.startsWith("UC") -> "https://www.youtube.com/channel/$id"
            else -> "https://www.youtube.com/results?search_query=${id.replace(" ", "+")}"
        }

    companion object {
        const val SOURCE_LOCAL = "local"
        const val SOURCE_GOOGLE_SYNC = "google_sync"
    }
}

@Immutable
data class SubscriptionVideoItem(
    val id: String,
    val channelId: String,
    val channelName: String,
    val channelAvatarUrl: String? = null,
    val title: String,
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L,
    val publishedText: String = "",
    val publishedAtMs: Long = 0L,
    val videoUrl: String,
    val isLive: Boolean = false,
    val isMusicVideo: Boolean = false,
)

@Immutable
data class SubscriptionsSnapshot(
    val channels: List<SubscribedChannel> = emptyList(),
    val videos: List<SubscriptionVideoItem> = emptyList(),
    val lastRefreshedMs: Long = 0L,
    val browseLocallyDismissedPrompt: Boolean = false,
) {
    fun isFollowing(channelId: String, channelName: String = ""): Boolean {
        val normId = channelId.trim().lowercase()
        val normName = channelName.trim().lowercase()
        return channels.any { ch ->
            (normId.isNotBlank() && ch.id.trim().lowercase() == normId) ||
                (normName.isNotBlank() && ch.name.trim().lowercase() == normName)
        }
    }
}

/**
 * Zero-database JSON store for YouTube channel subscriptions and cached feed items.
 * Stored strictly inside `context.filesDir/subscriptions.json` — no Room tables or migrations.
 */
object SubscriptionsJsonStore {
    const val FILE_NAME = "subscriptions.json"

    private val lock = Any()
    private var storageFile: File? = null
    private val _state = MutableStateFlow(SubscriptionsSnapshot())
    val state: StateFlow<SubscriptionsSnapshot> = _state.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (storageFile != null) return
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            storageFile = file
            _state.value = readSnapshotFromFile(file)
        }
    }

    /** Test-friendly helper to point the store at a temp file in JVM unit tests. */
    internal fun initForFile(file: File) {
        synchronized(lock) {
            storageFile = file
            _state.value = readSnapshotFromFile(file)
        }
    }

    suspend fun reload() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            storageFile?.let { file ->
                _state.value = readSnapshotFromFile(file)
            }
        }
    }

    suspend fun followChannel(channel: SubscribedChannel) = withContext(Dispatchers.IO) {
        updateAndPersist { current ->
            val cleanId = channel.id.trim()
            if (cleanId.isBlank() && channel.name.isBlank()) return@updateAndPersist current
            val withoutDup = current.channels.filterNot {
                it.id.equals(cleanId, ignoreCase = true) ||
                    (channel.name.isNotBlank() && it.name.equals(channel.name.trim(), ignoreCase = true))
            }
            current.copy(channels = listOf(channel.copy(id = cleanId.ifBlank { channel.name.trim() })) + withoutDup)
        }
    }

    suspend fun unfollowChannel(channelId: String, channelName: String = "") = withContext(Dispatchers.IO) {
        updateAndPersist { current ->
            val normId = channelId.trim().lowercase()
            val normName = channelName.trim().lowercase()
            val remainingChannels = current.channels.filterNot { ch ->
                (normId.isNotBlank() && ch.id.trim().lowercase() == normId) ||
                    (normName.isNotBlank() && ch.name.trim().lowercase() == normName)
            }
            val remainingVideos = current.videos.filterNot { v ->
                (normId.isNotBlank() && v.channelId.trim().lowercase() == normId) ||
                    (normName.isNotBlank() && v.channelName.trim().lowercase() == normName)
            }
            current.copy(channels = remainingChannels, videos = remainingVideos)
        }
    }

    /** Replaces Google-synced channels while preserving locally followed channels. */
    suspend fun replaceGoogleSyncedChannels(synced: List<SubscribedChannel>) = withContext(Dispatchers.IO) {
        updateAndPersist { current ->
            val localOnly = current.channels.filter { it.source != SubscribedChannel.SOURCE_GOOGLE_SYNC }
            val syncedIds = synced.map { it.id.trim().lowercase() }.toSet()
            val merged = synced.map { it.copy(source = SubscribedChannel.SOURCE_GOOGLE_SYNC) } +
                localOnly.filterNot { it.id.trim().lowercase() in syncedIds }
            current.copy(
                channels = merged.distinctBy { it.id.trim().lowercase() },
                browseLocallyDismissedPrompt = false,
            )
        }
    }

    suspend fun updateFeedVideos(videos: List<SubscriptionVideoItem>, refreshedAtMs: Long = System.currentTimeMillis()) =
        withContext(Dispatchers.IO) {
            updateAndPersist { current ->
                current.copy(
                    videos = videos.distinctBy { it.videoUrl.ifBlank { it.id } }
                        .sortedWith(
                            compareByDescending<SubscriptionVideoItem> { it.isLive }
                                .thenByDescending { it.publishedAtMs }
                        ),
                    lastRefreshedMs = refreshedAtMs,
                )
            }
        }

    suspend fun setBrowseLocallyDismissedPrompt(dismissed: Boolean) = withContext(Dispatchers.IO) {
        updateAndPersist { it.copy(browseLocallyDismissedPrompt = dismissed) }
    }

    suspend fun clearSyncedAccountData() = withContext(Dispatchers.IO) {
        updateAndPersist { current ->
            val localChannels = current.channels.filter { it.source != SubscribedChannel.SOURCE_GOOGLE_SYNC }
            val localIds = localChannels.map { it.id.trim().lowercase() }.toSet()
            val localVideos = current.videos.filter { it.channelId.trim().lowercase() in localIds }
            current.copy(
                channels = localChannels,
                videos = localVideos,
            )
        }
    }

    private fun updateAndPersist(transform: (SubscriptionsSnapshot) -> SubscriptionsSnapshot) {
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            storageFile?.let { file -> writeSnapshotToFile(file, next) }
        }
    }

    internal fun serializeSnapshot(snapshot: SubscriptionsSnapshot): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("lastRefreshedMs", snapshot.lastRefreshedMs)
        root.put("browseLocallyDismissedPrompt", snapshot.browseLocallyDismissedPrompt)

        val chArr = JSONArray()
        snapshot.channels.forEach { ch ->
            chArr.put(
                JSONObject().apply {
                    put("id", ch.id)
                    put("name", ch.name)
                    if (!ch.avatarUrl.isNullOrBlank()) put("avatarUrl", ch.avatarUrl)
                    if (!ch.handle.isNullOrBlank()) put("handle", ch.handle)
                    put("source", ch.source)
                    put("addedAtMs", ch.addedAtMs)
                }
            )
        }
        root.put("channels", chArr)

        val vidArr = JSONArray()
        snapshot.videos.forEach { v ->
            vidArr.put(
                JSONObject().apply {
                    put("id", v.id)
                    put("channelId", v.channelId)
                    put("channelName", v.channelName)
                    if (!v.channelAvatarUrl.isNullOrBlank()) put("channelAvatarUrl", v.channelAvatarUrl)
                    put("title", v.title)
                    if (!v.thumbnailUrl.isNullOrBlank()) put("thumbnailUrl", v.thumbnailUrl)
                    put("durationMs", v.durationMs)
                    put("publishedText", v.publishedText)
                    put("publishedAtMs", v.publishedAtMs)
                    put("videoUrl", v.videoUrl)
                    put("isLive", v.isLive)
                    put("isMusicVideo", v.isMusicVideo)
                }
            )
        }
        root.put("videos", vidArr)
        return root.toString()
    }

    internal fun deserializeSnapshot(raw: String): SubscriptionsSnapshot {
        if (raw.isBlank()) return SubscriptionsSnapshot()
        return runCatching {
            val root = JSONObject(raw)
            val channels = mutableListOf<SubscribedChannel>()
            val chArr = root.optJSONArray("channels") ?: JSONArray()
            for (i in 0 until chArr.length()) {
                val obj = chArr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isBlank() && name.isBlank()) continue
                channels += SubscribedChannel(
                    id = id.ifBlank { name },
                    name = name.ifBlank { id },
                    avatarUrl = obj.optString("avatarUrl").takeIf { it.isNotBlank() },
                    handle = obj.optString("handle").takeIf { it.isNotBlank() },
                    source = obj.optString("source").ifBlank { SubscribedChannel.SOURCE_LOCAL },
                    addedAtMs = obj.optLong("addedAtMs", 0L),
                )
            }

            val videos = mutableListOf<SubscriptionVideoItem>()
            val vidArr = root.optJSONArray("videos") ?: JSONArray()
            for (i in 0 until vidArr.length()) {
                val obj = vidArr.optJSONObject(i) ?: continue
                val url = obj.optString("videoUrl").trim()
                val title = obj.optString("title").trim()
                if (url.isBlank() || title.isBlank()) continue
                videos += SubscriptionVideoItem(
                    id = obj.optString("id").ifBlank { url },
                    channelId = obj.optString("channelId"),
                    channelName = obj.optString("channelName"),
                    channelAvatarUrl = obj.optString("channelAvatarUrl").takeIf { it.isNotBlank() },
                    title = title,
                    thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                    durationMs = obj.optLong("durationMs", 0L),
                    publishedText = obj.optString("publishedText"),
                    publishedAtMs = obj.optLong("publishedAtMs", 0L),
                    videoUrl = url,
                    isLive = obj.optBoolean("isLive", false),
                    isMusicVideo = obj.optBoolean("isMusicVideo", false),
                )
            }

            SubscriptionsSnapshot(
                channels = channels,
                videos = videos,
                lastRefreshedMs = root.optLong("lastRefreshedMs", 0L),
                browseLocallyDismissedPrompt = root.optBoolean("browseLocallyDismissedPrompt", false),
            )
        }.getOrDefault(SubscriptionsSnapshot())
    }

    private fun readSnapshotFromFile(file: File): SubscriptionsSnapshot {
        if (!file.exists()) return SubscriptionsSnapshot()
        return runCatching { deserializeSnapshot(file.readText()) }.getOrDefault(SubscriptionsSnapshot())
    }

    private fun writeSnapshotToFile(file: File, snapshot: SubscriptionsSnapshot) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, ".${file.name}.tmp")
            tmp.writeText(serializeSnapshot(snapshot))
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }
}
