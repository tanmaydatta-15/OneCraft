package com.tanmaydatta.onecraft.ui.video

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.data.subscriptions.LocalWatchSignalsStore
import com.tanmaydatta.onecraft.data.subscriptions.SubscriptionImporter
import com.tanmaydatta.onecraft.data.subscriptions.SubscriptionVideoItem
import com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsJsonStore
import com.tanmaydatta.onecraft.data.subscriptions.YouTubeFeedLoader
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import com.tanmaydatta.onecraft.ui.component.dedupeMediaTracks
import com.tanmaydatta.onecraft.ui.component.formatDuration
import com.tanmaydatta.onecraft.ui.components.AppShellMode
import com.tanmaydatta.onecraft.ui.components.LiquidGlassStore
import com.tanmaydatta.onecraft.ui.music.ColoredInitialAvatar
import com.tanmaydatta.onecraft.ui.music.VoxPalette
import com.tanmaydatta.onecraft.ui.music.YouTubeChipRow
import com.tanmaydatta.onecraft.ui.music.YouTubeFeedVideoCard
import com.tanmaydatta.onecraft.ui.music.YouTubeTokens
import com.tanmaydatta.onecraft.ui.music.YouTubeTopBar
import com.tanmaydatta.onecraft.ui.music.formatRelativeTimeAgo
import com.tanmaydatta.onecraft.ui.player.formatVideoDisplayTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val VideoModeChips = listOf("Subscriptions", "All", "Music", "Gaming", "News", "Sports")

