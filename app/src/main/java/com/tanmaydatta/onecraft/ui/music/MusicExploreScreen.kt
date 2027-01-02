package com.tanmaydatta.onecraft.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.data.sources.DiscoverFeedRepository
import com.tanmaydatta.onecraft.ui.OpenTuneBackendBridge
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import com.tanmaydatta.onecraft.ui.component.dedupeMediaTracks
import com.tanmaydatta.onecraft.ui.component.formatDuration
import com.tanmaydatta.onecraft.ui.components.AppShellMode
import kotlinx.coroutines.launch

private val ExploreMoodChips = listOf("Commute", "Feel good", "Party", "Sad", "Focus", "Sleep")

private data class MoodGenreCard(
    val title: String,
    val start: Color,
    val end: Color,
)

private val MoodsAndGenres = listOf(
    MoodGenreCard("Chill", Color(0xFF0EA5E9), Color(0xFF0C4A6E)),
    MoodGenreCard("Workout", Color(0xFFFF4D4D), Color(0xFF7F1D1D)),
    MoodGenreCard("Focus", Color(0xFF8B5CF6), Color(0xFF3B0764)),
    MoodGenreCard("Party", Color(0xFFFF8A3D), Color(0xFF7C2D12)),
    MoodGenreCard("Romance", Color(0xFFFF5FA2), Color(0xFF831843)),
    MoodGenreCard("Lo-Fi", Color(0xFF10B981), Color(0xFF064E3B)),
)

