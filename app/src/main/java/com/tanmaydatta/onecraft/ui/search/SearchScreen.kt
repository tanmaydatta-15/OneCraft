package com.tanmaydatta.onecraft.ui.search

import com.tanmaydatta.onecraft.ui.theme.AppShapes

import com.tanmaydatta.onecraft.ui.components.coverMorphCard
import com.tanmaydatta.onecraft.ui.components.posterGlass

import com.tanmaydatta.onecraft.ui.components.menuClickable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import com.tanmaydatta.onecraft.ui.theme.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.tanmaydatta.onecraft.ui.theme.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tanmaydatta.onecraft.ui.components.menuAnchor
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tanmaydatta.onecraft.data.model.BrowseItem
import com.tanmaydatta.onecraft.data.model.BrowseType
import com.tanmaydatta.onecraft.data.model.CARD_ART_PX
import com.tanmaydatta.onecraft.data.model.ROW_ART_PX
import com.tanmaydatta.onecraft.data.model.SearchFilter
import com.tanmaydatta.onecraft.data.model.SearchResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.onFocusChanged
import com.tanmaydatta.onecraft.data.model.Song
import com.tanmaydatta.onecraft.data.model.UiState
import com.tanmaydatta.onecraft.data.model.artworkAt
import com.tanmaydatta.onecraft.data.settings.AppSettings
import com.tanmaydatta.onecraft.ui.components.Artwork
import com.tanmaydatta.onecraft.ui.components.ErrorState
import com.tanmaydatta.onecraft.ui.components.MessageState
import com.tanmaydatta.onecraft.ui.components.SongListItem
import com.tanmaydatta.onecraft.ui.components.readyOnPress
import com.tanmaydatta.onecraft.ui.components.SongRowPlaceholder
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.tanmaydatta.onecraft.ui.theme.AppIcons

/** Asks the search page to put the cursor in its bar: the search button tapped while it's open. */
object SearchFocus {
    internal val requests = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    fun request() { requests.tryEmit(Unit) }
}

/** The route the Search button reselects, scrolling the page's list back to its top (issue 98). */
const val SEARCH_TAB_ROUTE = "search"

/** A list on the Search page, scrolled back to its top when the Search button is tapped again there. */
@Composable
private fun rememberSearchListState(): androidx.compose.foundation.lazy.LazyListState {
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(state) {
        com.tanmaydatta.onecraft.ui.TabEvents.reselected.collect { if (it == SEARCH_TAB_ROUTE) state.animateScrollToItem(0) }
    }
    return state
}

