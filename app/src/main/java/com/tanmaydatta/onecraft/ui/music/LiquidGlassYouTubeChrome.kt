package com.tanmaydatta.onecraft.ui.music

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.graphics.Brush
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
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.shadow.Shadow
import com.tanmaydatta.onecraft.R
import com.tanmaydatta.onecraft.data.settings.AppSettings
import com.tanmaydatta.onecraft.ui.components.LocalBackdrop
import com.tanmaydatta.onecraft.ui.components.LocalHazeState
import com.tanmaydatta.onecraft.ui.components.backdropBlurOn
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import java.util.Locale
import kotlin.math.abs

/**
 * Exact YouTube-style palette tokens for light & dark mode feed surfaces.
 */
object YouTubeTokens {
    val TitleLight = Color(0xFF0F0F0F)
    val TitleDark = Color(0xFFF1F1F1)
    val MetaLight = Color(0xFF606060)
    val MetaDark = Color(0xFFAAAAAA)
    val ChipInactiveLight = Color(0xFFF2F2F2)
    val ChipInactiveDark = Color(0xFF272727)
    val PlaceholderLight = Color(0xFFE5E5E5)
    val PlaceholderDark = Color(0xFF272727)
    val DurationBadgeBg = Color(0xBF000000) // rgba(0,0,0,0.75)

    // Liquid Glass translucent fills & specular rims
    val GlassFillLight = Color(0x94FFFFFF)      // rgba(255,255,255,0.58)
    val GlassFillDark = Color(0x8518181C)       // rgba(24,24,28,0.52)
    val GlassOuterHairlineLight = Color(0x14000000) // rgba(0,0,0,0.08)

    fun title(isDark: Boolean) = if (isDark) TitleDark else TitleLight
    fun meta(isDark: Boolean) = if (isDark) MetaDark else MetaLight
    fun chipActiveBg(isDark: Boolean) = if (isDark) TitleDark else TitleLight
    fun chipActiveText(isDark: Boolean) = if (isDark) TitleLight else Color.White
    fun chipInactiveBg(isDark: Boolean) = if (isDark) ChipInactiveDark else ChipInactiveLight
    fun placeholderBg(isDark: Boolean) = if (isDark) PlaceholderDark else PlaceholderLight
}

/**
 * Creates a real Android 12+ RenderEffect blur matching the requested 24px CLAMP radius.
 */
fun Modifier.android12BlurBackdrop(radiusPx: Float = 24f): Modifier = this.graphicsLayer {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        renderEffect = RenderEffect
            .createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
            .asComposeRenderEffect()
    }
}

/**
 * Applies the requested iOS-style frosted Liquid Glass surface to the floating dock & Search orb:
 * - Android 12+ (API 31+): real blurred backdrop of scrolling content behind the glass
 *   (via `LocalBackdrop` `drawBackdrop` with `blur(24f)` / RenderEffect CLAMP)
 * - Older Android: `Haze` frosted blur fallback
 * - Light mode: `rgba(255,255,255,0.58)` fill, 1dp specular gradient (0.85 -> 0.20), outer hairline rgba(0,0,0,0.08)
 * - Dark mode: `rgba(24,24,28,0.52)` fill, 1dp inner rim highlight (0.28 -> 0.06)
 */
@Composable
fun Modifier.liquidGlassDockSurface(
    shape: Shape,
    isDark: Boolean,
    elevation: Dp = 14.dp,
): Modifier {
    val ui by AppSettings.ui.collectAsState()
    val backdrop = LocalBackdrop.current
    val haze = LocalHazeState.current
    val glassFill = if (isDark) YouTubeTokens.GlassFillDark else YouTubeTokens.GlassFillLight
    val rimBrush = if (isDark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.28f),
            1f to Color.White.copy(alpha = 0.06f),
        )
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.85f),
            1f to Color.White.copy(alpha = 0.20f),
        )
    }
    val outerHairline = if (!isDark) {
        Modifier.border(0.75.dp, YouTubeTokens.GlassOuterHairlineLight, shape)
    } else {
        Modifier
    }

    val blurred: Modifier = when {
        backdrop != null && backdropBlurOn() -> {
            this
                .shadow(elevation = elevation, shape = shape, clip = false)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            vibrancy()
                            blur(24f.coerceAtLeast(12.dp.toPx()))
                            val depth = (size.minDimension * 0.22f).coerceAtMost(22.dp.toPx())
                            lens(depth, depth * 1.9f, depthEffect = true, chromaticAberration = false)
                        } else {
                            colorControls(saturation = 1.45f)
                            blur(24f)
                        }
                    },
                    shadow = { Shadow.Default },
                    onDrawSurface = {
                        drawRect(glassFill)
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.White.copy(alpha = if (isDark) 0.10f else 0.18f),
                                0.5f to Color.Transparent,
                            )
                        )
                    },
                )
        }
        haze != null && !ui.reduceBlur -> {
            this
                .shadow(elevation = elevation, shape = shape, clip = false)
                .clip(shape)
                .hazeEffect(
                    state = haze,
                    style = HazeStyle(
                        backgroundColor = if (isDark) Color(0xFF18181C) else Color.White,
                        tint = HazeTint(glassFill),
                        blurRadius = 20.dp,
                        noiseFactor = 0f,
                    ),
                )
        }
        else -> {
            this
                .shadow(elevation = elevation, shape = shape, clip = false)
                .clip(shape)
                .background(if (isDark) Color(0xCC18181C) else Color(0xDDFFFFFF))
        }
    }

    return blurred
        .border(width = 1.dp, brush = rimBrush, shape = shape)
        .then(outerHairline)
}

