package com.tanmaydatta.onecraft.ui.player

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.ui.component.formatDuration
import com.tanmaydatta.onecraft.ui.screens.VideoChapterItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Clean, light-friendly Material 3 watch content for local/offline videos.
 * Removes online-only clutter (likes, dislikes, subscribe, handles, fake chapters,
 * Wikipedia cards, and synthetic summaries).
 */
internal fun LazyListScope.localVideoWatchItems(
    track: MediaTrack,
    displayTitle: String,
    resolutionLabel: String,
    codecLabel: String,
    durationMs: Long,
    otherVideos: List<MediaTrack>,
    realChapters: List<VideoChapterItem>,
    captionsEnabled: Boolean,
    onAudioMode: () -> Unit,
    onPickSubtitles: () -> Unit,
    onShare: () -> Unit,
    onOpenFileInfo: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRequestRename: () -> Unit,
    onRequestDelete: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSelectVideo: (MediaTrack) -> Unit,
) {
    item(key = "local_watch_header") {
        val metaLine = remember(track, resolutionLabel) {
            formatLocalVideoMetadataLine(track, resolutionLabel)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clickable(onClick = onOpenFileInfo)
                    .testTag("video_player_title"),
            )
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("video_player_more_meta_row"),
                )
            }
            val cleanChannel = remember(track.artist) {
                com.tanmaydatta.onecraft.ui.component.cleanArtistLabel(track)
            }
            if (!com.tanmaydatta.onecraft.ui.component.isUnknownArtistValue(cleanChannel)) {
                val subState by com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsJsonStore.state.collectAsState()
                val isFollowing = remember(subState.channels, cleanChannel) {
                    subState.isFollowing(cleanChannel, cleanChannel)
                }
                val followScope = androidx.compose.runtime.rememberCoroutineScope()
                val followContext = androidx.compose.ui.platform.LocalContext.current
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = cleanChannel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        onClick = {
                            com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsJsonStore.init(followContext)
                            followScope.launch {
                                if (isFollowing) {
                                    com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsJsonStore.unfollowChannel(cleanChannel, cleanChannel)
                                } else {
                                    com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsJsonStore.followChannel(
                                        com.tanmaydatta.onecraft.data.subscriptions.SubscribedChannel(
                                            id = cleanChannel,
                                            name = cleanChannel,
                                            avatarUrl = track.artworkUriString,
                                        )
                                    )
                                }
                            }
                        },
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = if (isFollowing) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("video_channel_follow_btn"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = if (isFollowing) "Following" else "Follow",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isFollowing) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onPrimary
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    item(key = "local_watch_actions") {
        var overflowExpanded by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item("act_audio_mode") {
                    LocalActionPill(
                        icon = Icons.Rounded.Headphones,
                        label = "Audio Mode",
                        onClick = onAudioMode,
                        testTag = "video_action_audio_mode",
                    )
                }
                item("act_subtitles") {
                    LocalActionPill(
                        icon = Icons.Rounded.Subtitles,
                        label = "Subtitles",
                        highlighted = captionsEnabled,
                        onClick = onPickSubtitles,
                        testTag = "video_action_subtitles",
                    )
                }
                item("act_share") {
                    LocalActionPill(
                        icon = Icons.Rounded.Share,
                        label = "Share",
                        onClick = onShare,
                        testTag = "video_action_share",
                    )
                }
                item("act_file_info") {
                    LocalActionPill(
                        icon = Icons.Rounded.Info,
                        label = "File Info",
                        onClick = onOpenFileInfo,
                        testTag = "video_action_file_info",
                    )
                }
                item("act_save") {
                    LocalActionPill(
                        icon = Icons.Rounded.BookmarkBorder,
                        label = "Save",
                        onClick = onAddToPlaylist,
                        testTag = "video_action_save",
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { overflowExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("video_action_overflow"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More file actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { overflowExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                        onClick = {
                            overflowExpanded = false
                            onRequestRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            overflowExpanded = false
                            onRequestDelete()
                        },
                    )
                }
            }
        }
    }

    if (realChapters.isNotEmpty()) {
        item(key = "local_watch_chapters") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Chapters (${realChapters.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(realChapters, key = { it.index }) { chapter ->
                        Surface(
                            onClick = { onSeekTo(chapter.startMs) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = formatDuration(chapter.startMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = chapter.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    if (otherVideos.isNotEmpty()) {
        item(key = "local_watch_up_next_header") {
            Text(
                text = "Up Next",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
            )
        }
        items(otherVideos, key = { "watch_next_${it.id}" }) { nextVideo ->
            LocalVideoUpNextCard(
                video = nextVideo,
                onClick = { onSelectVideo(nextVideo) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun LocalActionPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    testTag: String,
) {
    val bg = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bg,
        border = if (highlighted) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun LocalVideoUpNextCard(
    video: MediaTrack,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val displayTitle = remember(video.title) { formatVideoDisplayTitle(video.title) }
    val resHint = remember(video.title) { extractResolutionHintFromTitle(video.title) }
    val subtitleMeta = remember(video) {
        val sizeText = formatFileSizeCompact(video.sizeBytes)
        val dateText = if (video.dateAdded > 0L) {
            runCatching { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(video.dateAdded)) }.getOrNull().orEmpty()
        } else ""
        listOfNotNull(
            resHint?.takeIf { it.isNotBlank() },
            sizeText.takeIf { it.isNotBlank() },
            dateText.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { extractContainerLabel(video) }
    }
    val thumbKey = video.artworkUriString?.takeIf { it.isNotBlank() } ?: video.uriString
    val thumbnail by produceState<Bitmap?>(initialValue = null, key1 = thumbKey) {
        value = withContext(Dispatchers.IO) {
            loadLocalVideoThumbnailBitmap(context, thumbKey, targetWidthPx = 480, targetHeightPx = 270)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .testTag("up_next_video_${video.id}"),
    ) {
        val bmp = thumbnail
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(40.dp),
            )
        }

        // Strong bottom scrim matching Home's Offline videos carousel for crisp readability.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(92.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.42f to Color.Black.copy(alpha = 0.48f),
                        1f to Color.Black.copy(alpha = 0.86f),
                    ),
                ),
        )

        if (video.durationMs > 0L) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.78f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
            ) {
                Text(
                    text = formatDuration(video.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitleMeta.isNotBlank()) {
                Text(
                    text = subtitleMeta,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.86f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalVideoFileInfoSheet(
    track: MediaTrack,
    resolutionLabel: String,
    codecLabel: String,
    durationMs: Long,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val folder = remember(track) { extractFolderDisplayName(track).ifBlank { "Device Storage" } }
    val container = remember(track) { extractContainerLabel(track).ifBlank { "Unknown" } }
    val sizeText = remember(track.sizeBytes) { formatFileSizeCompact(track.sizeBytes).ifBlank { "Unknown" } }
    val dateAddedText = remember(track.dateAdded) {
        if (track.dateAdded > 0L) {
            runCatching { SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault()).format(Date(track.dateAdded)) }.getOrDefault("Unknown")
        } else "Unknown"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "File Info",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            FileInfoRow("File name", track.title)
            FileInfoRow("Folder", folder)
            FileInfoRow("Duration", formatDuration(durationMs))
            FileInfoRow("Resolution", resolutionLabel.ifBlank { "Unknown" })
            FileInfoRow("Container / Codec", "$container · $codecLabel")
            FileInfoRow("File size", sizeText)
            FileInfoRow("Added", dateAddedText)
        }
    }
}

@Composable
private fun FileInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(130.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

internal fun sanitizeVideoRenameBase(rawInput: String): String {
    return rawInput
        .replace(Regex("""[/\\:*?"<>|]"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .trimEnd('.')
        .trim()
}

internal fun buildVideoDisplayName(rawBase: String, currentDisplayName: String?, fallbackExt: String = ""): String {
    val cleanBase = sanitizeVideoRenameBase(rawBase)
    val existingExt = currentDisplayName
        ?.takeIf { it.contains('.') }
        ?.substringAfterLast('.', "")
        ?.takeIf { it.isNotBlank() && it.length <= 6 }
        ?: fallbackExt.trimStart('.')
    val hasExtAlready = existingExt.isNotBlank() &&
        cleanBase.endsWith(".$existingExt", ignoreCase = true)
    return when {
        cleanBase.isBlank() -> ""
        existingExt.isNotBlank() && !hasExtAlready -> "$cleanBase.$existingExt"
        else -> cleanBase
    }
}

@Composable
internal fun LocalVideoRenameDialog(
    currentTitle: String,
    errorMessage: String? = null,
    isBusy: Boolean = false,
    onClearError: () -> Unit = {},
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(currentTitle) { mutableStateOf(currentTitle) }
    val sanitized = remember(draft) { sanitizeVideoRenameBase(draft) }
    val localValidationError = remember(draft) {
        when {
            draft.isBlank() -> "Enter a file name."
            sanitized.isBlank() -> "Name cannot contain only invalid characters (/ \\ : * ? \" < > |)."
            else -> null
        }
    }
    val displayedError = errorMessage ?: localValidationError
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text("Rename video", fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = {
                    draft = it
                    if (errorMessage != null) onClearError()
                },
                singleLine = true,
                enabled = !isBusy,
                isError = displayedError != null && (errorMessage != null || draft.isNotBlank()),
                supportingText = {
                    if (displayedError != null && (errorMessage != null || draft.isNotBlank())) {
                        Text(displayedError, color = MaterialTheme.colorScheme.error)
                    }
                },
                label = { Text("New name") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("video_rename_input"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (sanitized.isNotBlank()) onConfirm(sanitized)
                },
                enabled = !isBusy && sanitized.isNotBlank(),
            ) {
                Text(if (isBusy) "Saving…" else "Rename", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) { Text("Cancel") }
        },
    )
}

@Composable
internal fun LocalVideoDeleteDialog(
    displayTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete video?", fontWeight = FontWeight.Bold) },
        text = {
            Text("\"$displayTitle\" will be removed from your device library.")
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
            ) {
                Text("Delete", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