@Composable
fun SearchScreen(
    contentPadding: PaddingValues,
    currentVideoId: String?,
    isPlaying: Boolean,
    onPlay: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onBrowse: (BrowseItem) -> Unit,
    /** Opens the page that names a song from what the microphone hears. */
    onRecognize: (() -> Unit)? = null,
    /** Opens a playlist or saved album the library search found. */
    onOpenList: (LibraryList) -> Unit = {},
    /** Launches OneCraft's downloader sheet when the user pastes or taps a media URL in Search. */
    onDownloadUrl: ((String) -> Unit)? = null,
    /** Opens a Google search URL inside OneCraft's built-in MaglevBrowserScreen WebView. */
    onOpenGoogleSearch: ((String) -> Unit)? = null,
    /**
     * Explore, when it has no tab of its own: it fills the page until the bar
     * is tapped or holds a search, and the bar's back arrow brings it back.
     */
    explore: (@Composable () -> Unit)? = null,
    vm: SearchViewModel = viewModel(),
) {
    val query by vm.query.collectAsState()
    val submitted by vm.submitted.collectAsState()
    val filter by vm.filter.collectAsState()
    val suggestions by vm.suggestions.collectAsState()
    val live by vm.live.collectAsState()
    val results by vm.results.collectAsState()
    val moreResults by vm.more.collectAsState()
    val recent by AppSettings.recentSearches.collectAsState()
    val recentAddon by AppSettings.recentAddonSearches.collectAsState()
    val source by vm.source.collectAsState()
    val appleMusicResults by vm.appleMusicResults.collectAsState()
    val glassPrefs by com.tanmaydatta.onecraft.ui.components.LiquidGlassStore.state.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    // The search button tapped again while here: the cursor goes into the bar, keyboard up.
    val field = remember { androidx.compose.ui.focus.FocusRequester() }
    // The bar's text as the field keeps it, cursor included. The query lives
    // in the view model as a plain String, which can't say where the cursor
    // goes: a change from outside (a suggestion filling the bar, the clear
    // button) lands here with the cursor put at the end of the new text,
    // where typing carries on. Typing itself never rewrites it.
    var fieldValue by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(query, androidx.compose.ui.text.TextRange(query.length))) }
    androidx.compose.runtime.LaunchedEffect(query) {
        if (fieldValue.text != query) {
            fieldValue = androidx.compose.ui.text.input.TextFieldValue(query, androidx.compose.ui.text.TextRange(query.length))
        }
    }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        SearchFocus.requests.collect {
            runCatching { field.requestFocus() }
            keyboard?.show()
        }
    }
    // The sources under the bar, focused from it with the remote: the bar is still in use.
    var sourcesFocused by remember { mutableStateOf(false) }
    val searching = explore == null || focused || sourcesFocused || query.isNotEmpty()

    // A pasted link, or an @handle: opened as a shared link would be, not searched for. Search
    // finds big channels; a small podcast is reached by its channel's link.
    val link = remember(query) { pastedLink(query) }
    val queryUrl = remember(query) { extractFirstHttpUrl(query) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(focused, query) {
        if (query.isBlank()) {
            clipboardUrl = runCatching {
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                extractFirstHttpUrl(clipText)
            }.getOrNull()
        } else {
            clipboardUrl = null
        }
    }

    var googleRecent by remember {
        mutableStateOf(com.tanmaydatta.onecraft.data.search.LocalGoogleSearchHistoryStore.load(context))
    }

    fun launchGoogleSearch(q: String) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        googleRecent = com.tanmaydatta.onecraft.data.search.LocalGoogleSearchHistoryStore.add(context, trimmed)
        val url = com.tanmaydatta.onecraft.data.search.LocalGoogleSearchHistoryStore.buildGoogleSearchUrl(trimmed)
        if (onOpenGoogleSearch != null) {
            onOpenGoogleSearch(url)
        } else {
            runCatching {
                context.startActivity(
                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun submit(q: String) {
        focus.clearFocus()
        if (pastedLink(q) != null && com.tanmaydatta.onecraft.ui.Links.open(q.trim())) return
        when (source) {
            SearchSource.YOUTUBE -> vm.submit(q)
            SearchSource.APPLE_MUSIC -> {
                vm.onQueryChange(q)
                vm.retryAppleMusic()
            }
            SearchSource.GOOGLE -> {
                vm.onQueryChange(q)
                launchGoogleSearch(q)
            }
        }
    }

    // An add-on's track plays as the same song from YouTube Music, started on the add-on's stream.
    val playHit: (AddonHit) -> Unit = { hit ->
        focus.clearFocus()
        vm.remember(query)
        scope.launch {
            val song = vm.songFor(hit)
            if (song != null) onPlay(song) else com.tanmaydatta.onecraft.data.Pills.error(com.tanmaydatta.onecraft.i18n.Tr.f("Couldn't find \"{0}\" to play", hit.track.title))
        }
    }

    // Back to Explore: the bar lets go and empties.
    val leave = {
        focus.clearFocus()
        vm.onQueryChange("")
    }
    androidx.activity.compose.BackHandler(enabled = explore != null && searching, onBack = leave)

    // The Poster layout: a heavy title over the bar, and the bar in clear glass.
    val poster = com.tanmaydatta.onecraft.ui.components.posterLayout()
    MaterialTheme(colorScheme = MaterialTheme.colorScheme) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        if (poster && !searching) Text(
            "Search",
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Black, letterSpacing = (-0.5).sp),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
        )
        TextField(
            value = fieldValue,
            onValueChange = { fieldValue = it; vm.onQueryChange(it.text) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                .then(if (poster) Modifier.posterGlass(CircleShape) else Modifier)
                .focusRequester(field)
                .onFocusChanged { focused = it.isFocused },
            singleLine = true,
            minLines = 1,
            maxLines = 1,
            shape = CircleShape,
            placeholder = {
                val hint = if (source == SearchSource.YOUTUBE && glassPrefs.shellMode == com.tanmaydatta.onecraft.ui.components.AppShellMode.MUSIC) {
                    "Songs, albums, artists"
                } else {
                    source.placeholder
                }
                Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            leadingIcon = {
                SearchLeadingIcon(explore != null && searching, onBack = leave,
                    onSearch = { field.requestFocus(); keyboard?.show() })
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (queryUrl != null && onDownloadUrl != null) {
                        IconButton(
                            onClick = {
                                focus.clearFocus()
                                onDownloadUrl(queryUrl)
                            },
                            modifier = Modifier.testTag("search_download_url_btn"),
                        ) {
                            Icon(
                                com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Download),
                                "Download link",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { vm.onQueryChange("") }) { Icon(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Close), "Clear") }
                    } else if (onRecognize != null) {
                        IconButton(onClick = onRecognize) { Icon(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.GraphicEq), "Name a song playing nearby") }
                    }
                }
            },
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                cursorColor = MaterialTheme.colorScheme.primary,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(query) }),
        )
        // Always-visible 3-tab segmented bar: YouTube | Apple Music | Google
        SourceBar(
            selected = source,
            onSelect = vm::setSource,
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                .onFocusChanged { sourcesFocused = it.hasFocus }
                .testTag("search_source_bar"),
        )

        if (query.isBlank() && clipboardUrl != null && onDownloadUrl != null) {
            val detected = clipboardUrl!!
            PasteDownloadBanner(
                url = detected,
                onDownload = {
                    focus.clearFocus()
                    onDownloadUrl(detected)
                },
                onFillBar = { vm.onQueryChange(detected) },
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
            )
        } else if (queryUrl != null && onDownloadUrl != null) {
            PasteDownloadBanner(
                url = queryUrl,
                title = "Download this link",
                onDownload = {
                    focus.clearFocus()
                    onDownloadUrl(queryUrl)
                },
                onFillBar = null,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
            )
        }

        link?.let { target ->
            OpenLinkRow(target, query.trim(), onOpen = { submit(query) }, modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
        }
        when {
            !searching -> explore?.invoke()
            source == SearchSource.APPLE_MUSIC -> AppleMusicResults(
                query = query,
                state = appleMusicResults,
                contentPadding = contentPadding,
                onRetry = vm::retryAppleMusic,
                onFindOnYouTube = { track ->
                    vm.setSource(SearchSource.YOUTUBE)
                    vm.submit("${track.trackName} ${track.artistName}")
                },
            )
            source == SearchSource.GOOGLE -> GoogleSearchPanel(
                query = query,
                recent = googleRecent,
                contentPadding = contentPadding,
                onSubmit = { q ->
                    vm.onQueryChange(q)
                    launchGoogleSearch(q)
                },
                onOpenExternal = { q ->
                    val url = com.tanmaydatta.onecraft.data.search.LocalGoogleSearchHistoryStore.buildGoogleSearchUrl(q)
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                onRemoveRecent = { q ->
                    googleRecent = com.tanmaydatta.onecraft.data.search.LocalGoogleSearchHistoryStore.remove(context, q)
                },
                onClearRecent = {
                    com.tanmaydatta.onecraft.data.search.LocalGoogleSearchHistoryStore.clear(context)
                    googleRecent = emptyList()
                },
            )
            submitted == null || submitted != query.trim() -> Typing(
                query = query,
                suggestions = suggestions,
                recent = recent,
                contentPadding = contentPadding,
                onPick = ::submit,
                onFill = vm::onQueryChange,
                live = live,
                currentVideoId = currentVideoId,
                isPlaying = isPlaying,
                onPlay = { focus.clearFocus(); onPlay(it) },
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onBrowse = { focus.clearFocus(); onBrowse(it) },
            )
            else -> Column {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(SearchFilter.entries) { f ->
                        FilterChip(
                            selected = f == filter,
                            onClick = { vm.setFilter(f) },
                            label = { Text(f.label) },
                            modifier = Modifier.testTag("search_filter_${f.name.lowercase()}"),
                        )
                    }
                }
                Results(results, contentPadding, currentVideoId, isPlaying, onPlay, onPlayNext, onAddToQueue, onBrowse, vm::retry,
                    more = moreResults, onLoadMore = vm::loadMore)
            }
        }
    }
    }
}

