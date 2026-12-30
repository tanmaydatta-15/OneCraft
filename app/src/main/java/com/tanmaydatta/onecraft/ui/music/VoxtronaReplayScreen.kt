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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ReplayStats(
    val totalPlays: Int,
    val totalMinutes: Long,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val activeDays: Int,
    val topArtists: List<Triple<String, Int, String?>>,
    val topSongs: List<MediaTrack>,
)

@Composable
fun VoxtronaReplayScreen(
    tracks: List<MediaTrack>,
    contentPadding: PaddingValues,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloader: () -> Unit,
    onOpenPdf: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stats = remember(tracks) {
        val played = tracks.filter { it.playCount > 0 || it.lastPlayedAt > 0L }
        val totalPlays = played.sumOf { it.playCount.coerceAtLeast(if (it.lastPlayedAt > 0L) 1 else 0) }
        val totalMs = played.sumOf {
            val plays = it.playCount.coerceAtLeast(if (it.lastPlayedAt > 0L) 1 else 0)
            it.durationMs.coerceAtLeast(0L) * plays
        }
        val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val activeDays = played.filter { it.lastPlayedAt > 0L }
            .mapTo(HashSet()) { dayFmt.format(Date(it.lastPlayedAt)) }
            .size
        val topArtists = played
            .mapNotNull { track ->
                val cleaned = cleanReplayArtist(track.artist)
                if (cleaned.isNullOrBlank()) null else cleaned to track
            }
            .groupBy({ it.first }, { it.second })
            .entries
            .map { (artist, group) ->
                val plays = group.sumOf { it.playCount.coerceAtLeast(1) }
                val art = group.firstOrNull { !it.artworkUriString.isNullOrBlank() }?.artworkUriString
                Triple(artist, plays, art)
            }
            .sortedByDescending { it.second }
            .take(5)
        val allKnownArtists = played.mapNotNull { cleanReplayArtist(it.artist) }.distinct()
        val topSongs = played
            .sortedWith(compareByDescending<MediaTrack> { it.playCount }.thenByDescending { it.lastPlayedAt })
            .take(8)
        ReplayStats(
            totalPlays = totalPlays,
            totalMinutes = (totalMs / 60_000L),
            uniqueTracks = played.size,
            uniqueArtists = allKnownArtists.size.coerceAtLeast(topArtists.size),
            activeDays = activeDays,
            topArtists = topArtists,
            topSongs = topSongs,
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("vox_replay_screen"),
    ) {
        VoxTopHeader(
            title = "Replay",
            subtitle = "Private on-device listening insights",
            onOpenDownloader = onOpenDownloader,
            onOpenPdf = onOpenPdf,
            onOpenSettings = onOpenSettings,
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (stats.totalPlays == 0) {
                item(key = "replay_empty") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = VoxPalette.Card,
                        border = BorderStroke(0.6.dp, VoxPalette.Divider),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                            .testTag("replay_empty_state"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(VoxPalette.AccentSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoGraph,
                                    contentDescription = null,
                                    tint = VoxPalette.Accent,
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                            Text(
                                text = "No listening data yet. Play some music!",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = VoxPalette.TextPrimary,
                            )
                            Text(
                                text = "Your minutes listened, top artists, and most-played songs are computed privately from your local library.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = VoxPalette.TextSecondary,
                            )
                            if (tracks.isNotEmpty()) {
                                Button(
                                    onClick = {
                                        val shuffled = tracks.shuffled()
                                        onPlayTrack(shuffled.first(), shuffled)
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VoxPalette.Accent,
                                        contentColor = VoxPalette.OnAccent,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Shuffle Library")
                                }
                            }
                        }
                    }
                }
            } else {
                // Hero banner
                item(key = "replay_hero") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = VoxPalette.Card,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                    ) {
                        val accent = VoxPalette.Accent
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            accent,
                                            lerp(accent, Color.Black, 0.55f),
                                            Color(0xFF1C1C1E),
                                        ),
                                    ),
                                )
                                .padding(20.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "REPLAY • ALL TIME",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp,
                                    ),
                                    color = Color.White.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = "${stats.totalMinutes} min",
                                    style = MaterialTheme.typography.displayMedium.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-1).sp,
                                    ),
                                    color = Color.White,
                                )
                                Text(
                                    text = "${stats.totalPlays} total plays across ${stats.uniqueTracks} songs",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                }

                // 3-stat row
                item(key = "replay_stat_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ReplayMetricCard(
                            icon = Icons.Rounded.MusicNote,
                            value = stats.uniqueTracks.toString(),
                            label = "Songs",
                            modifier = Modifier.weight(1f),
                        )
                        ReplayMetricCard(
                            icon = Icons.Rounded.Person,
                            value = stats.uniqueArtists.toString(),
                            label = "Artists",
                            modifier = Modifier.weight(1f),
                        )
                        ReplayMetricCard(
                            icon = Icons.Rounded.Schedule,
                            value = stats.activeDays.coerceAtLeast(1).toString(),
                            label = "Days",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Top artists
                if (stats.topArtists.isNotEmpty()) {
                    item(key = "replay_artists_header") {
                        VoxSectionHeader(title = "Top Artists")
                    }
                    item(key = "replay_artists_card") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = VoxPalette.Card,
                            border = BorderStroke(0.5.dp, VoxPalette.Divider),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                        ) {
                            Column {
                                stats.topArtists.forEachIndexed { idx, (artist, plays, artUrl) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val artistTracks = tracks.filter {
                                                    cleanReplayArtist(it.artist)?.equals(artist, ignoreCase = true) == true
                                                }
                                                artistTracks.firstOrNull()?.let { onPlayTrack(it, artistTracks) }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (idx == 0) VoxPalette.Accent else VoxPalette.TextSecondary,
                                            modifier = Modifier.width(20.dp),
                                        )
                                        VoxArtwork(
                                            artworkUri = artUrl,
                                            contentDescription = artist,
                                            size = 44.dp,
                                            cornerRadius = 22.dp,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = artist,
                                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = VoxPalette.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "$plays plays",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = VoxPalette.TextSecondary,
                                            )
                                        }
                                    }
                                    if (idx < stats.topArtists.lastIndex) {
                                        HorizontalDivider(
                                            color = VoxPalette.Divider,
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(start = 46.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Top songs
                if (stats.topSongs.isNotEmpty()) {
                    item(key = "replay_songs_header") {
                        VoxSectionHeader(
                            title = "Top Songs",
                            actionLabel = "History",
                            onAction = onOpenHistory,
                        )
                    }
                    itemsIndexed(stats.topSongs, key = { _, t -> "rs_${t.id}" }) { idx, track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPlayTrack(track, stats.topSongs) }
                                .padding(horizontal = 18.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (idx == 0) VoxPalette.Accent else VoxPalette.TextSecondary,
                                modifier = Modifier.width(22.dp),
                            )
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
                                    text = "${cleanArtistLabel(track)} • ${track.playCount.coerceAtLeast(1)} plays",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VoxPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Full History button
                item(key = "replay_history_row") {
                    Surface(
                        onClick = onOpenHistory,
                        shape = RoundedCornerShape(16.dp),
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
                            Icon(Icons.Rounded.History, contentDescription = null, tint = VoxPalette.Accent)
                            Text(
                                text = "View Full Listening History",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = VoxPalette.TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplayMetricCard(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VoxPalette.Card,
        border = BorderStroke(0.5.dp, VoxPalette.Divider),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = VoxPalette.Accent, modifier = Modifier.size(20.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                ),
                color = VoxPalette.TextPrimary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = VoxPalette.TextSecondary,
            )
        }
    }
}

private val ReplayCodecSuffixRegex = Regex(
    """\s*[•·|]\s*(?:(?:aac|opus|mp3|m4a|flac|wav|ogg|webm|direct|newpipe|innertube|local|stream|audio|video|hi-res|lossless|hq|hd|\d+\s*kbps)\s*[•·|]?\s*)+$""",
    RegexOption.IGNORE_CASE
)

private val ReplayParenCodecRegex = Regex(
    """\s*\((?:aac|opus|mp3|m4a|flac|wav|ogg|webm|newpipe|direct|local|audio|video)[^)]*\)\s*$""",
    RegexOption.IGNORE_CASE
)

private fun cleanReplayArtist(raw: String): String? {
    var s = raw.trim()
    if (s.isBlank()) return null
    repeat(3) {
        val next = s.replace(ReplayCodecSuffixRegex, "").replace(ReplayParenCodecRegex, "").trim()
        if (next == s) return@repeat
        s = next
    }
    s = s.substringBefore("·").substringBefore("•").trim()
    val norm = s.lowercase(Locale.US)
    if (norm.isBlank() ||
        norm == "<unknown>" ||
        norm == "unknown" ||
        norm == "unknown artist" ||
        norm == "local audio" ||
        norm == "onecraft download" ||
        norm == "onecraft" ||
        norm == "direct"
    ) {
        return null
    }
    return s
}

