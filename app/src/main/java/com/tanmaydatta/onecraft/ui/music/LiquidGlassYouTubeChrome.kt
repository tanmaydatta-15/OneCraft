package com.tanmaydatta.onecraft.ui.music

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.tanmaydatta.onecraft.R
import com.tanmaydatta.onecraft.ui.components.AppShellMode
import com.tanmaydatta.onecraft.ui.components.LiquidGlass
import com.tanmaydatta.onecraft.ui.components.LiquidGlassStore
import com.tanmaydatta.onecraft.ui.components.LocalBackdrop
import com.tanmaydatta.onecraft.ui.components.LocalHazeState
import com.tanmaydatta.onecraft.ui.components.liquidGlassSurface
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import java.util.Locale
import kotlin.math.abs

/** Exact MeeTube / MeeTune surface & chip tokens for light and AMOLED dark modes. */
object YouTubeTokens {
    val TitleLight = LiquidGlass.LightTextPrimary
    val TitleDark = LiquidGlass.DarkTextPrimary
    val MetaLight = LiquidGlass.LightTextSecondary
    val MetaDark = LiquidGlass.DarkTextSecondary
    val ChipInactiveLight = LiquidGlass.LightCardAlt
    val ChipInactiveDark = Color(0xFF222226)
    val PlaceholderLight = Color(0xFFE5E5E7)
    val PlaceholderDark = Color(0xFF222226)
    val DurationBadgeBg = Color(0xBF000000) // rgba(0,0,0,0.75)

    fun title(isDark: Boolean) = if (isDark) TitleDark else TitleLight
    fun meta(isDark: Boolean) = if (isDark) MetaDark else MetaLight
    fun chipActiveBg(isDark: Boolean) = if (isDark) Color(0xFFF5F5F5) else Color(0xFF0F0F0F)
    fun chipActiveText(isDark: Boolean) = if (isDark) Color(0xFF0F0F0F) else Color.White
    fun chipInactiveBg(isDark: Boolean) = if (isDark) ChipInactiveDark else ChipInactiveLight
    fun placeholderBg(isDark: Boolean) = if (isDark) PlaceholderDark else PlaceholderLight
}

fun Modifier.android12BlurBackdrop(radiusPx: Float = 24f): Modifier = this.graphicsLayer {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radiusPx > 0f) {
        renderEffect = RenderEffect
            .createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
            .asComposeRenderEffect()
    }
}

@Composable
fun Modifier.liquidGlassDockSurface(
    shape: Shape,
    isDark: Boolean,
    elevation: Dp = 14.dp,
): Modifier {
    val glassPrefs by LiquidGlassStore.state.collectAsState()
    return this.liquidGlassSurface(
        shape = shape,
        isDark = isDark,
        prefs = glassPrefs,
        forSheet = false,
        elevation = elevation,
    )
}

/**
 * MeeTube / MeeTune 56dp floating/frosted Top App Bar:
 * - Left: Logo + Wordmark pill (28dp radius) — tapping switches cleanly between Video & Music modes
 *   with a dismissible one-time dark tooltip ("Tap icon to switch").
 * - Right: Cast / Browser icon (optional) + Notification Bell / Downloads icon in subtle glass circles.
 */
