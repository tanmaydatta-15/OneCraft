package com.tanmaydatta.onecraft.ui.music

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.data.subscriptions.LocalWatchSignalsStore
import com.tanmaydatta.onecraft.data.subscriptions.SubscribedChannel
import com.tanmaydatta.onecraft.data.subscriptions.SubscriptionImporter
import com.tanmaydatta.onecraft.data.subscriptions.SubscriptionVideoItem
import com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsJsonStore
import com.tanmaydatta.onecraft.data.subscriptions.YouTubeFeedLoader
import com.tanmaydatta.onecraft.ui.component.formatDuration
import com.tanmaydatta.onecraft.ui.player.formatVideoDisplayTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val SubscriptionFilters = listOf("For You", "Latest", "Today", "Videos", "Music Videos", "Live")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    tracks: List<MediaTrack>,
    contentPadding: PaddingValues,
    onOpenVideoUrl: (String, String) -> Unit,
    onDownloadVideoUrl: (String, String) -> Unit,
    onPlayLocalVideo: (MediaTrack, List<MediaTrack>) -> Unit,
    onOpenDownloader: () -> Unit,
    onOpenPdf: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot by SubscriptionsJsonStore.state.collectAsState()
    val watchSignals by LocalWatchSignalsStore.state.collectAsState()
    var selectedChannelId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedFilter by rememberSaveable { mutableStateOf("For You") }
    var isRefreshing by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }
    var showManageSheet by remember { mutableStateOf(false) }
    var addInput by remember { mutableStateOf("") }
    var isAddingChannel by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        SubscriptionsJsonStore.init(context)
        LocalWatchSignalsStore.init(context)
    }

    // SAF file picker supporting NewPipe / LibreTube / YouTube JSON and OPML subscription exports
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader().readText()
                    }.orEmpty()
                    SubscriptionImporter.parse(raw)
                }
            }
            result.onSuccess { parsed ->
                if (parsed.channels.isEmpty()) {
                    onShowMessage("No YouTube channels found in that file (expected NewPipe, LibreTube, YouTube JSON, or OPML)")
                } else {
                    val added = SubscriptionsJsonStore.mergeChannels(parsed.channels)
                    val total = SubscriptionsJsonStore.state.value.channels.size
                    onShowMessage("Imported $added new (${parsed.channels.size} found via ${parsed.formatName}) • $total total")
                    if (added > 0) {
                        isRefreshing = true
                        YouTubeFeedLoader.refreshFeedForChannels(SubscriptionsJsonStore.state.value.channels)
                        isRefreshing = false
                    }
                }
            }.onFailure { err ->
                onShowMessage(err.message ?: "Failed to read subscription export file")
            }
            isImporting = false
        }
    }

    val launchImportPicker: () -> Unit = {
        importLauncher.launch(
            arrayOf(
                "application/json",
                "text/xml",
                "application/xml",
                "text/x-opml",
                "text/plain",
                "*/*",
            )
        )
    }

    val localVideos = remember(tracks) {
        tracks.filter { it.mediaType == MediaType.VIDEO }
            .sortedByDescending { it.lastPlayedAt.coerceAtLeast(it.dateAdded) }
    }

    val filteredFeed = remember(snapshot.videos, selectedChannelId, selectedFilter, watchSignals) {
        val now = System.currentTimeMillis()
        val oneDayMs = 24L * 3600_000L
        val filtered = snapshot.videos.filter { video ->
            val channelOk = selectedChannelId == null ||
                video.channelId.equals(selectedChannelId, ignoreCase = true)
            if (!channelOk) return@filter false
            when (selectedFilter) {
                "Today" -> video.isLive || (video.publishedAtMs > 0L && now - video.publishedAtMs <= oneDayMs)
                "Videos" -> !video.isLive && !video.isMusicVideo
                "Music Videos" -> video.isMusicVideo
                "Live" -> video.isLive
                else -> true
            }
        }
        when (selectedFilter) {
            "For You" -> watchSignals.rankVideos(filtered, now)
            else -> filtered.sortedWith(
                compareByDescending<SubscriptionVideoItem> { it.isLive }
                    .thenByDescending { it.publishedAtMs }
            )
        }
    }

    val onRefresh: () -> Unit = {
        if (!isRefreshing) {
            scope.launch {
                isRefreshing = true
                val res = YouTubeFeedLoader.refreshFeedForChannels(snapshot.channels)
                res.onFailure { err ->
                    onShowMessage(err.message ?: "Couldn't refresh channel feed")
                }
                isRefreshing = false
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .testTag("vox_subscriptions_screen"),
    ) {
        VoxTopHeader(
            title = "Subscriptions",
            subtitle = if (snapshot.channels.isNotEmpty()) {
                "${snapshot.channels.size} channels • Account-free local feed"
            } else {
                "Flow-style • No account required"
            },
            onOpenDownloader = onOpenDownloader,
            onOpenPdf = onOpenPdf,
            onOpenSettings = onOpenSettings,
            onCustomize = { showManageSheet = true },
        )

        PullToRefreshBox(
            isRefreshing = isRefreshing || isImporting,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Flow-style Import Subscriptions card when list is empty and prompt not dismissed
                if (snapshot.channels.isEmpty() && !snapshot.browseLocallyDismissedPrompt) {
                    item(key = "sub_import_prompt") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = VoxPalette.Card,
                            border = BorderStroke(0.6.dp, VoxPalette.Divider),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp)
                                .testTag("subscriptions_import_prompt_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(VoxPalette.AccentSoft),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FileUpload,
                                            contentDescription = null,
                                            tint = VoxPalette.Accent,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Import Subscriptions",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = VoxPalette.TextPrimary,
                                        )
                                        Text(
                                            text = "Bring NewPipe, LibreTube, or YouTube (JSON / OPML) exports directly into subscriptions.json — no sign-in needed.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = VoxPalette.TextSecondary,
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = launchImportPicker,
                                        enabled = !isImporting,
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VoxPalette.Accent,
                                            contentColor = VoxPalette.OnAccent,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("subscriptions_import_btn"),
                                    ) {
                                        Text(
                                            text = if (isImporting) "Importing…" else "Import Subscriptions",
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { showManageSheet = true },
                                        shape = CircleShape,
                                        border = BorderStroke(0.8.dp, VoxPalette.Divider),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("subscriptions_add_channel_prompt_btn"),
                                    ) {
                                        Text("Add", color = VoxPalette.TextPrimary, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Quick action row when user already has channels or dismissed prompt
                    item(key = "sub_quick_actions") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilledTonalButton(
                                onClick = launchImportPicker,
                                enabled = !isImporting,
                                shape = CircleShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = VoxPalette.AccentSoft,
                                    contentColor = VoxPalette.Accent,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("subscriptions_import_btn"),
                            ) {
                                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isImporting) "Importing…" else "Import JSON / OPML", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onRefresh,
                                enabled = !isRefreshing && snapshot.channels.isNotEmpty(),
                                shape = CircleShape,
                                border = BorderStroke(0.7.dp, VoxPalette.Divider),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("subscriptions_refresh_btn"),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = VoxPalette.TextPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Refresh", color = VoxPalette.TextPrimary, maxLines = 1)
                            }
                        }
                    }
                }

                // Horizontal row of circular channel avatars + All + Manage
                item(key = "sub_channel_avatars") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item(key = "ch_all") {
                            ChannelAvatarPill(
                                label = "All",
                                avatarUrl = null,
                                isSelected = selectedChannelId == null,
                                icon = Icons.Rounded.Groups,
                                onClick = { selectedChannelId = null },
                                testTag = "sub_channel_all",
                            )
                        }
                        items(snapshot.channels, key = { "ch_${it.id}" }) { ch ->
                            ChannelAvatarPill(
                                label = ch.name,
                                avatarUrl = ch.avatarUrl,
                                isSelected = selectedChannelId.equals(ch.id, ignoreCase = true),
                                icon = Icons.Rounded.Subscriptions,
                                onClick = {
                                    selectedChannelId = if (selectedChannelId.equals(ch.id, ignoreCase = true)) {
                                        null
                                    } else {
                                        ch.id
                                    }
                                },
                                testTag = "sub_channel_${ch.id.hashCode()}",
                            )
                        }
                        item(key = "ch_manage") {
                            ChannelAvatarPill(
                                label = "Manage",
                                avatarUrl = null,
                                isSelected = false,
                                icon = Icons.Rounded.Add,
                                onClick = { showManageSheet = true },
                                testTag = "sub_channel_manage",
                            )
                        }
                    }
                }

                // Category filter chips
                item(key = "sub_filter_chips") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(SubscriptionFilters, key = { it }) { filter ->
                            val selected = filter == selectedFilter
                            Surface(
                                onClick = { selectedFilter = filter },
                                shape = CircleShape,
                                color = if (selected) VoxPalette.Accent else VoxPalette.Card,
                                border = BorderStroke(
                                    0.6.dp,
                                    if (selected) VoxPalette.Accent else VoxPalette.Divider,
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("sub_filter_${filter.lowercase(Locale.US).replace(" ", "_")}"),
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = filter,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) VoxPalette.OnAccent else VoxPalette.TextPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                // Local Continue Watching shelf (strictly videos, never polluting Music Home)
                if (localVideos.isNotEmpty() && selectedChannelId == null && (selectedFilter == "For You" || selectedFilter == "Latest")) {
                    item(key = "sub_continue_watching") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            VoxSectionHeader(
                                title = "Continue Watching",
                                subtitle = "Saved videos on this device",
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(localVideos.take(10), key = { "cw_${it.id}" }) { video ->
                                    Column(
                                        modifier = Modifier
                                            .width(210.dp)
                                            .clickable { onPlayLocalVideo(video, localVideos) }
                                            .testTag("sub_local_video_${video.id.hashCode()}"),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(VoxPalette.CardHigh),
                                        ) {
                                            VoxArtwork(
                                                artworkUri = video.artworkUriString ?: video.uriString,
                                                contentDescription = video.title,
                                                cornerRadius = 14.dp,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                            if (video.durationMs > 0L) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = Color.Black.copy(alpha = 0.78f),
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(6.dp),
                                                ) {
                                                    Text(
                                                        text = formatDuration(video.durationMs),
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                        ),
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = formatVideoDisplayTitle(video.title),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = VoxPalette.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = com.tanmaydatta.onecraft.ui.component.cleanArtistLabel(video),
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

                // Vertical 16:9 YouTube subscription feed
                if (filteredFeed.isEmpty()) {
                    item(key = "sub_empty_feed") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = VoxPalette.Card,
                            border = BorderStroke(0.5.dp, VoxPalette.Divider),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Subscriptions,
                                    contentDescription = null,
                                    tint = VoxPalette.Accent,
                                    modifier = Modifier.size(34.dp),
                                )
                                Text(
                                    text = if (snapshot.channels.isEmpty()) {
                                        "No subscribed channels yet"
                                    } else {
                                        "Pull down to fetch latest videos"
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = VoxPalette.TextPrimary,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = if (snapshot.channels.isEmpty()) {
                                        "Import a NewPipe, LibreTube, or YouTube JSON/OPML file, or follow channels manually by @handle or URL."
                                    } else {
                                        "No videos match \"$selectedFilter\" right now. Pull to refresh or add more channels."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VoxPalette.TextSecondary,
                                    textAlign = TextAlign.Center,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilledTonalButton(
                                        onClick = launchImportPicker,
                                        shape = CircleShape,
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = VoxPalette.AccentSoft,
                                            contentColor = VoxPalette.Accent,
                                        ),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Import")
                                    }
                                    OutlinedButton(
                                        onClick = { showManageSheet = true },
                                        shape = CircleShape,
                                        border = BorderStroke(0.7.dp, VoxPalette.Divider),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, tint = VoxPalette.TextPrimary, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Add Channel", color = VoxPalette.TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(filteredFeed, key = { "sv_${it.videoUrl.ifBlank { it.id }}" }) { video ->
                        SubscriptionVideoCard(
                            video = video,
                            onClick = {
                                scope.launch {
                                    LocalWatchSignalsStore.recordOpen(
                                        channelId = video.channelId,
                                        channelName = video.channelName,
                                        topic = LocalWatchSignalsStore.inferTopicKey(video),
                                    )
                                }
                                onOpenVideoUrl(video.videoUrl, video.title)
                            },
                            onDownload = {
                                scope.launch {
                                    LocalWatchSignalsStore.recordOpen(
                                        channelId = video.channelId,
                                        channelName = video.channelName,
                                        topic = LocalWatchSignalsStore.inferTopicKey(video),
                                    )
                                }
                                onDownloadVideoUrl(video.videoUrl, video.title)
                            },
                            onSkip = {
                                scope.launch {
                                    LocalWatchSignalsStore.recordSkip(
                                        channelId = video.channelId,
                                        channelName = video.channelName,
                                        topic = LocalWatchSignalsStore.inferTopicKey(video),
                                    )
                                    onShowMessage("Showing less from ${video.channelName.ifBlank { "this channel" }}")
                                }
                            },
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                    }
                }
            }
        }
    }

    if (showManageSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showManageSheet = false },
            sheetState = sheetState,
            containerColor = VoxPalette.Card,
            contentColor = VoxPalette.TextPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Manage Channels",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = VoxPalette.TextPrimary,
                    )
                    FilledTonalButton(
                        onClick = launchImportPicker,
                        enabled = !isImporting,
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sub_manage_import_btn"),
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = addInput,
                        onValueChange = { addInput = it },
                        placeholder = { Text("@handle, channel URL, or name") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sub_add_channel_input"),
                    )
                    Button(
                        onClick = {
                            val raw = addInput.trim()
                            if (raw.isBlank() || isAddingChannel) return@Button
                            scope.launch {
                                isAddingChannel = true
                                val res = YouTubeFeedLoader.resolveChannel(raw)
                                res.onSuccess { ch ->
                                    SubscriptionsJsonStore.followChannel(ch)
                                    addInput = ""
                                    onShowMessage("Followed ${ch.name}")
                                    YouTubeFeedLoader.refreshFeedForChannels(SubscriptionsJsonStore.state.value.channels)
                                }.onFailure { err ->
                                    onShowMessage(err.message ?: "Could not add channel")
                                }
                                isAddingChannel = false
                            }
                        },
                        enabled = addInput.isNotBlank() && !isAddingChannel,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VoxPalette.Accent,
                            contentColor = VoxPalette.OnAccent,
                        ),
                        modifier = Modifier
                            .heightIn(min = 52.dp)
                            .testTag("sub_add_channel_btn"),
                    ) {
                        if (isAddingChannel) {
                            CircularProgressIndicator(
                                color = VoxPalette.OnAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Text("Follow")
                        }
                    }
                }

                if (watchSignals.channels.isNotEmpty() || watchSignals.topics.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Local ranking: ${watchSignals.channels.size} channel signals",
                            style = MaterialTheme.typography.labelSmall,
                            color = VoxPalette.TextSecondary,
                        )
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    LocalWatchSignalsStore.resetSignals()
                                    onShowMessage("Local ranking signals cleared")
                                }
                            },
                            shape = CircleShape,
                            border = BorderStroke(0.6.dp, VoxPalette.Divider),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sub_reset_signals_btn"),
                        ) {
                            Text("Reset Ranking", color = VoxPalette.TextPrimary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                HorizontalDivider(color = VoxPalette.Divider, thickness = 0.6.dp)

                if (snapshot.channels.isEmpty()) {
                    Text(
                        text = "No channels followed yet. Saved locally in subscriptions.json.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VoxPalette.TextSecondary,
                    )
                } else {
                    snapshot.channels.forEach { ch ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ChannelCircleAvatar(
                                avatarUrl = ch.avatarUrl,
                                name = ch.name,
                                size = 40.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ch.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = VoxPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (ch.source == SubscribedChannel.SOURCE_IMPORTED) {
                                        ch.handle ?: "Imported locally"
                                    } else {
                                        ch.handle ?: "Followed locally"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoxPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        SubscriptionsJsonStore.unfollowChannel(ch.id, ch.name)
                                        if (selectedChannelId == ch.id) selectedChannelId = null
                                        onShowMessage("Unfollowed ${ch.name}")
                                    }
                                },
                                modifier = Modifier.testTag("sub_unfollow_${ch.id.hashCode()}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Unfollow ${ch.name}",
                                    tint = VoxPalette.TextSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelAvatarPill(
    label: String,
    avatarUrl: String?,
    isSelected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    testTag: String,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(66.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(if (isSelected) VoxPalette.AccentSoft else VoxPalette.Card)
                .border(
                    width = if (isSelected) 2.dp else 0.7.dp,
                    color = if (isSelected) VoxPalette.Accent else VoxPalette.Divider,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (isSelected) VoxPalette.Accent else VoxPalette.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (isSelected) VoxPalette.Accent else VoxPalette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ChannelCircleAvatar(
    avatarUrl: String?,
    name: String,
    size: androidx.compose.ui.unit.Dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(VoxPalette.CardHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (!avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else {
            Text(
                text = name.take(1).uppercase(Locale.US),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = VoxPalette.TextPrimary,
            )
        }
    }
}

@Composable
private fun SubscriptionVideoCard(
    video: SubscriptionVideoItem,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = VoxPalette.Card,
        border = BorderStroke(0.5.dp, VoxPalette.Divider),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sub_video_card_${video.id.hashCode()}"),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(VoxPalette.CardHigh),
            ) {
                if (!video.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = video.thumbnailUrl,
                        contentDescription = video.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = VoxPalette.TextSecondary,
                        modifier = Modifier.size(44.dp).align(Alignment.Center),
                    )
                }

                // Duration or LIVE badge
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (video.isLive) Color(0xFFE53935) else Color.Black.copy(alpha = 0.8f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                ) {
                    Text(
                        text = if (video.isLive) "LIVE" else formatDuration(video.durationMs),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChannelCircleAvatar(
                    avatarUrl = video.channelAvatarUrl,
                    name = video.channelName,
                    size = 38.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = VoxPalette.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        video.channelName.takeIf { it.isNotBlank() },
                        video.publishedText.takeIf { it.isNotBlank() && !video.isLive },
                        if (video.isMusicVideo) "Music Video" else null,
                    ).joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = VoxPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onSkip,
                    modifier = Modifier.testTag("sub_video_skip_${video.id.hashCode()}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ThumbDownOffAlt,
                        contentDescription = "Show less from ${video.channelName}",
                        tint = VoxPalette.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onDownload,
                    modifier = Modifier.testTag("sub_video_download_${video.id.hashCode()}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Download ${video.title}",
                        tint = VoxPalette.TextSecondary,
                    )
                }
            }
        }
    }
}
