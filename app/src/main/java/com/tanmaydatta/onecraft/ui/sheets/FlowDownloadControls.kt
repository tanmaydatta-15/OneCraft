/*
 * OneCraft — Flow-Style Download Sheet Modes & Storage Dashboard
 * UI layout adapted from Flow (https://github.com/Flow-Tube/Flow, commit
 * 59398518a648a69a582bc29d236fc75fda755a65), licensed under GPL-3.0-only.
 * Modified for OneCraft (2026-12-26): wired to OneCraft's NewPipe Extractor downloader,
 * cache accounting, and SharedPreferences-backed Compact/Classic toggle.
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.tanmaydatta.onecraft.ui.sheets

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanmaydatta.onecraft.downloader.StreamFormatOption
import com.tanmaydatta.onecraft.ui.component.formatBytes
import kotlin.math.roundToInt

private const val PREFS_NAME = "onecraft_download_ui_prefs"
private const val KEY_COMPACT_MODE = "compact_mode"
private const val KEY_DEFAULT_CODEC = "default_codec"
private const val KEY_MAX_CONCURRENT = "max_concurrent_downloads"
private const val KEY_CONNECTIONS_PER_FILE = "connections_per_file"

enum class FlowDownloadSheetMode(val label: String) {
    COMPACT("Compact"),
    CLASSIC("Classic"),
}

enum class FlowVideoCodecChoice(val label: String, val ytDlpSort: String) {
    VP9("VP9", "vp9"),
    H264("H264", "avc1"),
    AV1("AV1", "av01"),
}

object FlowDownloadUiPrefs {
    fun isCompactMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_COMPACT_MODE, true)

    fun setCompactMode(context: Context, compact: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_COMPACT_MODE, compact).apply()
    }

    /** Defaults to VP9 (NOT AV1) for broad hardware decode compatibility. */
    fun defaultCodec(context: Context): FlowVideoCodecChoice {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DEFAULT_CODEC, FlowVideoCodecChoice.VP9.name)
        return FlowVideoCodecChoice.entries.firstOrNull { it.name == raw } ?: FlowVideoCodecChoice.VP9
    }

    fun setDefaultCodec(context: Context, codec: FlowVideoCodecChoice) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_DEFAULT_CODEC, codec.name).apply()
    }

    fun maxConcurrentDownloads(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_MAX_CONCURRENT, 2).coerceIn(1, 5)

    fun setMaxConcurrentDownloads(context: Context, count: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_MAX_CONCURRENT, count.coerceIn(1, 5)).apply()
    }

    fun connectionsPerFile(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_CONNECTIONS_PER_FILE, 3).coerceIn(1, 8)

    fun setConnectionsPerFile(context: Context, count: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_CONNECTIONS_PER_FILE, count.coerceIn(1, 8)).apply()
    }
}

