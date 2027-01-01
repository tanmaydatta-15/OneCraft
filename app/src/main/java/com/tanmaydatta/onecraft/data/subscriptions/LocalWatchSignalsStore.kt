package com.tanmaydatta.onecraft.data.subscriptions

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.ln

@Immutable
data class ChannelSignal(
    val opens: Int = 0,
    val totalWatchMs: Long = 0L,
    val skips: Int = 0,
    val lastWatchedMs: Long = 0L,
)

@Immutable
data class TopicSignal(
    val opens: Int = 0,
    val skips: Int = 0,
)

@Immutable
data class WatchSignalsSnapshot(
    val channels: Map<String, ChannelSignal> = emptyMap(),
    val topics: Map<String, TopicSignal> = emptyMap(),
) {
    /**
     * Lightweight, explainable local ranking score so the Subscriptions feed surfaces more
     * from channels and topics the user actually watches — zero cloud tracking.
     */
    fun scoreFor(video: SubscriptionVideoItem, nowMs: Long = System.currentTimeMillis()): Double {
        val ageHours = if (video.publishedAtMs > 0L) {
            ((nowMs - video.publishedAtMs).coerceAtLeast(0L) / 3_600_000.0)
        } else {
            168.0
        }
        val recencyScore = when {
            video.isLive -> 18.0
            ageHours <= 24.0 -> 12.0 - (ageHours * 0.2)
            ageHours <= 168.0 -> 7.0 - (ageHours / 168.0 * 3.0)
            else -> 2.0
        }

        val chKey = video.channelId.trim().lowercase(Locale.US)
        val chNameKey = video.channelName.trim().lowercase(Locale.US)
        val chSignal = channels[chKey] ?: channels[chNameKey]
        val chAffinity = if (chSignal != null) {
            val watchMinutes = (chSignal.totalWatchMs / 60_000.0).coerceAtLeast(0.0)
            (chSignal.opens * 2.2) + (ln(1.0 + watchMinutes) * 3.0) - (chSignal.skips * 1.4)
        } else 0.0

        val topicKey = LocalWatchSignalsStore.inferTopicKey(video)
        val topicSignal = topics[topicKey]
        val topicAffinity = if (topicSignal != null) {
            (topicSignal.opens * 0.8) - (topicSignal.skips * 0.5)
        } else 0.0

        return recencyScore + chAffinity + topicAffinity
    }

    fun rankVideos(
        videos: List<SubscriptionVideoItem>,
        nowMs: Long = System.currentTimeMillis(),
    ): List<SubscriptionVideoItem> {
        if (videos.size <= 1 || (channels.isEmpty() && topics.isEmpty())) return videos
        return videos.sortedWith(
            compareByDescending<SubscriptionVideoItem> { scoreFor(it, nowMs) }
                .thenByDescending { it.publishedAtMs }
        )
    }

    fun topWatchedChannelNames(limit: Int = 3): List<String> =
        channels.entries
            .filter { it.value.opens > 0 || it.value.totalWatchMs > 0L }
            .sortedByDescending { it.value.opens * 2.0 + it.value.totalWatchMs / 60_000.0 - it.value.skips }
            .take(limit)
            .map { it.key }
}

/**
 * Tiny local-only watch signals store (`context.filesDir/watch_signals.json`).
 * Zero Room migrations, zero cloud tracking, zero account dependency.
 */
object LocalWatchSignalsStore {
    const val FILE_NAME = "watch_signals.json"

