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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SelfImprovement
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
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel

private data class RadioMoodTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val gradient: List<Color>,
)

private val RadioMoodTiles = listOf(
    RadioMoodTile("Chill", "Laid-back grooves", Icons.Rounded.SelfImprovement, listOf(Color(0xFF0A84FF), Color(0xFF10375C))),
    RadioMoodTile("Commute", "Easy road picks", Icons.Rounded.DirectionsCar, listOf(Color(0xFF30D158), Color(0xFF0F3D22))),
    RadioMoodTile("Energize", "Upbeat momentum", Icons.Rounded.Bolt, listOf(Color(0xFFFF9F0A), Color(0xFF5C2D00))),
    RadioMoodTile("Focus", "Deep work flow", Icons.Rounded.AutoAwesome, listOf(Color(0xFF5E5CE6), Color(0xFF1D1B4D))),
    RadioMoodTile("Party", "High-energy anthems", Icons.Rounded.Celebration, listOf(Color(0xFFFA243C), Color(0xFF5A0D1C))),
    RadioMoodTile("Sleep", "Calm wind-down", Icons.Rounded.Bedtime, listOf(Color(0xFF64D2FF), Color(0xFF0D2E42))),
    RadioMoodTile("Workout", "Power tempo", Icons.Rounded.FitnessCenter, listOf(Color(0xFFFF375F), Color(0xFF470B1A))),
)

