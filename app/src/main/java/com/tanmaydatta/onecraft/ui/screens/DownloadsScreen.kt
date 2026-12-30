/*
 * OneCraft — Concurrent Downloads Manager (Pause / Resume / Multi-Format)
 * Copyright (C) 2025-2026 Tanmay Datta
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.tanmaydatta.onecraft.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.tanmaydatta.onecraft.data.local.DocumentRecordEntity
import com.tanmaydatta.onecraft.data.model.DownloadTaskUi
import com.tanmaydatta.onecraft.data.model.JobStatus
import com.tanmaydatta.onecraft.data.model.MediaSource
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.ui.component.OpenTuneFilterChipRow
import com.tanmaydatta.onecraft.ui.component.formatBytes
import com.tanmaydatta.onecraft.ui.theme.TabularMonoTextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val DlBg = Color(0xFF000000)
private val DlCard = Color(0xFF1C1C1E)
private val DlCardHigh = Color(0xFF2C2C2E)
private val DlAccent = Color(0xFFFA243C)
private val DlDivider = Color.White.copy(alpha = 0.08f)
private val DlMuted = Color(0xFF9A9AA0)

private data class DownloadFileEntry(
    val id: String,
    val name: String,
    val category: String,
    val sizeBytes: Long,
    val sourceLabel: String,
    val codecLabel: String? = null,
    val timestampMs: Long,
    val uriString: String,
    val localPath: String? = null,
    val linkedTrack: MediaTrack? = null,
    val thumbnailUrl: String? = null,
    val metadataScore: Int = 0,
)

private fun normalizeDedupTitle(raw: String): String =
    raw.substringBeforeLast('.')
        .lowercase(Locale.US)
        .replace(Regex("""\[[^\]]*\]|\([^)]*\)"""), " ")
        .replace(Regex("""[^a-z0-9]+"""), " ")
        .trim()

private fun isUnknownArtistLabel(raw: String): Boolean {
    val norm = raw.trim().lowercase(Locale.US)
    return norm.isBlank() ||
        norm == "unknown" ||
        norm == "unknown artist" ||
        norm == "<unknown>" ||
        norm == "download/onecraft" ||
        norm == "onecraft download" ||
        norm == "local audio" ||
        norm == "local video"
}

private fun cleanArtistForRow(raw: String): String {
    val cleaned = raw
        .substringBefore("·")
        .substringBefore("•")
        .trim()
    return if (isUnknownArtistLabel(cleaned)) raw.trim() else cleaned
}

@Composable
fun DownloadsScreen(
    downloads: List<DownloadTaskUi>,
    tracks: List<MediaTrack>,
    documents: List<DocumentRecordEntity>,
    onOpenSettings: () -> Unit,
    onPlayTrack: (MediaTrack, List<MediaTrack>) -> Unit,
    onOpenDocumentUri: (Uri, String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onPauseDownload: (String) -> Unit = {},
    onResumeDownload: (String) -> Unit = {},
    onPauseAll: () -> Unit = {},
    onResumeAll: () -> Unit = {},
    onRetryDownload: (DownloadTaskUi) -> Unit = {},
    onOpenNewDownload: () -> Unit = {},
    onShareTrack: (MediaTrack) -> Unit,
    onDeleteTrack: (MediaTrack) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme

    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var infoEntry by remember { mutableStateOf<DownloadFileEntry?>(null) }
    var renameEntry by remember { mutableStateOf<DownloadFileEntry?>(null) }
    var renameText by remember { mutableStateOf("") }
    var refreshKey by remember { mutableIntStateOf(0) }

    val storageStats = remember(refreshKey) {
        runCatching {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            val totalGb = (stat.blockCountLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
            val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
            val usedGb = (totalGb - freeGb).coerceAtLeast(0.0)
            String.format(Locale.US, "%.1f / %.1f GB · %.1f GB free", usedGb, totalGb, freeGb)
        }.getOrDefault("Offline local storage")
    }

    val queueTasks = remember(downloads) {
        downloads.filter {
            it.status == JobStatus.RUNNING ||
                it.status == JobStatus.QUEUED ||
                it.status == JobStatus.PAUSED ||
                it.status == JobStatus.FAILED
        }
    }
    val runningCount = remember(queueTasks) {
        queueTasks.count { it.status == JobStatus.RUNNING || it.status == JobStatus.QUEUED }
    }
    val pausedCount = remember(queueTasks) {
        queueTasks.count { it.status == JobStatus.PAUSED }
    }

    val allDownloadedEntries = remember(downloads, tracks, documents, refreshKey) {
        val candidates = mutableListOf<DownloadFileEntry>()

        fun isGenericTitle(raw: String): Boolean {
            val norm = normalizeDedupTitle(raw)
            return norm.isBlank() ||
                norm == "onecraft audio" ||
                norm == "onecraft video" ||
                norm == "onecraft download" ||
                norm == "unknown" ||
                norm == "audio" ||
                norm == "video"
        }

        tracks.filter { it.source == MediaSource.DOWNLOADED || it.source == MediaSource.EXPORTED }
            .forEach { t ->
                val cat = if (t.mediaType == MediaType.VIDEO) "Video" else "Audio"
                val codec = t.mimeType.substringAfterLast('/', "").uppercase(Locale.US)
                    .takeIf { it.isNotBlank() && it != "*" && it != "OCTET-STREAM" }
                val score =
                    (if (!isGenericTitle(t.title)) 10 else 0) +
                        (if (!isUnknownArtistLabel(t.artist)) 8 else 0) +
                        (if (!t.artworkUriString.isNullOrBlank()) 8 else 0) +
                        (if (codec != null) 3 else 0) + 4
                candidates += DownloadFileEntry(
                    id = "trk_${t.id}",
                    name = t.title,
                    category = cat,
                    sizeBytes = t.sizeBytes,
                    sourceLabel = cleanArtistForRow(t.artist).ifBlank { "OneCraft Download" },
                    codecLabel = codec,
                    timestampMs = t.dateAdded,
                    uriString = t.uriString,
                    linkedTrack = t,
                    thumbnailUrl = t.artworkUriString?.takeIf { it.isNotBlank() },
                    metadataScore = score,
                )
            }

        downloads.filter { it.status == JobStatus.COMPLETED }.forEach { dl ->
            val pathFromUri = dl.localUriString?.takeIf { it.startsWith("file://") }
                ?.let { runCatching { Uri.parse(it).path }.getOrNull() }
            val fmtStr = dl.formatBadge ?: dl.preset.label
            val isAudio = fmtStr.contains("MP3", true) ||
                fmtStr.contains("OPUS", true) ||
                fmtStr.contains("M4A", true) ||
                fmtStr.contains("FLAC", true) ||
                fmtStr.contains("Audio", true)
            val cat = if (isAudio) "Audio" else "Video"
            val sz = dl.totalBytes.coerceAtLeast(dl.downloadedBytes)
            val codec = (dl.formatBadge ?: dl.preset.extension).uppercase(Locale.US).take(14)
            val host = runCatching { Uri.parse(dl.url).host?.removePrefix("www.") }.getOrNull() ?: "OneCraft"
            val score =
                (if (!isGenericTitle(dl.title)) 8 else 0) +
                    (if (!fmtStr.isBlank()) 4 else 0) + 2
            candidates += DownloadFileEntry(
                id = "dl_${dl.id}",
                name = dl.title,
                category = cat,
                sizeBytes = sz,
                sourceLabel = host,
                codecLabel = codec,
                timestampMs = dl.createdAt,
                uriString = dl.localUriString.orEmpty(),
                localPath = pathFromUri,
                metadataScore = score,
            )
        }

        documents.filter {
            it.parentFolder.contains("Download", true) || it.parentFolder.contains("OneCraft", true)
        }.forEach { doc ->
            candidates += DownloadFileEntry(
                id = "doc_${doc.uriString.hashCode()}",
                name = doc.displayName,
                category = "Documents",
                sizeBytes = doc.sizeBytes,
                sourceLabel = doc.parentFolder.ifBlank { "Downloads" },
                codecLabel = doc.displayName.substringAfterLast('.', "").uppercase(Locale.US).takeIf { it.isNotBlank() },
                timestampMs = doc.modifiedAtMs,
                uriString = doc.uriString,
                metadataScore = 5,
            )
        }

        runCatching {
            val dlDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OneCraft")
            if (dlDir.exists() && dlDir.isDirectory) {
                dlDir.listFiles()?.filter {
                    it.isFile && !it.name.startsWith(".") && !it.name.endsWith(".part") && !it.name.endsWith(".meta.json")
                }?.forEach { file ->
                    val ext = file.extension.lowercase(Locale.US)
                    val cat = when (ext) {
                        "mp4", "mkv", "webm", "mov" -> "Video"
                        "mp3", "m4a", "opus", "flac", "wav", "ogg" -> "Audio"
                        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md" -> "Documents"
                        else -> "Other"
                    }
                    candidates += DownloadFileEntry(
                        id = "file_${file.absolutePath.hashCode()}",
                        name = file.nameWithoutExtension.ifBlank { file.name },
                        category = cat,
                        sizeBytes = file.length(),
                        sourceLabel = "Download/OneCraft",
                        codecLabel = ext.uppercase(Locale.US).takeIf { it.isNotBlank() },
                        timestampMs = file.lastModified(),
                        uriString = Uri.fromFile(file).toString(),
                        localPath = file.absolutePath,
                        metadataScore = 1,
                    )
                }
            }
        }

        // Prefer entries with real artist/artwork/codec metadata over raw Download/OneCraft file scans
        val sorted = candidates.sortedWith(
            compareByDescending<DownloadFileEntry> { it.metadataScore }
                .thenByDescending { it.timestampMs }
        )
        val result = mutableListOf<DownloadFileEntry>()
        val seenUris = mutableSetOf<String>()
        val seenSizes = mutableSetOf<String>()
        val seenNormKeys = mutableSetOf<String>()

        for (entry in sorted) {
            val uriKey = entry.uriString.trim().lowercase(Locale.US)
            val pathUriKey = entry.localPath?.let { Uri.fromFile(File(it)).toString().lowercase(Locale.US) }
            val sizeKey = if (entry.sizeBytes > 10_000L) "${entry.category}:${entry.sizeBytes}" else null
            val normName = normalizeDedupTitle(entry.name)
            val normFile = entry.localPath?.let { normalizeDedupTitle(File(it).name) }

            val isDup = (uriKey.isNotBlank() && uriKey in seenUris) ||
                (pathUriKey != null && pathUriKey in seenUris) ||
                (sizeKey != null && sizeKey in seenSizes) ||
                (normName.isNotBlank() && !isGenericTitle(entry.name) && normName in seenNormKeys) ||
                (!normFile.isNullOrBlank() && normFile in seenNormKeys)

            if (isDup) continue

            if (uriKey.isNotBlank()) seenUris += uriKey
            if (pathUriKey != null) seenUris += pathUriKey
            if (sizeKey != null) seenSizes += sizeKey
            if (normName.isNotBlank() && !isGenericTitle(entry.name)) seenNormKeys += normName
            if (!normFile.isNullOrBlank()) seenNormKeys += normFile
            result += entry
        }

        result.sortedByDescending { it.timestampMs }
    }

    val filteredEntries = remember(allDownloadedEntries, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        allDownloadedEntries.filter { entry ->
            val catOk = selectedCategory == "All" || entry.category == selectedCategory
            val qOk = q.isEmpty() ||
                entry.name.lowercase(Locale.US).contains(q) ||
                entry.sourceLabel.lowercase(Locale.US).contains(q) ||
                (entry.codecLabel?.lowercase(Locale.US)?.contains(q) == true)
            catOk && qOk
        }
    }

    val playableTracks = remember(filteredEntries) {
        filteredEntries.mapNotNull { it.linkedTrack }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DlBg)
            .testTag("downloads_manager_screen")
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 128.dp)
        ) {
            // Crimson-to-black gradient hero header
            item(key = "dl_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0f to Color(0xFF7D0D20),
                                0.58f to Color(0xFF28050C),
                                1f to DlBg
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("downloads_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = onOpenNewDownload,
                                modifier = Modifier.testTag("downloads_add_btn")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "New download", tint = Color.White)
                            }
                            IconButton(
                                onClick = { showSearch = !showSearch },
                                modifier = Modifier.testTag("downloads_search_btn")
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = "Search downloads", tint = Color.White)
                            }
                            IconButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.testTag("downloads_settings_btn")
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = "Download settings", tint = Color.White)
                            }
                        }

                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Downloads",
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.8).sp
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = storageStats,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    playableTracks.firstOrNull()?.let { onPlayTrack(it, playableTracks) }
                                },
                                enabled = playableTracks.isNotEmpty(),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DlAccent,
                                    contentColor = Color.White,
                                    disabledContainerColor = DlAccent.copy(alpha = 0.35f),
                                    disabledContentColor = Color.White.copy(alpha = 0.5f)
                                ),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("downloads_play_all_btn")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Play", fontWeight = FontWeight.Bold)
                            }
                            FilledTonalButton(
                                onClick = {
                                    val shuffled = playableTracks.shuffled()
                                    shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
                                },
                                enabled = playableTracks.isNotEmpty(),
                                shape = CircleShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.14f),
                                    contentColor = Color.White,
                                    disabledContainerColor = Color.White.copy(alpha = 0.06f),
                                    disabledContentColor = Color.White.copy(alpha = 0.4f)
                                ),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("downloads_shuffle_btn")
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Shuffle", fontWeight = FontWeight.Bold)
                            }
                        }

                        if (showSearch) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search downloaded files", color = DlMuted) },
                                singleLine = true,
                                shape = CircleShape,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = DlCard,
                                    unfocusedContainerColor = DlCard,
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = DlAccent.copy(alpha = 0.6f),
                                    unfocusedBorderColor = DlDivider,
                                    cursorColor = DlAccent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }

            item(key = "dl_filters") {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    OpenTuneFilterChipRow(
                        items = listOf("All", "Audio", "Video", "Documents", "Other"),
                        selectedItem = selectedCategory,
                        onSelect = { selectedCategory = it }
                    )
                }
            }

            if (queueTasks.isNotEmpty()) {
                item(key = "dl_active_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TRANSFERS (${queueTasks.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = DlAccent,
                            modifier = Modifier.weight(1f)
                        )
                        if (runningCount > 0) {
                            OutlinedButton(
                                onClick = onPauseAll,
                                shape = CircleShape,
                                border = BorderStroke(0.8.dp, DlDivider),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("downloads_pause_all_btn")
                            ) {
                                Icon(Icons.Rounded.Pause, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Pause All", style = MaterialTheme.typography.labelMedium, color = Color.White)
                            }
                        }
                        if (pausedCount > 0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            FilledTonalButton(
                                onClick = onResumeAll,
                                shape = CircleShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = DlAccent,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("downloads_resume_all_btn")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Resume All", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                items(queueTasks, key = { "active_dl_${it.id}" }) { task ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        ConcurrentDownloadTaskCard(
                            task = task,
                            onPause = { onPauseDownload(task.id) },
                            onResume = { onResumeDownload(task.id) },
                            onRetry = { onRetryDownload(task) },
                            onCancel = { onCancelDownload(task.id) }
                        )
                    }
                }
            }

            if (filteredEntries.isEmpty() && queueTasks.isEmpty()) {
                item(key = "dl_empty") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = DlCard,
                        border = BorderStroke(0.5.dp, DlDivider),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = null,
                                tint = DlAccent,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "No downloads yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Download MP4, Opus, M4A, FLAC, or documents straight to your device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = DlMuted
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = onOpenNewDownload,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DlAccent,
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Download URL")
                            }
                        }
                    }
                }
            } else if (filteredEntries.isNotEmpty()) {
                item(key = "dl_count_header") {
                    Text(
                        text = "${filteredEntries.size} ${if (filteredEntries.size == 1) "item" else "items"}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = DlMuted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                itemsIndexed(filteredEntries, key = { _, e -> e.id }) { idx, entry ->
                    DownloadPlaylistRow(
                        entry = entry,
                        onOpen = {
                            when {
                                entry.linkedTrack != null -> onPlayTrack(entry.linkedTrack, playableTracks.ifEmpty { tracks })
                                entry.category == "Documents" && entry.uriString.isNotBlank() ->
                                    onOpenDocumentUri(Uri.parse(entry.uriString), entry.name)
                                entry.uriString.isNotBlank() -> {
                                    runCatching {
                                        val targetUri = if (entry.localPath != null) {
                                            FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                File(entry.localPath)
                                            )
                                        } else {
                                            Uri.parse(entry.uriString)
                                        }
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW)
                                                .setData(targetUri)
                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        )
                                    }
                                }
                            }
                        },
                        onShare = {
                            if (entry.linkedTrack != null) {
                                onShareTrack(entry.linkedTrack)
                            } else if (entry.localPath != null) {
                                runCatching {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        File(entry.localPath)
                                    )
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "*/*"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share ${entry.name}"))
                                }
                            }
                        },
                        onRename = {
                            renameEntry = entry
                            renameText = entry.name
                        },
                        onInfo = { infoEntry = entry },
                        onDelete = {
                            if (entry.linkedTrack != null) {
                                onDeleteTrack(entry.linkedTrack)
                            } else if (entry.localPath != null) {
                                runCatching { File(entry.localPath).delete() }
                                refreshKey++
                            }
                        }
                    )
                    if (idx < filteredEntries.lastIndex) {
                        HorizontalDivider(
                            color = DlDivider,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 76.dp, end = 16.dp)
                        )
                    }
                }
            }
        }
    }

    infoEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { infoEntry = null },
            containerColor = DlCard,
            titleContentColor = Color.White,
            textContentColor = Color.White.copy(alpha = 0.85f),
            title = { Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Category: ${entry.category}")
                    Text("Source: ${entry.sourceLabel}")
                    if (!entry.codecLabel.isNullOrBlank()) Text("Format: ${entry.codecLabel}")
                    Text("Size: ${if (entry.sizeBytes > 0L) formatBytes(entry.sizeBytes) else "Unknown"}")
                    if (!entry.localPath.isNullOrBlank()) {
                        Text("Path: ${entry.localPath}", style = MaterialTheme.typography.bodySmall, color = DlMuted)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { infoEntry = null }) { Text("Close", color = DlAccent) }
            }
        )
    }

    renameEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { renameEntry = null },
            containerColor = DlCard,
            titleContentColor = Color.White,
            title = { Text("Rename file") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("File name") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = DlAccent,
                        unfocusedBorderColor = DlDivider,
                        cursorColor = DlAccent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val path = entry.localPath
                        val clean = renameText.trim()
                        if (!path.isNullOrBlank() && clean.isNotBlank()) {
                            runCatching {
                                val src = File(path)
                                val dest = File(src.parentFile, clean)
                                if (src.exists()) src.renameTo(dest)
                            }
                            refreshKey++
                        }
                        renameEntry = null
                    }
                ) {
                    Text("Rename", color = DlAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameEntry = null }) { Text("Cancel", color = DlMuted) }
            }
        )
    }
}

