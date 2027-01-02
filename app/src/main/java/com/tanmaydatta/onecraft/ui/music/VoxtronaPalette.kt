package com.tanmaydatta.onecraft.ui.music

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tanmaydatta.onecraft.playback.PlaybackUiState
import androidx.compose.runtime.ReadOnlyComposable
import com.tanmaydatta.onecraft.ui.component.formatDuration
import com.tanmaydatta.onecraft.ui.component.stripCodecSuffixes
import com.tanmaydatta.onecraft.ui.components.Haptics
import com.tanmaydatta.onecraft.ui.components.rememberHaptics
import com.tanmaydatta.onecraft.ui.theme.LocalOneCraftPalette
import kotlin.math.abs
import kotlin.math.roundToInt

/** Theme-reactive OneCraft palette backed by [LocalOneCraftPalette]. */
object VoxPalette {
    val Bg: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.bg
    val Card: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.card
    val CardHigh: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.cardHigh
    val CardPressed: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.cardPressed
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.accent
    val AccentSoft: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.accentSoft
    val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.onAccent
    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.textSecondary
    val TextTertiary: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.textTertiary
    val Divider: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.divider
    val GlassFill: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.glassFill
    val GlassPillFill: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.glassPillFill
    val GlassBorder: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.glassBorder
    val ActiveTabPill: Color @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.activeTabPill
    val IsDark: Boolean @Composable @ReadOnlyComposable get() = LocalOneCraftPalette.current.isDark
}

data class VoxDockTabItem(
    val id: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

/**
 * True iOS-style frosted Liquid Glass floating bottom dock:
 * - `16dp` bottom margin (+ nav bar insets), `16dp` horizontal margin, `32dp` full capsule radius
 * - Real Android 12+ RenderEffect blur backdrop (`liquidGlassDockSurface`)
 * - Smooth sliding translucent capsule highlight behind the selected tab (`Home`, `Subscriptions`, `You`)
 * - Matching Liquid Glass circular Search orb (no mismatched opaque button)
 */
@Composable
fun VoxGlassDock(
    tabs: List<VoxDockTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    searchSelected: Boolean = false,
    onSearch: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isDark = VoxPalette.IsDark
    val dockShape = RoundedCornerShape(32.dp)
    val activeCapsuleColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE8E8EC)
    val activeContentColor = if (isDark) YouTubeTokens.TitleDark else YouTubeTokens.TitleLight
    val inactiveContentColor = if (isDark) Color.White.copy(alpha = 0.66f) else Color.Black.copy(alpha = 0.56f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 15.dp, top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Main Liquid Glass full-capsule dock (64dp height, 32dp radius)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(64.dp)
                .liquidGlassDockSurface(shape = dockShape, isDark = isDark)
                .padding(horizontal = 5.dp, vertical = 5.dp),
        ) {
            androidx.compose.foundation.layout.BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
            ) {
                val tabCount = tabs.size.coerceAtLeast(1)
                val tabWidth = maxWidth / tabCount
                val clampedIndex = selectedIndex.coerceIn(0, tabCount - 1)
                val indicatorOffset by androidx.compose.animation.core.animateDpAsState(
                    targetValue = tabWidth * clampedIndex,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                    label = "liquidDockSlide",
                )

                // Smooth sliding translucent capsule highlight behind active tab (26dp radius)
                if (selectedIndex in tabs.indices) {
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .width(tabWidth)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(26.dp))
                            .background(activeCapsuleColor)
                            .border(
                                width = 0.75.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(26.dp),
                            ),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val selected = index == selectedIndex
                        val tint by animateColorAsState(
                            targetValue = if (selected) activeContentColor else inactiveContentColor,
                            animationSpec = spring(stiffness = 460f),
                            label = "dockTint_${tab.id}",
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(26.dp))
                                .clickable(onClick = { onSelect(index) })
                                .padding(horizontal = 2.dp)
                                .testTag(tab.testTag),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    letterSpacing = (-0.1).sp,
                                ),
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (onSearch != null) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .liquidGlassDockSurface(shape = CircleShape, isDark = isDark)
                    .then(
                        if (searchSelected) Modifier.background(VoxPalette.Accent.copy(alpha = 0.85f), CircleShape)
                        else Modifier
                    )
                    .clickable(onClick = onSearch)
                    .testTag("nav_tab_search"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = if (searchSelected) VoxPalette.OnAccent else activeContentColor,
                    modifier = Modifier.size(25.dp),
                )
            }
        }
    }
}

