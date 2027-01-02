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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.lerp
import com.tanmaydatta.onecraft.data.model.MediaSource
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.data.model.PlaylistUi

@Composable
fun VoxtronaLibraryScreen(
    tracks: List<MediaTrack>,
    playlists: List<PlaylistUi>,
    contentPadding: PaddingValues,
    onOpenReplay: () -> Unit,
    onOpenLiked: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenLocalDevice: () -> Unit,
    onOpenArtists: () -> Unit = onOpenLocalDevice,
    onOpenAlbums: () -> Unit = onOpenLiked,
    onOpenRadio: () -> Unit = {},
    onCreatePlaylist: () -> Unit = {},
    onOpenPlaylist: (String) -> Unit,
    onOpenDownloader: () -> Unit,
    onOpenPdf: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSleepTimer: () -> Unit = {},
    onOpenBackupRestore: () -> Unit = {},
    onOpenMaintenance: () -> Unit = {},
    onOpenDrivingMode: () -> Unit = {},
    onOpenRingtoneTrimmer: () -> Unit = {},
    onOpenVoiceMemo: () -> Unit = {},
    onOpenSmartPlaylist: (SmartPlaylistItem) -> Unit = {},
    onPlayTracks: (MediaTrack, List<MediaTrack>) -> Unit,
    playlistCoverVersion: Int = 0,
    onOpenBrowser: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onToggleMode: (() -> Unit)? = null,
    activeDownloadsCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val audioTracks = remember(tracks) {
        com.tanmaydatta.onecraft.ui.component.dedupeMediaTracks(tracks.filter { it.mediaType == MediaType.AUDIO })
    }
    val likedTracks = remember(audioTracks) { audioTracks.filter { it.isLiked } }
    val downloadedTracks = remember(tracks) {
        tracks.filter { it.source == MediaSource.DOWNLOADED || it.source == MediaSource.EXPORTED }
    }
    val localTracks = remember(audioTracks) {
        audioTracks.filter { it.source == MediaSource.LOCAL || it.source == MediaSource.DOWNLOADED || it.source == MediaSource.EXPORTED }
            .ifEmpty { audioTracks }
    }
    val mostPlayed = remember(audioTracks) { audioTracks.sortedByDescending { it.playCount }.filter { it.playCount > 0 } }
    val albumsCount = remember(audioTracks) {
        audioTracks.map { it.album.trim().ifBlank { "Singles & Downloads" } }.distinct().size
    }
    val artistsCount = remember(audioTracks) {
        audioTracks.map { com.tanmaydatta.onecraft.ui.component.cleanArtistLabel(it).trim() }
            .filter { it.isNotBlank() && !it.equals("<unknown>", true) }
            .distinct()
            .size
    }
    val totalMinutes = remember(audioTracks) {
        audioTracks.sumOf {
            val plays = it.playCount.coerceAtLeast(if (it.lastPlayedAt > 0L) 1 else 0)
            it.durationMs.coerceAtLeast(0L) * plays
        } / 60_000L
    }
    val smartPlaylists = remember(audioTracks) { buildSmartPlaylists(audioTracks) }

    val historyTracks = remember(audioTracks) { audioTracks.filter { it.lastPlayedAt > 0L } }
    val cachedCount = remember(downloadedTracks, audioTracks) {
        (downloadedTracks.size + historyTracks.size).coerceAtLeast(audioTracks.count { it.playCount > 0 })
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("vox_library_screen"),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 98.dp,
                bottom = contentPadding.calculateBottomPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Music Library title + rounded Search library pill
            item(key = "lib_title_and_search") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Library",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp,
                        ),
                        color = VoxPalette.TextPrimary,
                    )
                    Surface(
                        onClick = onOpenSearch,
                        shape = RoundedCornerShape(24.dp),
                        color = VoxPalette.Card,
                        border = BorderStroke(0.5.dp, VoxPalette.Divider),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("music_library_search_pill"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = androidx.compose.material.icons.Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = VoxPalette.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Search library",
                                style = MaterialTheme.typography.bodyMedium,
                                color = VoxPalette.TextSecondary,
                            )
                        }
                    }
                }
            }

            // 2x2 rounded card grid (18dp radius): Downloads, History, Cached songs, Phone music
            item(key = "lib_2x2_grid") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BentoCompactTile(
                            title = "Downloads",
                            countText = if (activeDownloadsCount > 0) "$activeDownloadsCount active" else "${downloadedTracks.size} saved",
                            icon = Icons.Rounded.Download,
                            artworkUri = downloadedTracks.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString,
                            onClick = onOpenDownloads,
                            testTag = "music_lib_downloads_tile",
                            modifier = Modifier.weight(1f).height(76.dp),
                        )
                        BentoCompactTile(
                            title = "History",
                            countText = "${historyTracks.size} played",
                            icon = Icons.Rounded.AutoGraph,
                            artworkUri = historyTracks.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString,
                            onClick = onOpenReplay,
                            testTag = "music_lib_history_tile",
                            modifier = Modifier.weight(1f).height(76.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BentoCompactTile(
                            title = "Cached songs",
                            countText = "$cachedCount offline",
                            icon = Icons.Rounded.LibraryMusic,
                            artworkUri = mostPlayed.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString,
                            onClick = onOpenDownloads,
                            testTag = "music_lib_cached_tile",
                            modifier = Modifier.weight(1f).height(76.dp),
                        )
                        BentoCompactTile(
                            title = "Phone music",
                            countText = "${localTracks.size} tracks",
                            icon = Icons.Rounded.Smartphone,
                            artworkUri = localTracks.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString,
                            onClick = onOpenLocalDevice,
                            testTag = "music_lib_phone_music_tile",
                            modifier = Modifier.weight(1f).height(76.dp),
                        )
                    }
                }
            }

            // Playlists quick tiles: New playlist (+) & Liked music (♡) (16dp radius)
            item(key = "lib_playlist_quick_pair") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        onClick = onCreatePlaylist,
                        shape = RoundedCornerShape(16.dp),
                        color = VoxPalette.Card,
                        border = BorderStroke(0.5.dp, VoxPalette.Divider),
                        modifier = Modifier
                            .weight(1f)
                            .height(64.dp)
                            .testTag("music_lib_new_playlist_tile"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(VoxPalette.CardHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "New playlist", tint = VoxPalette.TextPrimary)
                            }
                            Text(
                                text = "New playlist",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = VoxPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Surface(
                        onClick = onOpenLiked,
                        shape = RoundedCornerShape(16.dp),
                        color = VoxPalette.Card,
                        border = BorderStroke(0.5.dp, VoxPalette.Divider),
                        modifier = Modifier
                            .weight(1f)
                            .height(64.dp)
                            .testTag("music_lib_liked_tile"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(VoxPalette.AccentSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Favorite, contentDescription = "Liked music", tint = VoxPalette.Accent)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Liked music",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = VoxPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${likedTracks.size} songs",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoxPalette.TextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // Wide top Your Listening / Replay hero card
            item(key = "lib_replay_hero") {
                Surface(
                    onClick = onOpenReplay,
                    shape = RoundedCornerShape(22.dp),
                    color = VoxPalette.Card,
                    border = BorderStroke(0.6.dp, VoxPalette.Divider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .testTag("library_replay_hero"),
                ) {
                    val accent = VoxPalette.Accent
                    val heroTint = lerp(VoxPalette.Card, accent, if (VoxPalette.IsDark) 0.22f else 0.12f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(heroTint, VoxPalette.Card),
                                ),
                            )
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoGraph,
                                contentDescription = null,
                                tint = VoxPalette.OnAccent,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Your Listening",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = VoxPalette.TextPrimary,
                            )
                            Text(
                                text = if (totalMinutes > 0L) "$totalMinutes min • Open Replay insights" else "Play music to unlock Replay stats",
                                style = MaterialTheme.typography.bodySmall,
                                color = VoxPalette.TextSecondary,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open Replay",
                            tint = VoxPalette.TextSecondary,
                        )
                    }
                }
            }

            // 2-column Bento Grid: tall Favorites (2x2 cover mosaic) + stacked Downloaded / On this device
            item(key = "lib_bento_grid") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(216.dp)
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Left tall Favorites tile
                    Surface(
                        onClick = onOpenLiked,
                        shape = RoundedCornerShape(22.dp),
                        color = VoxPalette.Accent,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("library_favorites_tile"),
                    ) {
                        val favAccent = VoxPalette.Accent
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(favAccent, lerp(favAccent, Color.Black, 0.56f)),
                                    ),
                                )
                                .padding(14.dp),
                        ) {
                            // 2x2 cover mosaic
                            Column(
                                modifier = Modifier
                                    .size(96.dp)
                                    .align(Alignment.TopStart)
                                    .clip(RoundedCornerShape(14.dp)),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    VoxArtwork(
                                        artworkUri = likedTracks.getOrNull(0)?.artworkUriString,
                                        contentDescription = "Favorite 1",
                                        cornerRadius = 0.dp,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    VoxArtwork(
                                        artworkUri = likedTracks.getOrNull(1)?.artworkUriString,
                                        contentDescription = "Favorite 2",
                                        cornerRadius = 0.dp,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                Row(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    VoxArtwork(
                                        artworkUri = likedTracks.getOrNull(2)?.artworkUriString,
                                        contentDescription = "Favorite 3",
                                        cornerRadius = 0.dp,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    VoxArtwork(
                                        artworkUri = likedTracks.getOrNull(3)?.artworkUriString,
                                        contentDescription = "Favorite 4",
                                        cornerRadius = 0.dp,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(22.dp),
                            )
                            Column(modifier = Modifier.align(Alignment.BottomStart)) {
                                Text(
                                    text = "Favorites",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = Color.White,
                                )
                                Text(
                                    text = "${likedTracks.size} ${if (likedTracks.size == 1) "song" else "songs"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }

                    // Right stacked tiles: Downloaded + On this device
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BentoCompactTile(
                            title = "Downloaded",
                            countText = "${downloadedTracks.size} saved",
                            icon = Icons.Rounded.Download,
                            artworkUri = downloadedTracks.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString,
                            onClick = onOpenDownloads,
                            testTag = "library_downloaded_tile",
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                        BentoCompactTile(
                            title = "On this device",
                            countText = "${localTracks.size} tracks",
                            icon = Icons.Rounded.Smartphone,
                            artworkUri = localTracks.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString,
                            onClick = onOpenLocalDevice,
                            testTag = "library_local_tile",
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                }
            }

            // 4-card quick row: Artists / Radio / Most played / Albums
            item(key = "lib_three_cards") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LibraryMiniTile(
                        title = "Artists",
                        count = "$artistsCount",
                        icon = Icons.Rounded.Person,
                        onClick = onOpenArtists,
                        modifier = Modifier.weight(1f).testTag("library_artists_tile"),
                    )
                    LibraryMiniTile(
                        title = "Radio",
                        count = "Stations",
                        icon = Icons.Rounded.Radio,
                        onClick = onOpenRadio,
                        modifier = Modifier.weight(1f).testTag("library_radio_tile"),
                    )
                    LibraryMiniTile(
                        title = "Top",
                        count = "${mostPlayed.size}",
                        icon = Icons.Rounded.LocalFireDepartment,
                        onClick = {
                            if (mostPlayed.isNotEmpty()) {
                                onPlayTracks(mostPlayed.first(), mostPlayed)
                            } else {
                                onOpenReplay()
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("library_most_played_tile"),
                    )
                    LibraryMiniTile(
                        title = "Albums",
                        count = "$albumsCount",
                        icon = Icons.Rounded.Album,
                        onClick = onOpenAlbums,
                        modifier = Modifier.weight(1f).testTag("library_albums_tile"),
                    )
                }
            }

            // Smart Playlists dynamic shelf
            if (smartPlaylists.isNotEmpty()) {
                item(key = "lib_smart_playlists_header") {
                    VoxSectionHeader(
                        title = "Smart Playlists",
                        subtitle = "Auto-grouped from your listening & library",
                    )
                }
                item(key = "lib_smart_playlists_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(smartPlaylists, key = { "sp_${it.kind.name}" }) { sp ->
                            SmartPlaylistTile(
                                item = sp,
                                onClick = { onOpenSmartPlaylist(sp) },
                            )
                        }
                    }
                }
            }

            // Playlists row with direct Create Playlist action
            item(key = "lib_playlists_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (playlists.isNotEmpty()) "Playlists (${playlists.size})" else "Playlists",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                        ),
                        color = VoxPalette.TextPrimary,
                    )
                    Surface(
                        onClick = onCreatePlaylist,
                        shape = CircleShape,
                        color = VoxPalette.AccentSoft,
                        border = BorderStroke(0.6.dp, VoxPalette.Accent.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("library_create_playlist_btn"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Create playlist",
                                tint = VoxPalette.Accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "New",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = VoxPalette.Accent,
                            )
                        }
                    }
                }
            }
            item(key = "lib_playlists_row") {
                if (playlists.isEmpty()) {
                    Surface(
                        onClick = onCreatePlaylist,
                        shape = RoundedCornerShape(18.dp),
                        color = VoxPalette.Card,
                        border = BorderStroke(0.5.dp, VoxPalette.Divider),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .testTag("library_empty_create_playlist_card"),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(VoxPalette.AccentSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = VoxPalette.Accent)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Create your first playlist",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = VoxPalette.TextPrimary,
                                )
                                Text(
                                    text = "Organize local and downloaded tracks in one tap",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VoxPalette.TextSecondary,
                                )
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = VoxPalette.TextSecondary)
                        }
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(playlists, key = { "pl_${it.id}" }) { pl ->
                            val customCover = remember(pl.id, playlistCoverVersion) {
                                loadCustomPlaylistCoverUri(context, pl.id)
                            }
                            Column(
                                modifier = Modifier
                                    .width(136.dp)
                                    .clickable { onOpenPlaylist(pl.id.toString()) },
                            ) {
                                VoxArtwork(
                                    artworkUri = customCover ?: pl.tracks.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString,
                                    artworkResId = pl.coverResId,
                                    contentDescription = pl.name,
                                    size = 136.dp,
                                    cornerRadius = 14.dp,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = pl.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = VoxPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${pl.tracks.size} songs",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VoxPalette.TextSecondary,
                                )
                            }
                        }
                    }
                }
            }

            // Tools section: Downloader, PDF, Backup & Sleep Timer
            item(key = "lib_tools_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Tools",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                        ),
                        color = VoxPalette.TextPrimary,
                    )
                    SleepTimerPill(
                        onClick = onOpenSleepTimer,
                        testTag = "library_sleep_timer_pill",
                    )
                }
            }
            item(key = "lib_tools_group") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = VoxPalette.Card,
                    border = BorderStroke(0.5.dp, VoxPalette.Divider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                ) {
                    Column {
                        LibraryToolRow(
                            icon = Icons.Rounded.Download,
                            title = "Downloader",
                            subtitle = "Opus, M4A, MP4 & Spotify links",
                            onClick = onOpenDownloader,
                            testTag = "library_tool_downloader",
                        )
                        HorizontalDivider(
                            color = VoxPalette.Divider,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 58.dp),
                        )
                        LibraryToolRow(
                            icon = Icons.Rounded.PictureAsPdf,
                            title = "PDF Reader",
                            subtitle = "Open, annotate & sign PDFs offline",
                            onClick = onOpenPdf,
                            testTag = "library_tool_pdf",
                        )
                        HorizontalDivider(
                            color = VoxPalette.Divider,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 58.dp),
                        )
                        LibraryToolRow(
                            icon = Icons.Rounded.LibraryMusic,
                            title = "All Downloads",
                            subtitle = "${downloadedTracks.size} saved files & active queue",
                            onClick = onOpenDownloads,
                            testTag = "library_tool_downloads",
                        )
                        HorizontalDivider(
                            color = VoxPalette.Divider,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 58.dp),
                        )
                        LibraryToolRow(
                            icon = Icons.Rounded.Restore,
                            title = "Backup & Restore",
                            subtitle = "JSON backup, M3U playlists & folder sync",
                            onClick = onOpenBackupRestore,
                            testTag = "library_tool_backup",
                        )
                        HorizontalDivider(
                            color = VoxPalette.Divider,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 58.dp),
                        )
                        LibraryToolRow(
                            icon = Icons.Rounded.CleaningServices,
                            title = "Cleanup & Maintenance",
                            subtitle = "Duplicates, missing art, lyrics & storage",
                            onClick = onOpenMaintenance,
                            testTag = "library_tool_maintenance",
                        )
                        HorizontalDivider(
                            color = VoxPalette.Divider,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 58.dp),
                        )
                        LibraryToolRow(
                            icon = Icons.Rounded.DirectionsCar,
                            title = "Driving Mode",
                            subtitle = "Big-button Bluetooth player & keep awake",
                            onClick = onOpenDrivingMode,
                            testTag = "library_tool_driving_mode",
                        )
                        HorizontalDivider(
                            color = VoxPalette.Divider,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 58.dp),
                        )
                        LibraryToolRow(
                            icon = Icons.Rounded.ContentCut,
                            title = "Trim & Ringtone",
                            subtitle = "Cut clips with fade-in/out & save ringtones",
                            onClick = onOpenRingtoneTrimmer,
                            testTag = "library_tool_trimmer",
                        )
                        HorizontalDivider(
                            color = VoxPalette.Divider,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 58.dp),
                        )
                        LibraryToolRow(
                            icon = Icons.Rounded.Mic,
                            title = "Voice Memo",
                            subtitle = "Quick AAC recorder saved to Music/OneCraft Memos",
                            onClick = onOpenVoiceMemo,
                            testTag = "library_tool_voice_memo",
                        )
                    }
                }
            }
        }

        YouTubeTopBar(
            onSearch = onOpenSearch,
            onOpenDownloads = onOpenDownloader,
            activeDownloadsCount = activeDownloadsCount,
            scrolled = true,
            shellMode = com.tanmaydatta.onecraft.ui.components.AppShellMode.MUSIC,
            onToggleMode = onToggleMode,
            onOpenCastOrBrowser = onOpenBrowser,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun BentoCompactTile(
    title: String,
    countText: String,
    icon: ImageVector,
    artworkUri: String?,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = VoxPalette.Card,
        border = BorderStroke(0.5.dp, VoxPalette.Divider),
        modifier = modifier.testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!artworkUri.isNullOrBlank()) {
                VoxArtwork(
                    artworkUri = artworkUri,
                    contentDescription = title,
                    size = 44.dp,
                    cornerRadius = 10.dp,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(VoxPalette.CardHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = VoxPalette.Accent, modifier = Modifier.size(22.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    ),
                    color = VoxPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelSmall,
                    color = VoxPalette.TextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun LibraryMiniTile(
    title: String,
    count: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = VoxPalette.Card,
        border = BorderStroke(0.5.dp, VoxPalette.Divider),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = VoxPalette.Accent, modifier = Modifier.size(20.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = VoxPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = count,
                style = MaterialTheme.typography.labelSmall,
                color = VoxPalette.TextSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LibraryToolRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(VoxPalette.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = VoxPalette.Accent, modifier = Modifier.size(19.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = VoxPalette.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VoxPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = VoxPalette.TextSecondary)
    }
}
