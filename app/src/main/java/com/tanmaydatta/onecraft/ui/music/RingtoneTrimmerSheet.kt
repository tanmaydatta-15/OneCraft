/*
 * OneCraft — Audio Trim & Fade Ringtone Modal Sheet
 */
package com.tanmaydatta.onecraft.ui.music

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.tanmaydatta.onecraft.audio.AudioTrimmer
import com.tanmaydatta.onecraft.audio.TrimExportResult
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.ui.components.rememberHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun formatTrimTime(sec: Float): String {
    val total = sec.toInt().coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}

@Composable
fun RingtoneTrimmerSheet(
    tracks: List<MediaTrack>,
    initialTrack: MediaTrack? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    BackHandler(onBack = onDismiss)

    val audioTracks = remember(tracks) {
        tracks.filter {
            it.mediaType == MediaType.AUDIO &&
                (it.uriString.startsWith("content://") || it.uriString.startsWith("file://"))
        }
    }

    var selectedTrack by remember(audioTracks, initialTrack) {
        mutableStateOf(
            initialTrack?.takeIf { it.mediaType == MediaType.AUDIO }
                ?: audioTracks.firstOrNull(),
        )
    }

    val totalSec = remember(selectedTrack) {
        ((selectedTrack?.durationMs ?: 30_000L) / 1000f).coerceAtLeast(5f)
    }
    var range by remember(selectedTrack) {
        mutableStateOf(0f..totalSec.coerceAtMost(30f))
    }
    var fadeIn by remember { mutableStateOf(true) }
    var fadeOut by remember { mutableStateOf(true) }
    var isExporting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var lastResult by remember { mutableStateOf<TrimExportResult?>(null) }

    fun runExport(saveToRingtones: Boolean, shareAfter: Boolean) {
        val track = selectedTrack ?: return
        if (isExporting) return
        haptics.press()
        isExporting = true
        statusMessage = null
        val startMs = (range.start * 1000f).toLong().coerceAtLeast(0L)
        val endMs = (range.endInclusive * 1000f).toLong().coerceAtLeast(startMs + 1000L)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AudioTrimmer.trimAudio(
                    context = context,
                    sourceUri = Uri.parse(track.uriString),
                    baseName = track.title,
                    startMs = startMs,
                    endMs = endMs,
                    fadeInMs = if (fadeIn) 2000L else 0L,
                    fadeOutMs = if (fadeOut) 2000L else 0L,
                    saveToRingtones = saveToRingtones,
                )
            }
            isExporting = false
            result.onSuccess { exported ->
                lastResult = exported
                statusMessage = if (exported.savedAsRingtone) {
                    "Saved ${exported.displayName} to Ringtones/OneCraft"
                } else {
                    "Exported ${exported.displayName}"
                }
                if (shareAfter) {
                    runCatching {
                        val shareUri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            exported.file,
                        )
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = exported.mimeType
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Audio Clip"))
                    }
                }
            }.onFailure { err ->
                statusMessage = err.message ?: "Unable to trim this file."
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoxPalette.Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("ringtone_trimmer_sheet"),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(VoxPalette.AccentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCut,
                            contentDescription = null,
                            tint = VoxPalette.Accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "Trim & Ringtone",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = VoxPalette.TextPrimary,
                        )
                        Text(
                            text = "Cut clips & add smooth fades offline",
                            style = MaterialTheme.typography.bodySmall,
                            color = VoxPalette.TextSecondary,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .testTag("ringtone_trimmer_close")
                        .semantics { contentDescription = "Close audio trimmer" },
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null, tint = VoxPalette.TextPrimary)
                }
            }

            HorizontalDivider(color = VoxPalette.Divider, thickness = 0.6.dp)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item { Spacer(Modifier.height(4.dp)) }

                selectedTrack?.let { current ->
                    item(key = "trim_editor") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = VoxPalette.Card,
                            border = BorderStroke(0.6.dp, VoxPalette.Divider),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Text(
                                    text = current.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = VoxPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${formatTrimTime(range.start)}  →  ${formatTrimTime(range.endInclusive)}  (${formatTrimTime(range.endInclusive - range.start)} clip)",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum",
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = VoxPalette.Accent,
                                )
                                RangeSlider(
                                    value = range,
                                    onValueChange = { next ->
                                        val minGap = 1f
                                        if (next.endInclusive - next.start >= minGap) {
                                            range = next
                                        }
                                    },
                                    valueRange = 0f..totalSec,
                                    modifier = Modifier.testTag("ringtone_range_slider"),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    listOf("15s" to 15f, "30s" to 30f, "45s" to 45f, "Full" to totalSec).forEach { (label, len) ->
                                        val targetEnd = (range.start + len).coerceAtMost(totalSec)
                                        val selected = kotlin.math.abs((range.endInclusive - range.start) - len) < 0.8f
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                haptics.tick()
                                                range = if (label == "Full") 0f..totalSec else range.start..targetEnd
                                            },
                                            label = { Text(label) },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        )
                                    }
                                }
                                HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Fade In (2s)", color = VoxPalette.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = fadeIn,
                                        onCheckedChange = { fadeIn = it },
                                        modifier = Modifier.testTag("ringtone_fade_in_switch"),
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Fade Out (2s)", color = VoxPalette.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = fadeOut,
                                        onCheckedChange = { fadeOut = it },
                                        modifier = Modifier.testTag("ringtone_fade_out_switch"),
                                    )
                                }
                                statusMessage?.let { msg ->
                                    Text(
                                        text = msg,
                                        color = if (lastResult != null) VoxPalette.Accent else MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Button(
                                        onClick = { runExport(saveToRingtones = true, shareAfter = false) },
                                        enabled = !isExporting,
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VoxPalette.Accent,
                                            contentColor = VoxPalette.OnAccent,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("ringtone_save_btn"),
                                    ) {
                                        if (isExporting) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = VoxPalette.OnAccent,
                                            )
                                        } else {
                                            Icon(Icons.Rounded.NotificationsActive, null, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text("Save Ringtone", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { runExport(saveToRingtones = false, shareAfter = true) },
                                        enabled = !isExporting,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("ringtone_share_btn"),
                                    ) {
                                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Share")
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "trim_pick_header") {
                    Text(
                        text = "Choose a local track (${audioTracks.size})",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = VoxPalette.TextSecondary,
                    )
                }

                if (audioTracks.isEmpty()) {
                    item(key = "trim_empty") {
                        Text(
                            text = "No local audio files found on this device yet.",
                            color = VoxPalette.TextSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    items(audioTracks, key = { it.id }) { track ->
                        val active = track.id == selectedTrack?.id
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) VoxPalette.AccentSoft else VoxPalette.Card,
                            border = BorderStroke(
                                0.6.dp,
                                if (active) VoxPalette.Accent.copy(alpha = 0.6f) else VoxPalette.Divider,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    haptics.tick()
                                    selectedTrack = track
                                    statusMessage = null
                                }
                                .testTag("ringtone_track_${track.id}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = if (active) VoxPalette.Accent else VoxPalette.TextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        color = VoxPalette.TextPrimary,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${track.artist}  •  ${formatTrimTime((track.durationMs / 1000f))}",
                                        color = VoxPalette.TextSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}