    private val lock = Any()
    private var storageFile: File? = null
    private val _state = MutableStateFlow(WatchSignalsSnapshot())
    val state: StateFlow<WatchSignalsSnapshot> = _state.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (storageFile != null) return
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            storageFile = file
            _state.value = readFromFile(file)
        }
    }

    internal fun initForFile(file: File) {
        synchronized(lock) {
            storageFile = file
            _state.value = readFromFile(file)
        }
    }

    suspend fun reload() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            storageFile?.let { _state.value = readFromFile(it) }
        }
    }

    suspend fun recordOpen(
        channelId: String,
        channelName: String = "",
        topic: String = "",
        nowMs: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.IO) {
        val chKey = normalizeKey(channelId.ifBlank { channelName })
        if (chKey.isBlank()) return@withContext
        val topicKey = normalizeKey(topic)
        updateAndPersist { current ->
            val oldCh = current.channels[chKey] ?: ChannelSignal()
            val nextChannels = current.channels + (chKey to oldCh.copy(
                opens = oldCh.opens + 1,
                lastWatchedMs = nowMs,
            ))
            val nextTopics = if (topicKey.isNotBlank()) {
                val oldT = current.topics[topicKey] ?: TopicSignal()
                current.topics + (topicKey to oldT.copy(opens = oldT.opens + 1))
            } else current.topics
            current.copy(channels = nextChannels, topics = nextTopics)
        }
    }

    suspend fun recordWatchDuration(
        channelId: String,
        durationMs: Long,
        channelName: String = "",
        nowMs: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.IO) {
        if (durationMs <= 0L) return@withContext
        val chKey = normalizeKey(channelId.ifBlank { channelName })
        if (chKey.isBlank()) return@withContext
        updateAndPersist { current ->
            val oldCh = current.channels[chKey] ?: ChannelSignal()
            current.copy(
                channels = current.channels + (chKey to oldCh.copy(
                    totalWatchMs = oldCh.totalWatchMs + durationMs,
                    lastWatchedMs = nowMs,
                ))
            )
        }
    }

    suspend fun recordSkip(
        channelId: String,
        channelName: String = "",
        topic: String = "",
    ) = withContext(Dispatchers.IO) {
        val chKey = normalizeKey(channelId.ifBlank { channelName })
        if (chKey.isBlank()) return@withContext
        val topicKey = normalizeKey(topic)
        updateAndPersist { current ->
            val oldCh = current.channels[chKey] ?: ChannelSignal()
            val nextChannels = current.channels + (chKey to oldCh.copy(skips = oldCh.skips + 1))
            val nextTopics = if (topicKey.isNotBlank()) {
                val oldT = current.topics[topicKey] ?: TopicSignal()
                current.topics + (topicKey to oldT.copy(skips = oldT.skips + 1))
            } else current.topics
            current.copy(channels = nextChannels, topics = nextTopics)
        }
    }

    suspend fun resetSignals() = withContext(Dispatchers.IO) {
        updateAndPersist { WatchSignalsSnapshot() }
    }

    internal fun inferTopicKey(video: SubscriptionVideoItem): String = when {
        video.isLive -> "live"
        video.isMusicVideo -> "music"
        else -> "video"
    }

    private fun normalizeKey(raw: String): String = raw.trim().lowercase(Locale.US)

    private fun updateAndPersist(transform: (WatchSignalsSnapshot) -> WatchSignalsSnapshot) {
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            storageFile?.let { writeToFile(it, next) }
        }
    }

    private fun readFromFile(file: File): WatchSignalsSnapshot {
        if (!file.exists()) return WatchSignalsSnapshot()
        return runCatching {
            val root = JSONObject(file.readText())
            val channelsMap = mutableMapOf<String, ChannelSignal>()
            val chObj = root.optJSONObject("channels")
            if (chObj != null) {
                val keys = chObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val v = chObj.optJSONObject(key) ?: continue
                    channelsMap[key] = ChannelSignal(
                        opens = v.optInt("opens", 0),
                        totalWatchMs = v.optLong("totalWatchMs", 0L),
                        skips = v.optInt("skips", 0),
                        lastWatchedMs = v.optLong("lastWatchedMs", 0L),
                    )
                }
            }
            val topicsMap = mutableMapOf<String, TopicSignal>()
            val tObj = root.optJSONObject("topics")
            if (tObj != null) {
                val keys = tObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val v = tObj.optJSONObject(key) ?: continue
                    topicsMap[key] = TopicSignal(
                        opens = v.optInt("opens", 0),
                        skips = v.optInt("skips", 0),
                    )
                }
            }
            WatchSignalsSnapshot(channels = channelsMap, topics = topicsMap)
        }.getOrDefault(WatchSignalsSnapshot())
    }

    private fun writeToFile(file: File, snapshot: WatchSignalsSnapshot) {
        runCatching {
            file.parentFile?.mkdirs()
            val root = JSONObject()
            val chObj = JSONObject()
            snapshot.channels.forEach { (k, v) ->
                chObj.put(
                    k,
                    JSONObject().apply {
                        put("opens", v.opens)
                        put("totalWatchMs", v.totalWatchMs)
                        put("skips", v.skips)
                        put("lastWatchedMs", v.lastWatchedMs)
                    },
                )
            }
            val tObj = JSONObject()
            snapshot.topics.forEach { (k, v) ->
                tObj.put(
                    k,
                    JSONObject().apply {
                        put("opens", v.opens)
                        put("skips", v.skips)
                    },
                )
            }
            root.put("version", 1)
            root.put("channels", chObj)
            root.put("topics", tObj)
            val tmp = File(file.parentFile, ".${file.name}.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }
}