@Composable
private fun ConcurrentDownloadTaskCard(
    task: DownloadTaskUi,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val pct = (task.progress.coerceIn(0f, 1f) * 100f).toInt()
    val transferredText = remember(task.downloadedBytes, task.totalBytes) {
        when {
            task.totalBytes > 0L -> "${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}"
            task.downloadedBytes > 0L -> "${formatBytes(task.downloadedBytes)} downloaded"
            else -> task.preset.label
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = DlCard,
        border = BorderStroke(
            width = 0.8.dp,
            color = when (task.status) {
                JobStatus.FAILED -> cs.error.copy(alpha = 0.55f)
                JobStatus.PAUSED -> Color.White.copy(alpha = 0.14f)
                else -> DlAccent.copy(alpha = 0.45f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_task_${task.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = when (task.status) {
                        JobStatus.FAILED -> Color(0xFF3A1215)
                        JobStatus.PAUSED -> DlCardHigh
                        else -> Color(0x33FA243C)
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when (task.status) {
                                JobStatus.FAILED -> Icons.Rounded.ErrorOutline
                                JobStatus.PAUSED -> Icons.Rounded.Pause
                                else -> Icons.Rounded.Download
                            },
                            contentDescription = null,
                            tint = when (task.status) {
                                JobStatus.FAILED -> cs.error
                                JobStatus.PAUSED -> DlMuted
                                else -> DlAccent
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(task.formatBadge ?: task.preset.extension.uppercase())
                            task.engineLabel?.let { append(" • $it") }
                            append(" • $transferredText")
                        },
                        style = TabularMonoTextStyle.copy(fontSize = 11.sp),
                        color = DlMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = "$pct%",
                    style = TabularMonoTextStyle,
                    fontWeight = FontWeight.Bold,
                    color = if (task.status == JobStatus.FAILED) cs.error else DlAccent
                )
            }

            if (task.status == JobStatus.RUNNING || task.status == JobStatus.PAUSED || task.status == JobStatus.QUEUED) {
                LinearProgressIndicator(
                    progress = { task.progress.coerceIn(0f, 1f) },
                    color = DlAccent,
                    trackColor = DlCardHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val telemetry = when (task.status) {
                    JobStatus.QUEUED -> task.statusMessage ?: "Queued…"
                    JobStatus.PAUSED -> task.statusMessage ?: "Paused • Tap Resume to continue"
                    JobStatus.FAILED -> task.errorMessage ?: task.statusMessage ?: "Transfer failed • Tap Retry"
                    JobStatus.RUNNING -> buildString {
                        append(task.stage.label)
                        val detail = task.statusMessage?.takeIf {
                            it.isNotBlank() && !it.equals(task.stage.label, ignoreCase = true)
                        } ?: task.speedLabel
                        if (!detail.isNullOrBlank()) append(" • $detail")
                        task.etaLabel?.let { append(" • ETA $it") }
                    }
                    JobStatus.COMPLETED -> task.statusMessage ?: "Completed"
                }
                Text(
                    text = telemetry,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (task.status == JobStatus.FAILED) cs.error else DlMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (task.status) {
                        JobStatus.RUNNING, JobStatus.QUEUED -> {
                            IconButton(
                                onClick = onPause,
                                modifier = Modifier.testTag("download_pause_${task.id}")
                            ) {
                                Icon(Icons.Rounded.Pause, contentDescription = "Pause download", tint = DlAccent)
                            }
                        }
                        JobStatus.PAUSED -> {
                            IconButton(
                                onClick = onResume,
                                modifier = Modifier.testTag("download_resume_${task.id}")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download", tint = DlAccent)
                            }
                        }
                        JobStatus.FAILED -> {
                            IconButton(
                                onClick = onRetry,
                                modifier = Modifier.testTag("download_retry_${task.id}")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Retry download", tint = DlAccent)
                            }
                        }
                        JobStatus.COMPLETED -> Unit
                    }
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("download_cancel_${task.id}")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel download", tint = DlMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadPlaylistRow(
    entry: DownloadFileEntry,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }
    var videoThumb by remember(entry.uriString, entry.localPath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(entry.category, entry.thumbnailUrl, entry.uriString, entry.localPath) {
        if (entry.thumbnailUrl.isNullOrBlank() && entry.category == "Video") {
            videoThumb = withContext(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                runCatching {
                    when {
                        !entry.localPath.isNullOrBlank() && File(entry.localPath).exists() ->
                            retriever.setDataSource(entry.localPath)
                        entry.uriString.isNotBlank() ->
                            retriever.setDataSource(context, Uri.parse(entry.uriString))
                        else -> return@runCatching null
                    }
                    retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.frameAtTime
                }.getOrNull().also { runCatching { retriever.release() } }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = DlCardHigh,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = when (entry.category) {
                        "Audio" -> Icons.Rounded.AudioFile
                        "Video" -> Icons.Rounded.Movie
                        "Documents" -> Icons.Rounded.Description
                        else -> Icons.Rounded.InsertDriveFile
                    },
                    contentDescription = null,
                    tint = DlAccent,
                    modifier = Modifier.size(22.dp)
                )
                if (!entry.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = entry.thumbnailUrl,
                        contentDescription = "${entry.name} thumbnail",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                    )
                } else if (videoThumb != null) {
                    Image(
                        bitmap = videoThumb!!.asImageBitmap(),
                        contentDescription = "${entry.name} video thumbnail",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = buildList {
                if (entry.sourceLabel.isNotBlank()) add(entry.sourceLabel)
                if (!entry.codecLabel.isNullOrBlank()) add(entry.codecLabel)
                if (entry.sizeBytes > 0L) add(formatBytes(entry.sizeBytes))
            }.joinToString(" · ")
            Text(
                text = meta.ifBlank { entry.category },
                style = MaterialTheme.typography.bodySmall,
                color = DlMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    Icons.Rounded.MoreHoriz,
                    contentDescription = "More options",
                    tint = DlMuted
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = DlCardHigh
            ) {
                DropdownMenuItem(
                    text = { Text("Open", color = Color.White) },
                    onClick = { menuExpanded = false; onOpen() }
                )
                DropdownMenuItem(
                    text = { Text("Share", color = Color.White) },
                    onClick = { menuExpanded = false; onShare() }
                )
                if (!entry.localPath.isNullOrBlank()) {
                    DropdownMenuItem(
                        text = { Text("Rename", color = Color.White) },
                        onClick = { menuExpanded = false; onRename() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Info", color = Color.White) },
                    onClick = { menuExpanded = false; onInfo() }
                )
                DropdownMenuItem(
                    text = { Text("Delete", color = cs.error) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}
