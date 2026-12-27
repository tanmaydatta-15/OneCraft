/*
 * OneCraft — Flow-Style Landscape Player Settings Side Drawer
 * UI layout adapted from Flow (https://github.com/Flow-Tube/Flow, commit
 * 59398518a648a69a582bc29d236fc75fda755a65), licensed under GPL-3.0-only.
 * Modified for OneCraft (2026-12-26): removed SponsorBlock and PlayOnButton,
 * wired strictly to OneCraft's Media3 ExoPlayer and AppSettings.
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.tanmaydatta.onecraft.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tanmaydatta.onecraft.ui.component.formatDuration

internal data class DrawerTrackOption(
    val id: String,
    val label: String,
    val isSelected: Boolean,
)

internal enum class DrawerCaptionSize(val label: String, val scaleSp: Float) {
    SMALL("Small", 13f),
    MEDIUM("Medium", 15f),
    LARGE("Large", 18f),
}

/**
 * Side-drawer Player Settings sheet styled after Flow: keeps the video visible on
 * the left and groups controls into rounded Material 3 cards on the right.
 */
@Composable
internal fun PlayerSettingsSideDrawer(
    visible: Boolean,
    playbackSpeed: Float,
    loopVideo: Boolean,
    autoplayNext: Boolean,
    audioTracks: List<DrawerTrackOption>,
    captionsEnabled: Boolean,
    captionSize: DrawerCaptionSize,
    captionHighContrastBg: Boolean,
    sleepTimerLabel: String,
    sleepTimerOptions: List<String>,
    selectedSleepTimerLabel: String,
    skipSilenceEnabled: Boolean,
    normalizeVolumeEnabled: Boolean,
    statsSummary: String,
    onSelectSpeed: (Float) -> Unit,
    onToggleLoop: (Boolean) -> Unit,
    onToggleAutoplay: (Boolean) -> Unit,
    onSelectAudioTrack: (DrawerTrackOption) -> Unit,
    onPickSubtitleFile: () -> Unit,
    onDisableSubtitles: () -> Unit,
    onSelectCaptionSize: (DrawerCaptionSize) -> Unit,
    onToggleCaptionBg: (Boolean) -> Unit,
    onEnterPip: () -> Unit,
    onSelectSleepTimer: (String) -> Unit,
    onOpenEqualizer: () -> Unit,
    onToggleSkipSilence: (Boolean) -> Unit,
    onToggleNormalizeVolume: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var showStats by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.40f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInHorizontally { it },
                exit = slideOutHorizontally { it },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .widthIn(min = 290.dp, max = 380.dp)
                    .fillMaxWidth(0.46f),
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .testTag("player_settings_side_drawer"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Player Settings",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("player_settings_close_btn"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close player settings",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // Playback
                            DrawerSectionCard("Playback") {
                                DrawerLabelRow(Icons.Rounded.Speed, "Playback Speed")
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                                ) {
                                    items(listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)) { speed ->
                                        val label = if (speed == 1.0f) "1x" else "${speed}x"
                                        FilterChip(
                                            selected = kotlin.math.abs(playbackSpeed - speed) < 0.01f,
                                            onClick = { onSelectSpeed(speed) },
                                            label = { Text(label) },
                                            modifier = Modifier.minimumInteractiveComponentSize(),
                                        )
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                DrawerToggleRow(
                                    icon = Icons.Rounded.Repeat,
                                    title = "Loop video",
                                    checked = loopVideo,
                                    onCheckedChange = onToggleLoop,
                                )
                                DrawerToggleRow(
                                    icon = Icons.Rounded.AutoMode,
                                    title = "Auto-play Next Video",
                                    checked = autoplayNext,
                                    onCheckedChange = onToggleAutoplay,
                                )
                            }

                            // Audio Track (only shown when multi-track)
                            if (audioTracks.size > 1) {
                                DrawerSectionCard("Audio Settings") {
                                    audioTracks.forEach { option ->
                                        FilterChip(
                                            selected = option.isSelected,
                                            onClick = { onSelectAudioTrack(option) },
                                            label = { Text(option.label) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .minimumInteractiveComponentSize(),
                                        )
                                    }
                                }
                            }

                            // Captions
                            DrawerSectionCard("Captions") {
                                DrawerLabelRow(Icons.Rounded.Subtitles, "Subtitles")
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 4.dp),
                                ) {
                                    FilterChip(
                                        selected = !captionsEnabled,
                                        onClick = onDisableSubtitles,
                                        label = { Text("Off") },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    )
                                    FilterChip(
                                        selected = captionsEnabled,
                                        onClick = onPickSubtitleFile,
                                        label = { Text("Pick .srt / .vtt") },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    )
                                }
                                Text(
                                    text = "Subtitle Style",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(vertical = 4.dp),
                                ) {
                                    DrawerCaptionSize.entries.forEach { sz ->
                                        FilterChip(
                                            selected = captionSize == sz,
                                            onClick = { onSelectCaptionSize(sz) },
                                            label = { Text(sz.label) },
                                            modifier = Modifier.minimumInteractiveComponentSize(),
                                        )
                                    }
                                }
                                DrawerToggleRow(
                                    icon = Icons.Rounded.Subtitles,
                                    title = "Dark caption box",
                                    checked = captionHighContrastBg,
                                    onCheckedChange = onToggleCaptionBg,
                                )
                            }

                            // Overlay Controls
                            DrawerSectionCard("Overlay Controls") {
                                DrawerActionRow(
                                    icon = Icons.Rounded.PictureInPictureAlt,
                                    title = "Picture-in-Picture",
                                    value = "Open",
                                    onClick = {
                                        onDismiss()
                                        onEnterPip()
                                    },
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                DrawerLabelRow(Icons.Rounded.Bedtime, "Sleep Timer · $sleepTimerLabel")
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 4.dp),
                                ) {
                                    items(sleepTimerOptions) { label ->
                                        FilterChip(
                                            selected = selectedSleepTimerLabel == label,
                                            onClick = { onSelectSleepTimer(label) },
                                            label = { Text(label) },
                                            modifier = Modifier.minimumInteractiveComponentSize(),
                                        )
                                    }
                                }
                            }

                            // Audio Effects
                            DrawerSectionCard("Audio Effects") {
                                DrawerActionRow(
                                    icon = Icons.Rounded.Equalizer,
                                    title = "Equalizer",
                                    value = "Adjust",
                                    onClick = onOpenEqualizer,
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                DrawerToggleRow(
                                    icon = Icons.Rounded.GraphicEq,
                                    title = "Skip Silence",
                                    checked = skipSilenceEnabled,
                                    onCheckedChange = onToggleSkipSilence,
                                )
                                DrawerToggleRow(
                                    icon = Icons.Rounded.VolumeUp,
                                    title = "Normalize volume",
                                    checked = normalizeVolumeEnabled,
                                    onCheckedChange = onToggleNormalizeVolume,
                                )
                            }

                            // Display
                            DrawerSectionCard("Display") {
                                DrawerActionRow(
                                    icon = Icons.Rounded.Info,
                                    title = "Stats for nerds",
                                    value = if (showStats) "Hide" else "Show",
                                    onClick = { showStats = !showStats },
                                )
                                if (showStats) {
                                    Text(
                                        text = statsSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            content()
        }
    }
}

@Composable
private fun DrawerLabelRow(icon: ImageVector, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(vertical = 4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun DrawerToggleRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun DrawerActionRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

internal fun buildStatsForNerdsText(
    resolutionLabel: String,
    codecLabel: String,
    containerLabel: String,
    positionMs: Long,
    durationMs: Long,
    sizeBytes: Long,
    speed: Float,
): String = buildString {
    appendLine("Resolution: $resolutionLabel")
    appendLine("Codec / Container: $codecLabel · ${containerLabel.ifBlank { "Local" }}")
    appendLine("Position: ${formatDuration(positionMs)} / ${formatDuration(durationMs)}")
    appendLine("Speed: ${speed}x")
    if (sizeBytes > 0L) appendLine("File size: ${formatFileSizeCompact(sizeBytes)}")
}.trim()
