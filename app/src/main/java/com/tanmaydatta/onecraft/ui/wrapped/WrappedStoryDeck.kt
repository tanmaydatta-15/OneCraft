/*
 * OneCraft — Minimal Dark OLED Interactive Wrapped Story Deck
 * Zero extra animations, crisp hairline borders, instant tap/swipe navigation,
 * and on-device 1080x1350 dark OLED PNG poster sharing.
 */
package com.tanmaydatta.onecraft.ui.wrapped

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.ui.components.rememberHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class WrappedDeckData(
    val rangeBadge: String,
    val totalPlays: Int,
    val totalMinutes: Long,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val activeDays: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val peakWindowLabel: String,
    val lastSevenDaysActive: List<Pair<String, Boolean>>,
    val topArtists: List<Triple<String, Int, String?>>,
    val topSongs: List<MediaTrack>,
)

private val OledBlack = Color(0xFF000000)
private val OledCard = Color(0xFF0C0C0F)
private val OledBorder = Color(0xFF27272A)
private val OledTextPrimary = Color(0xFFFFFFFF)
private val OledTextSecondary = Color(0xFFA1A1AA)
private val OledTextTertiary = Color(0xFF71717A)

@Composable
fun WrappedStoryDeck(
    data: WrappedDeckData,
    accentColor: Color,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val totalSlides = 5
    var slideIndex by remember { mutableIntStateOf(0) }
    var isSharing by remember { mutableStateOf(false) }
    var dragAccum by remember { mutableFloatStateOf(0f) }

    BackHandler(onBack = onDismiss)

    fun goPrev() {
        if (slideIndex > 0) {
            haptics.tick()
            slideIndex--
        }
    }

    fun goNext() {
        if (slideIndex < totalSlides - 1) {
            haptics.tick()
            slideIndex++
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(totalSlides) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onDragEnd = {
                        if (dragAccum < -90f) goNext()
                        else if (dragAccum > 90f) goPrev()
                        dragAccum = 0f
                    },
                    onHorizontalDrag = { _, delta -> dragAccum += delta },
                )
            }
            .testTag("wrapped_story_deck"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top static segment indicator + close button
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    repeat(totalSlides) { idx ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    when {
                                        idx < slideIndex -> OledTextPrimary
                                        idx == slideIndex -> accentColor
                                        else -> OledBorder
                                    },
                                ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "ONECRAFT WRAPPED  •  ${data.rangeBadge}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                        ),
                        color = OledTextSecondary,
                    )
                    IconButton(
                        onClick = {
                            haptics.tick()
                            onDismiss()
                        },
                        modifier = Modifier
                            .testTag("wrapped_deck_close")
                            .semantics { contentDescription = "Close Wrapped deck" },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = OledTextPrimary,
                        )
                    }
                }
            }

            // Main minimal OLED slide body (instant swap, zero extra animations)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 12.dp),
            ) {
                when (slideIndex) {
                    0 -> WrappedOverviewSlide(data, accentColor)
                    1 -> WrappedTopArtistsSlide(data, accentColor)
                    2 -> WrappedTopSongsSlide(data, accentColor)
                    3 -> WrappedStreakSlide(data, accentColor)
                    else -> WrappedShareSlide(
                        data = data,
                        accentColor = accentColor,
                        isSharing = isSharing,
                        onShare = {
                            if (isSharing) return@WrappedShareSlide
                            haptics.press()
                            isSharing = true
                            scope.launch {
                                shareWrappedOledPoster(context, data)
                                isSharing = false
                            }
                        },
                    )
                }

                // Invisible left/right tap zones for effortless one-hand browsing on slides 0..3
                if (slideIndex < totalSlides - 1) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(0.32f)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = null,
                                    indication = null,
                                    onClickLabel = "Previous slide",
                                ) { goPrev() },
                        )
                        Box(
                            modifier = Modifier
                                .weight(0.68f)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = null,
                                    indication = null,
                                    onClickLabel = "Next slide",
                                ) { goNext() },
                        )
                    }
                }
            }

            // Bottom Prev / Counter / Next controls (48dp touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    onClick = { goPrev() },
                    enabled = slideIndex > 0,
                    shape = CircleShape,
                    color = OledCard,
                    border = BorderStroke(1.dp, if (slideIndex > 0) OledBorder else OledBlack),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("wrapped_deck_prev")
                        .semantics { contentDescription = "Previous Wrapped slide" },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = if (slideIndex > 0) OledTextPrimary else OledTextTertiary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Back",
                            color = if (slideIndex > 0) OledTextPrimary else OledTextTertiary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                Text(
                    text = "${slideIndex + 1} / $totalSlides",
                    color = OledTextSecondary,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = "tnum",
                        fontWeight = FontWeight.SemiBold,
                    ),
                )

                Surface(
                    onClick = { if (slideIndex < totalSlides - 1) goNext() else onDismiss() },
                    shape = CircleShape,
                    color = if (slideIndex < totalSlides - 1) OledTextPrimary else accentColor,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("wrapped_deck_next")
                        .semantics {
                            contentDescription = if (slideIndex < totalSlides - 1) "Next Wrapped slide" else "Finish Wrapped deck"
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (slideIndex < totalSlides - 1) "Next" else "Done",
                            color = OledBlack,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                        if (slideIndex < totalSlides - 1) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = OledBlack,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WrappedOverviewSlide(data: WrappedDeckData, accent: Color) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "MINUTES LISTENED",
            color = accent,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
            ),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = data.totalMinutes.toString(),
            color = OledTextPrimary,
            fontSize = 72.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-2).sp,
            lineHeight = 76.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "across ${data.totalPlays} total plays, all kept privately on this device.",
            color = OledTextSecondary,
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(34.dp))
        HorizontalDivider(color = OledBorder, thickness = 1.dp)
        Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OledStatBlock("TRACKS", data.uniqueTracks.toString())
            OledStatBlock("ARTISTS", data.uniqueArtists.toString())
            OledStatBlock("ACTIVE DAYS", data.activeDays.toString())
        }
    }
}

