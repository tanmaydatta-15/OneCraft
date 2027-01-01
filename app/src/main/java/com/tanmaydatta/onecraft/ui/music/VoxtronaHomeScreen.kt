package com.tanmaydatta.onecraft.ui.music

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.data.sources.DiscoverFeedRepository
import com.tanmaydatta.onecraft.data.sources.DiscoverTrack
import com.tanmaydatta.onecraft.data.sources.RegionResolver
import com.tanmaydatta.onecraft.ui.OpenTuneBackendBridge
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import com.tanmaydatta.onecraft.ui.component.dedupeMediaTracks
import com.tanmaydatta.onecraft.ui.component.formatDuration
import com.tanmaydatta.onecraft.ui.component.resolveTrackArtworkUri
import com.tanmaydatta.onecraft.ui.player.formatVideoDisplayTitle
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.launch
import java.util.Locale

private enum class HomeShelfId(val label: String) {
    TOP_PICKS("Top Picks"),
    RECENTS("Recently Played"),
    MUSIC_VIDEOS("Music Videos"),
    SONG_MIXES("Song Mixes"),
    REGIONAL_CHARTS("Regional Charts"),
    NEW_RELEASES("New Releases"),
}

private val HomeMoods = listOf("All", "Relax", "Sleep", "Energize", "Feel good", "Workout")

private val EditorialGradients = listOf(
    listOf(Color(0xFF0A84FF), Color(0xFF0B2545)),
    listOf(Color(0xFF30D158), Color(0xFF0E3B20)),
    listOf(Color(0xFFFF9F0A), Color(0xFF4D2900)),
    listOf(Color(0xFFBF5AF2), Color(0xFF2D1142)),
    listOf(Color(0xFF64D2FF), Color(0xFF103647)),
    listOf(Color(0xFFFF375F), Color(0xFF4A0D18)),
)

