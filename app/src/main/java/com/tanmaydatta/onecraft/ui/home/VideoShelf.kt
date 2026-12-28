package com.tanmaydatta.onecraft.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tanmaydatta.onecraft.data.innertube.InnertubeParser
import com.tanmaydatta.onecraft.data.model.HomeShelf
import com.tanmaydatta.onecraft.data.model.ShelfItem
import com.tanmaydatta.onecraft.ui.components.MenuAnchor
import com.tanmaydatta.onecraft.ui.components.SectionHeader
import com.tanmaydatta.onecraft.ui.components.SongContextMenu
import com.tanmaydatta.onecraft.ui.components.menuAnchor
import com.tanmaydatta.onecraft.ui.components.menuClickable
import com.tanmaydatta.onecraft.ui.components.rememberHaptics
import com.tanmaydatta.onecraft.ui.theme.Text
import com.tanmaydatta.onecraft.ui.toSong

/** How wide a video card is; it's 16:9, so about 169 dp tall. */
internal val VIDEO_CARD_WIDTH = 300.dp

/** A shelf of music videos or live performances, as wide cards. */
@Composable
internal fun VideoShelf(shelf: HomeShelf, onItemClick: (ShelfItem) -> Unit, action: (@Composable () -> Unit)? = null) {
    Column {
        SectionHeader(shelf.title, subtitle = shelf.subtitle, action = action)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shelf.items) { item -> VideoCard(item, onClick = { onItemClick(item) }) }
        }
    }
}

/**
 * A music video as a wide card: its frame, with the title and artist over the
 * top left on a soft dark fade, so they read on any frame. Held down, the
 * song menu.
 */
@Composable
internal fun VideoCard(item: ShelfItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val song = remember(item) { item.toSong() }
    val anchor = remember { MenuAnchor() }
    val view = androidx.compose.ui.platform.LocalView.current
    val haptics = rememberHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    val at = anchor.rect
    if (menuOpen && at != null && song != null) {
        SongContextMenu(song, at, onDismiss = { menuOpen = false }, liftCorner = 16.dp) {
            VideoFace(item, Modifier.fillMaxWidth().fillMaxHeight())
        }
    }
    VideoFace(
        item,
        modifier
            .width(VIDEO_CARD_WIDTH)
            .aspectRatio(16f / 9f)
            .menuAnchor(anchor, view)
            .clip(MaterialTheme.shapes.medium)
            .menuClickable(onClick = onClick, onLongClick = song?.let { { haptics.press(); menuOpen = true } }),
    )
}

@Composable
private fun VideoFace(item: ShelfItem, modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val effectiveUri = remember(item.thumbnailUrl, item.song?.playbackSourceId) {
        item.thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: item.song?.playbackSourceId?.takeIf {
                it.startsWith("content://") || it.startsWith("file://") || it.startsWith("/")
            }
    }
    val isLocalVideo = remember(effectiveUri) {
        val u = effectiveUri.orEmpty()
        u.startsWith("content://") || u.startsWith("file://") || u.startsWith("/")
    }
    val frames = remember(item.videoId, effectiveUri, isLocalVideo) {
        if (isLocalVideo) emptyList() else videoFrames(item.videoId, effectiveUri)
    }
    val localThumb by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
        initialValue = null,
        key1 = if (isLocalVideo) effectiveUri else null,
    ) {
        if (isLocalVideo && !effectiveUri.isNullOrBlank()) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.tanmaydatta.onecraft.ui.player.loadLocalVideoThumbnailBitmap(
                    context = context,
                    uriString = effectiveUri,
                    targetWidthPx = 600,
                    targetHeightPx = 338,
                )
            }
        }
    }
    // A frame YouTube hasn't made for this video: the next one down.
    var frame by remember(frames) { mutableIntStateOf(0) }
    val displayTitle = remember(item.title) {
        com.tanmaydatta.onecraft.ui.player.formatVideoDisplayTitle(item.title)
    }
    val subtitleText = remember(item.subtitle) {
        val cleaned = if (isLocalVideo) item.subtitle.trim() else InnertubeParser.artistFromSubtitle(item.subtitle)
        cleaned.takeUnless { it.equals("Local Video", ignoreCase = true) }.orEmpty()
    }
    Box(modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        val bmp = localThumb
        if (bmp != null) {
            androidx.compose.foundation.Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            )
        } else {
            frames.getOrNull(frame)?.let { url ->
                AsyncImage(
                    model = url,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                    onError = { if (frame < frames.lastIndex) frame++ },
                )
            }
        }
        // Stronger bottom scrim ensures crisp white text over bright screenshots.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.68f)
                .background(BottomShade)
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .fillMaxWidth(0.92f)
        ) {
            Text(
                displayTitle,
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitleText.isNotBlank()) {
                Text(
                    subtitleText,
                    color = Color.White.copy(alpha = 0.88f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Smooth dark scrim rising from the bottom edge for legible overlay text. */
private val BottomShade = Brush.verticalGradient(
    0f to Color.Transparent,
    0.40f to Color.Black.copy(alpha = 0.46f),
    1f to Color.Black.copy(alpha = 0.88f),
)

/**
 * The frames to try for a video, best first. A YouTube frame other than the
 * full-size ones is tried after the video's 1280x720 `hq720`, and the 320x180
 * `mqdefault`, which YouTube makes for every video, comes last.
 */
internal fun videoFrames(videoId: String?, thumbnailUrl: String?): List<String> {
    val youtube = videoId != null && thumbnailUrl != null && Regex("""https://i\d?\.ytimg\.com/vi(_webp)?/${Regex.escape(videoId)}/.*""").matches(thumbnailUrl)
    val full = thumbnailUrl != null && ("/hq720." in thumbnailUrl || "/maxresdefault." in thumbnailUrl)
    return buildList {
        if (youtube && !full) add("https://i.ytimg.com/vi/$videoId/hq720.jpg")
        thumbnailUrl?.let(::add)
        if (youtube) add("https://i.ytimg.com/vi/$videoId/mqdefault.jpg")
    }.distinct()
}