@Composable
private fun WrappedTopArtistsSlide(data: WrappedDeckData, accent: Color) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "TOP ARTISTS",
            color = accent,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
            ),
        )
        Spacer(Modifier.height(10.dp))
        val lead = data.topArtists.firstOrNull()
        Text(
            text = lead?.first ?: "No artist data yet",
            color = OledTextPrimary,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 36.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (lead != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${lead.second} plays  •  #1 in your rotation",
                color = OledTextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Spacer(Modifier.height(28.dp))
        data.topArtists.drop(1).take(4).forEachIndexed { idx, (artist, plays, _) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = "${idx + 2}",
                        color = OledTextTertiary,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                    Text(
                        text = artist,
                        color = OledTextPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "$plays",
                    color = OledTextSecondary,
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                )
            }
            HorizontalDivider(color = OledBorder, thickness = 0.6.dp)
        }
    }
}

@Composable
private fun WrappedTopSongsSlide(data: WrappedDeckData, accent: Color) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "MOST PLAYED TRACK",
            color = accent,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
            ),
        )
        Spacer(Modifier.height(16.dp))
        val lead = data.topSongs.firstOrNull()
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = OledCard,
            border = BorderStroke(1.dp, OledBorder),
            modifier = Modifier.size(120.dp),
        ) {
            if (lead?.artworkUriString.isNullOrBlank()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = OledTextSecondary,
                        modifier = Modifier.size(44.dp),
                    )
                }
            } else {
                AsyncImage(
                    model = lead?.artworkUriString,
                    contentDescription = lead?.title?.let { "Artwork for $it" } ?: "Top track artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = lead?.title ?: "No tracks yet",
            color = OledTextPrimary,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.8).sp,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (lead != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${lead.artist}  •  ${lead.playCount.coerceAtLeast(1)} plays",
                color = OledTextSecondary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(22.dp))
        data.topSongs.drop(1).take(3).forEachIndexed { idx, song ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${idx + 2}. ${song.title}",
                        color = OledTextPrimary,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = song.artist,
                        color = OledTextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${song.playCount.coerceAtLeast(1)}",
                    color = OledTextSecondary,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                )
            }
            HorizontalDivider(color = OledBorder, thickness = 0.6.dp)
        }
    }
}

