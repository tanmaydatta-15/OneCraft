package com.tanmaydatta.onecraft.ui.music

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import com.tanmaydatta.onecraft.ui.components.Haptics
import com.tanmaydatta.onecraft.ui.components.rememberHaptics
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class MaintenanceTab(val label: String) {
    DUPLICATES("Duplicates"),
    ARTWORK("Artwork"),
    LYRICS("Lyrics"),
    STORAGE("Storage"),
}

private data class DuplicateGroup(
    val key: String,
    val keep: MediaTrack,
    val extras: List<MediaTrack>,
)

/**
 * Unified manual Library Maintenance & Storage Cleanup sheet.
 * Every cleanup, artwork lookup, and lyrics fetch action runs ONLY when tapped by the user.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryMaintenanceSheet(
    tracks: List<MediaTrack>,
    artworkCacheBytes: Long,
    lyricsCacheBytes: Long,
    tempFilesBytes: Long,
    databaseSizeBytes: Long,
    onDeleteTrack: (MediaTrack) -> Unit,
    onFetchArtworkForTrack: suspend (MediaTrack) -> Boolean,
    onFetchLyricsForTrack: suspend (MediaTrack) -> Boolean,
    onRefreshCaches: () -> Unit,
    onClearArtworkCache: () -> Unit,
    onClearLyricsCache: () -> Unit,
    onClearTempFiles: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedTab by remember { mutableStateOf(MaintenanceTab.DUPLICATES) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var batchJob by remember { mutableStateOf<Job?>(null) }
    var batchDone by remember { mutableIntStateOf(0) }
    var batchTotal by remember { mutableIntStateOf(0) }
    var batchSuccess by remember { mutableIntStateOf(0) }

    val audioTracks = remember(tracks) { tracks.filter { it.mediaType == MediaType.AUDIO } }
    val duplicateGroups = remember(audioTracks) { findDuplicateGroups(audioTracks) }
    val missingArtwork = remember(audioTracks) {
        audioTracks.filter { it.artworkUriString.isNullOrBlank() }
    }
    val missingLyrics = remember(audioTracks) {
        audioTracks.filter { it.embeddedLyrics.isBlank() }
    }
    val isBatchRunning = batchJob?.isActive == true

    ModalBottomSheet(
        onDismissRequest = {
            batchJob?.cancel()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = VoxPalette.Card,
        contentColor = VoxPalette.TextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("library_maintenance_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cleanup & Maintenance",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = VoxPalette.TextPrimary,
                    )
                    Text(
                        text = "All tools run manually on tap — nothing changes automatically",
                        style = MaterialTheme.typography.bodySmall,
                        color = VoxPalette.TextSecondary,
                    )
                }
                IconButton(
                    onClick = {
                        batchJob?.cancel()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("maintenance_close_btn"),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = VoxPalette.TextSecondary)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MaintenanceTab.entries.forEach { tab ->
                    val badgeCount = when (tab) {
                        MaintenanceTab.DUPLICATES -> duplicateGroups.sumOf { it.extras.size }
                        MaintenanceTab.ARTWORK -> missingArtwork.size
                        MaintenanceTab.LYRICS -> missingLyrics.size
                        MaintenanceTab.STORAGE -> 0
                    }
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = {
                            haptics.tick()
                            selectedTab = tab
                        },
                        label = {
                            Text(if (badgeCount > 0) "${tab.label} ($badgeCount)" else tab.label)
                        },
                        modifier = Modifier.testTag("maintenance_tab_${tab.name.lowercase()}"),
                    )
                }
            }

            statusText?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VoxPalette.AccentSoft,
                    border = BorderStroke(0.6.dp, VoxPalette.Accent.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = VoxPalette.TextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
            }

            if (isBatchRunning && batchTotal > 0) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VoxPalette.CardHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Processing $batchDone / $batchTotal • $batchSuccess updated",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = VoxPalette.TextPrimary,
                            )
                            TextButton(onClick = { batchJob?.cancel(); statusText = "Stopped after $batchDone tracks" }) {
                                Text("Stop")
                            }
                        }
                        LinearProgressIndicator(
                            progress = { (batchDone.toFloat() / batchTotal.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().clip(CircleShape),
                            color = VoxPalette.Accent,
                        )
                    }
                }
            }

            when (selectedTab) {
                MaintenanceTab.DUPLICATES -> {
                    if (duplicateGroups.isEmpty()) {
                        EmptyMaintenanceCard(
                            icon = Icons.Rounded.CleaningServices,
                            title = "No duplicate songs found",
                            subtitle = "All ${audioTracks.size} tracks look unique by title, artist, and duration.",
                        )
                    } else {
                        val totalExtras = duplicateGroups.sumOf { it.extras.size }
                        Button(
                            onClick = {
                                haptics.pattern(Haptics.Pattern.DONE)
                                duplicateGroups.flatMap { it.extras }.forEach(onDeleteTrack)
                                statusText = "Removed $totalExtras duplicate entries (kept best copy of each)"
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VoxPalette.Accent,
                                contentColor = VoxPalette.OnAccent,
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("maintenance_remove_all_dupes_btn"),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Remove $totalExtras duplicates (keep best)")
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = VoxPalette.CardHigh,
                            border = BorderStroke(0.5.dp, VoxPalette.Divider),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                duplicateGroups.take(25).forEachIndexed { idx, group ->
                                    if (idx > 0) HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = group.keep.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = VoxPalette.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${cleanArtistLabel(group.keep)} • ${group.extras.size + 1} copies",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = VoxPalette.TextSecondary,
                                                maxLines = 1,
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                haptics.tick()
                                                group.extras.forEach(onDeleteTrack)
                                                statusText = "Cleaned ${group.extras.size} duplicate(s) of \"${group.keep.title}\""
                                            },
                                        ) {
                                            Text("Clean", color = VoxPalette.Accent)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                MaintenanceTab.ARTWORK -> {
                    if (missingArtwork.isEmpty()) {
                        EmptyMaintenanceCard(
                            icon = Icons.Rounded.Image,
                            title = "All songs have artwork",
                            subtitle = "Every audio track in your library already has cover metadata.",
                        )
                    } else {
                        Button(
                            onClick = {
                                if (isBatchRunning) return@Button
                                haptics.tick()
                                val queue = missingArtwork.take(40)
                                batchTotal = queue.size
                                batchDone = 0
                                batchSuccess = 0
                                batchJob = scope.launch {
                                    for (track in queue) {
                                        if (onFetchArtworkForTrack(track)) batchSuccess++
                                        batchDone++
                                    }
                                    statusText = "Updated artwork for $batchSuccess of $batchTotal tracks"
                                    haptics.pattern(Haptics.Pattern.DONE)
                                }
                            },
                            enabled = !isBatchRunning,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VoxPalette.Accent,
                                contentColor = VoxPalette.OnAccent,
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("maintenance_fetch_all_art_btn"),
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Fetch Missing Artwork (${missingArtwork.size.coerceAtMost(40)})")
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = VoxPalette.CardHigh,
                            border = BorderStroke(0.5.dp, VoxPalette.Divider),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                missingArtwork.take(20).forEachIndexed { idx, track ->
                                    if (idx > 0) HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = track.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = VoxPalette.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = cleanArtistLabel(track),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = VoxPalette.TextSecondary,
                                                maxLines = 1,
                                            )
                                        }
                                        TextButton(
                                            enabled = !isBatchRunning,
                                            onClick = {
                                                haptics.tick()
                                                scope.launch {
                                                    val ok = onFetchArtworkForTrack(track)
                                                    statusText = if (ok) "Fetched cover for \"${track.title}\"" else "No cover match found for \"${track.title}\""
                                                }
                                            },
                                        ) {
                                            Text("Fetch")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                MaintenanceTab.LYRICS -> {
                    if (missingLyrics.isEmpty()) {
                        EmptyMaintenanceCard(
                            icon = Icons.Rounded.Lyrics,
                            title = "All songs have offline lyrics",
                            subtitle = "Every track already has saved lyrics cached for offline listening.",
                        )
                    } else {
                        Button(
                            onClick = {
                                if (isBatchRunning) return@Button
                                haptics.tick()
                                val queue = missingLyrics.take(40)
                                batchTotal = queue.size
                                batchDone = 0
                                batchSuccess = 0
                                batchJob = scope.launch {
                                    for (track in queue) {
                                        if (onFetchLyricsForTrack(track)) batchSuccess++
                                        batchDone++
                                    }
                                    statusText = "Saved offline lyrics for $batchSuccess of $batchTotal tracks"
                                    haptics.pattern(Haptics.Pattern.DONE)
                                }
                            },
                            enabled = !isBatchRunning,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VoxPalette.Accent,
                                contentColor = VoxPalette.OnAccent,
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("maintenance_fetch_all_lyrics_btn"),
                        ) {
                            Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Fetch Offline Lyrics (${missingLyrics.size.coerceAtMost(40)})")
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = VoxPalette.CardHigh,
                            border = BorderStroke(0.5.dp, VoxPalette.Divider),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                missingLyrics.take(20).forEachIndexed { idx, track ->
                                    if (idx > 0) HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = track.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = VoxPalette.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = cleanArtistLabel(track),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = VoxPalette.TextSecondary,
                                                maxLines = 1,
                                            )
                                        }
                                        TextButton(
                                            enabled = !isBatchRunning,
                                            onClick = {
                                                haptics.tick()
                                                scope.launch {
                                                    val ok = onFetchLyricsForTrack(track)
                                                    statusText = if (ok) "Saved lyrics for \"${track.title}\"" else "No lyrics found for \"${track.title}\""
                                                }
                                            },
                                        ) {
                                            Text("Fetch")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                MaintenanceTab.STORAGE -> {
                    val totalBytes = artworkCacheBytes + lyricsCacheBytes + tempFilesBytes + databaseSizeBytes
                    com.tanmaydatta.onecraft.ui.components.StorageUsageBreakdownCard(
                        refreshKey = totalBytes,
                        extraArtworkCacheBytes = artworkCacheBytes,
                        extraUpdatesBytes = tempFilesBytes,
                        onRefreshRequested = onRefreshCaches,
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = VoxPalette.CardHigh,
                        border = BorderStroke(0.5.dp, VoxPalette.Divider),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = VoxPalette.Accent)
                                    Column {
                                        Text(
                                            text = "App Cache & Database",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = VoxPalette.TextPrimary,
                                        )
                                        Text(
                                            text = "Total: ${formatBytes(totalBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = VoxPalette.TextSecondary,
                                        )
                                    }
                                }
                                IconButton(onClick = { haptics.tick(); onRefreshCaches() }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh sizes", tint = VoxPalette.TextSecondary)
                                }
                            }
                            HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)
                            StorageRow(
                                title = "Artwork Cache",
                                sizeLabel = formatBytes(artworkCacheBytes),
                                onClear = {
                                    haptics.tick()
                                    onClearArtworkCache()
                                    statusText = "Artwork cache cleared"
                                },
                            )
                            HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)
                            StorageRow(
                                title = "Lyrics Memory Cache",
                                sizeLabel = formatBytes(lyricsCacheBytes),
                                onClear = {
                                    haptics.tick()
                                    onClearLyricsCache()
                                    statusText = "Lyrics memory cache cleared"
                                },
                            )
                            HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)
                            StorageRow(
                                title = "Temp & M3U Export Files",
                                sizeLabel = formatBytes(tempFilesBytes),
                                onClear = {
                                    haptics.tick()
                                    onClearTempFiles()
                                    statusText = "Temporary & export files cleaned"
                                },
                            )
                            HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = "Library Database (Room)",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = VoxPalette.TextPrimary,
                                    )
                                    Text(
                                        text = "Playlists, stats & saved tracks",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VoxPalette.TextSecondary,
                                    )
                                }
                                Text(
                                    text = formatBytes(databaseSizeBytes),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = VoxPalette.TextSecondary,
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            haptics.pattern(Haptics.Pattern.DONE)
                            onClearArtworkCache()
                            onClearLyricsCache()
                            onClearTempFiles()
                            statusText = "Cleared all caches & temporary files"
                        },
                        modifier = Modifier.fillMaxWidth().testTag("maintenance_clear_all_cache_btn"),
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear All Caches")
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun StorageRow(
    title: String,
    sizeLabel: String,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = VoxPalette.TextPrimary,
            )
            Text(
                text = sizeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = VoxPalette.TextSecondary,
            )
        }
        TextButton(onClick = onClear) {
            Text("Clear", color = VoxPalette.Accent)
        }
    }
}

@Composable
private fun EmptyMaintenanceCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VoxPalette.CardHigh,
        border = BorderStroke(0.5.dp, VoxPalette.Divider),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = VoxPalette.Accent, modifier = Modifier.size(28.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = VoxPalette.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VoxPalette.TextSecondary,
            )
        }
    }
}

private fun findDuplicateGroups(tracks: List<MediaTrack>): List<DuplicateGroup> {
    return tracks
        .groupBy { t ->
            val cleanTitle = t.title.trim().lowercase().replace(Regex("""\s+"""), " ")
            val cleanArtist = cleanArtistLabel(t).trim().lowercase()
            val bucketDur = (t.durationMs / 3000L)
            "$cleanTitle|$cleanArtist|$bucketDur"
        }
        .filter { (key, group) -> key.isNotBlank() && group.size > 1 }
        .map { (key, group) ->
            val sorted = group.sortedByDescending { t ->
                (if (!t.artworkUriString.isNullOrBlank()) 4 else 0) +
                    (if (t.embeddedLyrics.isNotBlank()) 3 else 0) +
                    (if (t.playCount > 0) 2 else 0) +
                    (if (t.isLiked) 2 else 0) +
                    (if (!cleanArtistLabel(t).equals("Unknown Artist", true)) 2 else 0)
            }
            DuplicateGroup(
                key = key,
                keep = sorted.first(),
                extras = sorted.drop(1),
            )
        }
}

private fun formatBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe >= 1024L * 1024L * 1024L -> "%.2f GB".format(safe / (1024.0 * 1024.0 * 1024.0))
        safe >= 1024L * 1024L -> "%.1f MB".format(safe / (1024.0 * 1024.0))
        safe >= 1024L -> "%.0f KB".format(safe / 1024.0)
        else -> "$safe B"
    }
}