/**
 * YouTube-style 56dp transparent/frosted top bar:
 * Left: OneCraft logo mark + bold wordmark.
 * Right: Notification / Downloads bell icon (with optional active badge dot) + Search icon.
 */
@Composable
fun YouTubeTopBar(
    onSearch: () -> Unit,
    onOpenDownloads: () -> Unit,
    activeDownloadsCount: Int = 0,
    scrolled: Boolean = false,
    trailingExtra: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isDark = VoxPalette.IsDark
    val backdrop = LocalBackdrop.current
    val haze = LocalHazeState.current
    val ui by AppSettings.ui.collectAsState()
    val frostColor = if (isDark) Color(0xB80F0F0F) else Color(0xCCFFFFFF)

    val frostModifier = when {
        !scrolled -> Modifier.background(Color.Transparent)
        backdrop != null && backdropBlurOn() -> Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { androidx.compose.ui.graphics.RectangleShape },
            effects = { blur(24f) },
            onDrawSurface = { drawRect(frostColor) },
        )
        haze != null && !ui.reduceBlur -> Modifier.hazeEffect(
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

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(frostModifier)
            .statusBarsPadding()
            .height(56.dp)
            .padding(start = 12.dp, end = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Left: clean OneCraft logo mark + bold wordmark
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("yt_topbar_brand"),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 30.dp, height = 22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(VoxPalette.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = VoxPalette.OnAccent,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = "OneCraft",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp,
                    ),
                    color = YouTubeTokens.title(isDark),
                    maxLines = 1,
                )
            }

            // Right: Downloads/Bell icon + Search icon (48dp touch targets)
            Row(verticalAlignment = Alignment.CenterVertically) {
                trailingExtra?.invoke()
                IconButton(
                    onClick = onOpenDownloads,
                    modifier = Modifier.testTag("yt_topbar_downloads_bell"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsNone,
                            contentDescription = "Downloads and notifications",
                            tint = YouTubeTokens.title(isDark),
                            modifier = Modifier.size(24.dp),
                        )
                        if (activeDownloadsCount > 0) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .align(Alignment.TopEnd)
                                    .offset(x = 2.dp, y = (-2).dp)
                                    .clip(CircleShape)
                                    .background(VoxPalette.Accent)
                            )
                        }
                    }
                }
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

/**
 * YouTube-style filter chip row:
 * 32dp visual height, 8dp rounded-rectangle chips, 8dp spacing, 12dp edge padding.
 * Uses 48dp minimum interactive touch target height cleanly.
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
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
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
                        .height(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(bg)
                        .padding(horizontal = 12.dp),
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

/**
 * Circular channel avatar with deterministic colored initial fallback when URL is blank or fails.
 */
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
            Color(0xFFFF375F),
            Color(0xFF30D158),
            Color(0xFFFF9F0A),
            Color(0xFFBF5AF2),
            Color(0xFF00B8D4),
            Color(0xFFE53935),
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
                loading = { /* Keep colored initial visible immediately while loading */ },
                error = { /* Keep colored initial on error */ },
            )
        }
    }
}

/**
 * Full-width edge-to-edge YouTube-style video card:
 * - 16:9 thumbnail, 0dp side margin, 0dp corner radius
 * - Translucent dark duration badge rgba(0,0,0,0.75), 4dp radius, inset 8dp bottom-right
 * - Clean subtle #E5E5E5 / #272727 placeholder with muted play icon (never an infinite spinner)
 * - 12dp horizontal & top metadata padding, 36dp avatar, 2-line title, 1-line meta, 3-dot overflow menu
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
    onClick: () -> Unit,
    onDownload: (() -> Unit)? = null,
    onShowLess: (() -> Unit)? = null,
    testTag: String? = null,
    modifier: Modifier = Modifier,
) {
    val isDark = VoxPalette.IsDark
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .then(if (!testTag.isNullOrBlank()) Modifier.testTag(testTag) else Modifier),
    ) {
        // Edge-to-edge 16:9 thumbnail (0dp margin, 0dp radius)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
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

            // Duration or LIVE badge (4dp radius, inset 8dp bottom-right)
            val badgeText = when {
                isLive -> "LIVE"
                !durationLabel.isNullOrBlank() && durationLabel != "0:00" -> durationLabel
                else -> null
            }
            if (badgeText != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isLive) Color(0xFFE53935) else YouTubeTokens.DurationBadgeBg)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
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
        }

        // Metadata row (12dp horizontal, 12dp top)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 12.dp, bottom = 0.dp),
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
                verticalArrangement = Arrangement.spacedBy(3.dp),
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