@Composable
fun YouTubeTopBar(
    onSearch: () -> Unit = {},
    onOpenDownloads: () -> Unit,
    activeDownloadsCount: Int = 0,
    scrolled: Boolean = false,
    shellMode: AppShellMode? = null,
    onToggleMode: (() -> Unit)? = null,
    onOpenCastOrBrowser: (() -> Unit)? = null,
    showSearchIcon: Boolean = false,
    trailingExtra: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isDark = VoxPalette.IsDark
    val glassPrefs by LiquidGlassStore.state.collectAsState()
    val effectiveMode = shellMode ?: glassPrefs.shellMode
    val backdrop = LocalBackdrop.current
    val haze = LocalHazeState.current
    val frostColor = when {
        isDark -> Color(0xC2000000)
        else -> Color(0xD9FFFFFF)
    }
    val useBlur = glassPrefs.useFrostedBlur && scrolled

    val frostModifier = when {
        !scrolled -> Modifier.background(Color.Transparent)
        useBlur && backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { androidx.compose.ui.graphics.RectangleShape },
            effects = { blur(glassPrefs.effectiveBlurRadiusPx.coerceAtLeast(12f)) },
            onDrawSurface = { drawRect(frostColor) },
        )
        useBlur && haze != null -> Modifier.hazeEffect(
            state = haze,
            style = HazeStyle(
                backgroundColor = VoxPalette.Bg,
                tint = HazeTint(frostColor),
                blurRadius = 18.dp,
                noiseFactor = 0f,
            ),
        )
        else -> Modifier.background(frostColor)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(frostModifier)
            .statusBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 12.dp, end = 6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Left: Dual-mode logo + wordmark pill (28dp corner radius)
                Box {
                    Surface(
                        onClick = {
                            if (onToggleMode != null) {
                                onToggleMode()
                            } else {
                                LiquidGlassStore.toggleShellMode()
                            }
                        },
                        shape = RoundedCornerShape(28.dp),
                        color = if (isDark) Color(0xFF18181B).copy(alpha = if (scrolled) 0.9f else 0.78f)
                        else Color(0xFFF2F2F4).copy(alpha = if (scrolled) 0.95f else 0.88f),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .border(
                                width = 0.75.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f),
                                shape = RoundedCornerShape(28.dp),
                            )
                            .testTag("yt_topbar_mode_switcher"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 28.dp, height = 22.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(VoxPalette.Accent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (effectiveMode == AppShellMode.VIDEO) Icons.Rounded.PlayArrow else Icons.Rounded.MusicNote,
                                    contentDescription = if (effectiveMode == AppShellMode.VIDEO) "Switch to Music Mode" else "Switch to Video Mode",
                                    tint = VoxPalette.OnAccent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            AnimatedContent(
                                targetState = effectiveMode,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "modeWordmark",
                            ) { mode ->
                                Text(
                                    text = mode.wordmark,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.5).sp,
                                    ),
                                    color = YouTubeTokens.title(isDark),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Right: Cast/Browser + Notification Bell (subtle glass circles, 48dp touch targets)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    trailingExtra?.invoke()
                    if (onOpenCastOrBrowser != null) {
                        IconButton(
                            onClick = onOpenCastOrBrowser,
                            modifier = Modifier.testTag("yt_topbar_cast"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Color(0xFF18181B).copy(alpha = 0.72f) else Color(0xFFF2F2F4).copy(alpha = 0.84f))
                                    .border(0.5.dp, if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cast,
                                    contentDescription = "Open built-in browser",
                                    tint = YouTubeTokens.title(isDark),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onOpenDownloads,
                        modifier = Modifier.testTag("yt_topbar_downloads_bell"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0xFF18181B).copy(alpha = 0.72f) else Color(0xFFF2F2F4).copy(alpha = 0.84f))
                                .border(0.5.dp, if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsNone,
                                contentDescription = "Downloads and notifications",
                                tint = YouTubeTokens.title(isDark),
                                modifier = Modifier.size(22.dp),
                            )
                            if (activeDownloadsCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .align(Alignment.TopEnd)
                                        .offset(x = (-6).dp, y = 6.dp)
                                        .clip(CircleShape)
                                        .background(VoxPalette.Accent),
                                )
                            }
                        }
                    }
                    if (showSearchIcon) {
                        IconButton(
                            onClick = onSearch,
                            modifier = Modifier.testTag("yt_topbar_search"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search",
                                tint = YouTubeTokens.title(isDark),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }

        // One-time dismissible dark tooltip under the logo switcher pill
        AnimatedVisibility(visible = !glassPrefs.switchTooltipDismissed) {
            Box(
                modifier = Modifier
                    .padding(start = 16.dp, bottom = 4.dp)
                    .shadow(8.dp, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1A1A1E))
                    .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                    .clickable { LiquidGlassStore.dismissSwitchTooltip() }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .testTag("yt_mode_switch_tooltip"),
            ) {
                Text(
                    text = "Tap icon to switch between Video & Music",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color.White,
                )
            }
        }
    }
}

/**
 * MeeTube / MeeTune Filter Chip Row:
 * - 44dp row height (48dp touch target safe), 16dp side padding, 8dp gap
 * - 36dp visual height, 18dp full pill radius, 14dp horizontal padding, 13.5sp Medium text
 */
@Composable
fun YouTubeChipRow(
    chips: List<String>,
    selectedChip: String,
    onSelect: (String) -> Unit,
    testTagPrefix: String = "yt_chip",
    leadingItem: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isDark = VoxPalette.IsDark
    val glassPrefs by LiquidGlassStore.state.collectAsState()
    val cornerRadius = if (glassPrefs.ogMode) 8.dp else 18.dp
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingItem != null) {
            item(key = "leading") { leadingItem() }
        }
        items(chips, key = { it }) { chip ->
            val selected = chip == selectedChip
            val bg = if (selected) YouTubeTokens.chipActiveBg(isDark) else YouTubeTokens.chipInactiveBg(isDark)
            val fg = if (selected) YouTubeTokens.chipActiveText(isDark) else YouTubeTokens.title(isDark)
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable { onSelect(chip) }
                    .testTag("${testTagPrefix}_${chip.lowercase(Locale.US).replace(' ', '_')}"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(cornerRadius))
                        .background(bg)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = chip,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun ColoredInitialAvatar(
    avatarUrl: String?,
    name: String,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier,
) {
    val avatarColors = remember {
        listOf(
            Color(0xFF0A84FF),
            Color(0xFFFF4D4D),
            Color(0xFF10B981),
            Color(0xFFFF8A3D),
            Color(0xFF8B5CF6),
            Color(0xFF00A8E8),
            Color(0xFFFF5FA2),
            Color(0xFF5C6BC0),
        )
    }
    val tint = remember(name) {
        val idx = (name.hashCode() and 0x7FFFFFFF) % avatarColors.size
        avatarColors[idx]
    }
    val initial = remember(name) {
        name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "C"
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(tint),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Bold,
            ),
            color = Color.White,
        )
        if (!avatarUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = avatarUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
                loading = { },
                error = { },
            )
        }
    }
}

