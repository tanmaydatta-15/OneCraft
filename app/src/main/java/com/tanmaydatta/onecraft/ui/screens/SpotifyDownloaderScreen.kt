/*
 * OneCraft — Native Spotify Downloader & Search Screen
 * Layout inspired by clean green-accented search/link downloader design; 100% native Compose,
 * zero WebView, zero third-party site scraping. Uses SpotifyTrackResolver -> yt-dlp + FFmpeg
 * -> AutoTagEngine (JAudioTagger) and Media3 ExoPlayer for 30s audio previews.
 */
package com.tanmaydatta.onecraft.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.tanmaydatta.onecraft.data.model.DownloadStage
import com.tanmaydatta.onecraft.data.model.DownloadTaskUi
import com.tanmaydatta.onecraft.data.model.JobStatus
import com.tanmaydatta.onecraft.downloader.SpotifyDownloadItem
import com.tanmaydatta.onecraft.downloader.SpotifyResolutionResult
import com.tanmaydatta.onecraft.downloader.SpotifyResultKind
import com.tanmaydatta.onecraft.downloader.SpotifyTrackResolver
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val SpotifyGreen: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = com.tanmaydatta.onecraft.ui.theme.LocalOneCraftPalette.current.accent
private val SpotifySoftGreen: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = com.tanmaydatta.onecraft.ui.theme.LocalOneCraftPalette.current.accentSoft
private val WarningBgLight: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() =
    if (com.tanmaydatta.onecraft.ui.theme.LocalOneCraftPalette.current.isDark) Color(0xFF281D0C) else Color(0xFFFFF4E0)
private val WarningFgLight: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() =
    if (com.tanmaydatta.onecraft.ui.theme.LocalOneCraftPalette.current.isDark) Color(0xFFFFC15E) else Color(0xFF8A4B00)
