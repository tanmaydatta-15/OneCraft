/*
 * Browser & stream detector modeled after Kaos599/Maglev browser.tsx and FoundClassifier.kt (GPL-3.0).
 * See THIRD_PARTY_NOTICES.md.
 */
package com.tanmaydatta.onecraft.ui.maglev

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.tanmaydatta.onecraft.data.maglev.DetectedMediaItem
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadEngine
import com.tanmaydatta.onecraft.data.maglev.MaglevFoundClassifier
import com.tanmaydatta.onecraft.data.maglev.MaglevFoundTracker
import java.net.URLEncoder

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MaglevBrowserScreen(
    engine: MaglevDownloadEngine,
    contentPadding: PaddingValues,
    onOpenDownloads: () -> Unit,
    onBackHome: () -> Unit,
    onShowMessage: (String) -> Unit,
    initialUrl: String? = null,
    onInitialUrlConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val tracker = remember { MaglevFoundTracker() }

    var addressInput by rememberSaveable { mutableStateOf("") }
    var currentUrl by rememberSaveable { mutableStateOf("") }
    var pageTitle by rememberSaveable { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var detectedStreams by remember { mutableStateOf<List<DetectedMediaItem>>(emptyList()) }
    var showStreamsSheet by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun navigateToInput(raw: String) {
        val target = resolveBrowserInput(raw) ?: return
        focusManager.clearFocus()
        addressInput = target
        currentUrl = target
        tracker.clear()
        detectedStreams = emptyList()
        webViewRef?.loadUrl(target)
    }

    androidx.compose.runtime.LaunchedEffect(initialUrl, webViewRef) {
        val url = initialUrl?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val wv = webViewRef
        addressInput = url
        currentUrl = url
        if (wv != null) {
            tracker.clear()
            detectedStreams = emptyList()
            wv.loadUrl(url)
            onInitialUrlConsumed()
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else if (currentUrl.isNotEmpty()) {
            currentUrl = ""
            addressInput = ""
            detectedStreams = emptyList()
            tracker.clear()
            wv?.stopLoading()
        } else {
            onBackHome()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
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
        ) {
            // Browser chrome top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaglevColors.Background)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                IconButton(
                    onClick = {
                        val wv = webViewRef
                        if (wv != null && wv.canGoBack()) wv.goBack()
                        else if (currentUrl.isNotEmpty()) {
                            currentUrl = ""
                            addressInput = ""
                        }
                    },
                    enabled = canGoBack || currentUrl.isNotEmpty(),
                    modifier = Modifier.testTag("browser_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = if (canGoBack || currentUrl.isNotEmpty()) MaglevColors.TextPrimary else MaglevColors.TextMuted,
                    )
                }

                // Address bar pill
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaglevColors.Card,
                    border = BorderStroke(1.dp, MaglevColors.Border),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (currentUrl.startsWith("https://")) Icons.Rounded.Lock else Icons.Rounded.Search,
                            contentDescription = null,
                            tint = if (currentUrl.startsWith("https://")) MaglevColors.Lime else MaglevColors.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        BasicTextField(
                            value = addressInput,
                            onValueChange = { addressInput = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaglevColors.TextPrimary),
                            cursorBrush = SolidColor(MaglevColors.Cyan),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { navigateToInput(addressInput) }),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("browser_address_input"),
                            decorationBox = { inner ->
                                Box {
                                    if (addressInput.isEmpty()) {
                                        Text(
                                            text = "Search or enter URL…",
                                            style = MaterialTheme.typography.bodyMedium.copy(color = MaglevColors.TextMuted),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        if (addressInput.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clickable { addressInput = "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear address",
                                    tint = MaglevColors.TextMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                IconButton(
                    onClick = { webViewRef?.goForward() },
                    enabled = canGoForward,
                    modifier = Modifier.testTag("browser_forward_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Forward",
                        tint = if (canGoForward) MaglevColors.TextPrimary else MaglevColors.TextMuted,
                    )
                }

                IconButton(
                    onClick = {
                        val wv = webViewRef
                        if (isLoading) wv?.stopLoading()
                        else if (currentUrl.isNotEmpty()) wv?.reload()
                        else navigateToInput(addressInput)
                    },
                    modifier = Modifier.testTag("browser_reload_button"),
                ) {
                    Icon(
                        imageVector = if (isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                        contentDescription = if (isLoading) "Stop loading" else "Reload",
                        tint = MaglevColors.Cyan,
                    )
                }
            }

            // Loading progress rail
            AnimatedVisibility(visible = isLoading && progress < 100) {
                MaglevProgressBar(
                    progress = progress / 100f,
                    color = MaglevColors.Cyan,
                    height = 3.dp,
                )
            }

            // WebView + Start page overlay
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = contentPadding.calculateBottomPadding())
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("browser_webview"),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            setBackgroundColor(android.graphics.Color.parseColor("#0A0B0E"))
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = false
                                allowFileAccess = false
                                allowContentAccess = false
                                @Suppress("DEPRECATION")
                                allowFileAccessFromFileURLs = false
                                @Suppress("DEPRECATION")
                                allowUniversalAccessFromFileURLs = false
                                javaScriptCanOpenWindowsAutomatically = false
                                setSupportMultipleWindows(false)
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                mediaPlaybackRequiresUserGesture = true
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                builtInZoomControls = true
                                displayZoomControls = false
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                    isLoading = newProgress in 1..99
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) {
                                        pageTitle = title
                                    }
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val reqUrl = request?.url?.toString() ?: return true
                                    // Strictly allow http/https navigation only; block intent:, file:, javascript:, data:.
                                    return !MaglevFoundClassifier.isAllowedHttpUrl(reqUrl)
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrBlank() && MaglevFoundClassifier.isAllowedHttpUrl(url)) {
                                        currentUrl = url
                                        addressInput = url
                                        canGoBack = view?.canGoBack() == true
                                        canGoForward = view?.canGoForward() == true
                                        tracker.clear()
                                        detectedStreams = emptyList()
                                    }
                                    isLoading = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    progress = 100
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                    if (!url.isNullOrBlank() && MaglevFoundClassifier.isAllowedHttpUrl(url)) {
                                        currentUrl = url
                                        addressInput = url
                                    }
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString() ?: return null
                                    if (!MaglevFoundClassifier.isAllowedHttpUrl(reqUrl)) return null
                                    val hit = tracker.recordRequest(
                                        url = reqUrl,
                                        headers = request.requestHeaders,
                                        pageUrl = currentUrl,
                                        pageTitle = pageTitle,
                                    )
                                    if (hit != null) {
                                        val snap = tracker.snapshot()
                                        mainHandler.post { detectedStreams = snap }
                                    }
                                    return null
                                }
                            }
                            webViewRef = this
                        }
                    },
                )

                if (currentUrl.isEmpty()) {
                    MaglevBrowserStartPage(
                        onQuickOpen = ::navigateToInput,
                        onOpenDownloads = onOpenDownloads,
                    )
                }
            }
        }

        // Floating bottom-right stream detector badge
        AnimatedVisibility(
            visible = currentUrl.isNotEmpty() || detectedStreams.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = 16.dp,
                    bottom = contentPadding.calculateBottomPadding() + 18.dp,
                ),
        ) {
            val hasStreams = detectedStreams.isNotEmpty()
            Surface(
                onClick = { showStreamsSheet = true },
                shape = CircleShape,
                color = if (hasStreams) MaglevColors.Lime else MaglevColors.CardElevated,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hasStreams) MaglevColors.Lime else MaglevColors.Border,
                ),
                shadowElevation = 10.dp,
                modifier = Modifier.testTag("browser_streams_badge"),
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = "Detected media streams",
                        tint = if (hasStreams) MaglevColors.OnAccent else MaglevColors.Cyan,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = if (hasStreams) "${detectedStreams.size} stream${if (detectedStreams.size == 1) "" else "s"}" else "0 streams",
                        style = MaterialTheme.typography.labelLarge.copy(
                            color = if (hasStreams) MaglevColors.OnAccent else MaglevColors.TextSecondary,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }
        }
    }

    if (showStreamsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showStreamsSheet = false },
            sheetState = sheetState,
            containerColor = MaglevColors.Card,
            contentColor = MaglevColors.TextPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "Detected Streams (${detectedStreams.size})",
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = MaglevColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                        Text(
                            text = "Direct media & HLS/DASH manifests found on this page",
                            style = MaterialTheme.typography.bodySmall.copy(color = MaglevColors.TextSecondary),
                        )
                    }
                    if (detectedStreams.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                tracker.clear()
                                detectedStreams = emptyList()
                            },
                            modifier = Modifier.testTag("browser_streams_clear_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear detected streams",
                                tint = MaglevColors.TextSecondary,
                            )
                        }
                    }
                }

                if (detectedStreams.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaglevColors.Background,
                        border = BorderStroke(1.dp, MaglevColors.Border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "No direct .mp4, .webm, .m3u8, .mpd, or .ts streams detected yet. Play a video on the page to capture its stream.",
                            style = MaterialTheme.typography.bodySmall.copy(color = MaglevColors.TextSecondary),
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((detectedStreams.size.coerceAtMost(5) * 76).dp),
                    ) {
                        items(detectedStreams, key = { it.id }) { stream ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaglevColors.Background,
                                border = BorderStroke(1.dp, MaglevColors.Border),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (stream.streamType != null) MaglevColors.CyanSoft else MaglevColors.LimeSoft,
                                    ) {
                                        Text(
                                            text = stream.badgeLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = if (stream.streamType != null) MaglevColors.Cyan else MaglevColors.Lime,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stream.name,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                color = MaglevColors.TextPrimary,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = stream.normalizedUrl,
                                            style = MaterialTheme.typography.labelSmall.copy(color = MaglevColors.TextMuted),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("Stream URL", stream.url))
                                            onShowMessage("Stream URL copied")
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy stream URL",
                                            tint = MaglevColors.TextSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            engine.enqueue(
                                                rawUrl = stream.url,
                                                customFileName = stream.name,
                                                referer = stream.referer,
                                                userAgent = stream.userAgent,
                                            ).onSuccess {
                                                onShowMessage("Queued ${it.fileName}")
                                                showStreamsSheet = false
                                                onOpenDownloads()
                                            }.onFailure { err ->
                                                onShowMessage(err.message ?: "Failed to queue stream")
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaglevColors.Lime,
                                            contentColor = MaglevColors.OnAccent,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("browser_queue_stream_${stream.id}"),
                                    ) {
                                        Text("Get", fontWeight = FontWeight.Bold)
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

@Composable
private fun MaglevBrowserStartPage(
    onQuickOpen: (String) -> Unit,
    onOpenDownloads: () -> Unit,
) {
    val quickSites = remember {
        listOf(
            "DuckDuckGo" to "https://duckduckgo.com",
            "Internet Archive" to "https://archive.org",
            "Wikimedia" to "https://commons.wikimedia.org",
            "Vimeo" to "https://vimeo.com",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaglevColors.Background)
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaglevColors.Card,
            border = BorderStroke(1.dp, MaglevColors.Cyan.copy(alpha = 0.4f)),
            modifier = Modifier.size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    tint = MaglevColors.Cyan,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Stream Browser",
            style = MaterialTheme.typography.titleLarge.copy(
                color = MaglevColors.TextPrimary,
                fontWeight = FontWeight.Bold,
            ),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Browse any site. Direct .mp4, .webm, .m3u8, .mpd & .ts streams appear in the bottom-right badge.",
            style = MaterialTheme.typography.bodySmall.copy(color = MaglevColors.TextSecondary),
        )
        Spacer(Modifier.height(20.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            quickSites.chunked(2).forEach { rowSites ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    rowSites.forEach { (title, url) ->
                        Surface(
                            onClick = { onQuickOpen(url) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaglevColors.Card,
                            border = BorderStroke(1.dp, MaglevColors.Border),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("browser_quick_${title.lowercase().replace(' ', '_')}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = null,
                                    tint = MaglevColors.Cyan,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelLarge.copy(color = MaglevColors.TextPrimary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onOpenDownloads) {
            Icon(Icons.Rounded.Download, contentDescription = null, tint = MaglevColors.Lime, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("View Downloads Queue", color = MaglevColors.Lime, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun resolveBrowserInput(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        return trimmed.takeIf { MaglevFoundClassifier.isAllowedHttpUrl(it) }
    }
    // Reject explicit non-http schemes like javascript:, file:, data:, intent:
    if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(trimmed) && !trimmed.contains(' ')) {
        return null
    }
    return if (!trimmed.contains(' ') && trimmed.contains('.') && trimmed.length >= 4) {
        "https://$trimmed"
    } else {
        "https://duckduckgo.com/?q=" + URLEncoder.encode(trimmed, "UTF-8")
    }
}