/**
 * Dedicated MeeTune-style Music Mode `Explore` screen:
 * - Mood chips (`Commute`, `Feel good`, `Party`, `Sad`, `Focus`, `Sleep`)
 * - Horizontal square album carousels (`12dp` corners)
 * - `Moods and genres` (`16dp` rounded tinted cards)
 * - `Popular episodes` compact rows (`56dp` rounded thumbs, 1-line title, meta, `⋮`)
 * - `Trending` songs list
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicExploreScreen(
    tracks: List<MediaTrack>,
    contentPadding: PaddingValues,
    onToggleMode: () -> Unit,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDownloader: () -> Unit,
    onOpenBrowser: () -> Unit,
    activeDownloadsCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = VoxPalette.IsDark
    val listState = rememberLazyListState()
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24 }
    }
    val discoverState by DiscoverFeedRepository.state.collectAsState()
    var selectedMood by rememberSaveable { mutableStateOf("Commute") }

    LaunchedEffect(Unit) {
        DiscoverFeedRepository.init(context)
        DiscoverFeedRepository.refreshIfStale()
    }

    val audioTracks = remember(tracks) {
        dedupeMediaTracks(tracks.filter { it.mediaType == MediaType.AUDIO }.ifEmpty { tracks })
    }
    val filteredTracks = remember(audioTracks, selectedMood) {
        val hits = audioTracks.filter {
            it.moodTag.contains(selectedMood, true) || it.genre.contains(selectedMood, true)
        }
        hits.ifEmpty { audioTracks }
    }
    val episodes = remember(audioTracks) {
        audioTracks.filter { it.durationMs >= 6 * 60_000L || it.genre.contains("podcast", true) }
            .ifEmpty { audioTracks.sortedByDescending { it.durationMs }.take(5) }
    }
    val trendingTracks = remember(discoverState.shelves) {
        discoverState.shelves.flatMap { it.tracks }.distinctBy { it.id }.take(12)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("music_explore_screen"),
    ) {
        PullToRefreshBox(
            isRefreshing = discoverState.isRefreshing,
            onRefresh = { scope.launch { DiscoverFeedRepository.refresh(force = true) } },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = 98.dp,
                    bottom = contentPadding.calculateBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                item(key = "explore_mood_chips") {
                    YouTubeChipRow(
                        chips = ExploreMoodChips,
                        selectedChip = selectedMood,
                        onSelect = { selectedMood = it },
                        testTagPrefix = "explore_mood",
                    )
                }

                // Horizontal square album carousel (12dp corners)
                item(key = "explore_albums_carousel") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        VoxSectionHeader(title = "New albums & singles")
                        if (filteredTracks.isEmpty()) {
                            Text(
                                text = "Add local songs or search Apple Music / YouTube to fill Explore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = YouTubeTokens.meta(isDark),
                                modifier = Modifier.padding(horizontal = 18.dp),
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(filteredTracks.take(12), key = { "exp_alb_${it.id}" }) { tr ->
                                    Column(
                                        modifier = Modifier
                                            .width(136.dp)
                                            .clickable { onPlayTrack(tr, filteredTracks) },
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        VoxArtwork(
                                            artworkUri = tr.artworkUriString,
                                            artworkResId = tr.artworkResId,
                                            contentDescription = tr.title,
                                            size = 136.dp,
                                            cornerRadius = 12.dp,
                                        )
                                        Text(
                                            text = tr.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = YouTubeTokens.title(isDark),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = cleanArtistLabel(tr),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = YouTubeTokens.meta(isDark),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Moods and genres (16dp rounded tinted cards)
                item(key = "explore_moods_genres") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        VoxSectionHeader(title = "Moods and genres")
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MoodsAndGenres.chunked(2).forEach { rowCards ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    rowCards.forEach { card ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(68.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(Brush.linearGradient(listOf(card.start, card.end)))
                                                .clickable {
                                                    selectedMood = card.title
                                                    onOpenSearch()
                                                }
                                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                                .testTag("explore_genre_${card.title.lowercase()}"),
                                        ) {
                                            Text(
                                                text = card.title,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = Color.White,
                                                modifier = Modifier.align(Alignment.BottomStart),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Popular episodes compact rows (56dp rounded thumbs, 1-line title, meta, 3-dot)
                if (episodes.isNotEmpty()) {
                    item(key = "explore_episodes_header") {
                        VoxSectionHeader(title = "Popular episodes")
                    }
                    items(episodes.take(5), key = { "exp_ep_${it.id}" }) { tr ->
                        var menuOpen by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPlayTrack(tr, episodes) }
                                .padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            VoxArtwork(
                                artworkUri = tr.artworkUriString,
                                artworkResId = tr.artworkResId,
                                contentDescription = tr.title,
                                size = 56.dp,
                                cornerRadius = 12.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = YouTubeTokens.title(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${cleanArtistLabel(tr)} · ${formatDuration(tr.durationMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YouTubeTokens.meta(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Episode options",
                                        tint = YouTubeTokens.meta(isDark),
                                    )
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Play now") },
                                        onClick = {
                                            menuOpen = false
                                            onPlayTrack(tr, episodes)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Trending songs list
                if (trendingTracks.isNotEmpty()) {
                    item(key = "explore_trending_header") {
                        VoxSectionHeader(title = "Trending")
                    }
                    items(trendingTracks, key = { "exp_trend_${it.id}" }) { dt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { OpenTuneBackendBridge.playDiscoverTrack(dt) }
                                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            VoxArtwork(
                                artworkUri = dt.artworkUrl,
                                contentDescription = dt.title,
                                size = 56.dp,
                                cornerRadius = 12.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dt.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = YouTubeTokens.title(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = dt.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YouTubeTokens.meta(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { OpenTuneBackendBridge.playDiscoverTrack(dt) }) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Play ${dt.title}",
                                    tint = YouTubeTokens.title(isDark),
                                )
                            }
                        }
                    }
                }
            }
        }

        YouTubeTopBar(
            onSearch = onOpenSearch,
            onOpenDownloads = onOpenDownloader,
            activeDownloadsCount = activeDownloadsCount,
            scrolled = scrolled,
            shellMode = AppShellMode.MUSIC,
            onToggleMode = onToggleMode,
            onOpenCastOrBrowser = onOpenBrowser,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}
