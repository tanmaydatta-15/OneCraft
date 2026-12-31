package com.tanmaydatta.onecraft.ui.music

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.PlaylistUi
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import com.tanmaydatta.onecraft.ui.component.formatDuration
import com.tanmaydatta.onecraft.ui.components.Haptics
import com.tanmaydatta.onecraft.ui.components.rememberHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val PLAYLIST_COVERS_PREFS = "onecraft_playlist_covers"

fun loadCustomPlaylistCoverUri(context: Context, playlistId: Long): String? {
    val prefs = context.getSharedPreferences(PLAYLIST_COVERS_PREFS, Context.MODE_PRIVATE)
    val path = prefs.getString("cover_$playlistId", null) ?: return null
    val file = File(path)
    return if (file.exists() && file.length() > 0L) Uri.fromFile(file).toString() else null
}

private suspend fun persistPickedPlaylistCover(context: Context, playlistId: Long, sourceUri: Uri): String? =
    withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "playlist_covers").apply { mkdirs() }
            val dest = File(dir, "pl_${playlistId}.jpg")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            } ?: return@runCatching null
            context.getSharedPreferences(PLAYLIST_COVERS_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString("cover_$playlistId", dest.absolutePath)
                .apply()
            Uri.fromFile(dest).toString()
        }.getOrNull()
    }

private fun clearCustomPlaylistCover(context: Context, playlistId: Long) {
    val prefs = context.getSharedPreferences(PLAYLIST_COVERS_PREFS, Context.MODE_PRIVATE)
    prefs.getString("cover_$playlistId", null)?.let { path ->
        runCatching { File(path).delete() }
    }
    prefs.edit().remove("cover_$playlistId").apply()
}

