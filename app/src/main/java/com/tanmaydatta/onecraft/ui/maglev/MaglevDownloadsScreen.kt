/*
 * Adapted from Kaos599/Maglev DownloadCard.tsx and MessageBar.tsx (GPL-3.0).
 * See THIRD_PARTY_NOTICES.md.
 */
package com.tanmaydatta.onecraft.ui.maglev

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanmaydatta.onecraft.R
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadEngine
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadFilter
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadItem
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadState
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadStore
import com.tanmaydatta.onecraft.data.maglev.MaglevFormatters
import com.tanmaydatta.onecraft.data.maglev.MaglevFoundClassifier
import java.util.Locale

@Composable
fun MaglevDownloadsScreen(
    engine: MaglevDownloadEngine,
    contentPadding: PaddingValues,
    onOpenBrowser: () -> Unit,
    onOpenMediaDownloader: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val allItems by engine.items.collectAsStateWithLifecycle()

    var selectedFilter by rememberSaveable { mutableStateOf(MaglevDownloadFilter.ALL) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var dismissedClipboardUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }

    fun refreshClipboard() {
        val candidate = readClipboardHttpUrl(context)
        clipboardUrl = candidate?.takeIf {
            it != dismissedClipboardUrl && !engine.store.hasUrl(it)
        }
    }

    LaunchedEffect(Unit) { refreshClipboard() }
    LaunchedEffect(allItems.size) {
        clipboardUrl = clipboardUrl?.takeIf { !engine.store.hasUrl(it) }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshClipboard()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val filteredItems = remember(allItems, selectedFilter) {
        MaglevDownloadStore.filterItems(allItems, selectedFilter)
    }
    val activeCount = remember(allItems) {
        MaglevDownloadStore.countForFilter(allItems, MaglevDownloadFilter.DOWNLOADING)
    }
    val completedCount = remember(allItems) {
        MaglevDownloadStore.countForFilter(allItems, MaglevDownloadFilter.COMPLETED)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaglevColors.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.maglev_downloads_title),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaglevColors.TextPrimary,
                            ),
                        )
                        if (activeCount > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaglevColors.CyanSoft,
                                border = BorderStroke(1.dp, MaglevColors.Cyan.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    text = "$activeCount active",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = MaglevColors.Cyan,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = if (allItems.isEmpty()) {
                            "Resumable HTTP/HTTPS & HLS queue"
                        } else {
                            "${allItems.size} total • $completedCount done"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(color = MaglevColors.TextSecondary),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onOpenBrowser,
                        shape = RoundedCornerShape(12.dp),
                        color = MaglevColors.Card,
                        border = BorderStroke(1.dp, MaglevColors.Border),
                        modifier = Modifier.testTag("downloads_open_browser_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = stringResource(R.string.nav_browser),
                                tint = MaglevColors.Cyan,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.nav_browser),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = MaglevColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                    }

                    Surface(
                        onClick = onOpenMediaDownloader,
                        shape = RoundedCornerShape(12.dp),
                        color = MaglevColors.Card,
                        border = BorderStroke(1.dp, MaglevColors.Border),
                        modifier = Modifier.testTag("downloads_open_media_downloader_button"),
                    ) {
                        Box(
                            modifier = Modifier.size(width = 48.dp, height = 42.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VideoFile,
                                contentDescription = stringResource(R.string.maglev_media_downloader_switch),
                                tint = MaglevColors.Lime,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            // Clipboard quick-bar: "Copied link -> Download"
            AnimatedVisibility(
                visible = clipboardUrl != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                clipboardUrl?.let { link ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaglevColors.Card,
                        border = BorderStroke(1.dp, MaglevColors.Lime.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 12.dp)
                            .testTag("maglev_clipboard_bar"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                tint = MaglevColors.Lime,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.maglev_copied_link_cta),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = MaglevColors.Lime,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                )
                                Text(
                                    text = MaglevFoundClassifier.nameOf(link),
                                    style = MaterialTheme.typography.bodySmall.copy(color = MaglevColors.TextSecondary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = {
                                    engine.enqueue(link).onSuccess {
                                        onShowMessage("Queued ${it.fileName}")
                                        dismissedClipboardUrl = link
                                        clipboardUrl = null
                                    }.onFailure {
                                        onShowMessage(it.message ?: "Invalid URL")
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaglevColors.Lime,
                                    contentColor = MaglevColors.OnAccent,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("maglev_clipboard_download_btn"),
                            ) {
                                Text(
                                    text = "Download",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                            IconButton(
                                onClick = {
                                    dismissedClipboardUrl = link
                                    clipboardUrl = null
                                },
                                modifier = Modifier.testTag("maglev_clipboard_dismiss_btn"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss copied link",
                                    tint = MaglevColors.TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Filter pills with counts
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MaglevDownloadFilter.entries.forEach { filter ->
                    val count = MaglevDownloadStore.countForFilter(allItems, filter)
                    val selected = filter == selectedFilter
                    val accent = when (filter) {
                        MaglevDownloadFilter.DOWNLOADING -> MaglevColors.Cyan
                        MaglevDownloadFilter.COMPLETED -> MaglevColors.Lime
                        MaglevDownloadFilter.PAUSED -> MaglevColors.Amber
                        MaglevDownloadFilter.ALL -> MaglevColors.TextPrimary
                    }
                    Surface(
                        onClick = { selectedFilter = filter },
                        shape = CircleShape,
                        color = if (selected) accent.copy(alpha = 0.16f) else MaglevColors.Card,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) accent else MaglevColors.Border,
                        ),
                        modifier = Modifier.testTag("maglev_filter_${filter.name.lowercase(Locale.US)}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = if (selected) accent else MaglevColors.TextSecondary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                            )
                            Text(
                                text = count.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (selected) accent else MaglevColors.TextMuted,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                        }
                    }
                }
            }

            // Download list or empty state
            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaglevColors.Card,
                            border = BorderStroke(1.dp, MaglevColors.Border),
                            modifier = Modifier.size(64.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    tint = MaglevColors.Cyan,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                        Text(
                            text = if (allItems.isEmpty()) "No downloads yet" else "Nothing in ${selectedFilter.label}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = MaglevColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                        Text(
                            text = "Tap + to paste a direct URL or HLS (.m3u8) link, or capture streams in Browser.",
                            style = MaterialTheme.typography.bodySmall.copy(color = MaglevColors.TextSecondary),
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = onOpenBrowser,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaglevColors.Lime,
                                contentColor = MaglevColors.OnAccent,
                            ),
                            modifier = Modifier.testTag("maglev_empty_open_browser_btn"),
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Browser", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("maglev_downloads_list"),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 2.dp,
                        bottom = contentPadding.calculateBottomPadding() + 88.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filteredItems, key = { it.id }) { item ->
                        MaglevDownloadCard(
                            item = item,
                            onPause = { engine.pause(item.id) },
                            onResume = { engine.resume(item.id) },
                            onOpen = {
                                engine.openDownloadedFile(context, item).onFailure { err ->
                                    onShowMessage(err.message ?: "Unable to open file")
                                }
                            },
                            onRemove = {
                                engine.remove(item.id, deleteFiles = true)
                                onShowMessage("Removed ${item.fileName}")
                            },
                        )
                    }
                }
            }
        }

        // Neon lime Floating "+" button
        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = MaglevColors.Lime,
            contentColor = MaglevColors.OnAccent,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = 18.dp,
                    bottom = contentPadding.calculateBottomPadding() + 18.dp,
                )
                .testTag("maglev_add_download_fab"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.maglev_add_download),
                modifier = Modifier.size(28.dp),
            )
        }
    }

    if (showAddDialog) {
        MaglevAddUrlDialog(
            initialUrl = readClipboardHttpUrl(context).orEmpty(),
            onDismiss = { showAddDialog = false },
            onAdd = { url, customName ->
                engine.enqueue(url, customFileName = customName).onSuccess {
                    onShowMessage("Added ${it.fileName}")
                    showAddDialog = false
                }.onFailure { err ->
                    onShowMessage(err.message ?: "Invalid URL")
                }
            },
        )
    }
}

@Composable
private fun MaglevDownloadCard(
    item: MaglevDownloadItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val accent = when (item.state) {
        MaglevDownloadState.COMPLETED -> MaglevColors.Lime
        MaglevDownloadState.FAILED -> MaglevColors.Error
        MaglevDownloadState.PAUSED -> MaglevColors.Amber
        MaglevDownloadState.QUEUED,
        MaglevDownloadState.RESOLVING,
        MaglevDownloadState.DOWNLOADING -> MaglevColors.Cyan
    }
    val iconBg = when (item.state) {
        MaglevDownloadState.COMPLETED -> MaglevColors.LimeSoft
        MaglevDownloadState.FAILED -> MaglevColors.ErrorSoft
        MaglevDownloadState.PAUSED -> MaglevColors.AmberSoft
        else -> MaglevColors.CyanSoft
    }
    val leadingIcon: ImageVector = when {
        item.state == MaglevDownloadState.COMPLETED -> Icons.Rounded.CheckCircle
        item.state == MaglevDownloadState.FAILED -> Icons.Rounded.ErrorOutline
        item.mimeType?.startsWith("audio/") == true -> Icons.Rounded.AudioFile
        item.isHls || item.fileName.substringAfterLast('.', "").lowercase(Locale.US) in MaglevFoundClassifier.videoExtensions ->
            Icons.Rounded.VideoFile
        else -> Icons.Rounded.InsertDriveFile
    }

    val statusText = remember(item) { buildStatusLine(item) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaglevColors.Card,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.state == MaglevDownloadState.COMPLETED) MaglevColors.Lime.copy(alpha = 0.28f) else MaglevColors.Border,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = item.state == MaglevDownloadState.COMPLETED, onClick = onOpen)
            .testTag("maglev_download_card_${item.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(iconBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = MaglevColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = if (item.state == MaglevDownloadState.COMPLETED) MaglevColors.Lime
                            else if (item.state == MaglevDownloadState.FAILED) MaglevColors.Error
                            else MaglevColors.TextSecondary,
                            fontSize = 12.sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    when {
                        item.state.isActive -> IconButton(
                            onClick = onPause,
                            modifier = Modifier.testTag("maglev_pause_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = "Pause download",
                                tint = MaglevColors.Cyan,
                            )
                        }
                        item.state == MaglevDownloadState.COMPLETED -> IconButton(
                            onClick = onOpen,
                            modifier = Modifier.testTag("maglev_open_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = "Open file",
                                tint = MaglevColors.Lime,
                            )
                        }
                        item.state == MaglevDownloadState.FAILED -> IconButton(
                            onClick = onResume,
                            modifier = Modifier.testTag("maglev_retry_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Retry download",
                                tint = MaglevColors.Amber,
                            )
                        }
                        else -> IconButton(
                            onClick = onResume,
                            modifier = Modifier.testTag("maglev_resume_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Resume download",
                                tint = MaglevColors.Lime,
                            )
                        }
                    }

                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.testTag("maglev_remove_${item.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Remove download",
                            tint = MaglevColors.TextMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            MaglevProgressBar(
                progress = item.progressFraction,
                color = accent,
                indeterminate = item.isIndeterminate,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
    }
}

private fun buildStatusLine(item: MaglevDownloadItem): String {
    return when (item.state) {
        MaglevDownloadState.COMPLETED -> {
            val size = MaglevFormatters.formatBytes(item.downloadedBytes.coerceAtLeast(item.totalBytes))
            "${item.doneLabel()} • $size"
        }
        MaglevDownloadState.FAILED -> item.errorMessage ?: "Download failed"
        MaglevDownloadState.PAUSED -> {
            val done = MaglevFormatters.formatBytes(item.downloadedBytes)
            val total = if (item.totalBytes > 0L) " / ${MaglevFormatters.formatBytes(item.totalBytes)}" else ""
            val seg = if (item.isHls && item.segmentsTotal > 0) " • ${item.segmentsDone}/${item.segmentsTotal} segs" else ""
            "Paused • $done$total$seg"
        }
        MaglevDownloadState.QUEUED -> item.statusNote ?: "Queued…"
        MaglevDownloadState.RESOLVING -> item.statusNote ?: "Connecting…"
        MaglevDownloadState.DOWNLOADING -> {
            val parts = mutableListOf<String>()
            val speed = MaglevFormatters.formatSpeed(item.speedBps)
            if (speed.isNotEmpty()) parts.add(speed)
            val eta = MaglevFormatters.formatEta(item.etaSeconds)
            if (eta.isNotEmpty()) parts.add(eta)
            val done = MaglevFormatters.formatBytes(item.downloadedBytes)
            val sizeLabel = if (item.totalBytes > 0L) "$done / ${MaglevFormatters.formatBytes(item.totalBytes)}" else done
            parts.add(sizeLabel)
            if (item.isHls && item.segmentsTotal > 0) {
                parts.add("${item.segmentsDone}/${item.segmentsTotal} segs")
            }
            parts.joinToString(" • ")
        }
    }
}

@Composable
private fun MaglevAddUrlDialog(
    initialUrl: String,
    onDismiss: () -> Unit,
    onAdd: (String, String?) -> Unit,
) {
    val context = LocalContext.current
    var urlText by remember { mutableStateOf(initialUrl) }
    var nameText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaglevColors.Card,
        titleContentColor = MaglevColors.TextPrimary,
        textContentColor = MaglevColors.TextSecondary,
        title = { Text("Add download", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    label = { Text("Direct URL or HLS (.m3u8)") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = {
                            readClipboardHttpUrl(context)?.let { urlText = it }
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = "Paste URL",
                                tint = MaglevColors.Cyan,
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaglevColors.Cyan,
                        unfocusedBorderColor = MaglevColors.Border,
                        focusedTextColor = MaglevColors.TextPrimary,
                        unfocusedTextColor = MaglevColors.TextPrimary,
                        focusedLabelColor = MaglevColors.Cyan,
                        unfocusedLabelColor = MaglevColors.TextSecondary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("maglev_add_url_input"),
                )
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("File name (optional)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaglevColors.Cyan,
                        unfocusedBorderColor = MaglevColors.Border,
                        focusedTextColor = MaglevColors.TextPrimary,
                        unfocusedTextColor = MaglevColors.TextPrimary,
                        focusedLabelColor = MaglevColors.Cyan,
                        unfocusedLabelColor = MaglevColors.TextSecondary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("maglev_add_name_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(urlText.trim(), nameText.trim().takeIf { it.isNotEmpty() }) },
                enabled = MaglevFoundClassifier.isAllowedHttpUrl(urlText),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaglevColors.Lime,
                    contentColor = MaglevColors.OnAccent,
                ),
                modifier = Modifier.testTag("maglev_add_confirm_btn"),
            ) {
                Text("Queue", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaglevColors.TextSecondary)
            }
        },
    )
}

private fun readClipboardHttpUrl(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim() ?: return null
    if (text.length > 2048 || '\n' in text) return null
    return text.takeIf { MaglevFoundClassifier.isAllowedHttpUrl(it) }
}