private val DlScreenBg: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = com.tanmaydatta.onecraft.ui.theme.LocalOneCraftPalette.current.bg
private val DlScreenCard: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = com.tanmaydatta.onecraft.ui.theme.LocalOneCraftPalette.current.card
private val DlScreenCardHigh: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = com.tanmaydatta.onecraft.ui.theme.LocalOneCraftPalette.current.cardHigh
private val DlScreenDivider: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = com.tanmaydatta.onecraft.ui.theme.LocalOneCraftPalette.current.divider
private val DlScreenMuted: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = com.tanmaydatta.onecraft.ui.theme.LocalOneCraftPalette.current.textSecondary

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SpotifyDownloaderScreen(
    downloads: List<DownloadTaskUi>,
    contentPadding: PaddingValues,
    onEnqueueSpotifyTrack: (SpotifyDownloadItem, String) -> Unit,
    onOpenDownloadsQueue: () -> Unit,
    onShowMessage: (String) -> Unit,
    initialSharedUrl: String? = null,
    onSharedUrlConsumed: () -> Unit = {},
    onConfigureDownload: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val cs = MaterialTheme.colorScheme

    var queryText by rememberSaveable { mutableStateOf("") }
    var quickDownloadEnabled by rememberSaveable { mutableStateOf(true) }
    var isResolving by remember { mutableStateOf(false) }
    var resolution by remember { mutableStateOf<SpotifyResolutionResult?>(null) }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    var activeResolveJob by remember { mutableStateOf<Job?>(null) }
    var showInstagramResolverUrl by remember { mutableStateOf<String?>(null) }
    val prefsManager = remember(context) { com.tanmaydatta.onecraft.data.local.PreferencesManager(context.applicationContext) }
    val ocSettings by prefsManager.settings.collectAsState(initial = com.tanmaydatta.onecraft.data.local.OneCraftSettings())
    val selectedIds = remember { mutableStateMapOf<String, Boolean>() }
    val resolvingDownloadIds = remember { mutableStateMapOf<String, Boolean>() }
    val taskIdByItemId = remember { mutableStateMapOf<String, String>() }
    val warningByItemId = remember { mutableStateMapOf<String, String>() }
    val inputScrollState = rememberScrollState()

    // Dedicated lightweight Media3 ExoPlayer for 30s audio previews
    var activePreviewId by remember { mutableStateOf<String?>(null) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    val previewPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    isPreviewPlaying = isPlaying
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        isPreviewPlaying = false
                        activePreviewId = null
                    }
                }
            })
        }
    }
    DisposableEffect(previewPlayer) {
        onDispose {
            activeResolveJob?.cancel()
            runCatching { previewPlayer.release() }
        }
    }

    fun clearPreviousResults() {
        resolution = null
        selectedIds.clear()
        warningByItemId.clear()
        taskIdByItemId.clear()
        errorBanner = null
        runCatching { previewPlayer.pause() }
        activePreviewId = null
    }

    fun togglePreview(item: SpotifyDownloadItem) {
        val previewUrl = item.previewAudioUrl
        if (previewUrl.isNullOrBlank()) {
            warningByItemId[item.id] = "30s preview unavailable — tap Download Opus to save full track."
            return
        }
        if (activePreviewId == item.id && isPreviewPlaying) {
            previewPlayer.pause()
            return
        }
        if (activePreviewId == item.id && !isPreviewPlaying) {
            previewPlayer.play()
            return
        }
        runCatching {
            activePreviewId = item.id
            previewPlayer.setMediaItem(MediaItem.fromUri(previewUrl))
            previewPlayer.prepare()
            previewPlayer.play()
        }.onFailure { err ->
            activePreviewId = null
            isPreviewPlaying = false
            warningByItemId[item.id] = "Preview error: ${err.message ?: "unable to stream"}"
        }
    }

    fun runResolve(overrideInput: String? = null) {
        val input = (overrideInput ?: queryText).trim()
        val validationError = SpotifyTrackResolver.validateUserInput(input)
        if (validationError != null) {
            activeResolveJob?.cancel()
            clearPreviousResults()
            errorBanner = validationError
            return
        }
        keyboard?.hide()
        // Cancel any previous in-flight lookup and clear stale results immediately.
        activeResolveJob?.cancel()
        clearPreviousResults()
        isResolving = true
        val job = scope.launch {
            SpotifyTrackResolver.resolveInput(context, input)
                .onSuccess { res ->
                    resolution = res
                    selectedIds.clear()
                    if (res.kind == SpotifyResultKind.ALBUM || res.kind == SpotifyResultKind.PLAYLIST) {
                        res.items.forEach { selectedIds[it.id] = true }
                    }
                }
                .onFailure { err ->
                    resolution = null
                    errorBanner = err.message ?: "Unable to resolve Spotify link or search query."
                }
            isResolving = false
        }
        activeResolveJob = job
    }

    LaunchedEffect(initialSharedUrl) {
        val incoming = initialSharedUrl?.trim()
        if (!incoming.isNullOrBlank()) {
            queryText = incoming
            onSharedUrlConsumed()
            runResolve(incoming)
        }
    }

    fun startItemDownload(item: SpotifyDownloadItem) {
        if (resolvingDownloadIds[item.id] == true) return
        resolvingDownloadIds[item.id] = true
        warningByItemId.remove(item.id)
        scope.launch {
            SpotifyTrackResolver.resolveDownloadableUrl(context, item)
                .onSuccess { resolvedUrl ->
                    taskIdByItemId[item.id] = item.id
                    onEnqueueSpotifyTrack(item, resolvedUrl)
                }
                .onFailure { err ->
                    val msg = err.message ?: "Failed to resolve audio stream"
                    warningByItemId[item.id] = msg
                    onShowMessage(msg)
                }
            resolvingDownloadIds[item.id] = false
        }
    }

    fun findDownloadTask(item: SpotifyDownloadItem): DownloadTaskUi? {
        val expectedTitle = "${item.title} - ${item.artist}"
        return downloads.firstOrNull { task ->
            (task.url == item.youtubeUrl && !item.youtubeUrl.isNullOrBlank()) ||
                task.title.equals(item.title, ignoreCase = true) ||
                task.title.equals(expectedTitle, ignoreCase = true) ||
                (task.title.contains(item.title, ignoreCase = true) && task.preset.extension.equals("mp3", ignoreCase = true))
        }
    }

    val isMultiCollection = resolution?.kind == SpotifyResultKind.ALBUM ||
        resolution?.kind == SpotifyResultKind.PLAYLIST

    var isRefreshing by remember { mutableStateOf(false) }
    fun triggerRefresh() {
        isRefreshing = true
        if (queryText.isNotBlank()) {
            runResolve(queryText)
        } else {
            errorBanner = null
        }
        scope.launch {
            kotlinx.coroutines.delay(450L)
            isRefreshing = false
        }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing || isResolving,
        onRefresh = ::triggerRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(DlScreenBg)
            .testTag("spotify_downloader_screen"),
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header with visible Refresh button
        item(key = "header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 12.dp, bottom = 6.dp),
            ) {
                IconButton(
                    onClick = ::triggerRefresh,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .testTag("spotify_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh downloader",
                        tint = Color.White,
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Downloader",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Search songs or paste a Spotify, YouTube, or Instagram link",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DlScreenMuted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // OLED dark glass Input Bar with Paste/Clear chip + Download/Search button
        item(key = "input_bar") {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DlScreenCard,
                border = BorderStroke(1.2.dp, SpotifyGreen.copy(alpha = 0.75f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("spotify_input_container"),
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clipToBounds()
                            .padding(start = 14.dp, end = 6.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (queryText.isEmpty()) {
                            Text(
                                text = "Paste Spotify/YouTube URL or search",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = queryText,
                            onValueChange = {
                                queryText = it
                                errorBanner = null
                                if (isResolving) {
                                    activeResolveJob?.cancel()
                                    activeResolveJob = null
                                    isResolving = false
                                }
                            },
                            singleLine = true,
                            maxLines = 1,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                            cursorBrush = SolidColor(SpotifyGreen),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { runResolve() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(inputScrollState)
                                .testTag("spotify_url_input"),
                        )
                    }

                    // Inline Paste / Clear Chip (48dp touch target)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .border(0.8.dp, DlScreenDivider, RoundedCornerShape(8.dp))
                            .background(DlScreenCardHigh)
                            .clickable {
                                if (queryText.isNotEmpty()) {
                                    activeResolveJob?.cancel()
                                    activeResolveJob = null
                                    isResolving = false
                                    queryText = ""
                                    clearPreviousResults()
                                } else {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                    if (!clip.isNullOrBlank()) {
                                        queryText = clip
                                        errorBanner = null
                                    } else {
                                        Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("spotify_paste_clear_chip"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (queryText.isNotEmpty()) Icons.Rounded.Close else Icons.Rounded.ContentPaste,
                                contentDescription = if (queryText.isNotEmpty()) "Clear input" else "Paste link",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (queryText.isNotEmpty()) "Clear" else "Paste",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Solid #1DB954 Download / Search button
                    Box(
                        modifier = Modifier
                            .width(60.dp)
                            .fillMaxHeight()
                            .background(SpotifyGreen)
                            .clickable(enabled = !isResolving) { runResolve() }
                            .testTag("spotify_resolve_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isResolving) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Download or search",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }

        // Quick Download (One-Tap) toggle row + Configure button
        item(key = "quick_mode_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    onClick = { quickDownloadEnabled = !quickDownloadEnabled },
                    shape = CircleShape,
                    color = if (quickDownloadEnabled) SpotifySoftGreen else DlScreenCard,
                    border = BorderStroke(
                        0.7.dp,
                        if (quickDownloadEnabled) SpotifyGreen.copy(alpha = 0.65f) else DlScreenDivider,
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("quick_download_toggle"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (quickDownloadEnabled) Icons.Rounded.Check else Icons.Rounded.Download,
                            contentDescription = null,
                            tint = if (quickDownloadEnabled) SpotifyGreen else DlScreenMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (quickDownloadEnabled) "Quick Download: On" else "Quick Download: Off",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (quickDownloadEnabled) Color.White else DlScreenMuted,
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    onClick = { onConfigureDownload(queryText.trim()) },
                    shape = CircleShape,
                    color = DlScreenCard,
                    border = BorderStroke(0.7.dp, DlScreenDivider),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("downloader_configure_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Configure download",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Configure",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                        )
                    }
                }
            }
        }

        // Inline error card with Retry & Downloads fallback if resolve failed
        if (!errorBanner.isNullOrBlank()) {
            item(key = "error_banner") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = WarningBgLight,
                    border = BorderStroke(1.dp, WarningFgLight.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("spotify_error_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = WarningFgLight,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = errorBanner.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = WarningFgLight,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        val isInsta = queryText.contains("instagram.com", ignoreCase = true) ||
                            queryText.contains("instagr.am", ignoreCase = true)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isInsta) {
                                Button(
                                    onClick = {
                                        val link = queryText.trim()
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Instagram link", link))
                                        if (ocSettings.externalResolverUrl.isNotBlank()) {
                                            scope.launch {
                                                onShowMessage("Resolving via External Resolver…")
                                                val res = com.tanmaydatta.onecraft.data.sources.ExternalMediaResolver.resolve(
                                                    resolverEndpoint = ocSettings.externalResolverUrl,
                                                    targetMediaUrl = link,
                                                    audioOnly = false,
                                                )
                                                res.onSuccess { media ->
                                                    val synthetic = SpotifyDownloadItem(
                                                        id = "ext_${link.hashCode()}",
                                                        title = media.filename.ifBlank { "Instagram Media" },
                                                        artist = "Instagram",
                                                        album = "Downloads",
                                                        durationMs = 0L,
                                                        artworkUrl = null,
                                                        previewAudioUrl = null,
                                                        spotifyUrl = media.directUrl,
                                                    )
                                                    onEnqueueSpotifyTrack(synthetic, media.directUrl)
                                                    onShowMessage("Queued Instagram download!")
                                                }.onFailure { err ->
                                                    onShowMessage(err.message ?: "External resolver failed — opening WebView")
                                                    showInstagramResolverUrl = link
                                                }
                                            }
                                        } else {
                                            onShowMessage("Link copied — opening in-app Resolver")
                                            showInstagramResolverUrl = link
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SpotifyGreen,
                                        contentColor = Color.White,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 42.dp)
                                        .testTag("instagram_open_resolver_btn"),
                                ) {
                                    Text("Open in Resolver", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            } else {
                                Button(
                                    onClick = { runResolve() },
                                    enabled = !isResolving && queryText.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SpotifyGreen,
                                        contentColor = Color.White,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 42.dp)
                                        .testTag("spotify_error_retry_btn"),
                                ) {
                                    Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.Transparent,
                                border = BorderStroke(1.dp, WarningFgLight.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenDownloadsQueue() }
                                    .testTag("spotify_open_downloads_btn"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = "Open Downloads",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = WarningFgLight,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "divider") {
            HorizontalDivider(
                color = cs.outlineVariant.copy(alpha = 0.45f),
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }

        val currentResolution = resolution
        if (currentResolution == null) {
            // Empty state: 3 numbered steps with #E5F7EC soft green circular badges & #1DB954 numbers
            item(key = "step_1") {
                HowToStepRow(
                    number = "1",
                    title = "Find Music",
                    description = "Find a song, album, or playlist in Spotify, or type any song name in the box above.",
                )
            }
            item(key = "step_2") {
                HowToStepRow(
                    number = "2",
                    title = "Copy Link",
                    description = "Tap Share next to the Spotify track, album, or playlist and select Copy Link.",
                )
            }
            item(key = "step_3") {
                HowToStepRow(
                    number = "3",
                    title = "Stream or Download",
                    description = "Preview a 30-second clip directly here or tap Download Opus to save native audio straight into your library.",
                )
            }
        } else {
            // Skip duplicate header card for single-track results (Spotify or YouTube track URL)
            val showHeader = currentResolution.kind != SpotifyResultKind.TRACK || currentResolution.items.size > 1
            if (showHeader) {
                item(key = "result_header") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = DlScreenCard,
                        border = BorderStroke(0.6.dp, DlScreenDivider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("spotify_result_header"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SpotifySoftGreen,
                                modifier = Modifier.size(56.dp),
                            ) {
                                if (!currentResolution.coverUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = currentResolution.coverUrl,
                                        contentDescription = currentResolution.headerTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.MusicNote, null, tint = SpotifyGreen)
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentResolution.headerTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = currentResolution.headerSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DlScreenMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (!currentResolution.warningMessage.isNullOrBlank()) {
                            WarningBanner(text = currentResolution.warningMessage)
                        }

                        if (isMultiCollection && currentResolution.items.isNotEmpty()) {
                            val selectedItems = currentResolution.items.filter { selectedIds[it.id] == true }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${selectedItems.size} of ${currentResolution.items.size} selected",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant,
                                )
                                Button(
                                    onClick = {
                                        if (selectedItems.isEmpty()) {
                                            onShowMessage("Select at least one track")
                                        } else {
                                            selectedItems.forEach { startItemDownload(it) }
                                            onShowMessage("Queued ${selectedItems.size} track(s) for Opus download")
                                        }
                                    },
                                    enabled = selectedItems.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SpotifyGreen,
                                        contentColor = Color.White,
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("spotify_download_all_btn"),
                                ) {
                                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download All", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
            }

            // Track result rows
            items(currentResolution.items, key = { it.id }) { item ->
                val activeTask = findDownloadTask(item)
                val isResolvingItem = resolvingDownloadIds[item.id] == true
                val isThisPreviewActive = activePreviewId == item.id && isPreviewPlaying
                val taskError = activeTask?.takeIf { it.status == JobStatus.FAILED }?.errorMessage?.takeIf { it.isNotBlank() }
                val warning = taskError ?: warningByItemId[item.id] ?: item.warningMessage

                SpotifyTrackResultCard(
                    item = item,
                    showCheckbox = isMultiCollection,
                    checked = selectedIds[item.id] == true,
                    onCheckedChange = { checked -> selectedIds[item.id] = checked },
                    isPreviewPlaying = isThisPreviewActive,
                    onTogglePreview = { togglePreview(item) },
                    isResolvingDownload = isResolvingItem,
                    downloadTask = activeTask,
                    warningMessage = warning,
                    onDownloadClick = {
                        if (activeTask?.status == JobStatus.COMPLETED) {
                            onOpenDownloadsQueue()
                        } else if (quickDownloadEnabled) {
                            startItemDownload(item)
                        } else {
                            onConfigureDownload(item.youtubeUrl ?: item.spotifyUrl ?: item.title)
                        }
                    },
                    onConfigureClick = {
                        onConfigureDownload(item.youtubeUrl ?: item.spotifyUrl ?: item.title)
                    },
                )
            }
        }
    }
    }

    showInstagramResolverUrl?.let { igUrl ->
        InstagramResolverDialog(
            instagramUrl = igUrl,
            onDirectMediaCaptured = { directUrl, _ ->
                val synthetic = SpotifyDownloadItem(
                    id = "ig_${directUrl.hashCode()}",
                    title = "Instagram Media",
                    artist = "Instagram",
                    album = "Downloads",
                    durationMs = 0L,
                    artworkUrl = null,
                    previewAudioUrl = null,
                    spotifyUrl = directUrl,
                )
                onEnqueueSpotifyTrack(synthetic, directUrl)
                onShowMessage("Sent direct media URL to OneCraft downloads!")
            },
            onShowMessage = onShowMessage,
            onDismiss = { showInstagramResolverUrl = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpotifyTrackResultCard(
    item: SpotifyDownloadItem,
    showCheckbox: Boolean,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isPreviewPlaying: Boolean,
    onTogglePreview: () -> Unit,
    isResolvingDownload: Boolean,
    downloadTask: DownloadTaskUi?,
    warningMessage: String?,
    onDownloadClick: () -> Unit,
    onConfigureClick: () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }
    val isFailed = downloadTask?.status == JobStatus.FAILED
    val isDownloading = downloadTask != null &&
        (downloadTask.status == JobStatus.RUNNING || downloadTask.status == JobStatus.QUEUED)
    val isCompleted = downloadTask?.status == JobStatus.COMPLETED
    val progress = when {
        isCompleted -> 1f
        isFailed -> 0f
        isDownloading -> downloadTask?.progress?.coerceIn(0f, 1f) ?: 0f
        else -> 0f
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = DlScreenCard,
        border = BorderStroke(0.6.dp, DlScreenDivider),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { onTogglePreview() },
                onLongClick = onConfigureClick,
            )
            .testTag("spotify_track_row_${item.id}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (showCheckbox) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = onCheckedChange,
                        colors = CheckboxDefaults.colors(
                            checkedColor = SpotifyGreen,
                            checkmarkColor = Color.White,
                        ),
                        modifier = Modifier.testTag("spotify_checkbox_${item.id}"),
                    )
                }

                // 64.dp rounded artwork with centered circular Play / Pause preview button
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SpotifySoftGreen)
                        .clickable { onTogglePreview() }
                        .testTag("spotify_preview_btn_${item.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!item.artworkUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = item.artworkUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = SpotifyGreen,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.58f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPreviewPlaying) "Pause preview" else "Play preview",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = DlScreenMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.durationMs > 0L) {
                        val totalSec = item.durationMs / 1000L
                        Text(
                            text = "%d:%02d".format(totalSec / 60, totalSec % 60),
                            style = MaterialTheme.typography.labelSmall,
                            color = DlScreenMuted.copy(alpha = 0.85f),
                        )
                    }
                }

                // Right-aligned Download MP3 button
                Button(
                    onClick = onDownloadClick,
                    enabled = !isResolvingDownload && !isDownloading,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when {
                            isCompleted -> SpotifySoftGreen
                            isFailed -> cs.errorContainer
                            else -> SpotifyGreen
                        },
                        contentColor = when {
                            isCompleted -> SpotifyGreen
                            isFailed -> cs.onErrorContainer
                            else -> Color.White
                        },
                        disabledContainerColor = SpotifyGreen.copy(alpha = 0.7f),
                        disabledContentColor = Color.White,
                    ),
                    modifier = Modifier.testTag("spotify_download_btn_${item.id}"),
                ) {
                    when {
                        isResolvingDownload -> {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        isDownloading -> {
                            val pct = (progress * 100f).toInt().coerceIn(0, 99)
                            val label = when (downloadTask?.stage) {
                                DownloadStage.RESOLVING -> "Resolving…"
                                DownloadStage.PROCESSING -> "Processing"
                                DownloadStage.SAVING -> "Saving…"
                                else -> "$pct%"
                            }
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        isCompleted -> {
                            Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Saved", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        isFailed -> {
                            Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        else -> {
                            Text("Download", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "Track download options",
                            tint = DlScreenMuted,
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = DlScreenCardHigh,
                    ) {
                        DropdownMenuItem(
                            text = { Text("Configure before download", color = Color.White) },
                            onClick = {
                                menuExpanded = false
                                onConfigureClick()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Quick download", color = Color.White) },
                            onClick = {
                                menuExpanded = false
                                onDownloadClick()
                            },
                        )
                    }
                }
            }

            // Explicit stage status message while active so progress never looks silently stuck
            if (isResolvingDownload || isDownloading) {
                val stageText = when {
                    isResolvingDownload && !isDownloading -> "Resolving audio stream…"
                    downloadTask?.statusMessage?.isNotBlank() == true -> {
                        val pct = (progress * 100f).toInt().coerceIn(0, 99)
                        "${downloadTask.stage.label} ($pct%) • ${downloadTask.statusMessage}"
                    }
                    else -> "${downloadTask?.stage?.label ?: "Working"} • ${(progress * 100f).toInt().coerceIn(0, 99)}%"
                }
                Text(
                    text = stageText,
                    style = MaterialTheme.typography.labelSmall,
                    color = SpotifyGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Inline warning banner (hidden unless needed)
            AnimatedVisibility(visible = !warningMessage.isNullOrBlank(), enter = fadeIn(), exit = fadeOut()) {
                WarningBanner(text = warningMessage.orEmpty())
            }

            // Thin #1DB954 linear progress bar (0–100%), hidden on failure
            if (!isFailed && (isDownloading || isCompleted || isResolvingDownload)) {
                if ((isResolvingDownload && !isDownloading) ||
                    downloadTask?.stage == DownloadStage.RESOLVING ||
                    downloadTask?.stage == DownloadStage.SAVING
                ) {
                    LinearProgressIndicator(
                        color = SpotifyGreen,
                        trackColor = SpotifySoftGreen,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = SpotifyGreen,
                        trackColor = SpotifySoftGreen,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun WarningBanner(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = WarningBgLight,
        border = BorderStroke(1.dp, WarningFgLight.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = WarningFgLight,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = WarningFgLight,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HowToStepRow(
    number: String,
    title: String,
    description: String,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(SpotifySoftGreen),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = number,
                    color = SpotifyGreen,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = DlScreenMuted,
            lineHeight = 22.sp,
        )
    }
}
