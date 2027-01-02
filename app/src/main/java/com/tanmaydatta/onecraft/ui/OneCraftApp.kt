/*
 * OneCraft — Unified Android Media Suite
 * Copyright (C) 2025-2026 Tanmay Datta
 * Floating pill navigation & glass layout inspired by BitChord (kushagrasinghx/BitChord, GPL-3.0).
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.tanmaydatta.onecraft.ui

import android.Manifest
import kotlinx.coroutines.launch
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.app.Activity
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanmaydatta.onecraft.R
import com.tanmaydatta.onecraft.data.local.OneCraftSettings
import com.tanmaydatta.onecraft.data.model.JobStatus
import com.tanmaydatta.onecraft.data.model.LibraryQuickCategory
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.ui.bridge.AppSettings
import com.tanmaydatta.onecraft.ui.bridge.Downloads
import com.tanmaydatta.onecraft.ui.components.GlassPage
import com.tanmaydatta.onecraft.ui.player.FloatingVideoMiniplayer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import com.tanmaydatta.onecraft.OneCraftApplication
import com.tanmaydatta.onecraft.ui.player.OpenTuneEqualizerScreen
import com.tanmaydatta.onecraft.ui.player.OpenTuneMiniPlayer
import com.tanmaydatta.onecraft.ui.player.PlayerScreen
import com.tanmaydatta.onecraft.ui.player.OpenTuneVideoPlayerView
import com.tanmaydatta.onecraft.ui.OpenTuneBackendBridge
import com.tanmaydatta.onecraft.ui.OpenTuneBackendBridge.resolveTrack
import com.tanmaydatta.onecraft.ui.OpenTuneBackendBridge.toOpenTuneSong
import com.tanmaydatta.onecraft.ui.home.HomeScreen
import com.tanmaydatta.onecraft.ui.library.LibraryNav
import com.tanmaydatta.onecraft.ui.library.LibraryScreen
import com.tanmaydatta.onecraft.ui.library.LikedScreen
import com.tanmaydatta.onecraft.ui.library.LocalMusicScreen
import com.tanmaydatta.onecraft.ui.library.LocalPlaylistScreen
import com.tanmaydatta.onecraft.ui.pdf.PdfReaderScreen
import com.tanmaydatta.onecraft.ui.search.SearchScreen
import com.tanmaydatta.onecraft.ui.settings.SettingsScreen
import com.tanmaydatta.onecraft.ui.screens.AboutScreen
import com.tanmaydatta.onecraft.ui.screens.AllFilesScreen
import com.tanmaydatta.onecraft.ui.screens.AppLockGateScreen
import com.tanmaydatta.onecraft.ui.screens.SpotifyDownloaderScreen
import com.tanmaydatta.onecraft.ui.screens.ToolsHubScreen
import com.tanmaydatta.onecraft.ui.screens.VideoConverterScreen
import com.tanmaydatta.onecraft.ui.screens.UpdatesScreen
import com.tanmaydatta.onecraft.ui.screens.DownloadsScreen
import com.tanmaydatta.onecraft.ui.screens.FoldersScreen
import com.tanmaydatta.onecraft.ui.screens.HistoryScreen
import com.tanmaydatta.onecraft.ui.screens.TagEditorScreen
import com.tanmaydatta.onecraft.ui.sheets.AddToPlaylistDialog
import com.tanmaydatta.onecraft.ui.sheets.AudioExtractorSheet
import com.tanmaydatta.onecraft.ui.sheets.CreatePlaylistDialog
import com.tanmaydatta.onecraft.ui.sheets.DockCustomizerSheet
import com.tanmaydatta.onecraft.ui.sheets.FetchEmbedPosterDialog
import com.tanmaydatta.onecraft.ui.sheets.FormatSelectionSheet
import com.tanmaydatta.onecraft.ui.sheets.MediaDownloaderSheet
import com.tanmaydatta.onecraft.ui.sheets.OneCraftTopActionSheet
import com.tanmaydatta.onecraft.ui.sheets.PhotoConverterSheet
import com.tanmaydatta.onecraft.ui.sheets.PlaylistEditorSheet
import com.tanmaydatta.onecraft.ui.sheets.QuickPreviewSheet
import com.tanmaydatta.onecraft.ui.sheets.SongInfoBottomSheet
import com.tanmaydatta.onecraft.ui.sheets.WhatsNewSheet
import com.tanmaydatta.onecraft.ui.pdf.rememberMlKitDocumentScannerLauncher
import com.tanmaydatta.onecraft.ui.studio.CraftStudioTool
import com.tanmaydatta.onecraft.ui.studio.PdfStudioInitialAction
import com.tanmaydatta.onecraft.ui.music.VoxDockTabItem
import com.tanmaydatta.onecraft.ui.music.VoxGlassDock
import com.tanmaydatta.onecraft.ui.music.VoxMiniPlayerPill
import com.tanmaydatta.onecraft.ui.music.SubscriptionsScreen
import com.tanmaydatta.onecraft.ui.music.VoxtronaHomeScreen
import com.tanmaydatta.onecraft.ui.music.VoxtronaLibraryScreen
import com.tanmaydatta.onecraft.ui.music.VoxtronaRadioScreen
import com.tanmaydatta.onecraft.ui.music.VoxtronaReplayScreen
import com.tanmaydatta.onecraft.ui.music.MusicExploreScreen
import com.tanmaydatta.onecraft.ui.video.VideoHomeScreen
import com.tanmaydatta.onecraft.ui.video.VideoShortsScreen
import com.tanmaydatta.onecraft.ui.video.VideoYouScreen
import com.tanmaydatta.onecraft.ui.components.AppShellMode
import com.tanmaydatta.onecraft.ui.components.LiquidGlassStore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.outlined.PlayCircle
import com.tanmaydatta.onecraft.ui.maglev.MaglevBrowserScreen
import com.tanmaydatta.onecraft.ui.maglev.MaglevDownloadsScreen
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadEngine
import com.tanmaydatta.onecraft.ui.theme.rememberArtworkPalette
import kotlinx.coroutines.launch

enum class OneCraftTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME(R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home, "nav_tab_home"),
    SHORTS(R.string.nav_shorts, Icons.Rounded.PlayCircle, Icons.Outlined.PlayCircle, "nav_tab_shorts"),
    EXPLORE(R.string.nav_explore, Icons.Rounded.Explore, Icons.Outlined.Explore, "nav_tab_explore"),
    SUBSCRIPTIONS(R.string.nav_subscriptions, Icons.Rounded.Subscriptions, Icons.Outlined.Subscriptions, "nav_tab_subscriptions"),
    BROWSER(R.string.nav_browser, Icons.Rounded.Language, Icons.Outlined.Language, "nav_tab_browser"),
    RADIO(R.string.nav_radio, Icons.Rounded.Radio, Icons.Outlined.Radio, "nav_tab_radio"),
    REPLAY(R.string.nav_replay, Icons.Rounded.AutoGraph, Icons.Outlined.AutoGraph, "nav_tab_replay"),
    LIBRARY(R.string.nav_library, Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic, "nav_tab_library"),
    PDF(R.string.nav_pdf, Icons.Rounded.PictureAsPdf, Icons.Outlined.PictureAsPdf, "nav_tab_pdf"),
    DOWNLOADER(R.string.nav_downloader, Icons.Rounded.Download, Icons.Outlined.Download, "nav_tab_downloader"),
    TOOLS(R.string.nav_tools, Icons.Rounded.Build, Icons.Outlined.Build, "nav_tab_tools"),
    SEARCH(R.string.nav_search, Icons.Rounded.Search, Icons.Outlined.Search, "nav_tab_search")
}

@Composable
fun OneCraftApp(
    viewModel: OneCraftViewModel,
    onEnterPipMode: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val artistArtworks by viewModel.artistArtworks.collectAsStateWithLifecycle()
    val chartTracks by viewModel.filteredCharts.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val conversionJobs by viewModel.conversionJobs.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val currentTrackId by viewModel.currentTrackId.collectAsStateWithLifecycle()
    val hasActiveTrack by viewModel.hasActiveTrack.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val isCurrentTrackVideo by viewModel.isCurrentTrackVideo.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val smartMetadataMap by viewModel.smartMetadataMap.collectAsStateWithLifecycle()
    val searchWikipediaResult by viewModel.searchWikipediaResult.collectAsStateWithLifecycle()
    val isSearchingWikipedia by viewModel.isSearchingWikipedia.collectAsStateWithLifecycle()
    val activeDocuments by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val trashedDocuments by viewModel.trashedDocuments.collectAsStateWithLifecycle()
    val noteNotebooks by viewModel.noteNotebooks.collectAsStateWithLifecycle()
    val noteSections by viewModel.noteSections.collectAsStateWithLifecycle()
    val notePages by viewModel.notePages.collectAsStateWithLifecycle()
    val noteStickies by viewModel.noteStickies.collectAsStateWithLifecycle()
    val sharedDownloaderUrl by viewModel.sharedDownloaderUrl.collectAsStateWithLifecycle()
    val pendingTabDeepLink by viewModel.pendingTabDeepLink.collectAsStateWithLifecycle()

    val maglevEngine = remember(context) { MaglevDownloadEngine.getInstance(context) }
    val maglevItems by maglevEngine.items.collectAsStateWithLifecycle()
    val maglevActiveCount = remember(maglevItems) { maglevItems.count { it.state.isActive } }
    var showLegacyMediaDownloader by rememberSaveable { mutableStateOf(false) }

    val activeDownloadsCount = remember(downloads, maglevActiveCount) {
        downloads.count { it.status == JobStatus.RUNNING || it.status == JobStatus.QUEUED } + maglevActiveCount
    }

    val glassPrefs by LiquidGlassStore.state.collectAsStateWithLifecycle()
    var pendingBrowserUrl by rememberSaveable { mutableStateOf<String?>(null) }

    OpenTuneBackendBridge.Bind(viewModel)
    val appScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(Unit) {
        LiquidGlassStore.init(context)
        com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsJsonStore.init(context)
        com.tanmaydatta.onecraft.data.subscriptions.LocalWatchSignalsStore.init(context)
    }
    var currentTab by rememberSaveable { mutableStateOf(OneCraftTab.HOME) }
    val onToggleShellMode: () -> Unit = {
        LiquidGlassStore.toggleShellMode()
        currentTab = OneCraftTab.HOME
    }
    LaunchedEffect(sharedDownloaderUrl) {
        if (!sharedDownloaderUrl.isNullOrBlank()) {
            showLegacyMediaDownloader = true
            currentTab = OneCraftTab.DOWNLOADER
        }
    }
    LaunchedEffect(pendingTabDeepLink) {
        when (pendingTabDeepLink) {
            com.tanmaydatta.onecraft.widget.OneCraftWidgetActions.TOOL_RADIO -> {
                currentTab = OneCraftTab.RADIO
                viewModel.consumePendingTabDeepLink()
            }
            com.tanmaydatta.onecraft.widget.OneCraftWidgetActions.TOOL_SEARCH -> {
                currentTab = OneCraftTab.SEARCH
                viewModel.consumePendingTabDeepLink()
            }
        }
    }
    var showDockFolderSheet by remember { mutableStateOf(false) }
    var showLocalLibraryScreen by rememberSaveable { mutableStateOf(false) }
    var showLikedLibraryScreen by rememberSaveable { mutableStateOf(false) }
    var showArtistsLibraryScreen by rememberSaveable { mutableStateOf(false) }
    var showAlbumsLibraryScreen by rememberSaveable { mutableStateOf(false) }
    var activeLocalPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var playlistCoverVersion by remember { mutableStateOf(0) }
    var showBackupRestoreSheet by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showMaintenanceSheet by remember { mutableStateOf(false) }
    var showDrivingMode by rememberSaveable { mutableStateOf(false) }
    var showRingtoneTrimmer by remember { mutableStateOf(false) }
    var showVoiceMemoSheet by remember { mutableStateOf(false) }
    val pendingDrivingModeToggle by viewModel.pendingDrivingModeToggle.collectAsStateWithLifecycle()
    LaunchedEffect(pendingDrivingModeToggle) {
        if (pendingDrivingModeToggle) {
            showDrivingMode = !showDrivingMode
            viewModel.consumeDrivingModeToggle()
        }
    }
    var activeSmartPlaylist by remember { mutableStateOf<com.tanmaydatta.onecraft.ui.music.SmartPlaylistItem?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    var startupCrashLog by remember { mutableStateOf<String?>(null) }

    val sleepTimerState by com.tanmaydatta.onecraft.playback.SleepTimer.state.collectAsStateWithLifecycle()
    LaunchedEffect(sleepTimerState) {
        when (val st = sleepTimerState) {
            com.tanmaydatta.onecraft.playback.SleepTimer.State.Off -> {
                viewModel.playbackController.setPauseAtEndOfTrack(false)
            }
            com.tanmaydatta.onecraft.playback.SleepTimer.State.EndOfTrack -> {
                viewModel.playbackController.setPauseAtEndOfTrack(true)
            }
            is com.tanmaydatta.onecraft.playback.SleepTimer.State.At -> {
                viewModel.playbackController.setPauseAtEndOfTrack(false)
                val waitMs = (st.endsAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
                kotlinx.coroutines.delay(waitMs)
                if (com.tanmaydatta.onecraft.playback.SleepTimer.state.value == st) {
                    viewModel.playbackController.pause()
                    com.tanmaydatta.onecraft.playback.SleepTimer.cancel()
                    viewModel.showStatus("Sleep timer ended — playback paused")
                }
            }
        }
    }

    BackHandler(enabled = showDockFolderSheet) {
        showDockFolderSheet = false
    }
    BackHandler(enabled = activeLocalPlaylistId != null) {
        activeLocalPlaylistId = null
    }
    BackHandler(enabled = showArtistsLibraryScreen) {
        showArtistsLibraryScreen = false
    }
    BackHandler(enabled = showAlbumsLibraryScreen) {
        showAlbumsLibraryScreen = false
    }
    BackHandler(enabled = showLikedLibraryScreen) {
        showLikedLibraryScreen = false
    }
    BackHandler(enabled = showLocalLibraryScreen) {
        showLocalLibraryScreen = false
    }

    LaunchedEffect(Unit) {
        startupCrashLog = OneCraftApplication.readLastCrashLog(context)
    }

    LifecycleResumeEffect(Unit) {
        val latest = OneCraftApplication.readLastCrashLog(context)
        if (latest != null) startupCrashLog = latest
        onPauseOrDispose { }
    }

    val shouldKeepScreenOn = settings.keepScreenOn && isPlaying
    DisposableEffect(view, shouldKeepScreenOn) {
        view.keepScreenOn = shouldKeepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                Lifecycle.Event.ON_START -> viewModel.onAppResumed()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val blockScreenshots = settings.appLockEnabled && settings.appLockBlockScreenshots
    DisposableEffect(context, blockScreenshots) {
        var ctx = context
        var hostActivity: Activity? = null
        while (ctx is ContextWrapper) {
            if (ctx is Activity) {
                hostActivity = ctx
                break
            }
            ctx = ctx.baseContext
        }
        if (ctx is Activity) hostActivity = ctx
        val window = hostActivity?.window
        if (blockScreenshots) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (blockScreenshots) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    val mediaPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.any { it }) {
            viewModel.rescanMediaStore()
        }
    }

    LaunchedEffect(settings.contentCountryCode) {
        com.tanmaydatta.onecraft.data.sources.RegionResolver.setOverride(settings.contentCountryCode)
    }

    val allGrantedCheck = mediaPermissions.all { perm ->
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }
    LaunchedEffect(Unit) {
        if (!allGrantedCheck && settings.onboardingCompleted) {
            permissionLauncher.launch(mediaPermissions)
        }
    }

    LaunchedEffect(uiState.statusBannerMessage) {
        val msg = uiState.statusBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatus()
        }
    }

    val launchDocumentScanner = rememberMlKitDocumentScannerLauncher(
        onPdfSavedAndOpen = { savedUri, displayName ->
            viewModel.registerSavedDocument(savedUri, displayName)
            viewModel.openCraftStudio(CraftStudioTool.PDF_CRAFT, savedUri)
        },
        onMessage = { msg -> viewModel.showStatus(msg) },
    )
    LaunchedEffect(uiState.scanTriggerNonce) {
        if (uiState.scanTriggerNonce > 0) {
            launchDocumentScanner()
        }
    }

    val openTuneUi by com.tanmaydatta.onecraft.data.settings.AppSettings.ui.collectAsStateWithLifecycle()
    LaunchedEffect(openTuneUi.reduceBlur, openTuneUi.reduceAnimation, openTuneUi.glassStyle, openTuneUi.materialLook) {
        AppSettings.applyReduceBlur(openTuneUi.reduceBlur)
        AppSettings.applyReduceAnimation(openTuneUi.reduceAnimation)
        AppSettings.applyLiquidGlass(
            !openTuneUi.materialLook &&
                !openTuneUi.reduceBlur &&
                openTuneUi.glassStyle != com.tanmaydatta.onecraft.data.settings.GlassStyle.FROSTED
        )
    }

    LaunchedEffect(activeDownloadsCount) {
        Downloads.setActiveCount(activeDownloadsCount)
    }

    val dockTabs = listOf(
        ChromeTab(
            label = stringResource(OneCraftTab.HOME.labelRes),
            icon = OneCraftTab.HOME.unselectedIcon,
            selectedIcon = OneCraftTab.HOME.selectedIcon,
            testTag = OneCraftTab.HOME.testTag,
        ),
        ChromeTab(
            label = stringResource(OneCraftTab.SUBSCRIPTIONS.labelRes),
            icon = OneCraftTab.SUBSCRIPTIONS.unselectedIcon,
            selectedIcon = OneCraftTab.SUBSCRIPTIONS.selectedIcon,
            testTag = OneCraftTab.SUBSCRIPTIONS.testTag,
        ),
        ChromeTab(
            label = stringResource(R.string.nav_you),
            icon = OneCraftTab.LIBRARY.unselectedIcon,
            selectedIcon = OneCraftTab.LIBRARY.selectedIcon,
            testTag = OneCraftTab.LIBRARY.testTag,
        ),
    )
    val isVideoMode = glassPrefs.shellMode == AppShellMode.VIDEO
    val voxDockTabs = if (isVideoMode) {
        listOf(
            VoxDockTabItem("home", stringResource(OneCraftTab.HOME.labelRes), OneCraftTab.HOME.selectedIcon, OneCraftTab.HOME.unselectedIcon, OneCraftTab.HOME.testTag),
            VoxDockTabItem("shorts", stringResource(OneCraftTab.SHORTS.labelRes), OneCraftTab.SHORTS.selectedIcon, OneCraftTab.SHORTS.unselectedIcon, OneCraftTab.SHORTS.testTag),
            VoxDockTabItem("search", stringResource(OneCraftTab.SEARCH.labelRes), OneCraftTab.SEARCH.selectedIcon, OneCraftTab.SEARCH.unselectedIcon, OneCraftTab.SEARCH.testTag),
            VoxDockTabItem("downloads", stringResource(R.string.nav_downloads_short), OneCraftTab.DOWNLOADER.selectedIcon, OneCraftTab.DOWNLOADER.unselectedIcon, OneCraftTab.DOWNLOADER.testTag),
            VoxDockTabItem("you", stringResource(R.string.nav_you), OneCraftTab.LIBRARY.selectedIcon, OneCraftTab.LIBRARY.unselectedIcon, OneCraftTab.LIBRARY.testTag),
        )
    } else {
        listOf(
            VoxDockTabItem("home", stringResource(OneCraftTab.HOME.labelRes), OneCraftTab.HOME.selectedIcon, OneCraftTab.HOME.unselectedIcon, OneCraftTab.HOME.testTag),
            VoxDockTabItem("explore", stringResource(OneCraftTab.EXPLORE.labelRes), OneCraftTab.EXPLORE.selectedIcon, OneCraftTab.EXPLORE.unselectedIcon, OneCraftTab.EXPLORE.testTag),
            VoxDockTabItem("library", stringResource(OneCraftTab.LIBRARY.labelRes), OneCraftTab.LIBRARY.selectedIcon, OneCraftTab.LIBRARY.unselectedIcon, OneCraftTab.LIBRARY.testTag),
            VoxDockTabItem("search", stringResource(OneCraftTab.SEARCH.labelRes), OneCraftTab.SEARCH.selectedIcon, OneCraftTab.SEARCH.unselectedIcon, OneCraftTab.SEARCH.testTag),
        )
    }
    val selectedDockIndex = if (isVideoMode) {
        when (currentTab) {
            OneCraftTab.HOME -> 0
            OneCraftTab.SHORTS -> 1
            OneCraftTab.SEARCH -> 2
            OneCraftTab.DOWNLOADER -> 3
            OneCraftTab.LIBRARY, OneCraftTab.SUBSCRIPTIONS -> 4
            else -> -1
        }
    } else {
        when (currentTab) {
            OneCraftTab.HOME -> 0
            OneCraftTab.EXPLORE -> 1
            OneCraftTab.LIBRARY -> 2
            OneCraftTab.SEARCH -> 3
            else -> -1
        }
    }
    val onSelectDockIndex: (Int) -> Unit = { idx ->
        showDockFolderSheet = false
        currentTab = if (isVideoMode) {
            when (idx) {
                0 -> OneCraftTab.HOME
                1 -> OneCraftTab.SHORTS
                2 -> OneCraftTab.SEARCH
                3 -> {
                    showLegacyMediaDownloader = false
                    OneCraftTab.DOWNLOADER
                }
                4 -> OneCraftTab.LIBRARY
                else -> OneCraftTab.HOME
            }
        } else {
            when (idx) {
                0 -> OneCraftTab.HOME
                1 -> OneCraftTab.EXPLORE
                2 -> OneCraftTab.LIBRARY
                3 -> OneCraftTab.SEARCH
                else -> OneCraftTab.HOME
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val layout = appLayout(
                    widthDp = maxWidth.value.toInt(),
                    heightDp = maxHeight.value.toInt(),
                    hasSong = hasActiveTrack,
                )
                val useNavigationRail = layout.nav == NavChrome.RAIL
                val density = LocalDensity.current
                val layoutDirection = LocalLayoutDirection.current
                val startGutterPx = with(density) { if (useNavigationRail) RAIL_GUTTER.roundToPx() else 0 }
                val maxContentPx = with(density) { layout.contentMaxWidthDp?.dp?.roundToPx() }
                val pageBleed = remember(constraints.maxWidth, startGutterPx, maxContentPx, layoutDirection) {
                    if (!useNavigationRail) null else {
                        val (s, e) = PageBleed.around(
                            windowWidthPx = constraints.maxWidth,
                            startGutterPx = startGutterPx,
                            endGutterPx = 0,
                            maxContentWidthPx = maxContentPx,
                            direction = layoutDirection,
                        )
                        PageBleed({ s }, { e })
                    }
                }

                CompositionLocalProvider(
                    LocalAppLayout provides layout,
                    LocalPageBleed provides pageBleed,
                ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useNavigationRail && currentTab != OneCraftTab.PDF) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(top = 12.dp, bottom = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            NavRail(
                                tabs = dockTabs,
                                selected = selectedDockIndex,
                                onSelect = onSelectDockIndex,
                                searchSelected = currentTab == OneCraftTab.SEARCH,
                                onSearch = { currentTab = OneCraftTab.SEARCH },
                            )
                        }
                    }

                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets(0),
                        snackbarHost = {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier
                                    .navigationBarsPadding()
                                    .padding(bottom = if (hasActiveTrack) 196.dp else 112.dp)
                            )
                        }
                    ) { innerPadding ->
                        GlassPage(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            overlay = {
                                // Persistent Floating Corner Video Miniplayer (bottom-right above nav bar when minimized)
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = hasActiveTrack && isCurrentTrackVideo && !uiState.isPlayerExpanded && !uiState.isInPipMode,
                                    enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                                    exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .navigationBarsPadding()
                                        .padding(end = 16.dp, bottom = if (!useNavigationRail) 108.dp else 20.dp)
                                ) {
                                    val miniPlaybackState by viewModel.playbackState.collectAsStateWithLifecycle()
                                    FloatingVideoMiniplayer(
                                        playbackState = miniPlaybackState,
                                        onExpand = { viewModel.setPlayerExpanded(true) },
                                        onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
                                        onDismiss = viewModel::dismissPlayback
                                    )
                                }

                                // Floating Translucent Glass Mini-Player Pill & Floating Navigation Dock + Search Orb
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AnimatedVisibility(
                                        visible = hasActiveTrack && !isCurrentTrackVideo && currentTab != OneCraftTab.PDF,
                                        enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                                        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
                                    ) {
                                        val pillPlaybackState by viewModel.playbackState.collectAsStateWithLifecycle()
                                        VoxMiniPlayerPill(
                                            playbackState = pillPlaybackState,
                                            showProgressBar = settings.showMiniProgressBar,
                                            onExpand = { viewModel.setPlayerExpanded(true) },
                                            onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
                                            onSkipNext = { viewModel.playbackController.skipNext() },
                                            onSkipPrevious = { viewModel.playbackController.skipPrevious() },
                                            modifier = Modifier
                                                .padding(bottom = if (useNavigationRail) 12.dp else 0.dp)
                                                .then(if (useNavigationRail) Modifier.navigationBarsPadding() else Modifier),
                                        )
                                    }
                                    if (!useNavigationRail && currentTab != OneCraftTab.PDF) {
                                        VoxGlassDock(
                                            tabs = voxDockTabs,
                                            selectedIndex = selectedDockIndex,
                                            onSelect = onSelectDockIndex,
                                            searchSelected = currentTab == OneCraftTab.SEARCH,
                                            onSearch = null,
                                        )
                                    }
                                }
                            }
                        ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val readyUpdate by com.tanmaydatta.onecraft.updater.AutoComponentUpdater.readyAppUpdate.collectAsStateWithLifecycle()
                            AnimatedVisibility(
                                visible = readyUpdate != null
                            ) {
                                readyUpdate?.let { ready ->
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .widthIn(max = 760.dp)
                                            .padding(horizontal = 14.dp, vertical = 6.dp)
                                            .clickable {
                                                com.tanmaydatta.onecraft.updater.AutoComponentUpdater.installReadyUpdate(context)
                                                    .onFailure { err ->
                                                        viewModel.showStatus(err.message ?: "Unable to start installer")
                                                    }
                                            }
                                            .testTag("ota_restart_to_update_banner")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SystemUpdateAlt,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Update ${ready.versionLabel} ready",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                Text(
                                                    text = "Downloaded & SHA-256 verified in background",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                                )
                                            }
                                            FilledTonalButton(
                                                onClick = {
                                                    com.tanmaydatta.onecraft.updater.AutoComponentUpdater.installReadyUpdate(context)
                                                        .onFailure { err ->
                                                            viewModel.showStatus(err.message ?: "Unable to start installer")
                                                        }
                                                },
                                                shape = CircleShape,
                                                modifier = Modifier.testTag("ota_restart_to_update_btn")
                                            ) {
                                                Text("Restart to update", style = MaterialTheme.typography.labelMedium)
                                            }
                                            IconButton(
                                                onClick = {
                                                    com.tanmaydatta.onecraft.updater.AutoComponentUpdater.dismissReadyBanner(context, ready.versionLabel)
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Dismiss update banner",
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                val contentModifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 760.dp)

                                OpenTuneAnimatedPageHost(
                                    targetState = currentTab,
                                    orderOf = { it.ordinal },
                                    modifier = Modifier.fillMaxSize()
                                ) { tab ->
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                val tabBottomPad = if (hasActiveTrack) 168.dp else 108.dp
                                val tabContentPadding = PaddingValues(bottom = tabBottomPad)
                                val songActions = remember(tracks, currentTrackId, isPlaying) {
                                    OpenTuneBackendBridge.songActions(viewModel, tracks)
                                }
                                when (tab) {
                                    OneCraftTab.HOME -> Box(contentModifier) {
                                        if (isVideoMode) {
                                            VideoHomeScreen(
                                                tracks = tracks,
                                                contentPadding = tabContentPadding,
                                                onToggleMode = onToggleShellMode,
                                                onPlayLocalVideo = { track, queue ->
                                                    appScope.launch {
                                                        com.tanmaydatta.onecraft.data.subscriptions.LocalWatchSignalsStore.recordOpen(
                                                            channelId = track.artist,
                                                            channelName = track.artist,
                                                            topic = "video",
                                                        )
                                                    }
                                                    viewModel.playTrack(track, queue)
                                                },
                                                onOpenVideoUrl = { url, _ -> viewModel.openDownloadSheet(url) },
                                                onDownloadVideoUrl = { url, title ->
                                                    viewModel.startDownload(
                                                        url = url,
                                                        customTitle = title.takeIf { it.isNotBlank() },
                                                        preset = com.tanmaydatta.onecraft.data.model.DownloadFormatPreset.VIDEO_MP4_STANDARD,
                                                    )
                                                },
                                                onOpenDownloader = { currentTab = OneCraftTab.DOWNLOADER },
                                                onOpenBrowser = { currentTab = OneCraftTab.BROWSER },
                                                onOpenSearch = { currentTab = OneCraftTab.SEARCH },
                                                onShowMessage = viewModel::showStatus,
                                                activeDownloadsCount = activeDownloadsCount,
                                            )
                                        } else {
                                            VoxtronaHomeScreen(
                                                tracks = tracks,
                                                contentPadding = tabContentPadding,
                                                onPlayTrack = viewModel::playTrack,
                                                onOpenDownloader = { currentTab = OneCraftTab.DOWNLOADER },
                                                onOpenPdf = { currentTab = OneCraftTab.PDF },
                                                onOpenSettings = { viewModel.openSettings(true) },
                                                onScanLocalMedia = { viewModel.rescanMediaStore() },
                                                onOpenSearch = { currentTab = OneCraftTab.SEARCH },
                                                onToggleMode = onToggleShellMode,
                                                onOpenBrowser = { currentTab = OneCraftTab.BROWSER },
                                                activeDownloadsCount = activeDownloadsCount,
                                            )
                                        }
                                    }

                                    OneCraftTab.SHORTS -> Box(contentModifier) {
                                        VideoShortsScreen(
                                            tracks = tracks,
                                            onPlayLocalVideo = { track, queue -> viewModel.playTrack(track, queue) },
                                            onOpenVideoUrl = { url, _ -> viewModel.openDownloadSheet(url) },
                                            onDownloadVideoUrl = { url, title ->
                                                viewModel.startDownload(
                                                    url = url,
                                                    customTitle = title.takeIf { it.isNotBlank() },
                                                    preset = com.tanmaydatta.onecraft.data.model.DownloadFormatPreset.VIDEO_MP4_STANDARD,
                                                )
                                            },
                                            onOpenSearch = { currentTab = OneCraftTab.SEARCH },
                                        )
                                    }

                                    OneCraftTab.EXPLORE -> Box(contentModifier) {
                                        MusicExploreScreen(
                                            tracks = tracks,
                                            contentPadding = tabContentPadding,
                                            onToggleMode = onToggleShellMode,
                                            onPlayTrack = viewModel::playTrack,
                                            onOpenSearch = { currentTab = OneCraftTab.SEARCH },
                                            onOpenDownloader = { currentTab = OneCraftTab.DOWNLOADER },
                                            onOpenBrowser = { currentTab = OneCraftTab.BROWSER },
                                            activeDownloadsCount = activeDownloadsCount,
                                        )
                                    }

                                    OneCraftTab.SUBSCRIPTIONS -> Box(contentModifier) {
                                        SubscriptionsScreen(
                                            tracks = tracks,
                                            contentPadding = tabContentPadding,
                                            onOpenVideoUrl = { url, title ->
                                                viewModel.openDownloadSheet(url)
                                            },
                                            onDownloadVideoUrl = { url, title ->
                                                viewModel.startDownload(
                                                    url = url,
                                                    customTitle = title.takeIf { it.isNotBlank() },
                                                    preset = com.tanmaydatta.onecraft.data.model.DownloadFormatPreset.VIDEO_MP4_STANDARD,
                                                )
                                            },
                                            onPlayLocalVideo = { track, queue ->
                                                appScope.launch {
                                                    com.tanmaydatta.onecraft.data.subscriptions.LocalWatchSignalsStore.recordOpen(
                                                        channelId = track.artist,
                                                        channelName = track.artist,
                                                        topic = "video",
                                                    )
                                                }
                                                viewModel.playTrack(track, queue)
                                            },
                                            onOpenDownloader = { currentTab = OneCraftTab.DOWNLOADER },
                                            onOpenPdf = { currentTab = OneCraftTab.PDF },
                                            onOpenSettings = { viewModel.openSettings(true) },
                                            onShowMessage = viewModel::showStatus,
                                            onOpenSearch = { currentTab = OneCraftTab.SEARCH },
                                            activeDownloadsCount = activeDownloadsCount,
                                        )
                                    }

                                    OneCraftTab.RADIO -> Box(contentModifier) {
                                        VoxtronaRadioScreen(
                                            tracks = tracks,
                                            contentPadding = tabContentPadding,
                                            onPlayTrack = viewModel::playTrack,
                                            onOpenDownloader = { currentTab = OneCraftTab.DOWNLOADER },
                                            onOpenPdf = { currentTab = OneCraftTab.PDF },
                                            onOpenSettings = { viewModel.openSettings(true) },
                                            onOpenSleepTimer = { showSleepTimerDialog = true },
                                            onOpenDrivingMode = { showDrivingMode = true },
                                        )
                                    }

                                    OneCraftTab.REPLAY -> Box(contentModifier) {
                                        VoxtronaReplayScreen(
                                            tracks = tracks,
                                            contentPadding = tabContentPadding,
                                            onPlayTrack = viewModel::playTrack,
                                            onOpenHistory = { viewModel.openHistory(true) },
                                            onOpenDownloader = { currentTab = OneCraftTab.DOWNLOADER },
                                            onOpenPdf = { currentTab = OneCraftTab.PDF },
                                            onOpenSettings = { viewModel.openSettings(true) },
                                        )
                                    }

                                    OneCraftTab.LIBRARY -> Box(contentModifier) {
                                        if (isVideoMode) {
                                            VideoYouScreen(
                                                tracks = tracks,
                                                contentPadding = tabContentPadding,
                                                onPlayLocalVideo = { track, queue -> viewModel.playTrack(track, queue) },
                                                onOpenSubscriptions = { currentTab = OneCraftTab.SUBSCRIPTIONS },
                                                onOpenDownloads = {
                                                    showLegacyMediaDownloader = false
                                                    currentTab = OneCraftTab.DOWNLOADER
                                                },
                                                onOpenLiked = { showLikedLibraryScreen = true },
                                                onOpenPlaylists = { viewModel.openCreatePlaylistDialog() },
                                                onOpenLocalDevice = { showLocalLibraryScreen = true },
                                                onOpenTools = { currentTab = OneCraftTab.TOOLS },
                                                onOpenPdf = { currentTab = OneCraftTab.PDF },
                                                onOpenRingtoneTrimmer = { showRingtoneTrimmer = true },
                                                onOpenVoiceMemo = { showVoiceMemoSheet = true },
                                                onOpenDrivingMode = { showDrivingMode = true },
                                                onOpenBackupRestore = { showBackupRestoreSheet = true },
                                                onOpenMaintenance = {
                                                    viewModel.refreshCacheSizes()
                                                    showMaintenanceSheet = true
                                                },
                                                onOpenBrowser = { currentTab = OneCraftTab.BROWSER },
                                                onOpenSettings = { viewModel.openSettings(true) },
                                                onOpenSearch = { currentTab = OneCraftTab.SEARCH },
                                                onSwitchToMusicMode = {
                                                    LiquidGlassStore.setShellMode(AppShellMode.MUSIC)
                                                    currentTab = OneCraftTab.HOME
                                                },
                                                onShowMessage = viewModel::showStatus,
                                                activeDownloadsCount = activeDownloadsCount,
                                            )
                                        } else {
                                            VoxtronaLibraryScreen(
                                                tracks = tracks,
                                                playlists = playlists,
                                                contentPadding = tabContentPadding,
                                                onOpenReplay = { currentTab = OneCraftTab.REPLAY },
                                                onOpenLiked = { showLikedLibraryScreen = true },
                                                onOpenDownloads = { viewModel.openDownloadsManager(true) },
                                                onOpenLocalDevice = { showLocalLibraryScreen = true },
                                                onOpenArtists = { showArtistsLibraryScreen = true },
                                                onOpenAlbums = { showAlbumsLibraryScreen = true },
                                                onOpenRadio = { currentTab = OneCraftTab.RADIO },
                                                onCreatePlaylist = { viewModel.openCreatePlaylistDialog() },
                                                onOpenPlaylist = { plId -> activeLocalPlaylistId = plId },
                                                onOpenDownloader = { currentTab = OneCraftTab.DOWNLOADER },
                                                onOpenPdf = { currentTab = OneCraftTab.PDF },
                                                onOpenSettings = { viewModel.openSettings(true) },
                                                onOpenSleepTimer = { showSleepTimerDialog = true },
                                                onOpenBackupRestore = { showBackupRestoreSheet = true },
                                                onOpenMaintenance = {
                                                    viewModel.refreshCacheSizes()
                                                    showMaintenanceSheet = true
                                                },
                                                onOpenDrivingMode = { showDrivingMode = true },
                                                onOpenRingtoneTrimmer = { showRingtoneTrimmer = true },
                                                onOpenVoiceMemo = { showVoiceMemoSheet = true },
                                                onOpenSmartPlaylist = { sp -> activeSmartPlaylist = sp },
                                                onPlayTracks = viewModel::playTrack,
                                                playlistCoverVersion = playlistCoverVersion,
                                                onOpenBrowser = { currentTab = OneCraftTab.BROWSER },
                                                onOpenSearch = { currentTab = OneCraftTab.SEARCH },
                                                onToggleMode = onToggleShellMode,
                                                activeDownloadsCount = activeDownloadsCount,
                                            )
                                        }
                                    }

                                    OneCraftTab.PDF -> Box(modifier = Modifier.fillMaxSize()) {
                                        PdfReaderScreen(
                                            initialUri = null,
                                            initialPdfAction = PdfStudioInitialAction.NONE,
                                            defaultEInkMode = settings.pdfEInkMode,
                                            onBack = { currentTab = OneCraftTab.HOME },
                                            onDocumentSaved = viewModel::registerSavedDocument,
                                        )
                                    }

                                    OneCraftTab.BROWSER -> MaglevBrowserScreen(
                                        engine = maglevEngine,
                                        contentPadding = tabContentPadding,
                                        onOpenDownloads = {
                                            showLegacyMediaDownloader = false
                                            currentTab = OneCraftTab.DOWNLOADER
                                        },
                                        onBackHome = { currentTab = OneCraftTab.HOME },
                                        onShowMessage = viewModel::showStatus,
                                        initialUrl = pendingBrowserUrl,
                                        onInitialUrlConsumed = { pendingBrowserUrl = null },
                                        modifier = contentModifier,
                                    )

                                    OneCraftTab.DOWNLOADER -> if (showLegacyMediaDownloader) {
                                        Box(modifier = contentModifier) {
                                            SpotifyDownloaderScreen(
                                                downloads = downloads,
                                                contentPadding = tabContentPadding,
                                                onEnqueueSpotifyTrack = viewModel::startSpotifyDownload,
                                                onOpenDownloadsQueue = { showLegacyMediaDownloader = false },
                                                onShowMessage = viewModel::showStatus,
                                                initialSharedUrl = sharedDownloaderUrl,
                                                onSharedUrlConsumed = viewModel::consumeSharedDownloaderUrl,
                                                onConfigureDownload = { url -> viewModel.openDownloadSheet(url) },
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    } else {
                                        MaglevDownloadsScreen(
                                            engine = maglevEngine,
                                            contentPadding = tabContentPadding,
                                            onOpenBrowser = { currentTab = OneCraftTab.BROWSER },
                                            onOpenMediaDownloader = { showLegacyMediaDownloader = true },
                                            onShowMessage = viewModel::showStatus,
                                            modifier = contentModifier,
                                        )
                                    }

                                    OneCraftTab.TOOLS -> ToolsHubScreen(
                                        activeDownloadsCount = activeDownloadsCount,
                                        contentPadding = tabContentPadding,
                                        onOpenVideoConverter = { viewModel.openVideoConverter() },
                                        onOpenAudioExtractor = { viewModel.openAudioExtractor() },
                                        onOpenPhotoConverter = { viewModel.openPhotoConverter() },
                                        onOpenDownloadsManager = { viewModel.openDownloadsManager(true) },
                                        onOpenScanToPdf = launchDocumentScanner,
                                        onOpenEqualizer = { viewModel.openEqualizer(true) },
                                        onOpenSettings = { viewModel.openSettings(true) },
                                        modifier = contentModifier
                                    )

                                    OneCraftTab.SEARCH -> Box(contentModifier) {
                                        SearchScreen(
                                            contentPadding = tabContentPadding,
                                            currentVideoId = currentTrackId,
                                            isPlaying = isPlaying,
                                            onPlay = { song ->
                                                val match = song.resolveTrack(tracks)
                                                if (match != null) viewModel.playTrack(match, tracks)
                                            },
                                            onPlayNext = { song ->
                                                song.resolveTrack(tracks)?.let { viewModel.playbackController.playNextInQueue(it) }
                                            },
                                            onAddToQueue = { song ->
                                                song.resolveTrack(tracks)?.let { viewModel.playbackController.playNextInQueue(it) }
                                            },
                                            onBrowse = { currentTab = OneCraftTab.PDF },
                                            onDownloadUrl = { url -> viewModel.openDownloadSheet(url) },
                                            onOpenGoogleSearch = { url ->
                                                pendingBrowserUrl = url
                                                currentTab = OneCraftTab.BROWSER
                                            },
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
            }

            // Full-Screen Dedicated Video Player or Music Now Playing Overlay
            AnimatedVisibility(
                visible = (uiState.isPlayerExpanded || uiState.isInPipMode) && hasActiveTrack,
                enter = PageMotion.sheetEnter(settings.reduceAnimation),
                exit = PageMotion.sheetExit(settings.reduceAnimation),
                modifier = Modifier.fillMaxSize()
            ) {
                ExpandedPlayerOverlayHost(
                    viewModel = viewModel,
                    tracks = tracks,
                    isVideo = isCurrentTrackVideo,
                    isFullScreenVideo = uiState.isFullScreenVideo,
                    isInPipMode = uiState.isInPipMode,
                    settings = settings,
                    onSwitchToExploreTab = { currentTab = OneCraftTab.HOME },
                    onEnterPipMode = onEnterPipMode
                )
            }

            // Full-Screen Folders Overlay
            AnimatedVisibility(
                visible = uiState.showFoldersScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                val unfilteredTracks by viewModel.unfilteredTracks.collectAsStateWithLifecycle()
                FoldersScreen(
                    tracks = unfilteredTracks,
                    currentTrackId = currentTrackId,
                    onPlayTrack = viewModel::playTrack,
                    onPlayNext = viewModel::playNextInQueue,
                    onToggleLike = viewModel::toggleLike,
                    onAddToPlaylist = viewModel::openPlaylistPickerForTrack,
                    onShowSongInfo = viewModel::openSongInfo,
                    excludedFolders = settings.excludedFolders,
                    folderWhitelistMode = settings.folderWhitelistMode,
                    onSetExcludedFolders = viewModel::setExcludedFolders,
                    onToggleFolderWhitelistMode = viewModel::setFolderWhitelistMode,
                    onBack = { viewModel.openFolders(false) }
                )
            }

            // Full-Screen Local Library Overlay (launched from Dock Folder or Library screen)
            AnimatedVisibility(
                visible = showLocalLibraryScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                val localActions = remember(tracks, currentTrackId, isPlaying) {
                    OpenTuneBackendBridge.songActions(viewModel, tracks)
                }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    LocalMusicScreen(
                        contentPadding = PaddingValues(bottom = if (hasActiveTrack) 120.dp else 32.dp),
                        actions = localActions,
                        onBack = { showLocalLibraryScreen = false },
                    )
                }
            }

            // Full-Screen Liked Music Overlay
            AnimatedVisibility(
                visible = showLikedLibraryScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                val likedActions = remember(tracks, currentTrackId, isPlaying) {
                    OpenTuneBackendBridge.songActions(viewModel, tracks)
                }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    LikedScreen(
                        contentPadding = PaddingValues(bottom = if (hasActiveTrack) 120.dp else 32.dp),
                        actions = likedActions,
                        onBack = { showLikedLibraryScreen = false },
                    )
                }
            }

            // Full-Screen Artists Library Overlay
            AnimatedVisibility(
                visible = showArtistsLibraryScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                com.tanmaydatta.onecraft.ui.music.LibraryArtistsScreen(
                    tracks = tracks,
                    contentPadding = PaddingValues(bottom = if (hasActiveTrack) 120.dp else 32.dp),
                    onPlayTrack = viewModel::playTrack,
                    onPlayNext = viewModel::playNextInQueue,
                    onToggleLike = viewModel::toggleLike,
                    onAddToPlaylist = viewModel::openPlaylistPickerForTrack,
                    onEditTags = { track -> viewModel.openTagEditor(track) },
                    onShareTrack = viewModel::shareTrack,
                    onBack = { showArtistsLibraryScreen = false },
                )
            }

            // Full-Screen Albums Library Overlay
            AnimatedVisibility(
                visible = showAlbumsLibraryScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                com.tanmaydatta.onecraft.ui.music.LibraryAlbumsScreen(
                    tracks = tracks,
                    contentPadding = PaddingValues(bottom = if (hasActiveTrack) 120.dp else 32.dp),
                    onPlayTrack = viewModel::playTrack,
                    onPlayNext = viewModel::playNextInQueue,
                    onToggleLike = viewModel::toggleLike,
                    onAddToPlaylist = viewModel::openPlaylistPickerForTrack,
                    onEditTags = { track -> viewModel.openTagEditor(track) },
                    onShareTrack = viewModel::shareTrack,
                    onBack = { showAlbumsLibraryScreen = false },
                )
            }

            // Full-Screen Smart Playlist Detail Overlay
            AnimatedVisibility(
                visible = activeSmartPlaylist != null && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                activeSmartPlaylist?.let { sp ->
                    com.tanmaydatta.onecraft.ui.music.SmartPlaylistDetailScreen(
                        item = sp,
                        contentPadding = PaddingValues(bottom = if (hasActiveTrack) 120.dp else 32.dp),
                        onPlayTrack = viewModel::playTrack,
                        onBack = { activeSmartPlaylist = null },
                    )
                }
            }

            // Full-Screen Playlist Detail Overlay (Room playlists open dedicated editor-ready screen)
            AnimatedVisibility(
                visible = activeLocalPlaylistId != null && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                activeLocalPlaylistId?.let { plId ->
                    val roomPlaylist = plId.toLongOrNull()?.let { numericId ->
                        playlists.firstOrNull { it.id == numericId }
                    }
                    if (roomPlaylist != null) {
                        com.tanmaydatta.onecraft.ui.music.RoomPlaylistDetailScreen(
                            playlist = roomPlaylist,
                            contentPadding = PaddingValues(bottom = if (hasActiveTrack) 120.dp else 32.dp),
                            onPlayTrack = viewModel::playTrack,
                            onPlayNext = viewModel::playNextInQueue,
                            onToggleLike = viewModel::toggleLike,
                            onEditTags = { track -> viewModel.openTagEditor(track) },
                            onShareTrack = viewModel::shareTrack,
                            onRenamePlaylist = { id, newName ->
                                val currentIds = roomPlaylist.tracks.map { it.id }
                                viewModel.savePlaylistEditor(id, newName, currentIds)
                            },
                            onRemoveTrack = viewModel::removeTrackFromPlaylist,
                            onOpenFullEditor = viewModel::openEditPlaylistEditor,
                            onDeletePlaylist = viewModel::deletePlaylist,
                            onCoverChanged = { playlistCoverVersion++ },
                            onBack = { activeLocalPlaylistId = null },
                        )
                    } else {
                        val plActions = remember(tracks, currentTrackId, isPlaying) {
                            OpenTuneBackendBridge.songActions(viewModel, tracks)
                        }
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            LocalPlaylistScreen(
                                id = plId,
                                contentPadding = PaddingValues(bottom = if (hasActiveTrack) 120.dp else 32.dp),
                                actions = plActions,
                                onBack = { activeLocalPlaylistId = null },
                            )
                        }
                    }
                }
            }

            // Dock Folder Popup Sheet (contains Local Library + quick shortcuts)
            AnimatedVisibility(
                visible = showDockFolderSheet && !uiState.isInPipMode,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) { showDockFolderSheet = false },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(28.dp),
                        tonalElevation = 8.dp,
                        shadowElevation = 16.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 92.dp)
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                            ) { }
                            .testTag("dock_folder_sheet"),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.nav_dock_folder),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                IconButton(
                                    onClick = { showDockFolderSheet = false },
                                    modifier = Modifier.testTag("dock_folder_close_btn"),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Close folder")
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                DockFolderTile(
                                    title = stringResource(R.string.nav_local_library),
                                    subtitle = "On-device audio",
                                    icon = Icons.Rounded.LibraryMusic,
                                    testTag = "dock_folder_local_library",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        showDockFolderSheet = false
                                        showLocalLibraryScreen = true
                                    },
                                )
                                DockFolderTile(
                                    title = "Folders",
                                    subtitle = "Browse by folder",
                                    icon = Icons.Rounded.FolderOpen,
                                    testTag = "dock_folder_browse_folders",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        showDockFolderSheet = false
                                        viewModel.openFolders(true)
                                    },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                DockFolderTile(
                                    title = stringResource(R.string.nav_tools),
                                    subtitle = "Converters & EQ",
                                    icon = Icons.Rounded.Build,
                                    testTag = "dock_folder_tools",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        showDockFolderSheet = false
                                        currentTab = OneCraftTab.TOOLS
                                    },
                                )
                                DockFolderTile(
                                    title = "Downloads",
                                    subtitle = if (activeDownloadsCount > 0) "$activeDownloadsCount active" else "Queue & files",
                                    icon = Icons.Rounded.Download,
                                    testTag = "dock_folder_downloads",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        showDockFolderSheet = false
                                        viewModel.openDownloadsManager(true)
                                    },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                DockFolderTile(
                                    title = "Settings",
                                    subtitle = "Sources & Opus",
                                    icon = Icons.Rounded.Settings,
                                    testTag = "dock_folder_settings",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        showDockFolderSheet = false
                                        viewModel.openSettings(true)
                                    },
                                )
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Full-Screen Local Document Browser (All Files / Directories / Favorites / Recycle Bin)
            AnimatedVisibility(
                visible = uiState.fileBrowserCategory != null && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                uiState.fileBrowserCategory?.let { cat ->
                    val pdfOnlyActive = remember(activeDocuments) {
                        activeDocuments.filter {
                            it.extension.equals("pdf", ignoreCase = true) ||
                                it.displayName.endsWith(".pdf", ignoreCase = true)
                        }
                    }
                    val pdfOnlyTrashed = remember(trashedDocuments) {
                        trashedDocuments.filter {
                            it.extension.equals("pdf", ignoreCase = true) ||
                                it.displayName.endsWith(".pdf", ignoreCase = true)
                        }
                    }
                    AllFilesScreen(
                        category = cat,
                        initialFolderFilter = uiState.fileBrowserFolder,
                        activeDocuments = pdfOnlyActive,
                        trashedDocuments = pdfOnlyTrashed,
                        onBack = { viewModel.openFileBrowser(null) },
                        onRefreshScan = { viewModel.scanLocalDocuments(showFeedback = true) },
                        onOpenDocument = viewModel::openDocumentRecord,
                        onOpenDocumentWithAction = viewModel::openDocumentWithAction,
                        onToggleFavorite = viewModel::toggleDocumentFavorite,
                        onRenameDocument = viewModel::renameDocument,
                        onShareDocument = viewModel::shareDocument,
                        onDocumentSaved = viewModel::registerSavedDocument,
                        onMoveToTrash = viewModel::moveDocumentsToTrash,
                        onRestoreFromTrash = viewModel::restoreDocumentsFromTrash,
                        onDeletePermanently = viewModel::deleteDocumentsPermanently
                    )
                }
            }

            // Full-Screen Document, Office, Scanner & NoteCraft Studio Workbench Overlay
            AnimatedVisibility(
                visible = uiState.activeStudioTool != null && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                when (uiState.activeStudioTool) {
                    CraftStudioTool.PDF_CRAFT -> PdfReaderScreen(
                        initialUri = uiState.studioInitialUri,
                        initialPdfAction = uiState.initialPdfAction,
                        defaultEInkMode = settings.pdfEInkMode,
                        onBack = viewModel::closeCraftStudio,
                        onDocumentSaved = viewModel::registerSavedDocument,
                    )
                    else -> Unit
                }
            }

            // Full-Screen Settings Overlay
            AnimatedVisibility(
                visible = uiState.showSettingsScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        contentPadding = PaddingValues(bottom = 32.dp),
                        onBack = { viewModel.openSettings(false) },
                        onOpenEqualizer = { viewModel.openEqualizer(true) },
                        onOpenReplay = { viewModel.openHistory(true) },
                        onOpenDownloads = { viewModel.openDownloadsManager(true) },
                        onOpenDocs = {
                            viewModel.openSettings(false)
                            currentTab = OneCraftTab.PDF
                        },
                        onOpenBrowser = {
                            viewModel.openSettings(false)
                            currentTab = OneCraftTab.DOWNLOADER
                        },
                        onOpenDownloadsManager = { viewModel.openDownloadsManager(true) },
                        appLockEnabled = settings.appLockEnabled,
                        onToggleAppLock = viewModel::setAppLockEnabled,
                        appLockTimeoutSeconds = settings.appLockTimeoutSeconds,
                        onSelectAppLockTimeout = viewModel::setAppLockTimeoutSeconds,
                        appLockBlockScreenshots = settings.appLockBlockScreenshots,
                        onToggleAppLockBlockScreenshots = viewModel::setAppLockBlockScreenshots,
                        onOpenAutoUpdate = { viewModel.openAutoUpdate(true) },
                        onOpenAbout = { viewModel.openAbout(true) },
                    )
                }
            }

            // Full-Screen 10-Band Equalizer & Audio Effects Overlay
            AnimatedVisibility(
                visible = uiState.showEqualizerScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                OpenTuneEqualizerScreen(
                    state = settings.toEqualizerState(),
                    balance = settings.eqBalance,
                    crossfade = settings.crossfade,
                    gaplessFlow = settings.gaplessFlow,
                    bitPerfectUsbDac = settings.bitPerfectUsbDac,
                    isUsbDacConnected = viewModel.isUsbDacConnected(),
                    onToggleMaster = viewModel::setEqEnabled,
                    onSelectPreset = viewModel::selectEqPreset,
                    onSelectAutoEqProfile = viewModel::applyAutoEqProfile,
                    onClearAutoEqProfile = viewModel::clearAutoEqProfile,
                    onApplyAudioRemixPreset = viewModel::applyAudioRemixPreset,
                    onSetReverbWetPercent = viewModel::setEqReverbWetPercent,
                    onChangeBandDb = viewModel::setEqBandDb,
                    onApplyTonePadBands = viewModel::setEqAllBands,
                    onChangeBalance = viewModel::setEqBalance,
                    onSetCrossfade = viewModel::setCrossfade,
                    onSetGaplessFlow = viewModel::setGaplessFlow,
                    onToggleBitPerfectUsbDac = viewModel::setBitPerfectUsbDac,
                    onToggleBassBoost = viewModel::setEqBassBoostEnabled,
                    onChangeBassBoostStrength = viewModel::setEqBassBoostStrength,
                    onToggleVirtualizer = viewModel::setEqVirtualizerEnabled,
                    onChangeVirtualizerStrength = viewModel::setEqVirtualizerStrength,
                    onResetFlat = viewModel::resetEqualizerFlat,
                    onBack = { viewModel.openEqualizer(false) }
                )
            }

            // Full-Screen About OneCraft Overlay
            AnimatedVisibility(
                visible = uiState.showAboutScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                AboutScreen(
                    onOpenAutoUpdate = { viewModel.openAutoUpdate(true) },
                    onOpenWhatsNew = { viewModel.openWhatsNew(true) },
                    onBack = { viewModel.openAbout(false) }
                )
            }

            // Full-Screen Play Store-style Updates Overlay
            AnimatedVisibility(
                visible = uiState.showAutoUpdateScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                UpdatesScreen(
                    installedVersionLabel = viewModel.getInstalledVersionLabel(),
                    isCheckingUpdates = uiState.isCheckingUpdates,
                    updateCheckResultMessage = uiState.updateCheckResultMessage,
                    availableRelease = uiState.availableRelease,
                    latestGitHubRelease = uiState.latestGitHubRelease,
                    isDownloadingUpdate = uiState.isDownloadingUpdate,
                    updateDownloadProgress = uiState.updateDownloadProgress,
                    updateDownloadStage = uiState.updateDownloadStage,
                    downloadedApkPath = uiState.downloadedApkPath,
                    needsInstallPermission = uiState.needsInstallPermission,
                    onCheckForUpdates = { viewModel.checkForUpdates() },
                    onDownloadAndInstall = { forceFull -> viewModel.downloadAndInstallUpdate(forceFullApk = forceFull) },
                    onCancelDownload = viewModel::cancelUpdateDownload,
                    onRetryInstallApk = viewModel::retryInstallDownloadedApk,
                    onOpenUnknownSourcesSettings = viewModel::openUnknownSourcesSettings,
                    onBack = { viewModel.openAutoUpdate(false) }
                )
            }

            // Full-Screen Audio Tag Editor Overlay
            AnimatedVisibility(
                visible = uiState.tagEditorTrack != null && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                uiState.tagEditorTrack?.let { editTrack ->
                    TagEditorScreen(
                        track = editTrack,
                        initialMetadata = uiState.tagEditorInitialMetadata,
                        onSaveCompleted = { tags, artUri, writtenToFile ->
                            viewModel.onTagEditorSaved(editTrack, tags, artUri, writtenToFile)
                        },
                        onShowMessage = viewModel::showStatus,
                        onBack = viewModel::dismissTagEditor
                    )
                }
            }

            // Full-Screen YouTube-Style Watch History Overlay
            AnimatedVisibility(
                visible = uiState.showHistoryScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                HistoryScreen(
                    tracks = tracks,
                    watchHistoryPaused = settings.watchHistoryPaused,
                    onTogglePauseHistory = viewModel::setWatchHistoryPaused,
                    onClearHistory = viewModel::clearWatchHistory,
                    onPlayTrack = viewModel::playTrack,
                    onShareTrack = viewModel::shareTrack,
                    onDeleteTrack = viewModel::deleteTrack,
                    onBack = { viewModel.openHistory(false) }
                )
            }

            // Full-Screen Chrome-Style Downloads Manager Overlay
            AnimatedVisibility(
                visible = uiState.showDownloadsScreen && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                DownloadsScreen(
                    downloads = downloads,
                    tracks = tracks,
                    documents = activeDocuments,
                    onOpenSettings = {
                        viewModel.openDownloadsManager(false)
                        viewModel.openSettings(true)
                    },
                    onPlayTrack = viewModel::playTrack,
                    onOpenDocumentUri = { uri: Uri, name: String ->
                        viewModel.openDownloadsManager(false)
                        if (name.endsWith(".pdf", ignoreCase = true)) {
                            viewModel.openCraftStudio(CraftStudioTool.PDF_CRAFT, uri)
                        } else {
                            viewModel.openQuickPreview(uri, null)
                        }
                    },
                    onCancelDownload = viewModel::dismissDownload,
                    onPauseDownload = viewModel::pauseDownload,
                    onResumeDownload = viewModel::resumeDownload,
                    onPauseAll = viewModel::pauseAllDownloads,
                    onResumeAll = viewModel::resumeAllDownloads,
                    onRetryDownload = viewModel::retryDownload,
                    onRetryAllFailed = viewModel::retryAllFailedDownloads,
                    onClearFailed = viewModel::clearFailedDownloads,
                    onBatchStartDownload = { raw, preset -> viewModel.startDownload(raw, null, preset) },
                    onBatchAutoTag = viewModel::batchAutoTagUntagged,
                    onOpenNewDownload = { viewModel.openDownloadSheet() },
                    onShareTrack = viewModel::shareTrack,
                    onDeleteTrack = viewModel::deleteTrack,
                    onBack = { viewModel.openDownloadsManager(false) }
                )
            }

            // Bottom Sheets & Dialogs
            uiState.downloadSheetUrl?.let { initialUrl ->
                MediaDownloaderSheet(
                    initialUrl = initialUrl,
                    defaultMode = settings.downloadMode,
                    defaultPreset = settings.defaultDownloadPreset,
                    defaultPreferredVideoFormat = settings.preferredVideoFormat,
                    defaultPreferredCodec = settings.preferredDownloadCodec,
                    defaultVideoContainer = settings.downloadVideoContainer,
                    defaultVideoQualityLimit = settings.videoQualityLimit,
                    defaultAudioFormat = settings.downloadAudioFormat,
                    defaultAudioQuality = settings.downloadAudioQuality,
                    defaultMp3Bitrate = settings.mp3Bitrate,
                    defaultConvertAudio = settings.convertDownloadedAudio,
                    defaultEmbedSubtitles = settings.embedSubtitles,
                    defaultSaveThumbnail = settings.saveDownloadThumbnail,
                    onSaveConfigurePrefs = viewModel::saveDownloadConfigurePrefs,
                    onDismiss = viewModel::dismissDownloadSheet,
                    onInspectFormats = viewModel::openFormatSelection,
                    onOpenBrowserDownloader = { _ ->
                        viewModel.dismissDownloadSheet()
                        currentTab = OneCraftTab.DOWNLOADER
                    },
                    onOpenHowToGuide = { },
                    onOpenInlineFormatSheet = { url -> viewModel.openFormatSelection(url) },
                    onStartDownload = viewModel::startDownload
                )
            }

            uiState.formatSelectionUrl?.let { inspectUrl ->
                FormatSelectionSheet(
                    rawUrl = inspectUrl,
                    onStartCustomDownload = viewModel::startCustomFormatDownload,
                    onShowMessage = viewModel::showStatus,
                    onDismiss = viewModel::dismissFormatSelection
                )
            }

            if (uiState.showPhotoConverterSheet) {
                PhotoConverterSheet(
                    defaultFormat = settings.defaultPhotoFormat,
                    defaultQuality = settings.defaultPhotoQuality,
                    defaultScalePercent = settings.defaultPhotoScalePercent,
                    defaultSkipSmall = settings.skipSmallCompressionSavings,
                    onDismiss = viewModel::dismissConverterSheets,
                    onStartConvert = viewModel::startPhotoBatchConvert
                )
            }

            AnimatedVisibility(
                visible = uiState.showVideoConverterSheet && !uiState.isInPipMode,
                enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                VideoConverterScreen(
                    localVideos = tracks,
                    conversionJobs = conversionJobs,
                    preselectedUri = uiState.preselectedConverterUri,
                    preselectedTitle = uiState.preselectedConverterTitle,
                    inspectedMetrics = uiState.inspectedVideoMetrics,
                    defaultPreset = settings.defaultVideoPreset,
                    defaultCodec = settings.defaultVideoCodec,
                    defaultContainer = settings.defaultVideoContainer,
                    defaultBitrateMbps = settings.defaultVideoBitrateMbps,
                    defaultStripAudio = settings.stripVideoAudioByDefault,
                    defaultSkipSmall = settings.skipSmallCompressionSavings,
                    onInspectVideo = viewModel::inspectVideoForSheet,
                    onStartConvert = { uri, preset, codec, container, bitrate, skipSmall, stripAudio, remuxOnly, fps, rotationDeg, trimStart, trimEnd ->
                        viewModel.startVideoCompress(
                            uri = uri,
                            preset = preset,
                            codec = codec,
                            container = container,
                            bitrateMbps = bitrate,
                            skipIfNotSmaller = skipSmall,
                            removeAudio = stripAudio,
                            remuxOnly = remuxOnly,
                            targetFps = fps,
                            rotationDeg = rotationDeg,
                            trimStartMs = trimStart,
                            trimEndMs = trimEnd,
                            dismissOnStart = false
                        )
                    },
                    onCancelJob = viewModel::cancelConversionJob,
                    onOpenAudioExtractor = { uri, title ->
                        viewModel.dismissConverterSheets()
                        viewModel.openAudioExtractor(uri, title)
                    },
                    onBack = viewModel::dismissConverterSheets
                )
            }

            if (uiState.showAudioExtractorSheet) {
                AudioExtractorSheet(
                    preselectedUri = uiState.preselectedConverterUri,
                    preselectedTitle = uiState.preselectedConverterTitle,
                    defaultMp3Bitrate = settings.mp3Bitrate,
                    onDismiss = viewModel::dismissConverterSheets,
                    onStartExtract = viewModel::startAudioExtract
                )
            }

            if (uiState.showCreatePlaylistDialog) {
                CreatePlaylistDialog(
                    onDismiss = viewModel::dismissCreatePlaylistDialog,
                    onCreate = { name -> viewModel.createPlaylist(name) }
                )
            }

            if (uiState.showPlaylistEditorSheet) {
                val liveEditingPlaylist = uiState.editingPlaylist?.let { edit ->
                    playlists.find { it.id == edit.id } ?: edit
                }
                PlaylistEditorSheet(
                    editingPlaylist = liveEditingPlaylist,
                    allTracks = tracks,
                    onSave = viewModel::savePlaylistEditor,
                    onDelete = viewModel::deletePlaylist,
                    onDismiss = viewModel::dismissPlaylistEditor
                )
            }

            if (uiState.showDockCustomizerSheet) {
                DockCustomizerSheet(
                    currentPinnedIds = settings.pinnedStudioTools,
                    onSavePinnedIds = viewModel::setPinnedStudioTools,
                    onDismiss = { viewModel.openDockCustomizer(false) }
                )
            }

            uiState.trackForPlaylistDialog?.let { track ->
                AddToPlaylistDialog(
                    track = track,
                    playlists = playlists,
                    onDismiss = viewModel::dismissPlaylistPicker,
                    onSelectPlaylist = { playlistId -> viewModel.addTrackToPlaylist(playlistId, track) },
                    onCreateNewPlaylist = { name -> viewModel.createPlaylist(name, track.id) }
                )
            }

            uiState.songInfoTrack?.let { infoTrack ->
                val liveTrack = tracks.find { it.id == infoTrack.id } ?: infoTrack
                SongInfoBottomSheet(
                    track = liveTrack,
                    onEditTags = { details -> viewModel.openTagEditor(liveTrack, details) },
                    onDismiss = viewModel::dismissSongInfo
                )
            }

            uiState.posterDialogTrack?.let { posterTrack ->
                val liveTrack = tracks.find { it.id == posterTrack.id } ?: posterTrack
                FetchEmbedPosterDialog(
                    track = liveTrack,
                    existingMetadata = smartMetadataMap[liveTrack.id],
                    onSearchWikipedia = viewModel::searchWikipediaPreview,
                    onApplyAndEmbed = viewModel::applyAndEmbedPosterForTrack,
                    onDismiss = { viewModel.openPosterDialog(null) }
                )
            }

            uiState.activeTopSheet?.let { sheetType ->
                OneCraftTopActionSheet(
                    sheetType = sheetType,
                    tracks = tracks,
                    downloads = downloads,
                    onOpenNewDownload = { viewModel.openDownloadSheet() },
                    onRetryDownload = { taskId ->
                        downloads.find { it.id == taskId }?.let { viewModel.retryDownload(it) }
                    },
                    onDismissDownload = viewModel::dismissDownload,
                    onPlayTrack = { track -> viewModel.playTrack(track, tracks) },
                    onDismiss = { viewModel.openTopSheet(null) }
                )
            }

            uiState.quickPreviewUri?.let { previewUri ->
                QuickPreviewSheet(
                    uri = previewUri,
                    mimeType = uiState.quickPreviewMime,
                    onOpenInCraftStudio = { tool, uri ->
                        viewModel.openCraftStudio(tool, uri)
                    },
                    onPlayExternalMedia = { uri, title, isVideo ->
                        viewModel.playExternalUri(uri, title, isVideo)
                    },
                    onDismiss = viewModel::dismissQuickPreview
                )
            }

            if (showBackupRestoreSheet) {
                com.tanmaydatta.onecraft.ui.music.BackupRestoreSheet(
                    playlists = playlists,
                    onRestored = {
                        viewModel.showStatus("Backup restored")
                    },
                    onDismiss = { showBackupRestoreSheet = false },
                )
            }

            if (showSleepTimerDialog) {
                com.tanmaydatta.onecraft.ui.player.SleepTimerDialog(
                    onDismiss = { showSleepTimerDialog = false },
                )
            }

            if (showMaintenanceSheet) {
                com.tanmaydatta.onecraft.ui.music.LibraryMaintenanceSheet(
                    tracks = tracks,
                    artworkCacheBytes = uiState.artworkCacheBytes,
                    lyricsCacheBytes = uiState.lyricsCacheBytes,
                    tempFilesBytes = uiState.tempFilesBytes,
                    databaseSizeBytes = remember(uiState.artworkCacheBytes, uiState.tempFilesBytes) {
                        viewModel.getDatabaseSizeBytes()
                    },
                    onDeleteTrack = viewModel::deleteTrack,
                    onFetchArtworkForTrack = viewModel::fetchAndApplyArtworkForTrack,
                    onFetchLyricsForTrack = viewModel::fetchAndCacheLyricsForTrack,
                    onRefreshCaches = viewModel::refreshCacheSizes,
                    onClearArtworkCache = viewModel::clearArtworkCache,
                    onClearLyricsCache = viewModel::clearLyricsCache,
                    onClearTempFiles = viewModel::clearTempStudioFiles,
                    onDismiss = { showMaintenanceSheet = false },
                )
            }

            if (showDrivingMode) {
                val drivingPlayback by viewModel.playbackState.collectAsStateWithLifecycle()
                com.tanmaydatta.onecraft.ui.player.DrivingModeScreen(
                    playbackState = drivingPlayback,
                    onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
                    onSkipPrevious = { viewModel.playbackController.skipPrevious() },
                    onSkipNext = { viewModel.playbackController.skipNext() },
                    onToggleLike = viewModel::toggleLike,
                    onToggleShuffle = { viewModel.playbackController.toggleShuffle() },
                    onDismiss = { showDrivingMode = false },
                )
            }

            if (showRingtoneTrimmer) {
                val activeTrackForTrim = viewModel.playbackState.collectAsStateWithLifecycle().value.currentTrack
                com.tanmaydatta.onecraft.ui.music.RingtoneTrimmerSheet(
                    tracks = tracks,
                    initialTrack = activeTrackForTrim,
                    onDismiss = { showRingtoneTrimmer = false },
                )
            }

            if (showVoiceMemoSheet) {
                com.tanmaydatta.onecraft.ui.music.VoiceMemoRecorderSheet(
                    onShowMessage = viewModel::showStatus,
                    onDismiss = { showVoiceMemoSheet = false },
                )
            }

            if (uiState.showWhatsNewSheet) {
                WhatsNewSheet(
                    onDismiss = viewModel::dismissWhatsNewAndRemember
                )
            }

            val welcomeRequested by com.tanmaydatta.onecraft.data.Welcome.showRequested.collectAsStateWithLifecycle()
            if (welcomeRequested) {
                val onboardingScope = androidx.compose.runtime.rememberCoroutineScope()
                val onboardingPrefs = remember(context) {
                    com.tanmaydatta.onecraft.data.local.PreferencesManager(context.applicationContext)
                }
                com.tanmaydatta.onecraft.ui.screens.OnboardingPagerScreen(
                    onFinished = { rescan ->
                        com.tanmaydatta.onecraft.data.Welcome.consumeRequest()
                        onboardingScope.launch { onboardingPrefs.setOnboardingCompleted(true) }
                        if (rescan) viewModel.rescanMediaStore()
                    }
                )
            }

            if (settings.appLockEnabled && !uiState.isAppLockUnlocked) {
                AppLockGateScreen(
                    storedPinHash = settings.appLockPinHash,
                    useBiometric = settings.appLockUseBiometric,
                    autoLockTimeoutSeconds = settings.appLockTimeoutSeconds,
                    blockScreenshots = settings.appLockBlockScreenshots,
                    onUnlocked = viewModel::unlockAppLock
                )
            }

            startupCrashLog?.let { crashText ->
                AlertDialog(
                    onDismissRequest = {
                        OneCraftApplication.clearLastCrashLog(context)
                        startupCrashLog = null
                    },
                    title = { Text("Previous Crash Report") },
                    text = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            SelectionContainer {
                                Text(
                                    text = crashText,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                    ),
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                OneCraftApplication.clearLastCrashLog(context)
                                startupCrashLog = null
                            }
                        ) {
                            Text("Clear & Dismiss")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("OneCraft Crash Report", crashText))
                                android.widget.Toast.makeText(context, "Crash log copied", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("Copy Crash Log")
                        }
                    },
                )
            }
        }
}

@Composable
private fun OneCraftMiniPlayerBarHost(
    viewModel: OneCraftViewModel,
    showProgressBar: Boolean
) {
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val track = playbackState.currentTrack
    val palette = rememberArtworkPalette(
        artworkUri = track?.artworkUriString,
        artworkResId = track?.artworkResId,
        fallbackAccent = MaterialTheme.colorScheme.primary
    )
    OpenTuneMiniPlayer(
        playbackState = playbackState,
        showProgressBar = showProgressBar,
        accentColor = palette.vibrant,
        onExpand = { viewModel.setPlayerExpanded(true) },
        onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
        onSkipNext = { viewModel.playbackController.skipNext() },
        onSkipPrevious = { viewModel.playbackController.skipPrevious() },
        onDismiss = viewModel::dismissPlayback
    )
}

@Composable
private fun ExpandedPlayerOverlayHost(
    viewModel: OneCraftViewModel,
    tracks: List<MediaTrack>,
    isVideo: Boolean,
    isFullScreenVideo: Boolean,
    isInPipMode: Boolean,
    settings: OneCraftSettings,
    onSwitchToExploreTab: () -> Unit,
    onEnterPipMode: () -> Unit
) {
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val smartMetadataMap by viewModel.smartMetadataMap.collectAsStateWithLifecycle()
    val appUiState by viewModel.uiState.collectAsStateWithLifecycle()

    if (isVideo) {
        val videoLibrary = remember(tracks) {
            tracks.filter { it.mediaType == MediaType.VIDEO }
        }
        OpenTuneVideoPlayerView(
            playbackState = playbackState,
            player = viewModel.playbackController.playerOrNull,
            allVideos = videoLibrary,
            isFullScreen = isFullScreenVideo,
            isInPipMode = isInPipMode,
            lyricsState = lyricsState,
            onBack = { viewModel.setPlayerExpanded(false) },
            onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
            onPause = { viewModel.playbackController.pause() },
            onSeekTo = { viewModel.playbackController.seekTo(it) },
            onSkipNext = { viewModel.playbackController.skipNext() },
            onSkipPrevious = { viewModel.playbackController.skipPrevious() },
            onSetSpeed = { viewModel.playbackController.setPlaybackSpeed(it) },
            onSetRepeatMode = { viewModel.playbackController.setRepeatMode(it) },
            onToggleLike = viewModel::toggleLike,
            onAddToPlaylist = viewModel::openPlaylistPickerForTrack,
            onSelectVideo = { selectedVideo ->
                viewModel.playTrack(selectedVideo, videoLibrary.ifEmpty { listOf(selectedVideo) })
            },
            onToggleFullScreen = { viewModel.setFullScreenVideo(!isFullScreenVideo) },
            onEnterPipMode = onEnterPipMode,
            onDownloadTrack = { video ->
                viewModel.setPlayerExpanded(false)
                viewModel.openDownloadSheet(if (video.uriString.startsWith("http")) video.uriString else "")
            },
            onShareTrack = viewModel::shareTrack,
            onAudioMode = { video ->
                viewModel.setPlayerExpanded(false)
                viewModel.openAudioExtractor(Uri.parse(video.uriString), video.title)
            },
            onDeleteTrack = viewModel::deleteTrack,
            smartMetadataMap = smartMetadataMap,
            hiddenWikiTrackIds = appUiState.hiddenWikiTrackIds,
            onHideWikipediaCard = { video -> viewModel.hideWikipediaInfoForTrack(video.id) },
            onUnhideWikipediaCard = { video -> viewModel.unhideWikipediaInfoForTrack(video.id) },
            onRequestResolveMetadata = { video ->
                viewModel.resolveSmartMetadataForTrack(video)
            },
            onRefreshMetadataMatch = { video, customQuery ->
                viewModel.resolveSmartMetadataForTrack(video, forceRefresh = true, customQuery = customQuery)
            },
            onFetchEmbedPoster = { video ->
                viewModel.setPlayerExpanded(false)
                viewModel.openPosterDialog(video)
            }
        )
    } else {
        PlayerScreen(
            vm = OpenTuneBackendBridge.playerViewModel,
            onCollapse = { viewModel.setPlayerExpanded(false) },
            onEqualizer = { viewModel.openEqualizer(true) },
            onDevices = { viewModel.openEqualizer(true) },
        )
    }
}

@Composable
private fun DockFolderTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier
            .heightIn(min = 64.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