@Composable
fun RoomPlaylistDetailScreen(
    playlist: PlaylistUi,
    contentPadding: PaddingValues,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onPlayNext: (MediaTrack) -> Unit,
    onToggleLike: (MediaTrack) -> Unit,
    onEditTags: (MediaTrack) -> Unit,
    onShareTrack: (MediaTrack) -> Unit,
    onRenamePlaylist: (Long, String) -> Unit,
    onRemoveTrack: (Long, MediaTrack) -> Unit,
    onOpenFullEditor: (PlaylistUi) -> Unit,
    onDeletePlaylist: (PlaylistUi) -> Unit,
    onCoverChanged: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    var coverVersion by remember(playlist.id) { mutableIntStateOf(0) }
    val customCoverUri = remember(playlist.id, coverVersion) {
        loadCustomPlaylistCoverUri(context, playlist.id)
    }
    val heroCoverUri = customCoverUri ?: playlist.tracks.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                persistPickedPlaylistCover(context, playlist.id, uri)
                coverVersion++
                onCoverChanged()
                haptics.pattern(Haptics.Pattern.DONE)
            }
        }
    }

    var headerMenuExpanded by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember(playlist.name) { mutableStateOf(playlist.name) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val accent = VoxPalette.Accent
    val tintTop = lerp(VoxPalette.Bg, accent, if (VoxPalette.IsDark) 0.30f else 0.14f)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("playlist_detail_screen"),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 28.dp),
    ) {
        item(key = "pl_detail_hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(tintTop, VoxPalette.Bg)))
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("playlist_detail_back_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = VoxPalette.TextPrimary,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                haptics.tick()
                                onOpenFullEditor(playlist)
                            },
                            modifier = Modifier.testTag("playlist_detail_edit_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit playlist",
                                tint = VoxPalette.TextPrimary,
                            )
                        }
                        Box {
                            IconButton(
                                onClick = {
                                    haptics.tick()
                                    headerMenuExpanded = true
                                },
                                modifier = Modifier.testTag("playlist_detail_more_btn"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Playlist options",
                                    tint = VoxPalette.TextPrimary,
                                )
                            }
                            DropdownMenu(
                                expanded = headerMenuExpanded,
                                onDismissRequest = { headerMenuExpanded = false },
                                containerColor = VoxPalette.CardHigh,
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Rename playlist", color = VoxPalette.TextPrimary) },
                                    onClick = {
                                        headerMenuExpanded = false
                                        renameText = playlist.name
                                        showRenameDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Choose cover image", color = VoxPalette.TextPrimary) },
                                    onClick = {
                                        headerMenuExpanded = false
                                        coverPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                )
                                if (customCoverUri != null) {
                                    DropdownMenuItem(
                                        text = { Text("Reset cover image", color = VoxPalette.TextPrimary) },
                                        onClick = {
                                            headerMenuExpanded = false
                                            clearCustomPlaylistCover(context, playlist.id)
                                            coverVersion++
                                            onCoverChanged()
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Reorder & add songs", color = VoxPalette.TextPrimary) },
                                    onClick = {
                                        headerMenuExpanded = false
                                        onOpenFullEditor(playlist)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export as M3U", color = VoxPalette.TextPrimary) },
                                    onClick = {
                                        headerMenuExpanded = false
                                        haptics.tick()
                                        com.tanmaydatta.onecraft.data.backup.OneCraftBackupManager.shareM3uPlaylist(context, playlist)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete playlist", color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        headerMenuExpanded = false
                                        showDeleteConfirm = true
                                    },
                                )
                            }
                        }
                    }
                }

                // Tappable cover to pick custom artwork via Android Photo Picker
                Box(
                    modifier = Modifier
                        .size(184.dp)
                        .clickable {
                            haptics.tick()
                            coverPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        }
                        .testTag("playlist_detail_cover"),
                ) {
                    VoxArtwork(
                        artworkUri = heroCoverUri,
                        artworkResId = playlist.coverResId,
                        contentDescription = "${playlist.name} cover. Tap to change.",
                        size = 184.dp,
                        cornerRadius = 22.dp,
                    )
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.6f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = "Change cover",
                            tint = Color.White,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(18.dp),
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = VoxPalette.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "song" else "songs"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VoxPalette.TextSecondary,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            haptics.pattern(Haptics.Pattern.PLAY)
                            playlist.tracks.firstOrNull()?.let { onPlayTrack(it, playlist.tracks) }
                        },
                        enabled = playlist.tracks.isNotEmpty(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VoxPalette.Accent,
                            contentColor = VoxPalette.OnAccent,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Play", fontWeight = FontWeight.Bold)
                    }
                    FilledTonalButton(
                        onClick = {
                            haptics.pattern(Haptics.Pattern.SHUFFLE)
                            val shuffled = playlist.tracks.shuffled()
                            shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
                        },
                        enabled = playlist.tracks.isNotEmpty(),
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = VoxPalette.CardHigh,
                            contentColor = VoxPalette.TextPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Shuffle", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (playlist.tracks.isEmpty()) {
            item(key = "pl_detail_empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = VoxPalette.Card,
                    border = BorderStroke(0.5.dp, VoxPalette.Divider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.PlaylistPlay, contentDescription = null, tint = VoxPalette.Accent, modifier = Modifier.size(36.dp))
                        Text(
                            text = "This playlist is empty",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = VoxPalette.TextPrimary,
                        )
                        Text(
                            text = "Add songs from your library or any artist/album menu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VoxPalette.TextSecondary,
                        )
                        Button(
                            onClick = { onOpenFullEditor(playlist) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VoxPalette.Accent,
                                contentColor = VoxPalette.OnAccent,
                            ),
                        ) {
                            Text("Add Songs")
                        }
                    }
                }
            }
        } else {
            itemsIndexed(playlist.tracks, key = { idx, t -> "pl_${playlist.id}_${t.id}_$idx" }) { idx, track ->
                var menuExpanded by remember { mutableStateOf(false) }
                val swipeState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
                        if (value == SwipeToDismissBoxValue.StartToEnd) {
                            haptics.tick()
                            onPlayNext(track)
                        }
                        false
                    }
                )
                SwipeToDismissBox(
                    state = swipeState,
                    enableDismissFromStartToEnd = true,
                    enableDismissFromEndToStart = false,
                    backgroundContent = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(VoxPalette.CardHigh)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlaylistPlay,
                                    contentDescription = "Play next",
                                    tint = VoxPalette.Accent,
                                )
                                Text(
                                    text = "Play next",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VoxPalette.Accent,
                                )
                            }
                        }
                    },
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(VoxPalette.Bg)
                        .clickable {
                            haptics.tick()
                            onPlayTrack(track, playlist.tracks)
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
                            modifier = Modifier.testTag("playlist_song_menu_${idx}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Track actions",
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
                                text = { Text("Edit tags", color = VoxPalette.TextPrimary) },
                                onClick = { menuExpanded = false; haptics.tick(); onEditTags(track) },
                            )
                            DropdownMenuItem(
                                text = { Text("Share", color = VoxPalette.TextPrimary) },
                                onClick = { menuExpanded = false; haptics.tick(); onShareTrack(track) },
                            )
                            DropdownMenuItem(
                                text = { Text("Remove from playlist", color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuExpanded = false
                                    haptics.press()
                                    onRemoveTrack(playlist.id, track)
                                },
                            )
                        }
                    }
                }
                }
                if (idx < playlist.tracks.lastIndex) {
                    HorizontalDivider(
                        color = VoxPalette.Divider,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = 76.dp, end = 18.dp),
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = VoxPalette.Card,
            titleContentColor = VoxPalette.TextPrimary,
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Playlist name") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = VoxPalette.TextPrimary,
                        unfocusedTextColor = VoxPalette.TextPrimary,
                        focusedBorderColor = VoxPalette.Accent,
                        unfocusedBorderColor = VoxPalette.Divider,
                        cursorColor = VoxPalette.Accent,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("playlist_rename_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = renameText.trim()
                        if (trimmed.isNotEmpty()) {
                            haptics.pattern(Haptics.Pattern.DONE)
                            onRenamePlaylist(playlist.id, trimmed)
                        }
                        showRenameDialog = false
                    },
                ) {
                    Text("Save", color = VoxPalette.Accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = VoxPalette.TextSecondary)
                }
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = VoxPalette.Card,
            titleContentColor = VoxPalette.TextPrimary,
            textContentColor = VoxPalette.TextSecondary,
            title = { Text("Delete \"${playlist.name}\"?") },
            text = { Text("Your songs stay in your library; only this playlist will be removed.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        clearCustomPlaylistCover(context, playlist.id)
                        onDeletePlaylist(playlist)
                        onBack()
                    },
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = VoxPalette.TextSecondary)
                }
            },
        )
    }
}