/**
 * MeeTube-style 16:9 video card:
 * - 16dp horizontal margin & 16dp rounded corners (sharp 0dp flush only when OG Mode is on)
 * - Bottom-right duration badge (rgba(0,0,0,0.75), 6dp radius, optional clock icon)
 * - Optional red watched progress bar along bottom edge (`redWatchedLine`)
 * - 10dp top padding, 36dp avatar, 2-line 15sp title, 1-line 12sp meta, 3-dot overflow button
 */
@Composable
fun YouTubeFeedVideoCard(
    title: String,
    channelName: String,
    metadataLine: String,
    thumbnailUrl: String?,
    avatarUrl: String?,
    durationLabel: String?,
    isLive: Boolean = false,
    watchedProgress: Float = 0f,
    onClick: () -> Unit,
    onDownload: (() -> Unit)? = null,
    onShowLess: (() -> Unit)? = null,
    testTag: String? = null,
    modifier: Modifier = Modifier,
) {
    val isDark = VoxPalette.IsDark
    val glassPrefs by LiquidGlassStore.state.collectAsState()
    val horizontalInset = if (glassPrefs.ogMode) 0.dp else 16.dp
    val thumbCorner = if (glassPrefs.ogMode) 0.dp else 16.dp
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .then(if (!testTag.isNullOrBlank()) Modifier.testTag(testTag) else Modifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalInset)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(thumbCorner))
                .background(YouTubeTokens.placeholderBg(isDark)),
            contentAlignment = Alignment.Center,
        ) {
            if (!thumbnailUrl.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = thumbnailUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(YouTubeTokens.placeholderBg(isDark)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_video_placeholder),
                                contentDescription = null,
                                tint = YouTubeTokens.meta(isDark).copy(alpha = 0.45f),
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    },
                    error = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(YouTubeTokens.placeholderBg(isDark)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_video_placeholder),
                                contentDescription = null,
                                tint = YouTubeTokens.meta(isDark).copy(alpha = 0.55f),
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    },
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_video_placeholder),
                    contentDescription = null,
                    tint = YouTubeTokens.meta(isDark).copy(alpha = 0.55f),
                    modifier = Modifier.size(44.dp),
                )
            }

            // Duration or LIVE badge (6dp radius, inset 8dp bottom-right)
            val badgeText = when {
                isLive -> "LIVE"
                !durationLabel.isNullOrBlank() && durationLabel != "0:00" -> durationLabel
                else -> null
            }
            if (badgeText != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isLive) Color(0xFFFF4D4D) else YouTubeTokens.DurationBadgeBg)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (glassPrefs.iconsOnTimePills && !isLive) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(11.dp),
                        )
                    }
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 14.sp,
                        ),
                        color = Color.White,
                    )
                }
            }

            // Optional red watched progress bar along bottom edge
            if (glassPrefs.redWatchedLine && watchedProgress > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.28f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(watchedProgress.coerceIn(0.05f, 1f))
                            .height(3.dp)
                            .background(Color(0xFFFF4D4D)),
                    )
                }
            }
        }

        // Metadata row (10dp top padding, 16dp horizontal matching rounded card)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ColoredInitialAvatar(
                avatarUrl = avatarUrl,
                name = channelName.ifBlank { title },
                size = 36.dp,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 20.sp,
                    ),
                    color = YouTubeTokens.title(isDark),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (metadataLine.isNotBlank()) {
                    Text(
                        text = metadataLine,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        ),
                        color = YouTubeTokens.meta(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("yt_video_menu_${title.hashCode()}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More options for $title",
                        tint = YouTubeTokens.meta(isDark),
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Play / Watch") },
                        onClick = {
                            menuExpanded = false
                            onClick()
                        },
                    )
                    if (onDownload != null) {
                        DropdownMenuItem(
                            text = { Text("Download") },
                            onClick = {
                                menuExpanded = false
                                onDownload()
                            },
                        )
                    }
                    if (onShowLess != null) {
                        DropdownMenuItem(
                            text = { Text("Show less from channel") },
                            onClick = {
                                menuExpanded = false
                                onShowLess()
                            },
                        )
                    }
                }
            }
        }
    }
}

fun formatCompactViews(count: Long): String {
    if (count <= 0L) return ""
    return when {
        count >= 1_000_000L -> String.format(Locale.US, "%.1fM views", count / 1_000_000.0)
        count >= 1_000L -> String.format(Locale.US, "%.1fK views", count / 1_000.0)
        else -> "$count views"
    }
}

fun formatRelativeTimeAgo(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (timestampMs <= 0L) return ""
    val diff = (nowMs - timestampMs).coerceAtLeast(0L)
    val mins = diff / 60_000L
    if (mins < 1L) return "Just now"
    if (mins < 60L) return "${mins}m ago"
    val hours = mins / 60L
    if (hours < 24L) return "${hours}h ago"
    val days = hours / 24L
    if (days < 7L) return "${days}d ago"
    val weeks = days / 7L
    if (weeks < 5L) return "${weeks}w ago"
    val months = days / 30L
    if (months < 12L) return "${months}mo ago"
    return "${abs(days / 365L)}y ago"
}