/** Both states occupy the same slot; focus changes only the glyph, never the field's layout. */
/** What the search text links to when it's a link (or an @handle) the app can open, else null. */
internal fun pastedLink(query: String): com.tanmaydatta.onecraft.ui.LinkTarget? {
    val q = query.trim()
    // Only a link or a handle: a room code or a word in plain text is a search.
    if (!q.contains("://") && !(q.startsWith("@") && com.tanmaydatta.onecraft.data.ChannelLink.isChannel(q))) return null
    return com.tanmaydatta.onecraft.ui.Links.targetOf(q)
}

private val SEARCH_HTTP_URL_REGEX = Regex("""https?://[^\s<>"']+""")

private fun extractFirstHttpUrl(text: String): String? {
    return SEARCH_HTTP_URL_REGEX.find(text.trim())?.value
}

@Composable
private fun PasteDownloadBanner(
    url: String,
    title: String = "Paste & download link",
    onDownload: () -> Unit,
    onFillBar: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val isDark = com.tanmaydatta.onecraft.ui.music.VoxPalette.IsDark
    val glassBg = if (isDark) Color(0xFF18181B).copy(alpha = 0.86f) else Color(0xFFF6F6F8).copy(alpha = 0.92f)
    Surface(
        onClick = onDownload,
        shape = RoundedCornerShape(18.dp),
        color = glassBg,
        border = androidx.compose.foundation.BorderStroke(0.9.dp, accent.copy(alpha = 0.36f)),
        shadowElevation = 4.dp,
        modifier = modifier.fillMaxWidth().testTag("paste_download_banner"),
    ) {
        Row(
            modifier = Modifier
                .background(accent.copy(alpha = if (isDark) 0.12f else 0.08f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Download),
                    contentDescription = "Download link",
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onFillBar != null) {
                TextButton(onClick = onFillBar) {
                    Text("Paste", color = accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** A row above the results offering to open the pasted link, named for where it leads. */
@Composable
private fun OpenLinkRow(target: com.tanmaydatta.onecraft.ui.LinkTarget, text: String, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val channel = com.tanmaydatta.onecraft.data.ChannelLink.channelUrl(text)
    val (title, detail) = when {
        channel != null -> "Open this channel" to channel.substringAfterLast('/')
        target is com.tanmaydatta.onecraft.ui.LinkTarget.Song -> "Play this song" to "From the link"
        target is com.tanmaydatta.onecraft.ui.LinkTarget.Resolve || target is com.tanmaydatta.onecraft.ui.LinkTarget.Browse -> "Open this page" to "A playlist, podcast, album or channel"
        target is com.tanmaydatta.onecraft.ui.LinkTarget.Elsewhere -> "Find this song" to "From another music service"
        target is com.tanmaydatta.onecraft.ui.LinkTarget.SpotifyImport -> "Bring this over from Spotify" to "Opens the import"
        target is com.tanmaydatta.onecraft.ui.LinkTarget.Together -> "Join this room" to "Listen together"
        else -> "Open this link" to text
    }
    androidx.compose.material3.Surface(
        onClick = onOpen,
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Link), null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f), maxLines = 1)
            }
            Icon(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.ChevronRight), null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
internal fun SearchLeadingIcon(back: Boolean, onBack: () -> Unit, onSearch: () -> Unit) {
    IconButton(onClick = if (back) onBack else onSearch, modifier = Modifier.size(48.dp)) {
        androidx.compose.animation.Crossfade(back, modifier = Modifier.size(24.dp), animationSpec = tween(160), label = "searchLead") { showBack ->
            Icon(if (showBack) com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.ArrowBack) else com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Search),
                if (showBack) "Back to Explore" else "Search", modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Typing(
    query: String,
    suggestions: List<String>,
    recent: List<String>,
    contentPadding: PaddingValues,
    onPick: (String) -> Unit,
    onFill: (String) -> Unit,
    live: List<SearchResult> = emptyList(),
    currentVideoId: String? = null,
    isPlaying: Boolean = false,
    onPlay: (Song) -> Unit = {},
    onPlayNext: (Song) -> Unit = {},
    onAddToQueue: (Song) -> Unit = {},
    onBrowse: (BrowseItem) -> Unit = {},
) {
    LazyColumn(state = rememberSearchListState(), contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        if (query.isBlank()) {
            if (recent.isEmpty()) {
                item {
                    MessageState(
                        com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Search),
                        "Find something to play",
                        message = "Search for a song, artist, album or playlist.",
                        modifier = Modifier.padding(top = 48.dp),
                    )
                }
            } else {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent searches", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = AppSettings::clearRecentSearches) { Text("Clear all") }
                    }
                }
                items(recent) { q ->
                    QueryRow(q, com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.History), onClick = { onPick(q) }) {
                        IconButton(onClick = { AppSettings.removeRecentSearch(q) }) { Icon(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Close), "Remove") }
                    }
                }
            }
        } else {
            // A few ways to finish the words, then what they already find.
            val shownSuggestions = if (live.isEmpty()) suggestions else suggestions.take(LIVE_SUGGESTIONS)
            items(shownSuggestions, key = { "s:$it" }) { s ->
                QueryRow(s, com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Search), onClick = { onPick(s) }) {
                    IconButton(onClick = { onFill(s) }) {
                        Icon(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.NorthWest), "Use this", modifier = Modifier.size(20.dp))
                    }
                }
            }
            if (live.isNotEmpty()) {
                item(key = "live-divider") {
                    androidx.compose.material3.HorizontalDivider(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                items(live.size, key = { idx ->
                    val r = live[idx]
                    when (r) {
                        is SearchResult.TopTrack -> "lt:$idx:${r.song.videoId}"
                        is SearchResult.Track -> "lv:$idx:${r.song.videoId}"
                        is SearchResult.Browse -> "lb:$idx:${r.item.browseId}"
                    }
                }) { idx ->
                    val r = live[idx]
                    Box(Modifier.animateItem()) {
                        when (r) {
                            // As plain rows here: the big card is for the full results.
                            is SearchResult.TopTrack -> SongListItem(
                                song = r.song,
                                onClick = { onPlay(r.song) },
                                isCurrent = r.song.videoId == currentVideoId,
                                isPlaying = isPlaying,
                                onPlayNext = { onPlayNext(r.song) },
                                onAddToQueue = { onAddToQueue(r.song) },
                            )
                            is SearchResult.Track -> SongListItem(
                                song = r.song,
                                onClick = { onPlay(r.song) },
                                isCurrent = r.song.videoId == currentVideoId,
                                isPlaying = isPlaying,
                                onPlayNext = { onPlayNext(r.song) },
                                onAddToQueue = { onAddToQueue(r.song) },
                            )
                            is SearchResult.Browse -> BrowseRow(r.item, onClick = { onBrowse(r.item) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueryRow(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, Modifier.weight(1f).padding(horizontal = 16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}

@Composable
private fun Results(
    state: UiState<List<SearchResult>>,
    contentPadding: PaddingValues,
    currentVideoId: String?,
    isPlaying: Boolean,
    onPlay: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onBrowse: (BrowseItem) -> Unit,
    onRetry: () -> Unit,
    more: MoreResults = MoreResults.NONE,
    onLoadMore: () -> Unit = {},
) {
    when (state) {
        is UiState.Loading -> Column(Modifier.padding(top = 8.dp)) { repeat(8) { SongRowPlaceholder() } }
        is UiState.Error -> Box(Modifier.fillMaxSize().padding(contentPadding), Alignment.Center) {
            ErrorState(state.message, onRetry)
        }
        is UiState.Success -> if (state.data.isEmpty()) {
            MessageState(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.SearchOff), "No results", Modifier.padding(top = 48.dp), message = "Try different words or another filter.")
        } else {
            // The mixed page comes back as one list; show it in sections the way
            // YouTube Music does: songs, then artists, albums, playlists.
            val sections = remember(state.data) { state.data.groupBy(::sectionOf).toList() }
            val topSongs = remember(state.data) {
                state.data.mapNotNull { r -> when (r) { is SearchResult.TopTrack -> r.song; is SearchResult.Track -> r.song; else -> null } }.take(3)
            }
            com.tanmaydatta.onecraft.ui.components.PreloadCandidates("search", topSongs, immediate = true)
            LazyColumn(state = rememberSearchListState(), contentPadding = contentPadding, modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
                sections.forEach { (title, rows) ->
                    if (sections.size > 1) {
                        item(key = "h:$title") {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.animateItem().padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
                            )
                        }
                    }
                    items(rows.size, key = { idx ->
                        val r = rows[idx]
                        when (r) {
                            is SearchResult.TopTrack -> "t:$title:$idx:${r.song.videoId}"
                            is SearchResult.Track -> "v:$title:$idx:${r.song.videoId}"
                            is SearchResult.Browse -> "b:$title:$idx:${r.item.browseId}"
                        }
                    }) { idx ->
                        val r = rows[idx]
                        Box(Modifier.animateItem()) {
                            when (r) {
                                is SearchResult.TopTrack -> TopResult(r.song, onPlay = { onPlay(r.song) }, isCurrent = r.song.videoId == currentVideoId)
                                is SearchResult.Track -> SongListItem(
                                    song = r.song,
                                    onClick = { onPlay(r.song) },
                                    isCurrent = r.song.videoId == currentVideoId,
                                    isPlaying = isPlaying,
                                    onPlayNext = { onPlayNext(r.song) },
                                    onAddToQueue = { onAddToQueue(r.song) },
                                )
                                is SearchResult.Browse -> BrowseRow(r.item, onClick = { onBrowse(r.item) })
                            }
                        }
                    }
                }
                // The next page, asked for as the end of the list comes into view.
                when (more) {
                    MoreResults.MORE -> item(key = "more") {
                        androidx.compose.runtime.LaunchedEffect(state.data.size) { onLoadMore() }
                        SongRowPlaceholder()
                    }
                    MoreResults.LOADING -> item(key = "more") { SongRowPlaceholder() }
                    MoreResults.FAILED -> item(key = "more-failed") {
                        TextButton(onClick = onLoadMore, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Text("Couldn't load more results. Retry")
                        }
                    }
                    MoreResults.NONE -> Unit
                }
            }
        }
    }
}

private fun sectionOf(r: SearchResult): String = when (r) {
    is SearchResult.TopTrack -> "Top result"
    is SearchResult.Track -> if (r.song.isVideo) "Videos" else "Songs"
    is SearchResult.Browse -> when (r.item.type) {
        BrowseType.ARTIST -> "Artists"
        BrowseType.ALBUM -> "Albums"
        BrowseType.PLAYLIST -> "Playlists"
        else -> "More"
    }
}

@Composable
private fun TopResult(song: Song, onPlay: () -> Unit, isCurrent: Boolean = false) {
    Surface(
        onClick = onPlay,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).readyOnPress(song),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(song.thumbnailUrl.artworkAt(CARD_ART_PX), Modifier.size(84.dp), MaterialTheme.shapes.medium)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Top result", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f))
                Text(
                    song.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    // The song that's playing reads in the accent, as it does in the rows.
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Unspecified,
                )
                com.tanmaydatta.onecraft.ui.components.SubtitleLine(song.artist, explicit = song.isExplicit == true, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            FilledIconButton(onClick = onPlay, modifier = Modifier.size(48.dp)) { Icon(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.PlayArrow), "Play") }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BrowseRow(item: BrowseItem, onClick: () -> Unit) {
    // Albums and playlists open their long-press menu, lifted out where the row is.
    val list = if (item.type == BrowseType.ALBUM || item.type == BrowseType.PLAYLIST)
        com.tanmaydatta.onecraft.ui.components.MenuList(item.browseId, item.title, item.subtitle, item.thumbnailUrl, item.type) else null
    val anchor = remember { com.tanmaydatta.onecraft.ui.components.MenuAnchor() }
    val view = androidx.compose.ui.platform.LocalView.current
    val haptics = com.tanmaydatta.onecraft.ui.components.rememberHaptics()
    var menuOpen by remember { androidx.compose.runtime.mutableStateOf(false) }
    val at = anchor.rect
    val round = item.type == BrowseType.ARTIST
    // An album's or playlist's page grows out of its cover (see CoverMorph).
    val morph = com.tanmaydatta.onecraft.ui.components.rememberCoverMorph(list?.let { item.browseId }, MaterialTheme.shapes.small)
    if (menuOpen && list != null && at != null) {
        com.tanmaydatta.onecraft.ui.components.CollectionContextMenu(list, at, onDismiss = { menuOpen = false }) {
            Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(item.thumbnailUrl.artworkAt(ROW_ART_PX), Modifier.size(52.dp), shape = MaterialTheme.shapes.small)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    com.tanmaydatta.onecraft.ui.components.SubtitleLine(item.subtitle, explicit = item.explicit)
                }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth()
            .then(if (list != null) Modifier.menuAnchor(anchor, view) else Modifier)
            .then(Modifier.menuClickable(onClick = { morph?.tap(); onClick() }, onLongClick = list?.let { { haptics.press(); menuOpen = true } }))
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            item.thumbnailUrl.artworkAt(ROW_ART_PX),
            Modifier.size(52.dp).coverMorphCard(morph),
            shape = if (round) CircleShape else MaterialTheme.shapes.small,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            com.tanmaydatta.onecraft.ui.components.SubtitleLine(item.subtitle, explicit = item.explicit)
        }
        Box(
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                when (item.type) {
                    BrowseType.ALBUM -> "Album"
                    BrowseType.ARTIST -> "Artist"
                    BrowseType.PLAYLIST -> "Playlist"
                    BrowseType.PODCAST -> "Podcast"
                    BrowseType.OTHER -> "Open"
                },
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}


/** How many suggestions stay above the live results. */
private const val LIVE_SUGGESTIONS = 3

/** YouTube, Library or Add-ons: one rounded track, the chosen one lit on a pill that slides to it. */
@Composable
internal fun SourceBar(selected: SearchSource, onSelect: (SearchSource) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier.fillMaxWidth().height(48.dp).clip(AppShapes.medium).background(colors.surfaceContainerHigh).padding(4.dp),
    ) {
        val segment = maxWidth / SearchSource.entries.size
        val at by androidx.compose.animation.core.animateDpAsState(segment * selected.ordinal, spring(dampingRatio = 0.85f, stiffness = 500f), label = "sourcePill")
        // Moved in the layout step: read here, it redrew the whole bar every frame of the slide.
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(at.roundToPx(), 0) }.width(segment).fillMaxHeight().clip(AppShapes.small).background(colors.onSurface))
        Row(Modifier.fillMaxSize()) {
            SearchSource.entries.forEach { s ->
                val on = s == selected
                val text by androidx.compose.animation.animateColorAsState(if (on) colors.surface else colors.onSurfaceVariant, label = "sourceText")
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(AppShapes.small)
                        // Not focusable, so tapping a tab leaves the keyboard and the bar as they are.
                        .pointerInput(s) { detectTapGestures { onSelect(s) } }
                        .semantics { role = Role.Tab; this.selected = on; contentDescription = s.label },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(s.label, style = MaterialTheme.typography.titleSmall, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = text)
                }
            }
        }
    }
}

@Composable
private fun SourceHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 36.dp),
    )
}

/**
 * What in your library matches: playlists and saved albums by name first,
 * then songs that are liked, in your playlists, downloaded, or in the Local
 * Music folder.
 */
@Composable
private fun LibraryResults(
    query: String,
    found: List<Song>?,
    lists: List<LibraryList>,
    contentPadding: PaddingValues,
    currentVideoId: String?,
    isPlaying: Boolean,
    onPlay: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onOpenList: (LibraryList) -> Unit,
) {
    LazyColumn(state = rememberSearchListState(), contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        if (query.isNotBlank() && found != null && lists.isNotEmpty()) {
            item(key = "lib:lists") { LibraryHeading("Playlists") }
            items(lists, key = { "lib:${it.key}" }) { list -> LibraryListRow(list) { onOpenList(list) } }
            if (found.isNotEmpty()) item(key = "lib:songs") { LibraryHeading("Songs") }
        }
        when {
            query.isBlank() || found == null -> item { SourceHint("Search your playlists, liked songs, downloads and the songs in your Local Music folder.") }
            found.isEmpty() && lists.isEmpty() -> item { SourceHint(com.tanmaydatta.onecraft.i18n.Tr.f("Nothing in your library matches \"{0}\".", query.trim())) }
            else -> items(found, key = { "lib:${it.videoId}" }) { song ->
                SongListItem(
                    song = song,
                    onClick = { onPlay(song) },
                    isCurrent = song.videoId == currentVideoId,
                    isPlaying = isPlaying,
                    onPlayNext = { onPlayNext(song) },
                    onAddToQueue = { onAddToQueue(song) },
                )
            }
        }
    }
}

@Composable
private fun LibraryHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp))
}

@Composable
private fun LibraryListRow(list: LibraryList, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (list.coverUrl != null || list.songCovers.isEmpty()) {
            com.tanmaydatta.onecraft.ui.components.Artwork(list.coverUrl, Modifier.size(56.dp), AppShapes.small)
        } else {
            com.tanmaydatta.onecraft.ui.components.PlaylistCover(list.title, list.songCovers, Modifier.size(56.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(list.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(list.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** What your add-ons found, each with its own cover, quality and length; and the searches made here before. */
@Composable
private fun AddonResults(
    query: String,
    found: com.tanmaydatta.onecraft.data.model.UiState<List<AddonHit>>?,
    recent: List<String>,
    contentPadding: PaddingValues,
    onPick: (String) -> Unit,
    onPlay: (AddonHit) -> Unit,
) {
    LazyColumn(state = rememberSearchListState(), contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        if (query.isBlank() || found == null) {
            if (recent.isEmpty()) {
                item { SourceHint("Search every enabled add-on at once. The song you pick starts on that add-on's stream.") }
            } else {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent searches", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = AppSettings::clearRecentAddonSearches) { Text("Clear all") }
                    }
                }
                items(recent, key = { "ar:$it" }) { q ->
                    QueryRow(q, com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.History), onClick = { onPick(q) }) {
                        IconButton(onClick = { AppSettings.removeRecentAddonSearch(q) }) { Icon(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Close), "Remove") }
                    }
                }
            }
            return@LazyColumn
        }
        when (found) {
            is com.tanmaydatta.onecraft.data.model.UiState.Loading -> items(6, key = { "ap$it" }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.tanmaydatta.onecraft.ui.components.Placeholder(Modifier.size(56.dp), AppShapes.small)
                    Spacer(Modifier.width(14.dp))
                    com.tanmaydatta.onecraft.ui.components.Placeholder(Modifier.weight(1f).height(18.dp), AppShapes.extraSmall)
                }
            }
            is com.tanmaydatta.onecraft.data.model.UiState.Error -> item { SourceHint(found.message) }
            is com.tanmaydatta.onecraft.data.model.UiState.Success ->
                if (found.data.isEmpty()) item { SourceHint(com.tanmaydatta.onecraft.i18n.Tr.f("None of your add-ons has \"{0}\".", query.trim())) }
                else items(found.data, key = { "ah:${it.addon.key}:${it.track.id}" }) { hit -> AddonRow(hit, onClick = { onPlay(hit) }) }
        }
    }
}

@Composable
internal fun AddonRow(hit: AddonHit, onClick: () -> Unit) {
    val t = hit.track
    val colors = MaterialTheme.colorScheme
    val codec = t.format.orEmpty().lowercase()
    val quality = if (codec.isBlank() || codec in setOf("flac", "alac", "wav", "pcm")) "Lossless" else codec.uppercase()
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.tanmaydatta.onecraft.ui.components.Artwork(t.artwork, Modifier.size(56.dp), AppShapes.small)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.GraphicEq), null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                Text(
                    listOf(quality, t.artist.ifBlank { hit.manifest.name }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        if (t.durationMs > 0) {
            val secs = t.durationMs / 1000
            Text("%d:%02d".format(secs / 60, secs % 60), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp))
        }
    }
}

/**
 * Apple Music tab powered by the public, no-key iTunes Search API with working 30-second preview playback.
 */
@Composable
private fun AppleMusicResults(
    query: String,
    state: UiState<List<com.tanmaydatta.onecraft.data.search.AppleMusicTrack>>?,
    contentPadding: PaddingValues,
    onRetry: () -> Unit,
    onFindOnYouTube: (com.tanmaydatta.onecraft.data.search.AppleMusicTrack) -> Unit,
) {
    var previewingId by remember { mutableStateOf<Long?>(null) }
    var isBufferingId by remember { mutableStateOf<Long?>(null) }
    var mediaPlayer by remember { mutableStateOf<android.media.MediaPlayer?>(null) }

    fun stopPreview() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        previewingId = null
        isBufferingId = null
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    fun togglePreview(track: com.tanmaydatta.onecraft.data.search.AppleMusicTrack) {
        if (previewingId == track.trackId || isBufferingId == track.trackId) {
            stopPreview()
            return
        }
        if (track.previewUrl.isBlank()) return
        stopPreview()
        isBufferingId = track.trackId
        runCatching {
            val mp = android.media.MediaPlayer().apply {
                setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(track.previewUrl)
                setOnPreparedListener {
                    isBufferingId = null
                    previewingId = track.trackId
                    it.start()
                }
                setOnCompletionListener { stopPreview() }
                setOnErrorListener { _, _, _ ->
                    stopPreview()
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        }.onFailure {
            stopPreview()
        }
    }

    LazyColumn(
        state = rememberSearchListState(),
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize().testTag("apple_music_results"),
    ) {
        if (query.isBlank() || state == null) {
            item {
                SourceHint("Search songs, albums, and artists from Apple Music's public catalog with instant 30-second previews.")
            }
            return@LazyColumn
        }
        when (state) {
            is UiState.Loading -> items(6, key = { "am_skel_$it" }) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    com.tanmaydatta.onecraft.ui.components.Placeholder(Modifier.size(56.dp), RoundedCornerShape(12.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.tanmaydatta.onecraft.ui.components.Placeholder(Modifier.fillMaxWidth(0.7f).height(14.dp), AppShapes.extraSmall)
                        com.tanmaydatta.onecraft.ui.components.Placeholder(Modifier.fillMaxWidth(0.45f).height(12.dp), AppShapes.extraSmall)
                    }
                }
            }
            is UiState.Error -> item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    ErrorState(state.message, onRetry)
                }
            }
            is UiState.Success -> {
                if (state.data.isEmpty()) {
                    item { SourceHint("No Apple Music songs found for \"${query.trim()}\".") }
                } else {
                    items(state.data, key = { "am_${it.trackId}" }) { track ->
                        val isPlayingThis = previewingId == track.trackId
                        val isLoadingThis = isBufferingId == track.trackId
                        val secs = (track.trackTimeMillis / 1000L).coerceAtLeast(0L)
                        val durLabel = if (secs > 0L) "%d:%02d".format(secs / 60L, secs % 60L) else ""
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { togglePreview(track) }
                                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                                .testTag("apple_music_row_${track.trackId}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            com.tanmaydatta.onecraft.ui.components.Artwork(
                                track.artworkUrl600.ifBlank { track.artworkUrl100 },
                                Modifier.size(56.dp),
                                RoundedCornerShape(12.dp),
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(
                                    track.trackName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isPlayingThis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subtitle = listOfNotNull(
                                    track.artistName.takeIf { it.isNotBlank() },
                                    track.collectionName.takeIf { it.isNotBlank() },
                                    durLabel.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                Text(
                                    subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (track.previewUrl.isNotBlank()) {
                                IconButton(
                                    onClick = { togglePreview(track) },
                                    modifier = Modifier.testTag("apple_preview_btn_${track.trackId}"),
                                ) {
                                    if (isLoadingThis) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            com.tanmaydatta.onecraft.ui.theme.vectorRes(if (isPlayingThis) AppIcons.Pause else AppIcons.PlayArrow),
                                            if (isPlayingThis) "Stop preview" else "Play 30s preview",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = {
                                    stopPreview()
                                    onFindOnYouTube(track)
                                },
                                modifier = Modifier.testTag("apple_to_yt_btn_${track.trackId}"),
                            ) {
                                Icon(
                                    com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Search),
                                    "Play full on YouTube",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Google tab: submits directly to OneCraft's built-in hardened WebView (`MaglevBrowserScreen`),
 * with local recent queries (`filesDir/google_search_history.json`) and external browser option.
 */
@Composable
private fun GoogleSearchPanel(
    query: String,
    recent: List<String>,
    contentPadding: PaddingValues,
    onSubmit: (String) -> Unit,
    onOpenExternal: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
) {
    LazyColumn(
        state = rememberSearchListState(),
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize().testTag("google_search_panel"),
    ) {
        if (query.isNotBlank()) {
            item(key = "google_submit_card") {
                Surface(
                    onClick = { onSubmit(query) },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = androidx.compose.foundation.BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("google_open_webview_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Search),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Search \"${query.trim()}\" on Google",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Opens inside OneCraft's built-in browser with stream detection",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onOpenExternal(query) }) {
                            Icon(
                                com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.OpenInNew),
                                contentDescription = "Open in external browser",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (recent.isEmpty()) {
            if (query.isBlank()) {
                item {
                    SourceHint("Type a query above to search Google inside OneCraft's built-in browser.")
                }
            }
        } else {
            item(key = "google_recent_header") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Recent Google searches", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearRecent) { Text("Clear all") }
                }
            }
            items(recent, key = { "gq:$it" }) { q ->
                QueryRow(q, com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.History), onClick = { onSubmit(q) }) {
                    IconButton(onClick = { onRemoveRecent(q) }) {
                        Icon(com.tanmaydatta.onecraft.ui.theme.vectorRes(AppIcons.Close), "Remove")
                    }
                }
            }
        }
    }
}

