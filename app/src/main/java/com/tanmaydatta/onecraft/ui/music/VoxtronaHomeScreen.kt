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
import kotlinx.coroutines.launch
import java.util.Locale

private enum class HomeShelfId(val label: String) {
    TOP_PICKS("Top Picks"),
    RECENTS("Recently Played"),
    SONG_MIXES("Song Mixes"),
    REGIONAL_CHARTS("Regional Charts"),
    NEW_RELEASES("New Releases"),
}

private val HomeMoods = listOf("All", "Relax", "Sleep", "Energize", "Feel good")

private val EditorialGradients = listOf(
    listOf(Color(0xFFFA243C), Color(0xFF4A0D18)),
    listOf(Color(0xFF0A84FF), Color(0xFF0B2545)),
    listOf(Color(0xFF30D158), Color(0xFF0E3B20)),
    listOf(Color(0xFFFF9F0A), Color(0xFF4D2900)),
    listOf(Color(0xFFBF5AF2), Color(0xFF2D1142)),
    listOf(Color(0xFF64D2FF), Color(0xFF103647)),
)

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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val compactHeader by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 72 }
    }

    var selectedMood by rememberSaveable { mutableStateOf("All") }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var shelfOrder by remember { mutableStateOf(HomeShelfId.entries.toList()) }
    var hiddenShelves by remember { mutableStateOf(setOf<HomeShelfId>()) }

    val discoverState by DiscoverFeedRepository.state.collectAsState()
    val regionCode = remember(discoverState.lastUpdatedMs, discoverState.shelves.size) {
        RegionResolver.resolve(context)
    }
    val regionLabel = remember(regionCode) { RegionResolver.labelFor(regionCode) }
    val downloadedKeys = remember(tracks) { OpenTuneBackendBridge.downloadedTrackKeys() }

    LaunchedEffect(Unit) {
        DiscoverFeedRepository.init(context)
        DiscoverFeedRepository.refreshIfStale()
    }

    val audioTracks = remember(tracks) {
        val base = tracks.filter { it.mediaType == MediaType.AUDIO }.ifEmpty { tracks }
        dedupeHomeTracks(base)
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
    val songMixes = remember(moodFiltered) {
        val grouped = moodFiltered.groupBy { it.genre.ifBlank { it.moodTag.ifBlank { "Daily Mix" } } }
        grouped.entries.take(6).mapIndexed { idx, (name, group) ->
            Triple(name, group, EditorialGradients[idx % EditorialGradients.size])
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("vox_home_screen"),
    ) {
        VoxTopHeader(
            title = "Home",
            subtitle = if (compactHeader) null else "Listen Now • $regionLabel",
            onOpenDownloader = onOpenDownloader,
            onOpenPdf = onOpenPdf,
            onOpenSettings = onOpenSettings,
            onCustomize = { showCustomizeSheet = true },
            compact = compactHeader,
        )

        PullToRefreshBox(
            isRefreshing = discoverState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Mood filter chips
                item(key = "mood_chips") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(HomeMoods, key = { it }) { mood ->
                            val selected = mood == selectedMood
                            Surface(
                                onClick = { selectedMood = mood },
                                shape = CircleShape,
                                color = if (selected) VoxPalette.Accent else VoxPalette.Card,
                                border = BorderStroke(
                                    0.6.dp,
                                    if (selected) VoxPalette.Accent else VoxPalette.Divider,
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("home_mood_${mood.lowercase(Locale.US)}"),
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = mood,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) Color.White else VoxPalette.TextPrimary,
                                    )
                                }
                            }
                        }
                    }
                }

                // Dynamic ordered shelves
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
                                            val grad = EditorialGradients[(track.id.hashCode().and(0x7fffffff)) % EditorialGradients.size]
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
                                    actionLabel = if (discoverState.isRefreshing) "Refreshing…" else "Refresh",
                                    onAction = {
                                        scope.launch { DiscoverFeedRepository.refresh(force = true) }
                                    },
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
                                                    contentColor = Color.White,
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
                Text(
                    text = "Customize Home",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = VoxPalette.TextPrimary,
                )
                Text(
                    text = "Show, hide, or reorder shelves on Listen Now.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VoxPalette.TextSecondary,
                )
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
                                tint = if (idx > 0) Color.White else VoxPalette.TextTertiary,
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
                                tint = if (idx < shelfOrder.lastIndex) Color.White else VoxPalette.TextTertiary,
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
                artworkUri = track.artworkUriString,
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
                    text = track.artist.ifBlank { "Unknown Artist" },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.8f),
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
            .width(142.dp)
            .clickable(onClick = onClick),
    ) {
        VoxArtwork(
            artworkUri = track.artworkUriString,
            artworkResId = track.artworkResId,
            contentDescription = track.title,
            size = 142.dp,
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
            text = track.artist.ifBlank { "Local audio" },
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
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Scan Device")
                }
                FilledTonalButton(
                    onClick = onOpenDownloader,
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = VoxPalette.CardHigh,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Downloader")
                }
            }
        }
    }
}

private fun isUnknownArtist(raw: String): Boolean {
    val norm = raw.trim().lowercase(Locale.US)
    return norm.isBlank() ||
        norm == "unknown" ||
        norm == "unknown artist" ||
        norm == "<unknown>" ||
        norm == "local audio" ||
        norm == "onecraft download"
}

private fun normHomeKey(raw: String): String =
    raw.substringBeforeLast('.')
        .lowercase(Locale.US)
        .replace(Regex("""\[[^\]]*\]|\([^)]*\)"""), " ")
        .replace(Regex("""[^a-z0-9]+"""), " ")
        .trim()

private fun homeMetadataScore(t: MediaTrack): Int {
    var score = 0
    if (!isUnknownArtist(t.artist)) score += 10
    if (!t.artworkUriString.isNullOrBlank()) score += 8
    if (t.artworkResId != null) score += 4
    if (t.album.isNotBlank() && !t.album.equals("Unknown Album", ignoreCase = true)) score += 3
    if (t.playCount > 0) score += 2
    if (t.isLiked) score += 2
    return score
}

private fun dedupeHomeTracks(input: List<MediaTrack>): List<MediaTrack> {
    if (input.size <= 1) return input
    val sorted = input.sortedByDescending { homeMetadataScore(it) }
    val result = mutableListOf<MediaTrack>()
    val seenUris = HashSet<String>()
    val seenSizes = HashSet<String>()
    val seenTitleKeys = HashSet<String>()

    for (track in sorted) {
        val uriKey = track.uriString.trim().lowercase(Locale.US)
        if (uriKey.isNotBlank() && uriKey in seenUris) continue

        val sizeKey = if (track.sizeBytes > 10_000L) "${track.mediaType.name}:${track.sizeBytes}" else null
        if (sizeKey != null && sizeKey in seenSizes) continue

        val titleKey = normHomeKey(track.title)
        if (titleKey.isNotBlank() && titleKey in seenTitleKeys) continue

        if (uriKey.isNotBlank()) seenUris += uriKey
        if (sizeKey != null) seenSizes += sizeKey
        if (titleKey.isNotBlank()) seenTitleKeys += titleKey
        result += track
    }
    return result
}