/**
 * Frosted pill mini-player floating right above the navigation dock.
 * Supports tap-to-expand, Play/Pause, Next, and horizontal swipe-to-skip.
 */
@Composable
fun VoxMiniPlayerPill(
    playbackState: PlaybackUiState,
    showProgressBar: Boolean,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = playbackState.currentTrack ?: return
    val haptics = rememberHaptics()
    var rawDragOffsetX by remember { mutableFloatStateOf(0f) }
    var crossedSkipThreshold by remember { mutableStateOf(false) }
    val dragOffsetX by animateFloatAsState(
        targetValue = rawDragOffsetX,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "miniPlayerDragX",
    )
    val progress = remember(playbackState.positionMs, playbackState.durationMs) {
        if (playbackState.durationMs > 0L) {
            (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    }
    val remainingMs = (playbackState.durationMs - playbackState.positionMs).coerceAtLeast(0L)
    val swipeDirectionAlpha = (abs(dragOffsetX) / 115f).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
    ) {
        // Subtle peeking skip icon while swiping horizontally
        if (abs(dragOffsetX) > 12f) {
            Box(
                modifier = Modifier
                    .align(if (dragOffsetX < 0f) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 18.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(VoxPalette.Accent.copy(alpha = 0.2f + 0.65f * swipeDirectionAlpha)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (dragOffsetX < 0f) Icons.Rounded.SkipNext else Icons.Rounded.SkipPrevious,
                    contentDescription = null,
                    tint = if (swipeDirectionAlpha > 0.7f) VoxPalette.OnAccent else VoxPalette.TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .offset { IntOffset(dragOffsetX.roundToInt(), 0) }
                .pointerInput(track.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            when {
                                rawDragOffsetX < -110f -> {
                                    haptics.pattern(Haptics.Pattern.NEXT)
                                    onSkipNext()
                                }
                                rawDragOffsetX > 110f -> {
                                    haptics.pattern(Haptics.Pattern.PREVIOUS)
                                    onSkipPrevious()
                                }
                            }
                            rawDragOffsetX = 0f
                            crossedSkipThreshold = false
                        },
                        onDragCancel = {
                            rawDragOffsetX = 0f
                            crossedSkipThreshold = false
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val next = (rawDragOffsetX + dragAmount).coerceIn(-165f, 165f)
                            val crossedNow = abs(next) >= 110f
                            if (crossedNow && !crossedSkipThreshold) {
                                haptics.tick()
                            }
                            crossedSkipThreshold = crossedNow
                            rawDragOffsetX = next
                        },
                    )
                }
                .clip(RoundedCornerShape(30.dp))
                .clickable(
                    onClick = {
                        haptics.tick()
                        onExpand()
                    },
                )
                .testTag("vox_mini_player"),
            shape = RoundedCornerShape(30.dp),
            color = VoxPalette.GlassFill,
            border = BorderStroke(
                width = 0.85.dp,
                color = if (crossedSkipThreshold) VoxPalette.Accent.copy(alpha = 0.65f) else VoxPalette.GlassBorder,
            ),
            shadowElevation = 14.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = if (showProgressBar) 5.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AnimatedContent(
                        targetState = track,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        contentKey = { it.id },
                        label = "miniPlayerArt",
                    ) { active ->
                        VoxArtwork(
                            artworkUri = active.artworkUriString,
                            artworkResId = active.artworkResId,
                            contentDescription = active.title,
                            size = 42.dp,
                            cornerRadius = 10.dp,
                        )
                    }
                    AnimatedContent(
                        targetState = track,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        contentKey = { it.id },
                        label = "miniPlayerMeta",
                        modifier = Modifier.weight(1f),
                    ) { active ->
                        Column {
                            Text(
                                text = active.title.ifBlank { "Unknown track" },
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                ),
                                color = VoxPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            )
                            val artistText = stripCodecSuffixes(active.artist).ifBlank { "Local audio" }
                            val metaLine = if (showProgressBar && playbackState.durationMs > 0L) {
                                "$artistText • -${formatDuration(remainingMs)}"
                            } else {
                                artistText
                            }
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = VoxPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            haptics.pattern(if (playbackState.isPlaying) Haptics.Pattern.PAUSE else Haptics.Pattern.PLAY)
                            onTogglePlayPause()
                        },
                        modifier = Modifier.testTag("vox_mini_play_pause"),
                    ) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                            tint = VoxPalette.TextPrimary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            haptics.pattern(Haptics.Pattern.NEXT)
                            onSkipNext()
                        },
                        modifier = Modifier.testTag("vox_mini_next"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next track",
                            tint = VoxPalette.TextPrimary.copy(alpha = 0.88f),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                if (showProgressBar && progress > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 3.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(VoxPalette.TextPrimary.copy(alpha = 0.14f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .height(2.dp)
                                .clip(CircleShape)
                                .background(VoxPalette.Accent),
                        )
                    }
                }
            }
        }
    }
}