@Composable
private fun WrappedStreakSlide(data: WrappedDeckData, accent: Color) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = "LISTENING STREAK",
                color = accent,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                ),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "${data.currentStreakDays} day${if (data.currentStreakDays == 1) "" else "s"}",
            color = OledTextPrimary,
            fontSize = 58.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-1.6).sp,
        )
        Text(
            text = "Best streak: ${data.longestStreakDays} days  •  Peak window: ${data.peakWindowLabel}",
            color = OledTextSecondary,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(32.dp))
        Text(
            text = "LAST 7 DAYS",
            color = OledTextTertiary,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
            ),
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            data.lastSevenDaysActive.forEach { (dayLabel, active) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) accent else OledCard)
                            .then(
                                if (active) Modifier else Modifier
                                    .padding(0.dp),
                            ),
                    ) {
                        if (!active) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.Transparent,
                                border = BorderStroke(1.dp, OledBorder),
                                modifier = Modifier.fillMaxSize(),
                            ) {}
                        }
                    }
                    Text(
                        text = dayLabel,
                        color = if (active) OledTextPrimary else OledTextTertiary,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

@Composable
private fun WrappedShareSlide(
    data: WrappedDeckData,
    accentColor: Color,
    isSharing: Boolean,
    onShare: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = OledCard,
            border = BorderStroke(1.dp, OledBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "ONECRAFT  •  ${data.rangeBadge}",
                    color = OledTextTertiary,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                    ),
                )
                Text(
                    text = "${data.totalMinutes} min",
                    color = OledTextPrimary,
                    fontSize = 46.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-1.5).sp,
                )
                HorizontalDivider(color = OledBorder, thickness = 1.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    OledStatBlock("TOP ARTIST", data.topArtists.firstOrNull()?.first ?: "—", compact = true)
                    OledStatBlock("STREAK", "${data.currentStreakDays}d", compact = true)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    OledStatBlock("PLAYS", data.totalPlays.toString(), compact = true)
                    OledStatBlock("PEAK", data.peakWindowLabel, compact = true)
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        Button(
            onClick = onShare,
            enabled = !isSharing,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = OledBlack,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .testTag("wrapped_deck_share_btn"),
        ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isSharing) "Rendering poster…" else "Share Minimal OLED Poster",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
        }
    }
}

@Composable
private fun OledStatBlock(label: String, value: String, compact: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            color = OledTextTertiary,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            ),
        )
        Text(
            text = value,
            color = OledTextPrimary,
            fontSize = if (compact) 18.sp else 28.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

suspend fun shareWrappedOledPoster(context: Context, data: WrappedDeckData) {
    val file = withContext(Dispatchers.IO) {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(android.graphics.Color.BLACK)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF27272A.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0C0C0F.toInt()
            style = Paint.Style.FILL
        }
        val rect = RectF(72f, 88f, w - 72f, h - 88f)
        canvas.drawRoundRect(rect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(rect, 36f, 36f, borderPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF71717A.toInt()
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 112f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFA1A1AA.toInt()
            textSize = 32f
        }

        val x = 136f
        canvas.drawText("ONECRAFT WRAPPED  •  ${data.rangeBadge}", x, 200f, labelPaint)
        canvas.drawText("${data.totalMinutes} min", x, 355f, titlePaint)
        canvas.drawText("${data.totalPlays} plays across ${data.uniqueTracks} tracks", x, 420f, subPaint)

        canvas.drawLine(x, 488f, w - x, 488f, borderPaint)

        canvas.drawText("TOP ARTIST", x, 565f, labelPaint)
        canvas.drawText(data.topArtists.firstOrNull()?.first?.take(28) ?: "—", x, 628f, valuePaint)

        canvas.drawText("MOST PLAYED TRACK", x, 728f, labelPaint)
        canvas.drawText(data.topSongs.firstOrNull()?.title?.take(28) ?: "—", x, 791f, valuePaint)

        canvas.drawLine(x, 875f, w - x, 875f, borderPaint)

        canvas.drawText("STREAK", x, 955f, labelPaint)
        canvas.drawText("${data.currentStreakDays} days (best ${data.longestStreakDays}d)", x, 1018f, valuePaint)

        canvas.drawText("PEAK WINDOW", x, 1118f, labelPaint)
        canvas.drawText(data.peakWindowLabel, x, 1181f, valuePaint)

        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(exportsDir, "onecraft_wrapped_oled.png")
        FileOutputStream(outFile).use { fos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        bmp.recycle()
        outFile
    }

    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "My OneCraft Wrapped (${data.rangeBadge})")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Wrapped Poster"))
    }
}
