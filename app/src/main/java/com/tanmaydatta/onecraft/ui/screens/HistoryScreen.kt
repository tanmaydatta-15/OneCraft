package com.tanmaydatta.onecraft.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.ui.component.TrackArtwork
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import com.tanmaydatta.onecraft.ui.component.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun HistoryScreen(
    tracks: List<MediaTrack>,
    watchHistoryPaused: Boolean,
    onTogglePauseHistory: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onShareTrack: (MediaTrack) -> Unit,
    onDeleteTrack: (MediaTrack) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedDateRange by remember { mutableStateOf("Any") }
    var showOverflow by remember { mutableStateOf(false) }

    val historyTracks = remember(tracks, searchQuery, selectedFilter, selectedDateRange) {
        val played = tracks
            .filter { it.lastPlayedAt > 0L || it.playCount > 0 }
            .sortedByDescending { it.lastPlayedAt.takeIf { ts -> ts > 0L } ?: it.dateAdded }
        val base = played.ifEmpty { tracks.sortedByDescending { it.dateAdded } }
        val q = searchQuery.trim().lowercase()
        val nowMs = System.currentTimeMillis()
        val startOfTodayMs = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val minTs = when (selectedDateRange) {
            "Today" -> startOfTodayMs
            "7d" -> nowMs - 7L * 24L * 60L * 60L * 1000L
            "30d" -> nowMs - 30L * 24L * 60L * 60L * 1000L
            else -> Long.MIN_VALUE
        }
        base.filter { track ->
            val matchesFilter = when (selectedFilter) {
                "Videos" -> track.mediaType == MediaType.VIDEO
                "Audio" -> track.mediaType == MediaType.AUDIO
                "Shorts" -> track.mediaType == MediaType.VIDEO && (track.durationMs in 1L..95_000L || track.title.contains("short", true))
                else -> true
            }
            val ts = track.lastPlayedAt.takeIf { it > 0L } ?: track.dateAdded
            val matchesDate = selectedDateRange == "Any" || ts >= minTs
            val matchesSearch = q.isEmpty() ||
                track.title.lowercase().contains(q) ||
                track.artist.lowercase().contains(q)
            matchesFilter && matchesDate && matchesSearch
        }
    }

    val totalPlays = remember(historyTracks) { historyTracks.sumOf { it.playCount.coerceAtLeast(1) } }
    val totalDurationMs = remember(historyTracks) { historyTracks.sumOf { it.durationMs.coerceAtLeast(0L) } }

    val csvExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            val snapshot = historyTracks.toList()
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val csv = buildHistoryCsv(snapshot)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        } ?: error("Cannot open output stream")
                        snapshot.size
                    }
                }
                res.onSuccess { count ->
                    Toast.makeText(context, "Exported $count history row(s) to CSV", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, "CSV export failed: ${err.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val launchCsvExport: () -> Unit = {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        csvExporter.launch("onecraft_history_$stamp.csv")
    }

    val todayShorts = remember(historyTracks) {
        historyTracks.filter { it.mediaType == MediaType.VIDEO && (it.durationMs in 1L..95_000L || it.title.contains("short", true)) }
            .ifEmpty { historyTracks.filter { it.mediaType == MediaType.VIDEO }.take(6) }
    }

    val groupedByDay = remember(historyTracks) {
        val dayFmt = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
        val todayStr = dayFmt.format(Date())
        historyTracks.groupBy { track ->
            val ts = track.lastPlayedAt.takeIf { it > 0L } ?: track.dateAdded
            val label = if (ts > 0L) dayFmt.format(Date(ts)) else "Recent"
            if (label == todayStr) "Today" else label
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("history_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar: ← History + Search + ⋮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("history_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                Text(
                    text = "History",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = launchCsvExport,
                    enabled = historyTracks.isNotEmpty(),
                    modifier = Modifier.testTag("history_export_csv_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = "Export CSV"
                    )
                }
                Box {
                    IconButton(
                        onClick = { showOverflow = true },
                        modifier = Modifier.testTag("history_overflow_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "History options"
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflow,
                        onDismissRequest = { showOverflow = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Export CSV") },
                            enabled = historyTracks.isNotEmpty(),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.FileDownload,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showOverflow = false
                                launchCsvExport()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (watchHistoryPaused) "Resume watch history" else "Pause watch history") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (watchHistoryPaused) Icons.Rounded.PlayCircleOutline else Icons.Rounded.PauseCircleOutline,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showOverflow = false
                                onTogglePauseHistory(!watchHistoryPaused)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Clear all watch history") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showOverflow = false
                                onClearHistory()
                            }
                        )
                    }
                }
            }

            // Search watch history pill
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search watch history") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("history_search_input")
            )

            // Filter Chips: All | Videos | Audio | Shorts
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(listOf("All", "Videos", "Audio", "Shorts"), key = { "hist_chip_$it" }) { chip ->
                    val selected = selectedFilter == chip
                    FilterChip(
                        selected = selected,
                        onClick = { selectedFilter = chip },
                        label = {
                            Text(
                                text = chip,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.onBackground,
                            selectedLabelColor = MaterialTheme.colorScheme.background
                        ),
                        modifier = Modifier.testTag("history_filter_${chip.lowercase()}")
                    )
                }
            }

            // Date range chips: Any | Today | 7d | 30d
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(listOf("Any", "Today", "7d", "30d"), key = { "hist_range_$it" }) { range ->
                    val selected = selectedDateRange == range
                    FilterChip(
                        selected = selected,
                        onClick = { selectedDateRange = range },
                        label = {
                            Text(
                                text = range,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("history_range_${range.lowercase()}")
                    )
                }
            }

            // Compact power-user summary bar
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("history_summary_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${historyTracks.size} items",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$totalPlays plays",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatDuration(totalDurationMs),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (watchHistoryPaused) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.PauseCircleOutline, contentDescription = null)
                        Text(
                            text = "Watch history is paused. Local plays won't be recorded.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 112.dp)
            ) {
                if (todayShorts.isNotEmpty() && selectedFilter != "Audio") {
                    item(key = "history_shorts_header") {
                        Text(
                            text = "Today • Vertical Clips",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    item(key = "history_shorts_carousel") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(todayShorts, key = { "hist_short_${it.id}" }) { clip ->
                                Surface(
                                    onClick = { onPlayTrack(clip, todayShorts) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .width(116.dp)
                                        .aspectRatio(9f / 15f)
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        TrackArtwork(
                                            track = clip,
                                            cornerRadius = 12.dp,
                                            decodeSizePx = 320,
                                            showVideoBadge = false,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        0.55f to Color.Transparent,
                                                        1.0f to Color.Black.copy(alpha = 0.80f)
                                                    )
                                                )
                                        )
                                        Text(
                                            text = clip.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(8.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }

                if (historyTracks.isEmpty()) {
                    item(key = "history_empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "No watch history yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Videos and audio tracks you play offline appear here chronologically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    groupedByDay.forEach { (dateLabel, itemsForDay) ->
                        val dayDurationMs = itemsForDay.sumOf { it.durationMs.coerceAtLeast(0L) }
                        item(key = "hist_date_$dateLabel") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = dateLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${itemsForDay.size} items · ${formatDuration(dayDurationMs)}",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(itemsForDay, key = { "hist_row_${dateLabel}_${it.id}" }) { track ->
                            var rowMenu by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayTrack(track, historyTracks) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("history_item_${track.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(132.dp)
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(10.dp))
                                ) {
                                    TrackArtwork(
                                        track = track,
                                        cornerRadius = 10.dp,
                                        decodeSizePx = 320,
                                        showVideoBadge = false,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = Color.Black.copy(alpha = 0.80f),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(5.dp)
                                    ) {
                                        Text(
                                            text = formatDuration(track.durationMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${cleanArtistLabel(track)} • ${track.playCount.coerceAtLeast(1)} plays",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box {
                                    IconButton(onClick = { rowMenu = true }) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "Track options"
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = rowMenu,
                                        onDismissRequest = { rowMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Share") },
                                            onClick = {
                                                rowMenu = false
                                                onShareTrack(track)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete file") },
                                            onClick = {
                                                rowMenu = false
                                                onDeleteTrack(track)
                                            }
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

internal fun escapeCsvCell(raw: String): String {
    val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
    return if (needsQuotes) {
        "\"${raw.replace("\"", "\"\"")}\""
    } else {
        raw
    }
}

internal fun buildHistoryCsv(tracks: List<MediaTrack>): String {
    val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    val sb = StringBuilder()
    sb.append("Title,Artist,Type,DurationMs,PlayCount,LastPlayedIso\n")
    tracks.forEach { track ->
        val ts = track.lastPlayedAt.takeIf { it > 0L } ?: track.dateAdded
        val iso = if (ts > 0L) isoFmt.format(Date(ts)) else ""
        sb.append(escapeCsvCell(track.title)).append(',')
            .append(escapeCsvCell(track.artist)).append(',')
            .append(escapeCsvCell(track.mediaType.name)).append(',')
            .append(track.durationMs.coerceAtLeast(0L)).append(',')
            .append(track.playCount.coerceAtLeast(0)).append(',')
            .append(escapeCsvCell(iso))
            .append('\n')
    }
    return sb.toString()
}