@Composable
fun VoxtronaRadioScreen(
    tracks: List<MediaTrack>,
    contentPadding: PaddingValues,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onOpenDownloader: () -> Unit,
    onOpenPdf: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSleepTimer: () -> Unit = {},
    onOpenDrivingMode: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val audioTracks = remember(tracks) { tracks.filter { it.mediaType == MediaType.AUDIO }.ifEmpty { tracks } }
    val stationArt = remember(audioTracks) {
        audioTracks.filter { !com.tanmaydatta.onecraft.ui.component.resolveTrackArtworkUri(it).isNullOrBlank() }.take(4)
    }
    val songStations = remember(audioTracks) { dedupeRadioStations(audioTracks).take(10) }
    val haptics = com.tanmaydatta.onecraft.ui.components.rememberHaptics()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("vox_radio_screen"),
    ) {
        VoxTopHeader(
            title = "Radio",
            subtitle = "Endless stations from your music",
            onOpenDownloader = onOpenDownloader,
            onOpenPdf = onOpenPdf,
            onOpenSettings = onOpenSettings,
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "radio_sleep_row") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "On Air Now",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = VoxPalette.TextSecondary,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = {
                                haptics.tick()
                                onOpenDrivingMode()
                            },
                            shape = CircleShape,
                            color = VoxPalette.Card,
                            border = BorderStroke(0.7.dp, VoxPalette.Divider),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("radio_drive_mode_pill"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DirectionsCar,
                                    contentDescription = "Open driving mode",
                                    tint = VoxPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Drive",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = VoxPalette.TextPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                        SleepTimerPill(
                            onClick = onOpenSleepTimer,
                            testTag = "radio_sleep_timer_pill",
                        )
                    }
                }
            }

            // Hero: Your station card
            item(key = "your_station_hero") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = VoxPalette.Card,
                    border = BorderStroke(0.6.dp, VoxPalette.Divider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .clickable {
                            haptics.pattern(com.tanmaydatta.onecraft.ui.components.Haptics.Pattern.SHUFFLE)
                            val queue = audioTracks.shuffled()
                            queue.firstOrNull()?.let { onPlayTrack(it, queue) }
                        }
                        .testTag("radio_your_station_card"),
                ) {
                    val radioAccent = VoxPalette.Accent
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        radioAccent,
                                        lerp(radioAccent, Color.Black, 0.42f),
                                        lerp(radioAccent, Color.Black, if (VoxPalette.IsDark) 0.72f else 0.62f),
                                    ),
                                ),
                            ),
                    ) {
                        // Right-side 2x2 mosaic
                        Row(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(16.dp)
                                .size(152.dp)
                                .clip(RoundedCornerShape(18.dp)),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                VoxArtwork(
                                    artworkUri = stationArt.getOrNull(0)?.artworkUriString,
                                    contentDescription = "Station cover 1",
                                    cornerRadius = 0.dp,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                                VoxArtwork(
                                    artworkUri = stationArt.getOrNull(1)?.artworkUriString,
                                    contentDescription = "Station cover 2",
                                    cornerRadius = 0.dp,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                VoxArtwork(
                                    artworkUri = stationArt.getOrNull(2)?.artworkUriString,
                                    contentDescription = "Station cover 3",
                                    cornerRadius = 0.dp,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                                VoxArtwork(
                                    artworkUri = stationArt.getOrNull(3)?.artworkUriString,
                                    contentDescription = "Station cover 4",
                                    cornerRadius = 0.dp,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(20.dp)
                                .fillMaxWidth(0.55f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Radio,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "LIVE MIX",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp,
                                    ),
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                            }
                            Text(
                                text = "Your station",
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = Color.White,
                            )
                            Text(
                                text = if (audioTracks.isEmpty()) "Add music to start" else "${audioTracks.size} songs shuffled endlessly",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                            Spacer(Modifier.height(4.dp))
                            Surface(
                                shape = CircleShape,
                                color = Color.White,
                                modifier = Modifier.clip(CircleShape),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = VoxPalette.Accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "Play Station",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = Color.Black,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Stations from Your Songs
            if (songStations.isNotEmpty()) {
                item(key = "song_stations") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoxSectionHeader(title = "Stations from Your Songs")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(songStations, key = { "st_${it.id}" }) { track ->
                                Column(
                                    modifier = Modifier
                                        .width(134.dp)
                                        .clickable {
                                            haptics.tick()
                                            val seedArtist = track.artist
                                            val related = audioTracks.filter {
                                                it.id == track.id ||
                                                    (seedArtist.isNotBlank() && it.artist.equals(seedArtist, ignoreCase = true)) ||
                                                    it.genre.equals(track.genre, ignoreCase = true)
                                            }.ifEmpty { audioTracks }
                                            onPlayTrack(track, related.shuffled())
                                        },
                                ) {
                                    VoxArtwork(
                                        artworkUri = com.tanmaydatta.onecraft.ui.component.resolveTrackArtworkUri(track),
                                        artworkResId = track.artworkResId,
                                        contentDescription = "${track.title} station",
                                        size = 134.dp,
                                        cornerRadius = 14.dp,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "${track.title} Radio",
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
                        }
                    }
                }
            }

            // 2-column grid of rounded Moods tiles
            item(key = "moods_header") {
                VoxSectionHeader(title = "Moods", subtitle = "Tap any mood to launch a station")
            }

            val rows = RadioMoodTiles.chunked(2)
            items(rows.size, key = { "mood_row_$it" }) { rowIdx ->
                val pair = rows[rowIdx]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEach { mood ->
                        Surface(
                            onClick = {
                                haptics.tick()
                                val matched = audioTracks.filter {
                                    it.moodTag.contains(mood.title, ignoreCase = true) ||
                                        it.genre.contains(mood.title, ignoreCase = true)
                                }.ifEmpty { audioTracks }
                                val queue = matched.shuffled()
                                queue.firstOrNull()?.let { onPlayTrack(it, queue) }
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = VoxPalette.Card,
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1.42f)
                                .testTag("radio_mood_${mood.title.lowercase()}"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Brush.linearGradient(mood.gradient))
                                    .padding(14.dp),
                            ) {
                                Icon(
                                    imageVector = mood.icon,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(28.dp),
                                )
                                Column(modifier = Modifier.align(Alignment.BottomStart)) {
                                    Text(
                                        text = mood.title,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = Color.White,
                                    )
                                    Text(
                                        text = mood.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.82f),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * Deduplicates radio station seed songs by normalized title + artist (and title stem when one copy
 * has placeholder/unknown artist like "Direct" or "OneCraft Audio"), keeping local files with the
 * richest metadata and artwork first.
 */
internal fun dedupeRadioStations(tracks: List<MediaTrack>): List<MediaTrack> {
    if (tracks.size <= 1) return tracks
    fun normalize(raw: String): String = raw
        .substringBeforeLast('.')
        .lowercase(java.util.Locale.US)
        .replace(Regex("""\[[^\]]*\]|\([^)]*\)"""), " ")
        .replace(Regex("""[^a-z0-9]+"""), " ")
        .trim()

    fun qualityScore(track: MediaTrack): Int {
        var score = 0
        val uri = track.uriString.lowercase(java.util.Locale.US)
        val isLocal = uri.startsWith("content://") || uri.startsWith("file://")
        if (isLocal) score += 20
        val artistKnown = !com.tanmaydatta.onecraft.ui.component.isUnknownArtistValue(track.artist)
        if (artistKnown) score += 12
        if (!track.artworkUriString.isNullOrBlank()) score += 8
        if (track.artworkResId != null && track.artworkResId != 0) score += 4
        if (track.album.isNotBlank() && !track.album.equals("Unknown Album", ignoreCase = true)) score += 3
        if (track.playCount > 0) score += 2
        return score
    }

    val ranked = tracks.sortedByDescending { qualityScore(it) }
    val seenExact = HashSet<String>()
    val seenTitleWithKnownArtist = HashSet<String>()
    val seenTitleOnly = HashSet<String>()
    val out = mutableListOf<MediaTrack>()

    for (track in ranked) {
        val normTitle = normalize(track.title)
        if (normTitle.isBlank()) continue
        val artistKnown = !com.tanmaydatta.onecraft.ui.component.isUnknownArtistValue(track.artist)
        val normArtist = if (artistKnown) normalize(track.artist) else ""
        val exactKey = "$normTitle|$normArtist"
        if (exactKey in seenExact) continue
        if (!artistKnown && normTitle in seenTitleWithKnownArtist) continue
        if (normTitle in seenTitleOnly && !artistKnown) continue

        seenExact += exactKey
        seenTitleOnly += normTitle
        if (artistKnown) seenTitleWithKnownArtist += normTitle
        out += track
    }
    return out
}

