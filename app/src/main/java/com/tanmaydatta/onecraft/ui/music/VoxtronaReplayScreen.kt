package com.tanmaydatta.onecraft.ui.music

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import com.tanmaydatta.onecraft.ui.components.Haptics
import com.tanmaydatta.onecraft.ui.components.rememberHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ReplayTimeRange(val label: String, val badge: String, val windowMs: Long?) {
    WEEK("7 Days", "LAST 7 DAYS", 7L * 24L * 60L * 60L * 1000L),
    MONTH("30 Days", "LAST 30 DAYS", 30L * 24L * 60L * 60L * 1000L),
    ALL_TIME("All Time", "ALL TIME", null),
}

private data class ReplayStats(
    val totalPlays: Int,
    val totalMinutes: Long,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val activeDays: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val peakWindowLabel: String,
    val lastSevenDaysActive: List<Pair<String, Boolean>>,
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var selectedRangeName by rememberSaveable { mutableStateOf(ReplayTimeRange.ALL_TIME.name) }
    val selectedRange = ReplayTimeRange.entries.firstOrNull { it.name == selectedRangeName } ?: ReplayTimeRange.ALL_TIME
    var isSharingCard by remember { mutableStateOf(false) }
    var showWrappedDeck by remember { mutableStateOf(false) }
    var showStreakDialog by remember { mutableStateOf(false) }

    val hasAnyPlayedHistory = remember(tracks) {
        tracks.any { it.playCount > 0 || it.lastPlayedAt > 0L }
    }

    val stats = remember(tracks, selectedRange) {
        val cutoff = selectedRange.windowMs?.let { System.currentTimeMillis() - it }
        val played = tracks.filter { t ->
            val hasPlay = t.playCount > 0 || t.lastPlayedAt > 0L
            if (!hasPlay) return@filter false
            if (cutoff == null) true else t.lastPlayedAt >= cutoff
        }
        val totalPlays = played.sumOf { it.playCount.coerceAtLeast(if (it.lastPlayedAt > 0L) 1 else 0) }
        val totalMs = played.sumOf {
            val plays = it.playCount.coerceAtLeast(if (it.lastPlayedAt > 0L) 1 else 0)
            it.durationMs.coerceAtLeast(0L) * plays
        }
        val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val allPlayedDates = tracks.filter { it.lastPlayedAt > 0L }
            .mapTo(HashSet()) { dayFmt.format(Date(it.lastPlayedAt)) }
        val activeDays = played.filter { it.lastPlayedAt > 0L }
            .mapTo(HashSet()) { dayFmt.format(Date(it.lastPlayedAt)) }
            .size

        // Compute current & longest daily listening streaks from real play timestamps
        val oneDayMs = 24L * 60L * 60L * 1000L
        val sortedDayEpochs = allPlayedDates.mapNotNull { runCatching { dayFmt.parse(it)?.time }.getOrNull() }.sorted()
        var longestStreak = 0
        var run = 0
        var prevEpoch: Long? = null
        for (ep in sortedDayEpochs) {
            if (prevEpoch != null && kotlin.math.abs(ep - prevEpoch - oneDayMs) < oneDayMs / 2) {
                run++
            } else {
                run = 1
            }
            if (run > longestStreak) longestStreak = run
            prevEpoch = ep
        }
        var currentStreak = 0
        val cal = java.util.Calendar.getInstance()
        val todayKey = dayFmt.format(cal.time)
        if (!allPlayedDates.contains(todayKey)) {
            cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        }
        while (allPlayedDates.contains(dayFmt.format(cal.time))) {
            currentStreak++
            cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        }
        val dayLabelFmt = SimpleDateFormat("EEE", Locale.US)
        val lastSeven = (6 downTo 0).map { daysAgo ->
            val c = java.util.Calendar.getInstance()
            c.add(java.util.Calendar.DAY_OF_YEAR, -daysAgo)
            val key = dayFmt.format(c.time)
            dayLabelFmt.format(c.time).take(1) to allPlayedDates.contains(key)
        }
        val hourCounts = IntArray(4)
        played.filter { it.lastPlayedAt > 0L }.forEach { t ->
            val c = java.util.Calendar.getInstance().apply { timeInMillis = t.lastPlayedAt }
            val h = c.get(java.util.Calendar.HOUR_OF_DAY)
            val bucket = when (h) {
                in 5..11 -> 0
                in 12..16 -> 1
                in 17..21 -> 2
                else -> 3
            }
            hourCounts[bucket] += t.playCount.coerceAtLeast(1)
        }
        val peakWindow = when (hourCounts.indices.maxByOrNull { hourCounts[it] } ?: 2) {
            0 -> "Morning"
            1 -> "Afternoon"
            2 -> "Evening"
            else -> "Late Night"
        }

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
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            peakWindowLabel = peakWindow,
            lastSevenDaysActive = lastSeven,
            topArtists = topArtists,
            topSongs = topSongs,
        )
    }

    val accentColor = VoxPalette.Accent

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
            if (hasAnyPlayedHistory) {
                item(key = "replay_range_chips") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReplayTimeRange.entries.forEach { range ->
                            val selected = range == selectedRange
                            Surface(
                                onClick = {
                                    if (!selected) {
                                        haptics.tick()
                                        selectedRangeName = range.name
                                    }
                                },
                                shape = CircleShape,
                                color = if (selected) VoxPalette.Accent else VoxPalette.Card,
                                border = BorderStroke(
                                    0.6.dp,
                                    if (selected) VoxPalette.Accent else VoxPalette.Divider,
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("replay_range_${range.name.lowercase(Locale.US)}"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                ) {
                                    Text(
                                        text = range.label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) VoxPalette.OnAccent else VoxPalette.TextPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "replay_wrapped_streak_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            onClick = {
                                haptics.tick()
                                showStreakDialog = true
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = VoxPalette.Card,
                            border = BorderStroke(0.6.dp, VoxPalette.Divider),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("replay_streak_badge"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalFireDepartment,
                                    contentDescription = "Listening streak",
                                    tint = VoxPalette.Accent,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column {
                                    Text(
                                        text = "${stats.currentStreakDays}d streak",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = VoxPalette.TextPrimary,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = "Best ${stats.longestStreakDays}d",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VoxPalette.TextSecondary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = {
                                haptics.press()
                                showWrappedDeck = true
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = Color.Black,
                            border = BorderStroke(0.8.dp, Color(0xFF27272A)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("replay_open_wrapped_deck"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoStories,
                                    contentDescription = "Open Wrapped story deck",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column {
                                    Text(
                                        text = "Wrapped Deck",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = "5 OLED slides",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFA1A1AA),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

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
                                text = if (hasAnyPlayedHistory) "No plays in ${selectedRange.label.lowercase(Locale.US)}" else "No listening data yet. Play some music!",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = VoxPalette.TextPrimary,
                            )
                            Text(
                                text = if (hasAnyPlayedHistory) {
                                    "Switch to All Time to view your full private history or play a few songs now."
                                } else {
                                    "Your minutes listened, top artists, and most-played songs are computed privately from your local library."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = VoxPalette.TextSecondary,
                            )
                            if (hasAnyPlayedHistory && selectedRange != ReplayTimeRange.ALL_TIME) {
                                Button(
                                    onClick = {
                                        haptics.tick()
                                        selectedRangeName = ReplayTimeRange.ALL_TIME.name
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VoxPalette.Accent,
                                        contentColor = VoxPalette.OnAccent,
                                    ),
                                ) {
                                    Text("View All Time")
                                }
                            } else if (tracks.isNotEmpty()) {
                                Button(
                                    onClick = {
                                        haptics.pattern(Haptics.Pattern.SHUFFLE)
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
                // Hero banner with Share Card action (theme-reactive gradient for crisp Light/Dark contrast)
                item(key = "replay_hero") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = VoxPalette.Card,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            accentColor,
                                            lerp(accentColor, Color.Black, 0.44f),
                                            lerp(accentColor, Color.Black, if (VoxPalette.IsDark) 0.74f else 0.64f),
                                        ),
                                    ),
                                )
                                .padding(20.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "REPLAY • ${selectedRange.badge}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp,
                                        ),
                                        color = Color.White.copy(alpha = 0.85f),
                                    )
                                    Surface(
                                        onClick = {
                                            if (isSharingCard) return@Surface
                                            haptics.press()
                                            isSharingCard = true
                                            scope.launch {
                                                shareReplaySummaryCard(
                                                    context = context,
                                                    stats = stats,
                                                    rangeBadge = selectedRange.badge,
                                                    accentArgb = accentColor.toArgb(),
                                                )
                                                isSharingCard = false
                                            }
                                        },
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.2f),
                                        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("replay_share_card_btn"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Share,
                                                contentDescription = "Share Replay card",
                                                tint = Color.White,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Text(
                                                text = if (isSharingCard) "Creating..." else "Share Card",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = Color.White,
                                            )
                                        }
                                    }
                                }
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
                                    color = Color.White.copy(alpha = 0.88f),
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
                                                haptics.tick()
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
                                .clickable {
                                    haptics.tick()
                                    onPlayTrack(track, stats.topSongs)
                                }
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

    if (showStreakDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showStreakDialog = false },
            containerColor = VoxPalette.Card,
            titleContentColor = VoxPalette.TextPrimary,
            textContentColor = VoxPalette.TextSecondary,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = VoxPalette.Accent,
                    )
                    Text("Listening Streak")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Current streak: ${stats.currentStreakDays} day${if (stats.currentStreakDays == 1) "" else "s"}\nLongest streak: ${stats.longestStreakDays} days\nActive days (${selectedRange.label}): ${stats.activeDays}\nPeak window: ${stats.peakWindowLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VoxPalette.TextPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        stats.lastSevenDaysActive.forEach { (dayLabel, active) ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) VoxPalette.Accent else VoxPalette.Divider),
                                )
                                Text(
                                    text = dayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) VoxPalette.TextPrimary else VoxPalette.TextSecondary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = { showStreakDialog = false },
                ) {
                    Text("Close", color = VoxPalette.Accent)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showStreakDialog = false
                        showWrappedDeck = true
                    },
                ) {
                    Text("Open Wrapped", color = VoxPalette.TextPrimary)
                }
            },
        )
    }

    if (showWrappedDeck) {
        val deckData = remember(stats, selectedRange) {
            com.tanmaydatta.onecraft.ui.wrapped.WrappedDeckData(
                rangeBadge = selectedRange.badge,
                totalPlays = stats.totalPlays,
                totalMinutes = stats.totalMinutes,
                uniqueTracks = stats.uniqueTracks,
                uniqueArtists = stats.uniqueArtists,
                activeDays = stats.activeDays,
                currentStreakDays = stats.currentStreakDays,
                longestStreakDays = stats.longestStreakDays,
                peakWindowLabel = stats.peakWindowLabel,
                lastSevenDaysActive = stats.lastSevenDaysActive,
                topArtists = stats.topArtists,
                topSongs = stats.topSongs,
            )
        }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showWrappedDeck = false },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            com.tanmaydatta.onecraft.ui.wrapped.WrappedStoryDeck(
                data = deckData,
                accentColor = accentColor,
                onDismiss = { showWrappedDeck = false },
            )
        }
    }
}