/**
 * Strictly Video Mode (MeeTube) home feed.
 * Zero music carousels (`Top Picks for You`, `Recently Played`, `Song Mixes`) appear here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoHomeScreen(
    tracks: List<MediaTrack>,
    contentPadding: PaddingValues,
    onToggleMode: () -> Unit,
    onPlayLocalVideo: (MediaTrack, List<MediaTrack>) -> Unit,
    onOpenVideoUrl: (String, String) -> Unit,
    onDownloadVideoUrl: (String, String) -> Unit,
    onOpenDownloader: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSearch: () -> Unit,
    onShowMessage: (String) -> Unit,
    activeDownloadsCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = VoxPalette.IsDark
    val subSnapshot by SubscriptionsJsonStore.state.collectAsState()
    val watchSignals by LocalWatchSignalsStore.state.collectAsState()
    val listState = rememberLazyListState()
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24 }
    }

    var selectedChip by rememberSaveable { mutableStateOf("All") }
    var selectedChannelId by rememberSaveable { mutableStateOf<String?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        SubscriptionsJsonStore.init(context)
        LocalWatchSignalsStore.init(context)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isRefreshing = true
            val parsedResult = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader().readText()
                    }.orEmpty()
                    SubscriptionImporter.parse(raw)
                }
            }
            parsedResult.onSuccess { parsed ->
                if (parsed.channels.isEmpty()) {
                    onShowMessage("No YouTube channels found in that JSON or OPML file")
                } else {
                    val added = SubscriptionsJsonStore.mergeChannels(parsed.channels)
                    val total = SubscriptionsJsonStore.state.value.channels.size
                    onShowMessage("Imported $added new (${parsed.formatName}) • $total channels")
                    if (added > 0) {
                        YouTubeFeedLoader.refreshFeedForChannels(SubscriptionsJsonStore.state.value.channels)
                    }
                }
            }.onFailure { err ->
                onShowMessage(err.message ?: "Failed to read subscription file")
            }
            isRefreshing = false
        }
    }

    val launchImportPicker: () -> Unit = {
        importLauncher.launch(
            arrayOf("application/json", "text/xml", "application/xml", "text/x-opml", "text/plain", "*/*")
        )
    }

    val localVideos = remember(tracks) {
        dedupeMediaTracks(tracks.filter { it.mediaType == MediaType.VIDEO })
            .sortedByDescending { it.lastPlayedAt.coerceAtLeast(it.dateAdded) }
    }

    val feedVideos = remember(subSnapshot.videos, localVideos, selectedChip, selectedChannelId, watchSignals) {
        val localAsItems = localVideos.map { tr ->
            SubscriptionVideoItem(
                id = "local_${tr.id}",
                channelId = tr.artist.ifBlank { "local_device" },
                channelName = cleanArtistLabel(tr),
                title = formatVideoDisplayTitle(tr.title),
                thumbnailUrl = tr.artworkUriString ?: tr.uriString,
                durationMs = tr.durationMs,
                publishedAtMs = tr.lastPlayedAt.coerceAtLeast(tr.dateAdded),
                publishedText = formatRelativeTimeAgo(tr.lastPlayedAt.coerceAtLeast(tr.dateAdded)),
                videoUrl = tr.uriString,
                isLive = false,
                isMusicVideo = tr.genre.contains("music", ignoreCase = true),
            )
        }
        val combined = when (selectedChip) {
            "Subscriptions" -> subSnapshot.videos.filter { video ->
                selectedChannelId == null || video.channelId.equals(selectedChannelId, ignoreCase = true)
            }
            "Music" -> (subSnapshot.videos + localAsItems).filter {
                it.isMusicVideo || it.title.contains("official", true) || it.title.contains("music", true)
            }
            "Gaming" -> (subSnapshot.videos + localAsItems).filter {
                it.title.contains("game", true) || it.title.contains("gaming", true) || it.title.contains("stream", true)
            }
            "News" -> (subSnapshot.videos + localAsItems).filter {
                it.title.contains("news", true) || it.title.contains("breaking", true) || it.title.contains("report", true)
            }
            "Sports" -> (subSnapshot.videos + localAsItems).filter {
                it.title.contains("sport", true) || it.title.contains("match", true) || it.title.contains("highlight", true)
            }
            else -> subSnapshot.videos + localAsItems
        }.distinctBy { it.videoUrl.ifBlank { it.id } }

        watchSignals.rankVideos(combined, System.currentTimeMillis())
    }

    val onRefresh: () -> Unit = {
        if (!isRefreshing && subSnapshot.channels.isNotEmpty()) {
            scope.launch {
                isRefreshing = true
                YouTubeFeedLoader.refreshFeedForChannels(subSnapshot.channels)
                    .onFailure { onShowMessage(it.message ?: "Couldn't refresh feed") }
                isRefreshing = false
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("video_home_screen"),
    ) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = 98.dp,
                    bottom = contentPadding.calculateBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item(key = "video_chip_row") {
                    YouTubeChipRow(
                        chips = VideoModeChips,
                        selectedChip = selectedChip,
                        onSelect = {
                            selectedChip = it
                            if (it != "Subscriptions") selectedChannelId = null
                        },
                        testTagPrefix = "video_chip",
                    )
                }

                // Channel quick-chips when browsing Subscriptions
                if (selectedChip == "Subscriptions" && subSnapshot.channels.isNotEmpty()) {
                    item(key = "video_sub_channels") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            item(key = "all_channels") {
                                val selected = selectedChannelId == null
                                Column(
                                    modifier = Modifier
                                        .width(56.dp)
                                        .clickable { selectedChannelId = null }
                                        .testTag("video_sub_channel_all"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) YouTubeTokens.chipActiveBg(isDark) else YouTubeTokens.chipInactiveBg(isDark)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Subscriptions,
                                            contentDescription = "All channels",
                                            tint = if (selected) YouTubeTokens.chipActiveText(isDark) else YouTubeTokens.title(isDark),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Text(
                                        text = "All",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        color = YouTubeTokens.meta(isDark),
                                        maxLines = 1,
                                    )
                                }
                            }
                            items(subSnapshot.channels, key = { "ch_${it.id}" }) { ch ->
                                val selected = selectedChannelId.equals(ch.id, ignoreCase = true)
                                Column(
                                    modifier = Modifier
                                        .width(62.dp)
                                        .clickable { selectedChannelId = if (selected) null else ch.id }
                                        .testTag("video_sub_channel_${ch.id.hashCode()}"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (selected) 2.dp else 0.dp,
                                                color = if (selected) VoxPalette.Accent else Color.Transparent,
                                                shape = CircleShape,
                                            )
                                            .padding(2.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ColoredInitialAvatar(
                                            avatarUrl = ch.avatarUrl,
                                            name = ch.name,
                                            size = 44.dp,
                                        )
                                    }
                                    Text(
                                        text = ch.name,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (selected) YouTubeTokens.title(isDark) else YouTubeTokens.meta(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                if (feedVideos.isEmpty()) {
                    item(key = "video_empty_state") {
                        VideoGuestEmptyState(
                            isSubscriptionsFilter = selectedChip == "Subscriptions",
                            onImport = launchImportPicker,
                            onOpenSearch = onOpenSearch,
                            onRefresh = onRefresh,
                            hasChannels = subSnapshot.channels.isNotEmpty(),
                        )
                    }
                } else {
                    items(feedVideos, key = { "vhome_${it.id}_${it.videoUrl}" }) { video ->
                        val localMatch = localVideos.firstOrNull { "local_${it.id}" == video.id }
                        val meta = listOfNotNull(
                            video.channelName.takeIf { it.isNotBlank() },
                            video.publishedText.takeIf { it.isNotBlank() && !video.isLive }
                                ?: formatRelativeTimeAgo(video.publishedAtMs).takeIf { it.isNotBlank() && !video.isLive },
                            if (video.isMusicVideo) "Music Video" else null,
                        ).joinToString(" · ")
                        val watched = if (localMatch != null && localMatch.lastPlayedAt > 0L && localMatch.durationMs > 0L) {
                            0.35f
                        } else {
                            0f
                        }
                        YouTubeFeedVideoCard(
                            title = video.title,
                            channelName = video.channelName,
                            metadataLine = meta,
                            thumbnailUrl = video.thumbnailUrl,
                            avatarUrl = video.channelAvatarUrl,
                            durationLabel = formatDuration(video.durationMs),
                            isLive = video.isLive,
                            watchedProgress = watched,
                            onClick = {
                                if (localMatch != null) {
                                    onPlayLocalVideo(localMatch, localVideos)
                                } else {
                                    onOpenVideoUrl(video.videoUrl, video.title)
                                }
                            },
                            onDownload = if (localMatch == null) {
                                { onDownloadVideoUrl(video.videoUrl, video.title) }
                            } else {
                                null
                            },
                            onShowLess = if (localMatch == null && video.channelId.isNotBlank()) {
                                {
                                    scope.launch {
                                        LocalWatchSignalsStore.recordSkip(
                                            channelId = video.channelId,
                                            channelName = video.channelName,
                                            topic = LocalWatchSignalsStore.inferTopicKey(video),
                                        )
                                        onShowMessage("Showing less from ${video.channelName}")
                                    }
                                }
                            } else {
                                null
                            },
                            testTag = "video_home_card_${video.id.hashCode()}",
                        )
                    }
                }
            }
        }

        YouTubeTopBar(
            onSearch = onOpenSearch,
            onOpenDownloads = onOpenDownloader,
            activeDownloadsCount = activeDownloadsCount,
            scrolled = scrolled,
            shellMode = AppShellMode.VIDEO,
            onToggleMode = onToggleMode,
            onOpenCastOrBrowser = onOpenBrowser,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun VideoGuestEmptyState(
    isSubscriptionsFilter: Boolean,
    hasChannels: Boolean,
    onImport: () -> Unit,
    onOpenSearch: () -> Unit,
    onRefresh: () -> Unit,
) {
    val isDark = VoxPalette.IsDark
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(if (isDark) Color(0xFF18181B) else Color(0xFF111113)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.OndemandVideo,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(34.dp),
            )
        }
        Text(
            text = when {
                hasChannels -> "No matching videos yet"
                isSubscriptionsFilter -> "Follow channels offline"
                else -> "Your local video feed"
            },
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = YouTubeTokens.title(isDark),
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Import NewPipe, LibreTube, or YouTube subscriptions (JSON / OPML) into local storage — zero sign-in required.",
            style = MaterialTheme.typography.bodyMedium,
            color = YouTubeTokens.meta(isDark),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = if (hasChannels) onRefresh else onImport,
            shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isDark) Color(0xFFF5F5F5) else Color(0xFF0F0F0F),
                contentColor = if (isDark) Color(0xFF0F0F0F) else Color.White,
            ),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("video_empty_primary_btn"),
        ) {
            Icon(
                imageVector = if (hasChannels) Icons.Rounded.Refresh else Icons.Rounded.FileUpload,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (hasChannels) "Refresh feed" else "Import JSON / OPML",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
        }
        Text(
            text = "Search YouTube videos",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = VoxPalette.Accent,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenSearch)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("video_empty_search_btn"),
        )
    }
}

/**
 * Vertical Shorts pager strictly inside Video Mode.
 */
@Composable
fun VideoShortsScreen(
    tracks: List<MediaTrack>,
    onPlayLocalVideo: (MediaTrack, List<MediaTrack>) -> Unit,
    onOpenVideoUrl: (String, String) -> Unit,
    onDownloadVideoUrl: (String, String) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val subSnapshot by SubscriptionsJsonStore.state.collectAsState()
    val localVideos = remember(tracks) {
        dedupeMediaTracks(tracks.filter { it.mediaType == MediaType.VIDEO })
    }
    val shortsList = remember(subSnapshot.videos, localVideos) {
        val shortSubs = subSnapshot.videos.filter { it.durationMs in 1_000L..120_000L }
            .ifEmpty { subSnapshot.videos.take(12) }
        val localAsShort = localVideos.map { tr ->
            SubscriptionVideoItem(
                id = "local_${tr.id}",
                channelId = tr.artist,
                channelName = cleanArtistLabel(tr),
                title = formatVideoDisplayTitle(tr.title),
                thumbnailUrl = tr.artworkUriString ?: tr.uriString,
                durationMs = tr.durationMs,
                videoUrl = tr.uriString,
            )
        }
        (shortSubs + localAsShort).distinctBy { it.videoUrl.ifBlank { it.id } }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("video_shorts_screen"),
    ) {
        if (shortsList.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "No Shorts cached yet",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                )
                Text(
                    text = "Import subscriptions or search videos to watch clips here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = onOpenSearch,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("shorts_search_btn"),
                ) {
                    Text("Search videos")
                }
            }
        } else {
            val pagerState = rememberPagerState(pageCount = { shortsList.size })
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val item = shortsList[page]
                val localMatch = localVideos.firstOrNull { "local_${it.id}" == item.id }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable {
                            if (localMatch != null) onPlayLocalVideo(localMatch, localVideos)
                            else onOpenVideoUrl(item.videoUrl, item.title)
                        },
                ) {
                    if (!item.thumbnailUrl.isNullOrBlank()) {
                        SubcomposeAsyncImage(
                            model = item.thumbnailUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.35f),
                                    0.45f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.85f),
                                )
                            ),
                    )
                    // Center play badge
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.46f))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play short",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    // Bottom overlay
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 14.dp, bottom = 122.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ColoredInitialAvatar(
                                    avatarUrl = item.channelAvatarUrl,
                                    name = item.channelName.ifBlank { "Channel" },
                                    size = 32.dp,
                                )
                                Text(
                                    text = item.channelName.ifBlank { "Local clip" },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val dur = formatDuration(item.durationMs)
                            if (dur != "0:00") {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.Black.copy(alpha = 0.65f),
                                ) {
                                    Text(
                                        text = dur,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        if (localMatch == null) {
                            IconButton(
                                onClick = { onDownloadVideoUrl(item.videoUrl, item.title) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .testTag("shorts_download_btn_${item.id.hashCode()}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Download clip",
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Shorts label
        Text(
            text = "Shorts",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = Color.White,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        )
    }
}

private data class YouGridTile(
    val label: String,
    val icon: ImageVector,
    val tint: Color? = null,
    val onClick: () -> Unit,
    val testTag: String,
)

/**
 * MeeTube-style Video Mode `You` tab:
 * - 56dp circular avatar + `Local`
 * - Side-by-side capsule pills (`Accounts`, `Settings`, 44dp height, 22dp radius)
 * - `History >` horizontal preview strip
 * - Library 4-column rounded square tile grid (`20dp` radius, `12dp` gap)
 * - Explore & Tools 4-column grid (including PDF Reader, Trim & Ringtone, Voice Memo, Driving Mode, Browser, Music Mode)
 */
@Composable
fun VideoYouScreen(
    tracks: List<MediaTrack>,
    contentPadding: PaddingValues,
    onPlayLocalVideo: (MediaTrack, List<MediaTrack>) -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenLiked: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenLocalDevice: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenPdf: () -> Unit,
    onOpenRingtoneTrimmer: () -> Unit,
    onOpenVoiceMemo: () -> Unit,
    onOpenDrivingMode: () -> Unit,
    onOpenBackupRestore: () -> Unit,
    onOpenMaintenance: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onSwitchToMusicMode: () -> Unit,
    onShowMessage: (String) -> Unit,
    activeDownloadsCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val isDark = VoxPalette.IsDark
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localVideos = remember(tracks) {
        dedupeMediaTracks(tracks.filter { it.mediaType == MediaType.VIDEO })
            .sortedByDescending { it.lastPlayedAt.coerceAtLeast(it.dateAdded) }
    }
    val historyPreview = remember(localVideos) {
        localVideos.filter { it.lastPlayedAt > 0L }.ifEmpty { localVideos }.take(8)
    }

    val libraryTiles = remember(isDark) {
        listOf(
            YouGridTile("Subscriptions", Icons.Rounded.Subscriptions, Color(0xFFFF4D4D), onOpenSubscriptions, "you_tile_subscriptions"),
            YouGridTile("Downloads", Icons.Rounded.Download, Color(0xFF00A8E8), onOpenDownloads, "you_tile_downloads"),
            YouGridTile("Watch later", Icons.Rounded.Schedule, Color(0xFFFF8A3D), onOpenPlaylists, "you_tile_watch_later"),
            YouGridTile("Liked videos", Icons.Rounded.ThumbUpOffAlt, Color(0xFFFF5FA2), onOpenLiked, "you_tile_liked"),
            YouGridTile("Playlists", Icons.Rounded.PlaylistPlay, Color(0xFF8B5CF6), onOpenPlaylists, "you_tile_playlists"),
            YouGridTile("My videos", Icons.Rounded.VideoLibrary, Color(0xFF10B981), onOpenLocalDevice, "you_tile_my_videos"),
            YouGridTile("Tools", Icons.Rounded.Build, Color(0xFF6366F1), onOpenTools, "you_tile_tools"),
            YouGridTile("Offline", Icons.Rounded.CloudOff, Color(0xFF64748B), onOpenDownloads, "you_tile_offline"),
        )
    }

    val exploreAndToolsTiles = remember(isDark) {
        listOf(
            YouGridTile("Kids", Icons.Rounded.ChildCare, Color(0xFF10B981), onOpenSearch, "you_tool_kids"),
            YouGridTile("Hyped", Icons.Rounded.TrendingUp, Color(0xFFFF4D4D), onOpenSearch, "you_tool_hyped"),
            YouGridTile("Sports", Icons.Rounded.SportsSoccer, Color(0xFF00A8E8), onOpenSearch, "you_tool_sports"),
            YouGridTile("Live", Icons.Rounded.LiveTv, Color(0xFFEF4444), onOpenSubscriptions, "you_tool_live"),
            YouGridTile("PDF Reader", Icons.Rounded.PictureAsPdf, Color(0xFFFF4D4D), onOpenPdf, "you_tool_pdf"),
            YouGridTile("Trim & Ringtone", Icons.Rounded.ContentCut, Color(0xFF8B5CF6), onOpenRingtoneTrimmer, "you_tool_trim"),
            YouGridTile("Voice Memo", Icons.Rounded.Mic, Color(0xFFFF8A3D), onOpenVoiceMemo, "you_tool_voice_memo"),
            YouGridTile("Driving Mode", Icons.Rounded.DirectionsCar, Color(0xFF10B981), onOpenDrivingMode, "you_tool_driving"),
            YouGridTile("Backup", Icons.Rounded.Restore, Color(0xFF00A8E8), onOpenBackupRestore, "you_tool_backup"),
            YouGridTile("Cleanup", Icons.Rounded.CleaningServices, Color(0xFFE6B800), onOpenMaintenance, "you_tool_cleanup"),
            YouGridTile("Browser", Icons.Rounded.Language, Color(0xFF38BDF8), onOpenBrowser, "you_tool_browser"),
            YouGridTile("Music Mode", Icons.Rounded.MusicNote, Color(0xFFFF5FA2), onSwitchToMusicMode, "you_tool_music_mode"),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("video_you_screen"),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 98.dp,
                bottom = contentPadding.calculateBottomPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Profile row: 56dp avatar + Local
            item(key = "you_profile_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color(0xFF222226) else Color(0xFFE8E8EC)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = "Local profile",
                            tint = YouTubeTokens.title(isDark),
                            modifier = Modifier.size(38.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Local",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = YouTubeTokens.title(isDark),
                        )
                        Text(
                            text = "Offline-first · Zero sign-in · ${localVideos.size} local videos",
                            style = MaterialTheme.typography.bodySmall,
                            color = YouTubeTokens.meta(isDark),
                        )
                    }
                }
            }

            // Side-by-side capsule pills: Accounts & Settings (44dp visual, 48dp touch safe)
            item(key = "you_action_pills") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        onClick = { onShowMessage("Local mode active — zero cloud accounts or logins required.") },
                        shape = RoundedCornerShape(22.dp),
                        color = if (isDark) Color(0xFF18181B) else Color(0xFFF3F3F5),
                        border = BorderStroke(0.5.dp, VoxPalette.Divider),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("you_accounts_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = YouTubeTokens.title(isDark),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Accounts",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = YouTubeTokens.title(isDark),
                            )
                        }
                    }
                    Surface(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(22.dp),
                        color = if (isDark) Color(0xFF18181B) else Color(0xFFF3F3F5),
                        border = BorderStroke(0.5.dp, VoxPalette.Divider),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("you_settings_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                tint = YouTubeTokens.title(isDark),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Settings",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = YouTubeTokens.title(isDark),
                            )
                        }
                    }
                }
            }

            // History > horizontal preview strip
            item(key = "you_history_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenLocalDevice)
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = YouTubeTokens.title(isDark),
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "History",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = YouTubeTokens.title(isDark),
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open history",
                            tint = YouTubeTokens.meta(isDark),
                        )
                    }
                    if (historyPreview.isEmpty()) {
                        Text(
                            text = "Videos you watch locally appear here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = YouTubeTokens.meta(isDark),
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(historyPreview, key = { "vhist_${it.id}" }) { tr ->
                                Column(
                                    modifier = Modifier
                                        .width(156.dp)
                                        .clickable { onPlayLocalVideo(tr, localVideos) },
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(YouTubeTokens.placeholderBg(isDark)),
                                    ) {
                                        if (!tr.artworkUriString.isNullOrBlank()) {
                                            SubcomposeAsyncImage(
                                                model = tr.artworkUriString,
                                                contentDescription = tr.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        val dur = formatDuration(tr.durationMs)
                                        if (dur != "0:00") {
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = Color(0xBF000000),
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(6.dp),
                                            ) {
                                                Text(
                                                    text = dur,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = formatVideoDisplayTitle(tr.title),
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = YouTubeTokens.title(isDark),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Library 4-column rounded square tile grid (20dp radius, 12dp gap)
            item(key = "you_library_grid_header") {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = YouTubeTokens.title(isDark),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item(key = "you_library_grid") {
                FourColumnTileGrid(
                    tiles = libraryTiles,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            // Explore & Tools 4-column rounded square tile grid
            item(key = "you_explore_tools_header") {
                Text(
                    text = "Explore & Tools",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = YouTubeTokens.title(isDark),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item(key = "you_explore_tools_grid") {
                FourColumnTileGrid(
                    tiles = exploreAndToolsTiles,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        YouTubeTopBar(
            onSearch = onOpenSearch,
            onOpenDownloads = onOpenDownloads,
            activeDownloadsCount = activeDownloadsCount,
            scrolled = true,
            shellMode = AppShellMode.VIDEO,
            onToggleMode = onSwitchToMusicMode,
            onOpenCastOrBrowser = onOpenBrowser,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun FourColumnTileGrid(
    tiles: List<YouGridTile>,
    modifier: Modifier = Modifier,
) {
    val isDark = VoxPalette.IsDark
    val rows = remember(tiles) { tiles.chunked(4) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        rows.forEach { rowTiles ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowTiles.forEach { tile ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = tile.onClick)
                            .testTag(tile.testTag),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (isDark) Color(0xFF18181B) else Color(0xFFF3F3F5))
                                .border(0.5.dp, VoxPalette.Divider, RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = tile.icon,
                                contentDescription = tile.label,
                                tint = tile.tint ?: YouTubeTokens.title(isDark),
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Text(
                            text = tile.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = YouTubeTokens.title(isDark),
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(4 - rowTiles.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