@Composable
fun FlowDownloadSheetModeToggle(
    mode: FlowDownloadSheetMode,
    onModeChange: (FlowDownloadSheetMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FlowDownloadSheetMode.entries.forEach { option ->
                val selected = option == mode
                Surface(
                    onClick = { onModeChange(option) },
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("download_mode_${option.name.lowercase()}"),
                ) {
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun FlowCompactDownloadPanel(
    title: String,
    onTitleChange: (String) -> Unit,
    isAudioOnly: Boolean,
    onAudioOnlyChange: (Boolean) -> Unit,
    videoOptions: List<StreamFormatOption>,
    selectedVideoId: String?,
    onSelectVideoId: (String) -> Unit,
    selectedContainer: String,
    onSelectContainer: (String) -> Unit,
    selectedAudioFormat: String,
    onSelectAudioFormat: (String) -> Unit,
    includeSubtitles: Boolean,
    onIncludeSubtitlesChange: (Boolean) -> Unit,
    connections: Int,
    onConnectionsChange: (Int) -> Unit,
    onDownload: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            singleLine = true,
            label = { Text("Title") },
            modifier = Modifier.fillMaxWidth(),
        )

        // Video / Audio segmented pill
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(modifier = Modifier.padding(4.dp)) {
                listOf(false to "Video", true to "Audio").forEach { (audio, label) ->
                    val selected = isAudioOnly == audio
                    Surface(
                        onClick = { onAudioOnlyChange(audio) },
                        shape = CircleShape,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize(),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 8.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (!isAudioOnly && videoOptions.isNotEmpty()) {
            Text("Quality", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            val distinct = remember(videoOptions) {
                videoOptions.distinctBy { it.resolutionLabel }.take(6)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                distinct.chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        rowItems.forEach { opt ->
                            val selected = selectedVideoId == opt.formatId
                            Surface(
                                onClick = { onSelectVideoId(opt.formatId) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = opt.resolutionLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (opt.fileSizeBytes > 0L) {
                                        Text(
                                            text = formatBytes(opt.fileSizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                        repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        // Format selector
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Format", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(68.dp))
            val choices = if (isAudioOnly) listOf("m4a", "opus", "mp3") else listOf("mp4", "mkv")
            val current = if (isAudioOnly) selectedAudioFormat else selectedContainer
            choices.forEach { ext ->
                FilterChip(
                    selected = current.equals(ext, ignoreCase = true),
                    onClick = { if (isAudioOnly) onSelectAudioFormat(ext) else onSelectContainer(ext) },
                    label = { Text(ext.uppercase()) },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                )
            }
        }

        // Subtitles toggle
        if (!isAudioOnly) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable { onIncludeSubtitlesChange(!includeSubtitles) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Text("Subtitles", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = includeSubtitles, onCheckedChange = onIncludeSubtitlesChange)
            }
        }

        // Connections stepper: - 3 +
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Connections", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = { onConnectionsChange((connections - 1).coerceAtLeast(1)) },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Fewer connections")
                }
                Text(
                    text = connections.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(
                    onClick = { onConnectionsChange((connections + 1).coerceAtMost(8)) },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "More connections")
                }
            }
        }

        Button(
            onClick = onDownload,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("compact_download_start_btn"),
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isAudioOnly) "Download Audio" else "Download Video", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun FlowClassicDownloadPanel(
    videoOptions: List<StreamFormatOption>,
    audioOptions: List<StreamFormatOption>,
    selectedVideoId: String?,
    onSelectVideoId: (String) -> Unit,
    selectedAudioId: String?,
    onSelectAudioOnly: (String) -> Unit,
    selectedCodec: FlowVideoCodecChoice,
    onSelectCodec: (FlowVideoCodecChoice) -> Unit,
    includeSubtitles: Boolean,
    onIncludeSubtitlesChange: (Boolean) -> Unit,
    onDownload: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Codec preference", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowVideoCodecChoice.entries.forEach { codec ->
                FilterChip(
                    selected = selectedCodec == codec,
                    onClick = { onSelectCodec(codec) },
                    label = { Text(codec.label) },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                )
            }
        }

        if (videoOptions.isNotEmpty()) {
            Text("Video Resolutions", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            val distinct = remember(videoOptions) {
                videoOptions.distinctBy { it.resolutionLabel }.take(9)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                distinct.chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        rowItems.forEach { opt ->
                            val selected = selectedVideoId == opt.formatId
                            Surface(
                                onClick = { onSelectVideoId(opt.formatId) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = opt.resolutionLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (opt.fileSizeBytes > 0L) {
                                        Text(
                                            text = formatBytes(opt.fileSizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        if (audioOptions.isNotEmpty()) {
            Text("Audio Only", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                audioOptions.take(3).forEach { opt ->
                    val selected = selectedVideoId == null && selectedAudioId == opt.formatId
                    Surface(
                        onClick = { onSelectAudioOnly(opt.formatId) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = opt.codecLabel.ifBlank { opt.ext.uppercase() },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (opt.fileSizeBytes > 0L) formatBytes(opt.fileSizeBytes) else opt.ext.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable { onIncludeSubtitlesChange(!includeSubtitles) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Text("Subtitles", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = includeSubtitles, onCheckedChange = onIncludeSubtitlesChange)
        }

        Button(
            onClick = onDownload,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("classic_download_start_btn"),
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Download", fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Flow-style storage overview dashboard for Settings › Storage:
 * location card, device free space bar, segmented cache breakdown bar,
 * and download performance sliders.
 */
@Composable
fun FlowStorageDashboardCard(
    videoCacheBytes: Long,
    audioCacheBytes: Long,
    artworkCacheBytes: Long,
    otherCacheBytes: Long,
    onClearVideoCache: () -> Unit,
    onClearAudioCache: () -> Unit,
    onClearArtworkCache: () -> Unit,
    onClearOtherCache: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val (freeBytes, totalBytes) = remember {
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.availableBytes to stat.totalBytes
        }.getOrDefault(0L to 1L)
    }
    val usedFraction = ((totalBytes - freeBytes).toFloat() / totalBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    val totalCache = (videoCacheBytes + audioCacheBytes + artworkCacheBytes + otherCacheBytes).coerceAtLeast(1L)

    var maxConcurrent by remember { mutableIntStateOf(FlowDownloadUiPrefs.maxConcurrentDownloads(context)) }
    var connectionsPerFile by remember { mutableIntStateOf(FlowDownloadUiPrefs.connectionsPerFile(context)) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Storage location + free space bar
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Download location", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("Downloads / Music · OneCraft", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = "${Formatter.formatShortFileSize(context, freeBytes)} free",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(usedFraction)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }

        // Native Canvas storage usage breakdown visualization across Media, Documents & Downloads
        com.tanmaydatta.onecraft.ui.components.StorageUsageBreakdownCard(
            refreshKey = videoCacheBytes + audioCacheBytes + artworkCacheBytes + otherCacheBytes,
            extraAudioCacheBytes = audioCacheBytes,
            extraArtworkCacheBytes = artworkCacheBytes,
            extraUpdatesBytes = videoCacheBytes,
        )

        // Segmented cache breakdown card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Cache breakdown", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                val videoColor = MaterialTheme.colorScheme.primary
                val audioColor = MaterialTheme.colorScheme.tertiary
                val artworkColor = MaterialTheme.colorScheme.secondary
                val otherColor = MaterialTheme.colorScheme.outline

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    listOf(
                        videoCacheBytes to videoColor,
                        audioCacheBytes to audioColor,
                        artworkCacheBytes to artworkColor,
                        otherCacheBytes to otherColor,
                    ).forEach { (bytes, color) ->
                        val weight = bytes.toFloat() / totalCache.toFloat()
                        if (weight > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .weight(weight)
                                    .fillMaxHeight()
                                    .background(color),
                            )
                        }
                    }
                }

                CacheBreakdownRow("Videos", videoCacheBytes, videoColor, onClearVideoCache)
                CacheBreakdownRow("Audio", audioCacheBytes, audioColor, onClearAudioCache)
                CacheBreakdownRow("Artwork", artworkCacheBytes, artworkColor, onClearArtworkCache)
                CacheBreakdownRow("Other", otherCacheBytes, otherColor, onClearOtherCache)
            }
        }

        // Performance sliders
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Download performance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Downloads at once", style = MaterialTheme.typography.bodyMedium)
                    Text("$maxConcurrent", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = maxConcurrent.toFloat(),
                    onValueChange = { maxConcurrent = it.roundToInt().coerceIn(1, 5) },
                    onValueChangeFinished = { FlowDownloadUiPrefs.setMaxConcurrentDownloads(context, maxConcurrent) },
                    valueRange = 1f..5f,
                    steps = 3,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Connections per file", style = MaterialTheme.typography.bodyMedium)
                    Text("$connectionsPerFile", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = connectionsPerFile.toFloat(),
                    onValueChange = { connectionsPerFile = it.roundToInt().coerceIn(1, 8) },
                    onValueChangeFinished = { FlowDownloadUiPrefs.setConnectionsPerFile(context, connectionsPerFile) },
                    valueRange = 1f..8f,
                    steps = 6,
                )
            }
        }
    }
}

@Composable
private fun CacheBreakdownRow(
    label: String,
    bytes: Long,
    dotColor: Color,
    onClear: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = Formatter.formatShortFileSize(context, bytes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(6.dp))
        TextButton(
            onClick = onClear,
            modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
            Text("Clear")
        }
    }
}
