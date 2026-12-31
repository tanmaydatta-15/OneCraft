/*
 * OneCraft — Unified Offline-First Media & Creative Suite
 * Copyright (C) 2025-2026 Tanmay Datta
 * OpenTune-themed local media folder browser with batch hide/scan filter controls.
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.tanmaydatta.onecraft.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.ui.component.GroupedTrackRow
import com.tanmaydatta.onecraft.ui.component.OneCraftSubScreenHeader
import com.tanmaydatta.onecraft.ui.component.formatBytes
import com.tanmaydatta.onecraft.ui.component.groupedCardShape
import com.tanmaydatta.onecraft.ui.theme.TabularMonoTextStyle
import com.tanmaydatta.onecraft.ui.theme.glassBorderColor
import com.tanmaydatta.onecraft.ui.theme.oneCraftDividerColor

private enum class FolderFilterMode(val label: String) {
    ALL("All"),
    VISIBLE("Visible"),
    HIDDEN("Hidden"),
}

private enum class FolderSortMode(val label: String) {
    NAME("Name"),
    TRACKS("Most tracks"),
    SIZE("Largest"),
}

@Composable
fun FoldersScreen(
    tracks: List<MediaTrack>,
    currentTrackId: String?,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onPlayNext: (MediaTrack) -> Unit,
    onToggleLike: (MediaTrack) -> Unit,
    onAddToPlaylist: (MediaTrack) -> Unit,
    onShowSongInfo: (MediaTrack) -> Unit,
    onBack: () -> Unit,
    excludedFolders: Set<String> = emptySet(),
    folderWhitelistMode: Boolean = false,
    onSetExcludedFolders: (Set<String>) -> Unit = {},
    onToggleFolderWhitelistMode: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var multiSelectMode by rememberSaveable { mutableStateOf(false) }
    var batchSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var filterMode by rememberSaveable { mutableStateOf(FolderFilterMode.ALL) }
    var sortMode by rememberSaveable { mutableStateOf(FolderSortMode.NAME) }

    BackHandler {
        when {
            multiSelectMode -> {
                multiSelectMode = false
                batchSelection = emptySet()
            }
            selectedFolder != null -> selectedFolder = null
            else -> onBack()
        }
    }

    val normalizedExcluded = remember(excludedFolders) {
        excludedFolders.map { it.trim().trimEnd('/').lowercase() }.toSet()
    }

    fun isFolderHidden(folder: String): Boolean {
        val norm = folder.trim().trimEnd('/').lowercase()
        return if (folderWhitelistMode) {
            normalizedExcluded.isNotEmpty() && norm !in normalizedExcluded
        } else {
            norm in normalizedExcluded
        }
    }

    val allFolders = remember(tracks) {
        tracks
            .groupBy { it.folderPath.trimEnd('/').ifBlank { "Internal Storage" } }
            .entries
            .toList()
    }

    val displayedFolders = remember(allFolders, normalizedExcluded, folderWhitelistMode, filterMode, sortMode) {
        val filtered = allFolders.filter { (folder, _) ->
            val hidden = isFolderHidden(folder)
            when (filterMode) {
                FolderFilterMode.ALL -> true
                FolderFilterMode.VISIBLE -> !hidden
                FolderFilterMode.HIDDEN -> hidden
            }
        }
        when (sortMode) {
            FolderSortMode.NAME -> filtered.sortedBy { it.key.lowercase() }
            FolderSortMode.TRACKS -> filtered.sortedByDescending { it.value.size }
            FolderSortMode.SIZE -> filtered.sortedByDescending { entry -> entry.value.sumOf { it.sizeBytes } }
        }
    }

    val totalBytesAll = remember(allFolders) { allFolders.sumOf { (_, list) -> list.sumOf { it.sizeBytes } } }
    val hiddenCount = remember(allFolders, normalizedExcluded, folderWhitelistMode) {
        allFolders.count { (folder, _) -> isFolderHidden(folder) }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("folders_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            OneCraftSubScreenHeader(
                title = when {
                    multiSelectMode -> "${batchSelection.size} selected"
                    selectedFolder != null -> selectedFolder?.substringAfterLast('/')?.ifBlank { selectedFolder } ?: "Folders"
                    else -> "Folders"
                },
                subtitle = when {
                    multiSelectMode -> "Choose folders to hide or show in library scan"
                    selectedFolder != null -> selectedFolder
                    else -> "${allFolders.size} folders • ${tracks.size} items • ${formatBytes(totalBytesAll)}${if (hiddenCount > 0) " • $hiddenCount hidden" else ""}"
                },
                onBack = {
                    when {
                        multiSelectMode -> {
                            multiSelectMode = false
                            batchSelection = emptySet()
                        }
                        selectedFolder != null -> selectedFolder = null
                        else -> onBack()
                    }
                },
                backTestTag = "folders_back_btn",
                trailingTopContent = {
                    if (selectedFolder == null && allFolders.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                multiSelectMode = !multiSelectMode
                                if (!multiSelectMode) batchSelection = emptySet()
                            },
                            modifier = Modifier.testTag("folders_batch_select_btn"),
                        ) {
                            Icon(
                                imageVector = if (multiSelectMode) Icons.Rounded.Close else Icons.Rounded.Checklist,
                                contentDescription = if (multiSelectMode) "Cancel selection" else "Batch select folders",
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            )

            if (selectedFolder == null) {
                // Filter & Sort Chips Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FolderFilterMode.entries.forEach { mode ->
                        FilterChip(
                            selected = filterMode == mode,
                            onClick = { filterMode = mode },
                            label = { Text(mode.label) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("folders_filter_${mode.name.lowercase()}"),
                        )
                    }
                    FilterChip(
                        selected = sortMode != FolderSortMode.NAME,
                        onClick = {
                            val nextIdx = (sortMode.ordinal + 1) % FolderSortMode.entries.size
                            sortMode = FolderSortMode.entries[nextIdx]
                        },
                        label = { Text("Sort: ${sortMode.label}") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("folders_sort_cycle_btn"),
                    )
                    FilterChip(
                        selected = folderWhitelistMode,
                        onClick = { onToggleFolderWhitelistMode(!folderWhitelistMode) },
                        label = { Text(if (folderWhitelistMode) "Scan: Allowlist" else "Scan: Exclude") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("folders_whitelist_toggle_btn"),
                    )
                }

                if (displayedFolders.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = when (filterMode) {
                                FolderFilterMode.HIDDEN -> "No hidden folders."
                                FolderFilterMode.VISIBLE -> "All folders are hidden by your scan filter."
                                FolderFilterMode.ALL -> "No folders found yet. Tap Scan Local Media from Library or the + dock."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.glassBorderColor()),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    displayedFolders.forEachIndexed { idx, (folder, folderTracks) ->
                                        val totalBytes = folderTracks.sumOf { it.sizeBytes }
                                        val hidden = isFolderHidden(folder)
                                        val isChecked = folder in batchSelection
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .minimumInteractiveComponentSize()
                                                .clickable {
                                                    if (multiSelectMode) {
                                                        batchSelection = if (isChecked) {
                                                            batchSelection - folder
                                                        } else {
                                                            batchSelection + folder
                                                        }
                                                    } else {
                                                        selectedFolder = folder
                                                    }
                                                }
                                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                                .testTag("folder_row_${idx}"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = when {
                                                    multiSelectMode && isChecked -> Icons.Rounded.CheckCircle
                                                    multiSelectMode -> Icons.Rounded.RadioButtonUnchecked
                                                    hidden -> Icons.Rounded.FolderOff
                                                    else -> Icons.Rounded.Folder
                                                },
                                                contentDescription = if (hidden) "Hidden folder" else "Media folder",
                                                tint = when {
                                                    multiSelectMode && isChecked -> MaterialTheme.colorScheme.primary
                                                    hidden -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    else -> MaterialTheme.colorScheme.primary
                                                },
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(14.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Text(
                                                        text = folder.substringAfterLast('/').ifBlank { folder },
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (hidden) {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        },
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                    if (hidden) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        ) {
                                                            Text(
                                                                text = "Hidden",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                                Text(
                                                    text = "${folderTracks.size} items • ${formatBytes(totalBytes)}",
                                                    style = TabularMonoTextStyle,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (!multiSelectMode) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ChevronRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        if (idx < displayedFolders.lastIndex) {
                                            HorizontalDivider(
                                                thickness = 0.5.dp,
                                                color = MaterialTheme.colorScheme.oneCraftDividerColor(),
                                                modifier = Modifier.padding(start = 52.dp, end = 16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (multiSelectMode) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.glassBorderColor()),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val updated = excludedFolders.filterNot { existing ->
                                            batchSelection.any { it.trimEnd('/').equals(existing.trimEnd('/'), ignoreCase = true) }
                                        }.toSet()
                                        onSetExcludedFolders(updated)
                                        batchSelection = emptySet()
                                        multiSelectMode = false
                                    },
                                    enabled = batchSelection.isNotEmpty(),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("folders_batch_show_btn"),
                                ) {
                                    Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Include")
                                }
                                Button(
                                    onClick = {
                                        val updated = excludedFolders + batchSelection
                                        onSetExcludedFolders(updated)
                                        batchSelection = emptySet()
                                        multiSelectMode = false
                                    },
                                    enabled = batchSelection.isNotEmpty(),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("folders_batch_hide_btn"),
                                ) {
                                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Hide (${batchSelection.size})")
                                }
                            }
                        }
                    }
                }
            } else {
                val folderTracks = remember(tracks, selectedFolder) {
                    tracks.filter {
                        it.folderPath.trimEnd('/').ifBlank { "Internal Storage" } == selectedFolder
                    }
                }
                val folderHidden = selectedFolder?.let { isFolderHidden(it) } == true
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (folderTracks.isNotEmpty()) {
                                FilledTonalButton(
                                    onClick = { onPlayTrack(folderTracks.first(), folderTracks) },
                                    shape = CircleShape,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Play folder (${folderTracks.size})")
                                }
                            }
                            selectedFolder?.let { folderPath ->
                                OutlinedButton(
                                    onClick = {
                                        val next = if (folderHidden) {
                                            excludedFolders - folderPath
                                        } else {
                                            excludedFolders + folderPath
                                        }
                                        onSetExcludedFolders(next)
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("folder_detail_toggle_hide_btn"),
                                ) {
                                    Icon(
                                        imageVector = if (folderHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (folderHidden) "Show" else "Hide")
                                }
                            }
                        }
                    }
                    itemsIndexed(folderTracks, key = { _, it -> it.id }) { index, track ->
                        GroupedTrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            shape = groupedCardShape(index, folderTracks.size),
                            showDivider = index < folderTracks.lastIndex,
                            onClick = { onPlayTrack(track, folderTracks) },
                            onPlayNext = { onPlayNext(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) },
                            onToggleLike = { onToggleLike(track) },
                            onShowInfo = { onShowSongInfo(track) }
                        )
                    }
                }
            }
        }
    }
}