private val YouTubeHomeChips = listOf("All", "Videos", "Music", "Live", "Downloaded", "New to you")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoxtronaHomeScreen(
    tracks: List<MediaTrack>,
    contentPadding: PaddingValues,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onOpenDownloader: () -> Unit,
    onOpenPdf: () -> Unit,
    onOpenSettings: () -> Unit,
    onScanLocalMedia: () -> Unit,
    onOpenSearch: () -> Unit = {},
    activeDownloadsCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val compactHeader by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24 }
    }

    val homePrefs = remember(context) {
        context.getSharedPreferences("onecraft_home_prefs", android.content.Context.MODE_PRIVATE)
    }
    var selectedMood by rememberSaveable { mutableStateOf("All") }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var shelfOrder by remember {
        mutableStateOf(loadPersistedShelfOrder(homePrefs))
    }
    var hiddenShelves by remember {
        mutableStateOf(loadPersistedHiddenShelves(homePrefs))
    }

    LaunchedEffect(shelfOrder) {
        homePrefs.edit().putString("shelf_order", shelfOrder.joinToString(",") { it.name }).apply()
    }
    LaunchedEffect(hiddenShelves) {
        homePrefs.edit().putString("hidden_shelves", hiddenShelves.joinToString(",") { it.name }).apply()
    }

    val discoverState by DiscoverFeedRepository.state.collectAsState()
    val regionCode = remember(discoverState.lastUpdatedMs, discoverState.shelves.size) {
        RegionResolver.resolve(context)
    }
    val regionLabel = remember(regionCode) { RegionResolver.labelFor(regionCode) }
    val downloadedKeys = remember(tracks) { OpenTuneBackendBridge.downloadedTrackKeys() }

    val subSnapshot by com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsJsonStore.state.collectAsState()

    LaunchedEffect(Unit) {
        DiscoverFeedRepository.init(context)
        DiscoverFeedRepository.refreshIfStale()
        com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsJsonStore.init(context)
    }

    val audioTracks = remember(tracks) {
        val base = tracks.filter { it.mediaType == MediaType.AUDIO }.ifEmpty { tracks }
        dedupeMediaTracks(base)
    }
    val videoTracks = remember(tracks) {
        dedupeMediaTracks(tracks.filter { it.mediaType == MediaType.VIDEO })
            .sortedByDescending { it.lastPlayedAt.coerceAtLeast(it.dateAdded) }
            .take(12)
    }
    val accentColor = VoxPalette.Accent
    val editorialGradients = remember(accentColor) {
        listOf(listOf(accentColor, lerp(accentColor, Color.Black, 0.72f))) + EditorialGradients.dropLast(1)
    }
    val moodFiltered = remember(audioTracks, selectedMood) {
        if (selectedMood == "All") audioTracks
        else {
            val hits = audioTracks.filter {
                it.moodTag.equals(selectedMood, ignoreCase = true) ||
                    it.genre.contains(selectedMood, ignoreCase = true)
            }
            hits.ifEmpty { audioTracks }
        }
    }

    val topPicks = remember(moodFiltered) {
        moodFiltered.sortedByDescending { it.playCount * 3 + if (it.isLiked) 5 else 0 }.take(10)
    }
    val recents = remember(moodFiltered) {
        moodFiltered.filter { it.lastPlayedAt > 0L }.sortedByDescending { it.lastPlayedAt }.take(12)
            .ifEmpty { moodFiltered.sortedByDescending { it.dateAdded }.take(10) }
    }
    val songMixes = remember(moodFiltered, editorialGradients) {
        val grouped = moodFiltered.groupBy { it.genre.ifBlank { it.moodTag.ifBlank { "Daily Mix" } } }
        grouped.entries.take(6).mapIndexed { idx, (name, group) ->
            Triple(name, group, editorialGradients[idx % editorialGradients.size])
        }
    }
    val newReleases = remember(moodFiltered) {
        moodFiltered.sortedByDescending { it.dateAdded }.take(12)
    }

    val onRefresh: () -> Unit = {
        onScanLocalMedia()
        scope.launch {
            DiscoverFeedRepository.refresh(force = true)
        }
    }

    val youtubeFeedVideos = remember(subSnapshot.videos, videoTracks, selectedMood, discoverState.shelves) {
        val localAsFeed = videoTracks.map { tr ->
            com.tanmaydatta.onecraft.data.subscriptions.SubscriptionVideoItem(
                id = "local_${tr.id}",
                channelId = tr.artist,
                channelName = cleanArtistLabel(tr),
                title = formatVideoDisplayTitle(tr.title),
                videoUrl = tr.uriString,
                thumbnailUrl = tr.artworkUriString ?: tr.uriString,
                durationMs = tr.durationMs,
                publishedAtMs = tr.lastPlayedAt.coerceAtLeast(tr.dateAdded),
                publishedText = formatRelativeTimeAgo(tr.lastPlayedAt.coerceAtLeast(tr.dateAdded)),
                isMusicVideo = tr.genre.contains("music", ignoreCase = true),
            )
        }
        val combined = when (selectedMood) {
            "Videos" -> (subSnapshot.videos.filter { !it.isLive && !it.isMusicVideo } + localAsFeed)
            "Live" -> subSnapshot.videos.filter { it.isLive }
            "Downloaded" -> localAsFeed
            "Music" -> subSnapshot.videos.filter { it.isMusicVideo }
            "New to you" -> (subSnapshot.videos.sortedByDescending { it.publishedAtMs } + localAsFeed)
            else -> (subSnapshot.videos + localAsFeed)
        }
        combined.distinctBy { it.videoUrl.ifBlank { it.id } }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("vox_home_screen"),
    ) {
        PullToRefreshBox(
            isRefreshing = discoverState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = 88.dp,
                    bottom = contentPadding.calculateBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // YouTube-style 8dp rounded-rectangle filter chips
                item(key = "mood_chips") {
                    YouTubeChipRow(
                        chips = YouTubeHomeChips,
                        selectedChip = selectedMood,
                        onSelect = { selectedMood = it },
                        testTagPrefix = "home_mood",
                    )
                }

                // Full-width edge-to-edge 16:9 YouTube-style video feed
                if (youtubeFeedVideos.isNotEmpty() && selectedMood != "Music") {
                    items(youtubeFeedVideos, key = { "yt_home_${it.id}_${it.videoUrl}" }) { video ->
                        val localMatch = videoTracks.firstOrNull { "local_${it.id}" == video.id }
                        val meta = listOfNotNull(
                            video.channelName.takeIf { it.isNotBlank() },
                            video.publishedText.takeIf { it.isNotBlank() && !video.isLive }
                                ?: formatRelativeTimeAgo(video.publishedAtMs).takeIf { it.isNotBlank() && !video.isLive },
                            if (video.isMusicVideo) "Music Video" else null,
                        ).joinToString(" · ")
                        YouTubeFeedVideoCard(
                            title = video.title,
                            channelName = video.channelName,
                            metadataLine = meta,
                            thumbnailUrl = video.thumbnailUrl,
                            avatarUrl = video.channelAvatarUrl,
                            durationLabel = formatDuration(video.durationMs),
                            isLive = video.isLive,
                            onClick = {
                                if (localMatch != null) {
                                    onPlayTrack(localMatch, videoTracks)
                                } else {
                                    onOpenDownloader()
                                }
                            },
                            onDownload = if (localMatch == null) onOpenDownloader else null,
                            testTag = "yt_home_card_${video.id.hashCode()}",
                        )
                    }
                }

                // Dynamic ordered shelves (Music, Regional Charts, Top Picks, etc.)
                shelfOrder.filterNot { it in hiddenShelves }.forEach { shelfId ->
                    when (shelfId) {
                        HomeShelfId.TOP_PICKS -> item(key = "shelf_top_picks") {
                            if (topPicks.isEmpty()) {
                                EmptyLibraryHeroCard(
                                    onScanLocalMedia = onScanLocalMedia,
                                    onOpenDownloader = onOpenDownloader,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VoxSectionHeader(title = "Top Picks for You")
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 18.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(topPicks, key = { "tp_${it.id}" }) { track ->
                                            val grad = editorialGradients[(track.id.hashCode().and(0x7fffffff)) % editorialGradients.size]
                                            TopPickEditorialCard(
                                                track = track,
                                                gradient = grad,
                                                onClick = { onPlayTrack(track, topPicks) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HomeShelfId.RECENTS -> if (recents.isNotEmpty()) {
                            item(key = "shelf_recents") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VoxSectionHeader(title = "Recently Played")
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 18.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(recents, key = { "rec_${it.id}" }) { track ->
                                            SquareTrackCard(
                                                track = track,
                                                onClick = { onPlayTrack(track, recents) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HomeShelfId.MUSIC_VIDEOS -> if (videoTracks.isNotEmpty()) {
                            item(key = "shelf_music_videos") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VoxSectionHeader(title = "Music Videos")
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 18.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(videoTracks, key = { "mv_${it.id}" }) { track ->
                                            MusicVideoWideCard(
                                                track = track,
                                                onClick = { onPlayTrack(track, videoTracks) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HomeShelfId.SONG_MIXES -> if (songMixes.isNotEmpty()) {
                            item(key = "shelf_song_mixes") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VoxSectionHeader(title = "Song Mixes", subtitle = "Built from your library")
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 18.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(songMixes, key = { "mix_${it.first}" }) { (name, group, grad) ->
                                            MixStationCard(
                                                title = "$name Mix",
                                                subtitle = "${group.size} tracks",
                                                artworkUri = group.firstOrNull()?.artworkUriString,
                                                gradient = grad,
                                                onClick = {
                                                    val shuffled = group.shuffled()
                                                    shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HomeShelfId.REGIONAL_CHARTS -> item(key = "shelf_regional_charts") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                VoxSectionHeader(
                                    title = "Regional Charts",
                                    subtitle = "$regionLabel • Live public charts",
                                )
                                if (discoverState.shelves.isEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = VoxPalette.Card,
                                        border = BorderStroke(0.5.dp, VoxPalette.Divider),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (discoverState.isOffline) Icons.Rounded.CloudOff else Icons.Rounded.Public,
                                                contentDescription = null,
                                                tint = VoxPalette.Accent,
                                                modifier = Modifier.size(24.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (discoverState.isOffline) "Offline — couldn't load charts" else "Loading $regionLabel charts…",
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = VoxPalette.TextPrimary,
                                                )
                                                Text(
                                                    text = "Pull down or tap Retry to refresh.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = VoxPalette.TextSecondary,
                                                )
                                            }
                                            FilledTonalButton(
                                                onClick = { scope.launch { DiscoverFeedRepository.refresh(force = true) } },
                                                shape = CircleShape,
                                                colors = ButtonDefaults.filledTonalButtonColors(
                                                    containerColor = VoxPalette.CardHigh,
                                                    contentColor = VoxPalette.TextPrimary,
                                                ),
                                            ) {
                                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Retry")
                                            }
                                        }
                                    }
                                } else {
                                    discoverState.shelves.forEach { shelf ->
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = shelf.title,
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = VoxPalette.TextSecondary,
                                                modifier = Modifier.padding(horizontal = 18.dp),
                                            )
                                            LazyRow(
                                                contentPadding = PaddingValues(horizontal = 18.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                items(shelf.tracks.take(15), key = { "${shelf.id}_${it.id}" }) { dt ->
                                                    val key = "${dt.title.trim().lowercase(Locale.US)}|${dt.artist.trim().lowercase(Locale.US)}"
                                                    DiscoverChartCard(
                                                        track = dt,
                                                        isDownloaded = key in downloadedKeys,
                                                        onPlay = { OpenTuneBackendBridge.playDiscoverTrack(dt) },
                                                        onDownload = { OpenTuneBackendBridge.downloadDiscoverTrack(dt) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HomeShelfId.NEW_RELEASES -> if (newReleases.isNotEmpty()) {
                            item(key = "shelf_new_releases") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VoxSectionHeader(title = "New Releases")
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 18.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(newReleases, key = { "new_${it.id}" }) { track ->
                                            SquareTrackCard(
                                                track = track,
                                                onClick = { onPlayTrack(track, newReleases) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Translucent frosted YouTube-style 56dp top bar floating over scrolling feed
        YouTubeTopBar(
            onSearch = onOpenSearch,
            onOpenDownloads = onOpenDownloader,
            activeDownloadsCount = activeDownloadsCount,
            scrolled = compactHeader,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }

    if (showCustomizeSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCustomizeSheet = false },
            sheetState = sheetState,
            containerColor = VoxPalette.Card,
            contentColor = VoxPalette.TextPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Customize Home",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = VoxPalette.TextPrimary,
                        )
                        Text(
                            text = "Saved automatically on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VoxPalette.TextSecondary,
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            shelfOrder = HomeShelfId.entries.toList()
                            hiddenShelves = emptySet()
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = VoxPalette.CardHigh,
                            contentColor = VoxPalette.TextPrimary,
                        ),
                    ) {
                        Text("Reset")
                    }
                }
                Spacer(Modifier.height(6.dp))
                shelfOrder.forEachIndexed { idx, shelf ->
                    val visible = shelf !in hiddenShelves
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(VoxPalette.CardHigh)
                            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = shelf.label,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = VoxPalette.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            enabled = idx > 0,
                            onClick = {
                                val mutable = shelfOrder.toMutableList()
                                val item = mutable.removeAt(idx)
                                mutable.add(idx - 1, item)
                                shelfOrder = mutable
                            },
                        ) {
                            Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = "Move up",
                                tint = if (idx > 0) VoxPalette.TextPrimary else VoxPalette.TextTertiary,
                            )
                        }
                        IconButton(
                            enabled = idx < shelfOrder.lastIndex,
                            onClick = {
                                val mutable = shelfOrder.toMutableList()
                                val item = mutable.removeAt(idx)
                                mutable.add(idx + 1, item)
                                shelfOrder = mutable
                            },
                        ) {
                            Icon(
                                Icons.Rounded.ArrowDownward,
                                contentDescription = "Move down",
                                tint = if (idx < shelfOrder.lastIndex) VoxPalette.TextPrimary else VoxPalette.TextTertiary,
                            )
                        }
                        Switch(
                            checked = visible,
                            onCheckedChange = { checked ->
                                hiddenShelves = if (checked) hiddenShelves - shelf else hiddenShelves + shelf
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = VoxPalette.Accent),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopPickEditorialCard(
    track: MediaTrack,
    gradient: List<Color>,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(196.dp)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = track.moodTag.ifBlank { "FEATURED" }.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            ),
            color = VoxPalette.TextSecondary,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(gradient)),
        ) {
            VoxArtwork(
                artworkUri = resolveTrackArtworkUri(track),
                artworkResId = track.artworkResId,
                contentDescription = track.title,
                cornerRadius = 16.dp,
                fallbackGradient = gradient,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.45f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.88f),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(14.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = cleanArtistLabel(track),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun SquareTrackCard(
    track: MediaTrack,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(132.dp)
            .clickable(onClick = onClick),
    ) {
        VoxArtwork(
            artworkUri = resolveTrackArtworkUri(track),
            artworkResId = track.artworkResId,
            contentDescription = track.title,
            size = 132.dp,
            cornerRadius = 14.dp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = VoxPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = cleanArtistLabel(track),
            style = MaterialTheme.typography.bodySmall,
            color = VoxPalette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MusicVideoWideCard(
    track: MediaTrack,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(236.dp)
            .clickable(onClick = onClick)
            .testTag("home_video_card_${track.id}"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp)),
        ) {
            VoxArtwork(
                artworkUri = track.artworkUriString,
                artworkResId = track.artworkResId,
                contentDescription = track.title,
                cornerRadius = 14.dp,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.55f),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.52f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play video",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
            if (track.durationMs > 0L) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                ) {
                    Text(
                        text = formatDuration(track.durationMs),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = formatVideoDisplayTitle(track.title),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = VoxPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = cleanArtistLabel(track),
            style = MaterialTheme.typography.bodySmall,
            color = VoxPalette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MixStationCard(
    title: String,
    subtitle: String,
    artworkUri: String?,
    gradient: List<Color>,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(154.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .size(154.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(gradient)),
        ) {
            VoxArtwork(
                artworkUri = artworkUri,
                contentDescription = title,
                size = 154.dp,
                cornerRadius = 16.dp,
                fallbackGradient = gradient,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.3f to gradient.first().copy(alpha = 0.25f),
                            1f to Color.Black.copy(alpha = 0.8f),
                        ),
                    ),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = VoxPalette.TextSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun DiscoverChartCard(
    track: DiscoverTrack,
    isDownloaded: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = VoxPalette.Card,
        border = BorderStroke(0.5.dp, VoxPalette.Divider),
        modifier = Modifier
            .width(152.dp)
            .clickable(onClick = onPlay),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                VoxArtwork(
                    artworkUri = track.artworkUrl,
                    contentDescription = track.title,
                    cornerRadius = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                )
                IconButton(
                    onClick = onDownload,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (isDownloaded) Color(0xFF30D158) else Color.Black.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isDownloaded) Icons.Rounded.Check else Icons.Rounded.Download,
                            contentDescription = if (isDownloaded) "Downloaded" else "Download Opus",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = VoxPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = VoxPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyLibraryHeroCard(
    onScanLocalMedia: () -> Unit,
    onOpenDownloader: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = VoxPalette.Card,
        border = BorderStroke(0.5.dp, VoxPalette.Divider),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = VoxPalette.Accent,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = "Your music lives here",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = VoxPalette.TextPrimary,
            )
            Text(
                text = "Scan local songs on your device or grab Opus/M4A tracks from the Downloader.",
                style = MaterialTheme.typography.bodyMedium,
                color = VoxPalette.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onScanLocalMedia,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VoxPalette.Accent,
                        contentColor = VoxPalette.OnAccent,
                    ),
                ) {
                    Text("Scan Device")
                }
                FilledTonalButton(
                    onClick = onOpenDownloader,
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = VoxPalette.CardHigh,
                        contentColor = VoxPalette.TextPrimary,
                    ),
                ) {
                    Text("Downloader")
                }
            }
        }
    }
}

private val DefaultMusicHomeShelfOrder = listOf(
    HomeShelfId.TOP_PICKS,
    HomeShelfId.RECENTS,
    HomeShelfId.NEW_RELEASES,
    HomeShelfId.REGIONAL_CHARTS,
    HomeShelfId.SONG_MIXES,
    HomeShelfId.MUSIC_VIDEOS,
)

private fun loadPersistedShelfOrder(prefs: android.content.SharedPreferences): List<HomeShelfId> {
    val raw = prefs.getString("shelf_order", null) ?: return DefaultMusicHomeShelfOrder
    val parsed = raw.split(",")
        .mapNotNull { name ->
            HomeShelfId.entries.firstOrNull { it.name == name.trim() }
        }
        .distinct()
    val missing = DefaultMusicHomeShelfOrder.filterNot { it in parsed }
    return if (parsed.isEmpty()) DefaultMusicHomeShelfOrder else parsed + missing
}

private fun loadPersistedHiddenShelves(prefs: android.content.SharedPreferences): Set<HomeShelfId> {
    val raw = prefs.getString("hidden_shelves", null) ?: return setOf(HomeShelfId.MUSIC_VIDEOS)
    return raw.split(",")
        .mapNotNull { name ->
            HomeShelfId.entries.firstOrNull { it.name == name.trim() }
        }
        .toSet()
}



