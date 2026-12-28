package com.tanmaydatta.onecraft.ui.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanmaydatta.onecraft.data.model.Song

enum class ListOrder(val label: String) {
    DEFAULT("Default"),
    RECENT("Recently added"),
    A_TO_Z("A–Z"),
    Z_TO_A("Z–A"),
    RELEASE("Release year"),
}

fun <T> ListOrder.grouped(
    items: List<T>,
    @Suppress("UNUSED_PARAMETER") years: Map<String, Int> = emptyMap(),
    @Suppress("UNUSED_PARAMETER") song: (T) -> Song,
): List<T> = items

fun pageWashStops(tint: Color, base: Color): List<Color> = listOf(
    tint.copy(alpha = 0.42f),
    tint.copy(alpha = 0.14f),
    base,
)

fun coverWash(tint: Color, base: Color): List<Color> = pageWashStops(tint, base)

@Composable
fun ArtistSignatureSettings() = Unit

@Composable
fun fullListCover(): Boolean = false

data class SongActions(
    val currentVideoId: String? = null,
    val isPlaying: Boolean = false,
    val isSounding: Boolean = false,
    val queueSource: String? = null,
    val togglePlayPause: () -> Unit = {},
    val playSong: (Song, String) -> Unit = { _, _ -> },
    val playAll: (List<Song>, Int, Boolean, String) -> Unit = { _, _, _, _ -> },
    val smartShuffle: (List<Song>, String) -> Unit = { _, _ -> },
    val playNext: (Song) -> Unit = {},
    val addToQueue: (Song) -> Unit = {},
)

val LocalHeroTextAlign = compositionLocalOf { TextAlign.Center }

/**
 * Nepotune-style hero header shared by Liked Music, On this device, and Playlist Detail screens.
 * Keeps proper status bar clearance so the TopNavBar back button and title never overlap the
 * Android status bar or the first song row.
 */
@Composable
fun ListHero(
    cover: @Composable (Modifier) -> Unit,
    footPadding: Dp = 16.dp,
    band: Any? = null,
    listState: Any? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 64.dp, start = 20.dp, end = 20.dp, bottom = footPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .size(216.dp)
                .clip(RoundedCornerShape(24.dp)),
        ) {
            cover(Modifier.size(216.dp))
        }
        Spacer(Modifier.height(20.dp))
        content()
    }
}

