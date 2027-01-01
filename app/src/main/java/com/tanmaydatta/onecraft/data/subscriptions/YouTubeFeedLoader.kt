package com.tanmaydatta.onecraft.data.subscriptions

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.Locale

/**
 * Fetches latest videos for subscribed YouTube channels using the existing NewPipeExtractor
 * dependency — zero new libraries, zero Room tables.
 */
object YouTubeFeedLoader {
    private const val MAX_CHANNELS_PER_REFRESH = 12
    private const val MAX_VIDEOS_PER_CHANNEL = 6
    private const val PER_CHANNEL_TIMEOUT_MS = 10_000L

    private val musicTitleHints = listOf(
        "official music video", "official video", "music video", "lyric video",
        "lyrics", "official audio", "ft.", "feat.", "visualizer", "vevo",
    )

    suspend fun refreshFeedForChannels(
        channels: List<SubscribedChannel>,
    ): Result<List<SubscriptionVideoItem>> = withContext(Dispatchers.IO) {
        if (channels.isEmpty()) return@withContext Result.success(emptyList())
        runCatching {
            val subset = channels.take(MAX_CHANNELS_PER_REFRESH)
            val collected = coroutineScope {
                subset.map { channel ->
                    async {
                        withTimeoutOrNull(PER_CHANNEL_TIMEOUT_MS) {
                            fetchChannelVideos(channel)
                        }.orEmpty()
                    }
                }.awaitAll().flatten()
            }
            val deduped = collected.distinctBy { it.videoUrl.ifBlank { it.id } }
            SubscriptionsJsonStore.updateFeedVideos(deduped)
            deduped
        }
    }

    /** Resolves a channel from a pasted `@handle`, YouTube channel URL, or plain channel name. */
    suspend fun resolveChannel(input: String): Result<SubscribedChannel> = withContext(Dispatchers.IO) {
        val raw = input.trim()
        if (raw.isBlank()) return@withContext Result.failure(IllegalArgumentException("Enter a channel name, @handle, or URL"))
        runCatching {
            val normalizedUrl = when {
                raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw
                raw.startsWith("@") -> "https://www.youtube.com/$raw"
                raw.startsWith("UC") && raw.length >= 20 -> "https://www.youtube.com/channel/$raw"
                else -> null
            }

            if (normalizedUrl != null) {
                val extractor = ServiceList.YouTube.getChannelExtractor(normalizedUrl)
                extractor.fetchPage()
                val avatar = extractor.avatars.maxByOrNull { it.width }?.url
                val name = extractor.name.ifBlank { raw.removePrefix("@") }
                val id = extractor.id.ifBlank { name }
                SubscribedChannel(
                    id = id,
                    name = name,
                    avatarUrl = avatar,
                    handle = if (raw.startsWith("@")) raw else normalizedUrl,
                    source = SubscribedChannel.SOURCE_LOCAL,
                )
            } else {
                val handleGuess = "@${raw.replace(" ", "")}"
                SubscribedChannel(
                    id = raw,
                    name = raw,
                    avatarUrl = null,
                    handle = null,
                    source = SubscribedChannel.SOURCE_LOCAL,
                )
            }
        }.recoverCatching {
            val display = raw.substringAfterLast('/').removePrefix("@").ifBlank { raw }
            SubscribedChannel(
                id = if (raw.startsWith("UC")) raw else display,
                name = display,
                avatarUrl = null,
                handle = if (raw.startsWith("@") || raw.startsWith("http", ignoreCase = true)) raw else null,
                source = SubscribedChannel.SOURCE_LOCAL,
            )
        }
    }

    private fun fetchChannelVideos(channel: SubscribedChannel): List<SubscriptionVideoItem> {
        return runCatching {
            val targetUrl = channel.channelUrl
            val useSearchFallback = targetUrl.contains("/results?search_query=")
            val items: List<StreamInfoItem> = if (!useSearchFallback) {
                val extractor = ServiceList.YouTube.getChannelExtractor(targetUrl)
                extractor.fetchPage()
                val firstTab = extractor.tabs.firstOrNull { tab ->
                    tab.contentFilters.any { it.equals("videos", ignoreCase = true) }
                } ?: extractor.tabs.firstOrNull()
                if (firstTab != null) {
                    val tabExt = ServiceList.YouTube.getChannelTabExtractor(firstTab)
                    tabExt.fetchPage()
                    tabExt.initialPage.items.filterIsInstance<StreamInfoItem>()
                } else {
                    emptyList()
                }
            } else {
                val search = ServiceList.YouTube.getSearchExtractor(channel.name, listOf("videos"), "")
                search.fetchPage()
                search.initialPage.items.filterIsInstance<StreamInfoItem>()
            }

            val now = System.currentTimeMillis()
            items.take(MAX_VIDEOS_PER_CHANNEL).mapNotNull { item ->
                val url = item.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = item.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val thumb = item.thumbnails.maxByOrNull { it.width }?.url
                val isLive = item.streamType == StreamType.LIVE_STREAM ||
                    item.streamType == StreamType.AUDIO_LIVE_STREAM
                val pubText = item.textualUploadDate.orEmpty()
                val lowerTitle = title.lowercase(Locale.US)
                val isMusic = musicTitleHints.any { lowerTitle.contains(it) } ||
                    channel.name.contains("VEVO", ignoreCase = true) ||
                    channel.name.contains("Music", ignoreCase = true)
                val publishedMs = estimatePublishedAtMs(pubText, now)
                SubscriptionVideoItem(
                    id = url.substringAfter("v=").substringBefore('&').ifBlank { url },
                    channelId = channel.id,
                    channelName = item.uploaderName?.ifBlank { channel.name } ?: channel.name,
                    channelAvatarUrl = channel.avatarUrl,
                    title = title,
                    thumbnailUrl = thumb,
                    durationMs = (item.duration.coerceAtLeast(0L)) * 1000L,
                    publishedText = if (isLive) "LIVE" else pubText,
                    publishedAtMs = publishedMs,
                    videoUrl = url,
                    isLive = isLive,
                    isMusicVideo = isMusic,
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun estimatePublishedAtMs(textualDate: String, nowMs: Long): Long {
        val lower = textualDate.trim().lowercase(Locale.US)
        if (lower.isBlank()) return nowMs - 7L * 24L * 3600_000L
        val num = Regex("""(\d+)""").find(lower)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 1L
        val deltaMs = when {
            lower.contains("minute") -> num * 60_000L
            lower.contains("hour") -> num * 3600_000L
            lower.contains("day") -> num * 24L * 3600_000L
            lower.contains("week") -> num * 7L * 24L * 3600_000L
            lower.contains("month") -> num * 30L * 24L * 3600_000L
            lower.contains("year") -> num * 365L * 24L * 3600_000L
            else -> 7L * 24L * 3600_000L
        }
        return (nowMs - deltaMs).coerceAtLeast(0L)
    }
}