private suspend fun shareReplaySummaryCard(
    context: Context,
    stats: ReplayStats,
    rangeBadge: String,
    accentArgb: Int,
) {
    val file = withContext(Dispatchers.IO) {
        val width = 1080
        val height = 1350
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val darkBase = android.graphics.Color.rgb(16, 16, 20)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(accentArgb, darkBase, android.graphics.Color.BLACK),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Subtle frosted inner frame
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(46, 255, 255, 255)
        }
        val cardRect = RectF(64f, 64f, width - 64f, height - 64f)
        canvas.drawRoundRect(cardRect, 56f, 56f, cardPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = android.graphics.Color.argb(72, 255, 255, 255)
        }
        canvas.drawRoundRect(cardRect, 56f, 56f, borderPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(215, 255, 255, 255)
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val heroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 148f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(220, 255, 255, 255)
            textSize = 38f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(190, 255, 255, 255)
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.06f
        }
        val itemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(195, 255, 255, 255)
            textSize = 32f
        }

        canvas.drawText("ONECRAFT REPLAY  •  $rangeBadge", 120f, 170f, labelPaint)
        canvas.drawText("${stats.totalMinutes} min", 120f, 345f, heroPaint)
        canvas.drawText("${stats.totalPlays} plays across ${stats.uniqueTracks} songs", 120f, 415f, subPaint)

        var y = 540f
        if (stats.topArtists.isNotEmpty()) {
            canvas.drawText("TOP ARTISTS", 120f, y, sectionPaint)
            y += 66f
            stats.topArtists.take(3).forEachIndexed { idx, (name, plays, _) ->
                canvas.drawText("${idx + 1}. ${name.take(26)}", 120f, y, itemPaint)
                y += 42f
                canvas.drawText("$plays plays", 168f, y, itemMetaPaint)
                y += 68f
            }
            y += 28f
        }

        if (stats.topSongs.isNotEmpty()) {
            canvas.drawText("TOP SONGS", 120f, y, sectionPaint)
            y += 66f
            stats.topSongs.take(3).forEachIndexed { idx, song ->
                canvas.drawText("${idx + 1}. ${song.title.take(26)}", 120f, y, itemPaint)
                y += 42f
                canvas.drawText(cleanArtistLabel(song).take(32), 168f, y, itemMetaPaint)
                y += 68f
            }
        }

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(170, 255, 255, 255)
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        canvas.drawText("Private on-device stats • OneCraft", 120f, height - 118f, footerPaint)

        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val out = File(dir, "onecraft_replay_card.png")
        FileOutputStream(out).use { stream ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, stream)
        }
        bmp.recycle()
        out
    }

    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "My OneCraft Replay • ${stats.totalMinutes} minutes listened")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Replay Card"))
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