@Composable
fun ListHero(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) = Column(
    modifier = modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(top = 64.dp, start = 20.dp, end = 20.dp, bottom = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    content()
}

@Composable
fun CollectionHero(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) = ListHero(modifier = modifier, content = content)

@Composable
fun CollectionHero(
    title: String,
    subtitle: String = "",
    explicit: Boolean = false,
    meta: String = "",
    thumbnailUrl: String?,
    fallbackCover: (@Composable () -> Unit)? = null,
    band: Any? = null,
    listState: Any? = null,
    kind: String = "",
    status: (@Composable () -> Unit)? = null,
    buttons: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) = ListHero(
    cover = { m ->
        if (thumbnailUrl.isNullOrBlank()) {
            fallbackCover?.invoke()
        } else {
            com.tanmaydatta.onecraft.ui.components.Artwork(thumbnailUrl, m, RoundedCornerShape(24.dp))
        }
    },
    modifier = modifier,
) {
    Text(
        title,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (subtitle.isNotBlank()) {
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (meta.isNotBlank()) {
        Text(
            meta,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    status?.let {
        Spacer(Modifier.height(8.dp))
        it()
    }
    buttons?.let {
        Spacer(Modifier.height(16.dp))
        it()
    }
}

@Composable
fun CollectionHero(
    title: String,
    subtitle: String = "",
    explicit: Boolean = false,
    meta: String = "",
    cover: @Composable (Modifier) -> Unit,
    band: Any? = null,
    listState: Any? = null,
    kind: String = "",
    status: (@Composable () -> Unit)? = null,
    buttons: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) = ListHero(cover = cover, modifier = modifier) {
    Text(
        title,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (subtitle.isNotBlank()) {
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (meta.isNotBlank()) {
        Text(
            meta,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    status?.let {
        Spacer(Modifier.height(8.dp))
        it()
    }
    buttons?.let {
        Spacer(Modifier.height(16.dp))
        it()
    }
}

@Composable
fun ListPageList(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) = Box(modifier) { content() }

@Composable
fun ListPageList(
    state: androidx.compose.foundation.lazy.LazyListState,
    band: Any? = null,
    contentPadding: PaddingValues = PaddingValues(),
    footPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
    searching: Boolean = false,
    headerKey: String? = null,
    header: (@Composable () -> Unit)? = null,
    body: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) = androidx.compose.foundation.lazy.LazyColumn(
    state = state,
    contentPadding = contentPadding,
    modifier = modifier,
) {
    if (header != null && !searching) {
        item(key = headerKey ?: "hero") { header() }
    } else if (searching) {
        item(key = "search-spacer") {
            Spacer(Modifier.statusBarsPadding().height(72.dp))
        }
    }
    body()
}

@Composable
fun ListPageList(
    title: String,
    subtitle: String = "",
    meta: String = "",
    cover: @Composable (Modifier) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    footPadding: Dp = 0.dp,
    band: Any? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    kind: String = "",
    explicit: Boolean = false,
    status: (@Composable () -> Unit)? = null,
    buttons: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    body: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) = androidx.compose.foundation.lazy.LazyColumn(
    state = listState,
    contentPadding = contentPadding,
    modifier = modifier,
) {
    item(key = "hero") {
        CollectionHero(
            title = title,
            subtitle = subtitle,
            explicit = explicit,
            meta = meta,
            cover = cover,
            status = status,
            buttons = buttons,
        )
    }
    body()
}

@Composable
fun ListPageTint(
    color: Color = Color.Transparent,
    modifier: Modifier = Modifier,
) = Box(modifier)

@Composable
fun ListPageTint(
    @Suppress("UNUSED_PARAMETER") coverUrl: String?,
    @Suppress("UNUSED_PARAMETER") seed: Color? = null,
    content: @Composable () -> Unit,
) = content()

@Composable
fun ListPageWash(
    color: Color = Color.Transparent,
    modifier: Modifier = Modifier,
) = Box(modifier)

@Composable
fun ListPlayRow(
    onPlay: () -> Unit = {},
    onShuffle: () -> Unit = {},
    onSmartShuffle: (() -> Unit)? = null,
    showPause: Boolean = false,
    onToggle: (() -> Unit)? = null,
    busy: Boolean = false,
    onSave: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    saved: Boolean = false,
    actionLabel: String? = null,
    extra: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = { if (showPause && onToggle != null) onToggle() else onPlay() },
            enabled = enabled,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
            modifier = Modifier.height(48.dp).weight(1f, fill = false),
        ) {
            when {
                busy -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                showPause -> Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(20.dp))
                else -> Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = when {
                    actionLabel != null -> actionLabel
                    showPause -> "Pause"
                    else -> "Play"
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        FilledTonalButton(
            onClick = onShuffle,
            enabled = enabled,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            modifier = Modifier.height(48.dp),
        ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Shuffle",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        if (onSave != null) {
            IconButton(onClick = onSave) {
                Icon(
                    imageVector = if (saved) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = if (saved) "Saved" else "Add songs",
                )
            }
        }
        extra()
    }
}

@Composable
fun ListSortMenu(
    order: ListOrder = ListOrder.DEFAULT,
    onSelect: (ListOrder) -> Unit = {},
) = Unit

@Composable
fun ListSortMenu(
    expanded: Boolean,
    order: ListOrder,
    includeRecent: Boolean = true,
    onPick: (ListOrder) -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    val options = ListOrder.entries.filter { includeRecent || it != ListOrder.RECENT }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        options.forEach { option ->
            DropdownMenuItem(
                text = {
                    Text(
                        option.label,
                        fontWeight = if (option == order) FontWeight.Bold else FontWeight.Normal,
                    )
                },
                trailingIcon = if (option == order) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else null,
                onClick = { onPick(option) },
            )
        }
    }
}

@Composable
fun ShuffleButton(
    onClick: () -> Unit = {},
    onSmartShuffle: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    tint: Color = Color.Unspecified,
) = IconButton(onClick = onClick, modifier = modifier) {
    Icon(
        Icons.Rounded.Shuffle,
        contentDescription = "Shuffle",
        tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurface else tint,
        modifier = Modifier.size(if (compact) 20.dp else 24.dp),
    )
}

class PlaylistSearch(
    var query: String = "",
    var open: Boolean = false,
) {
    val active: Boolean get() = open
    fun close() {
        open = false
        query = ""
    }
}

@Composable
fun PlaylistSearchHeader(
    query: String = "",
    onQuery: (String) -> Unit = {},
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier,
) = Unit

@Composable
fun PlaylistSearchHeader(
    @Suppress("UNUSED_PARAMETER") search: PlaylistSearch,
    content: @Composable () -> Unit,
) = content()

fun dismissPlaylistSearch(@Suppress("UNUSED_PARAMETER") search: PlaylistSearch? = null) = Unit
fun Modifier.dismissPlaylistSearch(
    @Suppress("UNUSED_PARAMETER") search: PlaylistSearch? = null,
    @Suppress("UNUSED_PARAMETER") enabled: Boolean = true,
): Modifier = this

fun Modifier.playlistSearchResults(@Suppress("UNUSED_PARAMETER") search: PlaylistSearch? = null): Modifier = this

fun playlistSearchResults(songs: List<Song>, query: String): List<Song> =
    if (query.isBlank()) songs else songs.filter {
        it.title.contains(query, ignoreCase = true) || it.artist.contains(query, ignoreCase = true)
    }

@Composable
fun rememberSearchReturn(
    @Suppress("UNUSED_PARAMETER") search: PlaylistSearch,
    @Suppress("UNUSED_PARAMETER") listState: Any? = null,
    @Suppress("UNUSED_PARAMETER") pastHero: (Int, Int) -> Boolean = { _, _ -> false },
): Boolean = false

@Composable
fun rememberReleaseYears(
    @Suppress("UNUSED_PARAMETER") order: ListOrder,
    @Suppress("UNUSED_PARAMETER") songs: List<Song>,
): Map<String, Int> = emptyMap()

fun collectionHeroHeight(): Dp = 320.dp

fun playlistMeta(songs: List<Song>): String {
    val countLabel = if (songs.size == 1) "1 song" else "${songs.size} songs"
    val totalSeconds = songs.sumOf { song ->
        val parts = song.durationText?.split(':')?.mapNotNull { it.trim().toLongOrNull() } ?: return@sumOf 0L
        when (parts.size) {
            1 -> parts[0]
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3_600 + parts[1] * 60 + parts[2]
            else -> 0L
        }
    }
    if (totalSeconds <= 0L) return countLabel
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val dur = if (hours > 0) "${hours}h ${minutes}m" else "${minutes.coerceAtLeast(1)}m"
    return "$countLabel • $dur"
}