/** Oversized Apple Music–style header with Downloader, PDF, and optional `...` menu. */
@Composable
fun VoxTopHeader(
    title: String,
    subtitle: String? = null,
    onOpenDownloader: () -> Unit,
    onOpenPdf: () -> Unit,
    onOpenSettings: () -> Unit,
    onCustomize: (() -> Unit)? = null,
    compact: Boolean = false,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 18.dp, end = 8.dp, top = if (compact) 6.dp else 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = if (compact) {
                    MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.typography.displaySmall.copy(
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.8).sp,
                    )
                },
                color = VoxPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank() && !compact) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = VoxPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onOpenDownloader,
                modifier = Modifier.testTag("vox_top_downloader"),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(VoxPalette.Card),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Downloader",
                        tint = VoxPalette.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            IconButton(
                onClick = onOpenPdf,
                modifier = Modifier.testTag("vox_top_pdf"),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(VoxPalette.Card),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureAsPdf,
                        contentDescription = "PDF Reader",
                        tint = VoxPalette.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("vox_top_more"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(VoxPalette.Card),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "More options",
                            tint = VoxPalette.TextPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = VoxPalette.CardHigh,
                ) {
                    if (onCustomize != null) {
                        DropdownMenuItem(
                            text = { Text("Customize Home", color = VoxPalette.TextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onCustomize()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Settings", color = VoxPalette.TextPrimary) },
                        onClick = {
                            menuExpanded = false
                            onOpenSettings()
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun VoxSectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
                color = VoxPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = VoxPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = VoxPalette.Accent,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
fun VoxArtwork(
    artworkUri: String?,
    artworkResId: Int? = null,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp? = null,
    cornerRadius: Dp = 12.dp,
    fallbackGradient: List<Color> = listOf(Color(0xFF2C2C2E), Color(0xFF141416)),
) {
    val model: Any? = artworkUri?.takeIf { it.isNotBlank() } ?: artworkResId?.takeIf { it != 0 }
    val base = if (size != null) modifier.size(size) else modifier
    Box(
        modifier = base
            .clip(RoundedCornerShape(cornerRadius))
            .background(Brush.linearGradient(fallbackGradient))
            .border(0.5.dp, VoxPalette.Divider, RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.45f),
            modifier = Modifier.size(if (size != null) (size * 0.42f).coerceAtLeast(18.dp) else 28.dp),
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
