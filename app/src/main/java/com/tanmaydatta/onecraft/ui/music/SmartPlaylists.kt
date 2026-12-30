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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExploreOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import com.tanmaydatta.onecraft.ui.component.formatDuration
import com.tanmaydatta.onecraft.ui.components.Haptics
import com.tanmaydatta.onecraft.ui.components.rememberHaptics

enum class SmartPlaylistKind(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accentHex: Long,
) {
    RECENTLY_ADDED(
        title = "Recently Added",
        subtitle = "Fresh tracks in your library",
        icon = Icons.Rounded.Schedule,
        accentHex = 0xFF0A84FF,
    ),
    NEVER_PLAYED(
        title = "Never Played",
        subtitle = "Unheard songs waiting for a spin",
        icon = Icons.Rounded.ExploreOff,
        accentHex = 0xFF30D158,
    ),
    TOP_PLAYED(
        title = "Heavy Rotation",
        subtitle = "Your highest play-count tracks",
        icon = Icons.Rounded.LocalFireDepartment,
        accentHex = 0xFFFA243C,
    ),
    FORGOTTEN_GEMS(
        title = "Forgotten Gems",
        subtitle = "Favorites you haven't played lately",
        icon = Icons.Rounded.History,
        accentHex = 0xFFBF5AF2,
    ),
    LONG_SESSIONS(
        title = "Deep Cuts",
        subtitle = "Tracks over 4 minutes long",
        icon = Icons.Rounded.AutoAwesome,
        accentHex = 0xFFFF9F0A,
    ),
}

data class SmartPlaylistItem(
    val kind: SmartPlaylistKind,
    val tracks: List<MediaTrack>,
)

fun buildSmartPlaylists(audioTracks: List<MediaTrack>): List<SmartPlaylistItem> {
    if (audioTracks.isEmpty()) return emptyList()
    val twoWeeksAgo = System.currentTimeMillis() - (14L * 24L * 60L * 60L * 1000L)
    val recentlyAdded = audioTracks.sortedByDescending { it.dateAdded }.take(40)
    val neverPlayed = audioTracks.filter { it.playCount == 0 && it.lastPlayedAt == 0L }.take(50)
    val topPlayed = audioTracks.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(40)
    val forgotten = audioTracks
        .filter { (it.isLiked || it.playCount >= 2) && it.lastPlayedAt in 1L until twoWeeksAgo }
        .sortedBy { it.lastPlayedAt }
        .take(40)
    val deepCuts = audioTracks
        .filter { it.durationMs >= 240_000L }
        .sortedByDescending { it.durationMs }
        .take(40)

    return listOf(
        SmartPlaylistItem(SmartPlaylistKind.RECENTLY_ADDED, recentlyAdded),
        SmartPlaylistItem(SmartPlaylistKind.NEVER_PLAYED, neverPlayed),
        SmartPlaylistItem(SmartPlaylistKind.TOP_PLAYED, topPlayed),
        SmartPlaylistItem(SmartPlaylistKind.FORGOTTEN_GEMS, forgotten),
        SmartPlaylistItem(SmartPlaylistKind.LONG_SESSIONS, deepCuts),
    ).filter { it.tracks.isNotEmpty() }
}

@Composable
fun SmartPlaylistDetailScreen(
    item: SmartPlaylistItem,
    contentPadding: PaddingValues,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val haptics = rememberHaptics()
    val tint = Color(item.kind.accentHex)
    val heroTop = lerp(VoxPalette.Bg, tint, if (VoxPalette.IsDark) 0.34f else 0.16f)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("smart_playlist_detail_screen"),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 28.dp),
    ) {
        item(key = "smart_pl_hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(heroTop, VoxPalette.Bg)))
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("smart_playlist_back_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = VoxPalette.TextPrimary,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(tint),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = item.kind.icon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.kind.title,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = VoxPalette.TextPrimary,
                        )
                        Text(
                            text = "${item.kind.subtitle} • ${item.tracks.size} songs",
                            style = MaterialTheme.typography.bodySmall,
                            color = VoxPalette.TextSecondary,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            haptics.tick()
                            item.tracks.firstOrNull()?.let { onPlayTrack(it, item.tracks) }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tint,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.weight(1f).testTag("smart_playlist_play_btn"),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Play")
                    }
                    FilledTonalButton(
                        onClick = {
                            haptics.pattern(Haptics.Pattern.SHUFFLE)
                            val shuffled = item.tracks.shuffled()
                            shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
                        },
                        modifier = Modifier.weight(1f).testTag("smart_playlist_shuffle_btn"),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Shuffle")
                    }
                }
            }
        }

        itemsIndexed(item.tracks, key = { idx, t -> "sp_${t.id}_$idx" }) { index, track ->
            Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                if (index > 0) {
                    HorizontalDivider(
                        color = VoxPalette.Divider,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = 60.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptics.tick()
                            onPlayTrack(track, item.tracks)
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VoxArtwork(
                        artworkUri = track.artworkUriString,
                        artworkResId = track.artworkResId,
                        contentDescription = track.title,
                        size = 48.dp,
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
                }
            }
        }
    }
}

@Composable
fun SmartPlaylistTile(
    item: SmartPlaylistItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = Color(item.kind.accentHex)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = VoxPalette.Card,
        border = BorderStroke(0.6.dp, VoxPalette.Divider),
        modifier = modifier
            .width(156.dp)
            .testTag("smart_playlist_tile_${item.kind.name.lowercase()}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            tint.copy(alpha = if (VoxPalette.IsDark) 0.24f else 0.14f),
                            VoxPalette.Card,
                        ),
                    ),
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = item.kind.icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = item.kind.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = VoxPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${item.tracks.size} songs",
                style = MaterialTheme.typography.labelSmall,
                color = VoxPalette.TextSecondary,
                maxLines = 1,
            )
        }
    }
}
