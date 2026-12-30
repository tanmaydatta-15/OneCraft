package com.tanmaydatta.onecraft.ui.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import com.tanmaydatta.onecraft.ui.component.dedupeMediaTracks
import com.tanmaydatta.onecraft.ui.component.formatDuration
import com.tanmaydatta.onecraft.ui.components.Haptics
import com.tanmaydatta.onecraft.ui.components.rememberHaptics
import java.util.Locale

private data class ArtistCollection(
    val name: String,
    val tracks: List<MediaTrack>,
    val artworkUri: String?,
    val totalDurationMs: Long,
)

private data class AlbumCollection(
    val name: String,
    val artistSubtitle: String,
    val tracks: List<MediaTrack>,
    val artworkUri: String?,
    val year: String,
    val totalDurationMs: Long,
)

@Composable
fun LibraryArtistsScreen(
    tracks: List<MediaTrack>,
    contentPadding: PaddingValues,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onPlayNext: (MediaTrack) -> Unit = {},
    onToggleLike: (MediaTrack) -> Unit = {},
    onAddToPlaylist: (MediaTrack) -> Unit = {},
    onEditTags: (MediaTrack) -> Unit = {},
    onShareTrack: (MediaTrack) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val audioTracks = remember(tracks) {
        dedupeMediaTracks(tracks.filter { it.mediaType == MediaType.AUDIO })
    }
    val artists = remember(audioTracks) {
        audioTracks
            .groupBy { track ->
                val cleaned = cleanArtistLabel(track)
                if (cleaned.isBlank() || cleaned.equals("<unknown>", true)) "Unknown Artist" else cleaned
            }
            .map { (name, items) ->
                ArtistCollection(
                    name = name,
                    tracks = items.sortedBy { it.title.lowercase(Locale.US) },
                    artworkUri = items.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString,
                    totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                )
            }
            .sortedBy { it.name.lowercase(Locale.US) }
    }

    var selectedArtistName by rememberSaveable { mutableStateOf<String?>(null) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val selectedArtist = remember(artists, selectedArtistName) {
        selectedArtistName?.let { name -> artists.firstOrNull { it.name == name } }
    }

    BackHandler {
        if (selectedArtist != null) selectedArtistName = null else onBack()
    }

    val filteredArtists = remember(artists, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) artists else artists.filter { it.name.lowercase(Locale.US).contains(q) }
    }

    if (selectedArtist != null) {
        CollectionDetailView(
            title = selectedArtist.name,
            subtitle = "${selectedArtist.tracks.size} ${if (selectedArtist.tracks.size == 1) "song" else "songs"} • ${formatTotalMinutes(selectedArtist.totalDurationMs)}",
            artworkUri = selectedArtist.artworkUri,
            isCircleArt = true,
            tracks = selectedArtist.tracks,
            contentPadding = contentPadding,
            onPlayTrack = onPlayTrack,
            onPlayNext = onPlayNext,
            onToggleLike = onToggleLike,
            onAddToPlaylist = onAddToPlaylist,
            onEditTags = onEditTags,
            onShareTrack = onShareTrack,
            onBack = { selectedArtistName = null },
            testTag = "library_artist_detail_screen",
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("library_artists_screen"),
    ) {
        CollectionHeader(
            title = "Artists",
            subtitle = "${artists.size} ${if (artists.size == 1) "artist" else "artists"} in library",
            searchOpen = searchOpen,
            searchQuery = searchQuery,
            onSearchToggle = {
                searchOpen = !searchOpen
                if (!searchOpen) searchQuery = ""
            },
            onSearchQueryChange = { searchQuery = it },
            searchPlaceholder = "Filter artists",
            onBack = onBack,
        )

        if (filteredArtists.isEmpty()) {
            EmptyCollectionState(
                icon = Icons.Rounded.Person,
                title = if (artists.isEmpty()) "No artists yet" else "No matching artists",
                message = if (artists.isEmpty()) {
                    "Scan local songs or download tracks to group them by artist."
                } else {
                    "Try a different search term."
                },
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 28.dp),
            ) {
                itemsIndexed(filteredArtists, key = { _, a -> "artist_${a.name}" }) { index, artist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedArtistName = artist.name }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .testTag("artist_row_${index}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        VoxArtwork(
                            artworkUri = artist.artworkUri,
                            contentDescription = artist.name,
                            size = 54.dp,
                            cornerRadius = 27.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = artist.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = VoxPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${artist.tracks.size} ${if (artist.tracks.size == 1) "song" else "songs"} • ${formatTotalMinutes(artist.totalDurationMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = VoxPalette.TextSecondary,
                                maxLines = 1,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open ${artist.name}",
                            tint = VoxPalette.TextTertiary,
                        )
                    }
                    if (index < filteredArtists.lastIndex) {
                        HorizontalDivider(
                            color = VoxPalette.Divider,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 86.dp, end = 18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LibraryAlbumsScreen(
    tracks: List<MediaTrack>,
    contentPadding: PaddingValues,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onPlayNext: (MediaTrack) -> Unit = {},
    onToggleLike: (MediaTrack) -> Unit = {},
    onAddToPlaylist: (MediaTrack) -> Unit = {},
    onEditTags: (MediaTrack) -> Unit = {},
    onShareTrack: (MediaTrack) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val audioTracks = remember(tracks) {
        dedupeMediaTracks(tracks.filter { it.mediaType == MediaType.AUDIO })
    }
    val albums = remember(audioTracks) {
        audioTracks
            .groupBy { track -> track.album.trim().ifBlank { "Singles & Downloads" } }
            .map { (albumName, items) ->
                val artistNames = items.map { cleanArtistLabel(it) }.filter { it.isNotBlank() }.distinct()
                val subtitle = when {
                    artistNames.isEmpty() -> "Various Artists"
                    artistNames.size == 1 -> artistNames.first()
                    else -> "${artistNames.first()} & ${artistNames.size - 1} more"
                }
                val year = items.map { it.year.trim() }.firstOrNull { it.length == 4 }.orEmpty()
                AlbumCollection(
                    name = albumName,
                    artistSubtitle = subtitle,
                    tracks = items.sortedBy {
                        it.trackNumber.substringBefore("/").trim().toIntOrNull() ?: Int.MAX_VALUE
                    },
                    artworkUri = items.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString,
                    year = year,
                    totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                )
            }
            .sortedWith(
                compareBy<AlbumCollection> { it.name == "Singles & Downloads" }
                    .thenBy { it.name.lowercase(Locale.US) },
            )
    }

    var selectedAlbumName by rememberSaveable { mutableStateOf<String?>(null) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val selectedAlbum = remember(albums, selectedAlbumName) {
        selectedAlbumName?.let { name -> albums.firstOrNull { it.name == name } }
    }

    BackHandler {
        if (selectedAlbum != null) selectedAlbumName = null else onBack()
    }

    val filteredAlbums = remember(albums, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) albums else albums.filter {
            it.name.lowercase(Locale.US).contains(q) || it.artistSubtitle.lowercase(Locale.US).contains(q)
        }
    }

    if (selectedAlbum != null) {
        val yearPart = if (selectedAlbum.year.isNotBlank()) " • ${selectedAlbum.year}" else ""
        CollectionDetailView(
            title = selectedAlbum.name,
            subtitle = "${selectedAlbum.artistSubtitle}$yearPart • ${selectedAlbum.tracks.size} ${if (selectedAlbum.tracks.size == 1) "song" else "songs"}",
            artworkUri = selectedAlbum.artworkUri,
            isCircleArt = false,
            tracks = selectedAlbum.tracks,
            contentPadding = contentPadding,
            onPlayTrack = onPlayTrack,
            onPlayNext = onPlayNext,
            onToggleLike = onToggleLike,
            onAddToPlaylist = onAddToPlaylist,
            onEditTags = onEditTags,
            onShareTrack = onShareTrack,
            onBack = { selectedAlbumName = null },
            testTag = "library_album_detail_screen",
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("library_albums_screen"),
    ) {
        CollectionHeader(
            title = "Albums",
            subtitle = "${albums.size} ${if (albums.size == 1) "album" else "albums"} in library",
            searchOpen = searchOpen,
            searchQuery = searchQuery,
            onSearchToggle = {
                searchOpen = !searchOpen
                if (!searchOpen) searchQuery = ""
            },
            onSearchQueryChange = { searchQuery = it },
            searchPlaceholder = "Filter albums or artists",
            onBack = onBack,
        )

        if (filteredAlbums.isEmpty()) {
            EmptyCollectionState(
                icon = Icons.Rounded.Album,
                title = if (albums.isEmpty()) "No albums yet" else "No matching albums",
                message = if (albums.isEmpty()) {
                    "Your downloaded and local music albums will appear here automatically."
                } else {
                    "Try a different search term."
                },
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 28.dp),
            ) {
                itemsIndexed(filteredAlbums, key = { _, a -> "album_${a.name}" }) { index, album ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedAlbumName = album.name }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .testTag("album_row_${index}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        VoxArtwork(
                            artworkUri = album.artworkUri,
                            contentDescription = album.name,
                            size = 56.dp,
                            cornerRadius = 12.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = album.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = VoxPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${album.artistSubtitle} • ${album.tracks.size} ${if (album.tracks.size == 1) "song" else "songs"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = VoxPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open ${album.name}",
                            tint = VoxPalette.TextTertiary,
                        )
                    }
                    if (index < filteredAlbums.lastIndex) {
                        HorizontalDivider(
                            color = VoxPalette.Divider,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 88.dp, end = 18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionHeader(
    title: String,
    subtitle: String,
    searchOpen: Boolean,
    searchQuery: String,
    onSearchToggle: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    searchPlaceholder: String,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("collection_back_btn"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = VoxPalette.TextPrimary,
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp,
                    ),
                    color = VoxPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = VoxPalette.TextSecondary,
                    maxLines = 1,
                )
            }
            IconButton(
                onClick = onSearchToggle,
                modifier = Modifier.testTag("collection_search_btn"),
            ) {
                Icon(
                    imageVector = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = if (searchOpen) "Close search" else "Search",
                    tint = VoxPalette.TextPrimary,
                )
            }
        }
        if (searchOpen) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(searchPlaceholder, color = VoxPalette.TextSecondary) },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = VoxPalette.Card,
                    unfocusedContainerColor = VoxPalette.Card,
                    focusedTextColor = VoxPalette.TextPrimary,
                    unfocusedTextColor = VoxPalette.TextPrimary,
                    focusedBorderColor = VoxPalette.Accent.copy(alpha = 0.65f),
                    unfocusedBorderColor = VoxPalette.Divider,
                    cursorColor = VoxPalette.Accent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
            )
        }
    }
}

@Composable
private fun CollectionDetailView(
    title: String,
    subtitle: String,
    artworkUri: String?,
    isCircleArt: Boolean,
    tracks: List<MediaTrack>,
    contentPadding: PaddingValues,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onPlayNext: (MediaTrack) -> Unit,
    onToggleLike: (MediaTrack) -> Unit,
    onAddToPlaylist: (MediaTrack) -> Unit,
    onEditTags: (MediaTrack) -> Unit,
    onShareTrack: (MediaTrack) -> Unit,
    onBack: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val accent = VoxPalette.Accent
    val tintTop = lerp(VoxPalette.Bg, accent, if (VoxPalette.IsDark) 0.28f else 0.14f)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag(testTag),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 28.dp),
    ) {
        item(key = "detail_hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(tintTop, VoxPalette.Bg)))
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = VoxPalette.TextPrimary,
                        )
                    }
                }
                VoxArtwork(
                    artworkUri = artworkUri,
                    contentDescription = title,
                    size = 176.dp,
                    cornerRadius = if (isCircleArt) 88.dp else 20.dp,
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = VoxPalette.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = VoxPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            haptics.pattern(Haptics.Pattern.PLAY)
                            tracks.firstOrNull()?.let { onPlayTrack(it, tracks) }
                        },
                        enabled = tracks.isNotEmpty(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VoxPalette.Accent,
                            contentColor = VoxPalette.OnAccent,
                        ),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Play", fontWeight = FontWeight.Bold)
                    }
                    FilledTonalButton(
                        onClick = {
                            haptics.pattern(Haptics.Pattern.SHUFFLE)
                            val shuffled = tracks.shuffled()
                            shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
                        },
                        enabled = tracks.isNotEmpty(),
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = VoxPalette.CardHigh,
                            contentColor = VoxPalette.TextPrimary,
                        ),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Shuffle", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        itemsIndexed(tracks, key = { _, t -> "detail_trk_${t.id}" }) { idx, track ->
            var menuExpanded by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.tick()
                        onPlayTrack(track, tracks)
                    }
                    .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VoxArtwork(
                    artworkUri = track.artworkUriString,
                    artworkResId = track.artworkResId,
                    contentDescription = track.title,
                    size = 46.dp,
                    cornerRadius = 10.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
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
                if (track.durationMs > 0L) {
                    Text(
                        text = formatDuration(track.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = VoxPalette.TextTertiary,
                    )
                }
                Box {
                    IconButton(
                        onClick = {
                            haptics.tick()
                            menuExpanded = true
                        },
                        modifier = Modifier.testTag("collection_song_menu_${idx}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Song actions for ${track.title}",
                            tint = VoxPalette.TextSecondary,
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = VoxPalette.CardHigh,
                    ) {
                        DropdownMenuItem(
                            text = { Text("Play next", color = VoxPalette.TextPrimary) },
                            onClick = { menuExpanded = false; haptics.tick(); onPlayNext(track) },
                        )
                        DropdownMenuItem(
                            text = { Text(if (track.isLiked) "Remove from Favorites" else "Add to Favorites", color = VoxPalette.TextPrimary) },
                            onClick = { menuExpanded = false; haptics.pattern(if (track.isLiked) Haptics.Pattern.OFF else Haptics.Pattern.LIKE); onToggleLike(track) },
                        )
                        DropdownMenuItem(
                            text = { Text("Add to playlist", color = VoxPalette.TextPrimary) },
                            onClick = { menuExpanded = false; haptics.tick(); onAddToPlaylist(track) },
                        )
                        DropdownMenuItem(
                            text = { Text("Edit tags", color = VoxPalette.TextPrimary) },
                            onClick = { menuExpanded = false; haptics.tick(); onEditTags(track) },
                        )
                        DropdownMenuItem(
                            text = { Text("Share", color = VoxPalette.TextPrimary) },
                            onClick = { menuExpanded = false; haptics.tick(); onShareTrack(track) },
                        )
                    }
                }
            }
            if (idx < tracks.lastIndex) {
                HorizontalDivider(
                    color = VoxPalette.Divider,
                    thickness = 0.5.dp,
                    modifier = Modifier.padding(start = 76.dp, end = 18.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyCollectionState(
    icon: ImageVector,
    title: String,
    message: String,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = VoxPalette.Card,
            border = BorderStroke(0.5.dp, VoxPalette.Divider),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(icon, contentDescription = null, tint = VoxPalette.Accent, modifier = Modifier.size(36.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = VoxPalette.TextPrimary,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = VoxPalette.TextSecondary,
                )
            }
        }
    }
}

private fun formatTotalMinutes(durationMs: Long): String {
    val totalMin = (durationMs / 60_000L).coerceAtLeast(0L)
    return if (totalMin >= 60L) {
        val h = totalMin / 60L
        val m = totalMin % 60L
        "${h}h ${m}m"
    } else {
        "${totalMin} min"
    }
}
