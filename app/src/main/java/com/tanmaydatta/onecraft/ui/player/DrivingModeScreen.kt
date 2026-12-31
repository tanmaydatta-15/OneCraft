/*
 * OneCraft — Simplified High-Contrast Bluetooth Driving Mode
 * OLED-friendly full-screen player with oversized controls, keep-awake,
 * live Bluetooth/audio output indicator, and crisp haptic feedback.
 */
package com.tanmaydatta.onecraft.ui.player

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.Visualizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import kotlin.math.hypot
import com.tanmaydatta.onecraft.playback.OneCraftMediaSessionService
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.playback.PlaybackUiState
import com.tanmaydatta.onecraft.ui.components.Haptics
import com.tanmaydatta.onecraft.ui.components.rememberHaptics

private data class AudioOutputBadge(
    val label: String,
    val icon: ImageVector,
    val isBluetooth: Boolean,
)

private fun resolveAudioOutput(context: Context): AudioOutputBadge {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        ?: return AudioOutputBadge("Phone Speaker", Icons.Rounded.Speaker, false)
    val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val bluetooth = devices.firstOrNull { device ->
        device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
    }
    if (bluetooth != null) {
        val name = bluetooth.productName?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
        return AudioOutputBadge(name, Icons.Rounded.BluetoothAudio, true)
    }
    val wired = devices.firstOrNull { device ->
        device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_USB_DEVICE
    }
    if (wired != null) {
        val name = wired.productName?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "Headphones"
        return AudioOutputBadge(name, Icons.Rounded.Headphones, false)
    }
    return AudioOutputBadge("Phone Speaker", Icons.Rounded.Speaker, false)
}

private fun formatDriveTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

@Composable
fun DrivingModeScreen(
    playbackState: PlaybackUiState,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleLike: (MediaTrack) -> Unit,
    onToggleShuffle: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val haptics = rememberHaptics()

    BackHandler(onBack = onDismiss)

    // Keep display awake while Driving Mode is visible
    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    var outputBadge by remember { mutableStateOf(resolveAudioOutput(context)) }
    DisposableEffect(context) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                outputBadge = resolveAudioOutput(context)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                outputBadge = resolveAudioOutput(context)
            }
        }
        audioManager?.registerAudioDeviceCallback(callback, null)
        onDispose {
            audioManager?.unregisterAudioDeviceCallback(callback)
        }
    }

    val track = playbackState.currentTrack
    val accent = MaterialTheme.colorScheme.primary
    val duration = playbackState.durationMs.coerceAtLeast(1L)
    val progress = (playbackState.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasAudioPerm = granted
    }
    var fftLevels by remember { mutableStateOf(FloatArray(20)) }
    val audioSessionId = OneCraftMediaSessionService.currentAudioSessionId()
    DisposableEffect(hasAudioPerm, playbackState.isPlaying, audioSessionId) {
        if (!hasAudioPerm || !playbackState.isPlaying || audioSessionId <= 0) {
            fftLevels = FloatArray(20)
            return@DisposableEffect onDispose {}
        }
        val visualizer = runCatching {
            Visualizer(audioSessionId).apply {
                captureSize = Visualizer.getCaptureSizeRange()[0].coerceAtLeast(128)
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit
                        override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                            if (fft == null || fft.size < 4) return
                            val bars = 20
                            val next = FloatArray(bars)
                            val bins = (fft.size / 2).coerceAtLeast(1)
                            val step = (bins / bars).coerceAtLeast(1)
                            for (i in 0 until bars) {
                                val idx = (i * step + 1).coerceAtMost(bins - 1)
                                val r = fft.getOrNull(idx * 2)?.toFloat() ?: 0f
                                val im = fft.getOrNull(idx * 2 + 1)?.toFloat() ?: 0f
                                val mag = hypot(r, im) / 96f
                                next[i] = mag.coerceIn(0.06f, 1f)
                            }
                            fftLevels = next
                        }
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    false,
                    true,
                )
                enabled = true
            }
        }.getOrNull()
        onDispose {
            runCatching {
                visualizer?.enabled = false
                visualizer?.release()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF0A0A0D),
                        Color.Black,
                        Color.Black,
                    ),
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("driving_mode_screen"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top bar: Bluetooth output pill + Exit button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (outputBadge.isBluetooth) Color(0xFF0E2A47) else Color(0xFF18181D),
                    border = BorderStroke(
                        1.dp,
                        if (outputBadge.isBluetooth) Color(0xFF4DA3FF).copy(alpha = 0.65f)
                        else Color.White.copy(alpha = 0.18f),
                    ),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(min = 52.dp)
                        .semantics { contentDescription = "Audio output: ${outputBadge.label}" },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = outputBadge.icon,
                            contentDescription = null,
                            tint = if (outputBadge.isBluetooth) Color(0xFF64B5FF) else Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = outputBadge.label,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Surface(
                    onClick = {
                        haptics.tick()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFF1E1E24),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag("driving_mode_exit")
                        .semantics { contentDescription = "Exit driving mode" },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = "Exit",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }

            // Center artwork + huge track info + high-contrast progress bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xFF15151A),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.size(168.dp),
                ) {
                    if (track?.artworkUriString.isNullOrBlank()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(64.dp),
                            )
                        }
                    } else {
                        AsyncImage(
                            model = track?.artworkUriString,
                            contentDescription = track?.title?.let { "Artwork for $it" } ?: "Album artwork",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                Spacer(Modifier.height(26.dp))

                Text(
                    text = track?.title ?: "Nothing playing",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = track?.artist ?: "Pick music to start driving mode",
                    color = Color(0xFFB5B5C0),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(18.dp))

                if (hasAudioPerm) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .testTag("driving_mode_visualizer")
                            .semantics { contentDescription = "Live audio waveform visualizer" },
                    ) {
                        val bars = fftLevels.size.coerceAtLeast(1)
                        val gap = 6.dp.toPx()
                        val barW = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(4f)
                        for (i in 0 until bars) {
                            val amp = if (playbackState.isPlaying) fftLevels[i] else 0.08f
                            val barH = (size.height * amp).coerceAtLeast(5.dp.toPx())
                            val x = i * (barW + gap)
                            val y = (size.height - barH) / 2f
                            drawRoundRect(
                                color = if (playbackState.isPlaying) accent else Color.White.copy(alpha = 0.25f),
                                topLeft = Offset(x, y),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                            )
                        }
                    }
                } else {
                    Surface(
                        onClick = { audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF15151A),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("driving_mode_enable_visualizer")
                            .semantics { contentDescription = "Enable live audio waveform visualizer" },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Enable Live Waveform",
                                color = Color(0xFFD4D4D8),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                LinearProgressIndicator(
                    progress = { progress },
                    color = accent,
                    trackColor = Color.White.copy(alpha = 0.16f),
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp)),
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formatDriveTime(playbackState.positionMs),
                        color = Color(0xFFB5B5C0),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                    Text(
                        text = formatDriveTime(playbackState.durationMs),
                        color = Color(0xFFB5B5C0),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
            }

            // Bottom giant controls
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = {
                            haptics.tick()
                            onSkipPrevious()
                        },
                        enabled = track != null,
                        shape = RoundedCornerShape(28.dp),
                        color = Color(0xFF1A1A20),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier
                            .size(width = 86.dp, height = 86.dp)
                            .testTag("driving_mode_prev")
                            .semantics { contentDescription = "Previous track" },
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            haptics.pattern(
                                if (playbackState.isPlaying) Haptics.Pattern.PAUSE else Haptics.Pattern.PLAY,
                            )
                            onTogglePlayPause()
                        },
                        enabled = track != null,
                        shape = CircleShape,
                        color = if (track != null) Color.White else Color(0xFF32323A),
                        modifier = Modifier
                            .size(116.dp)
                            .testTag("driving_mode_play_pause")
                            .semantics {
                                contentDescription = if (playbackState.isPlaying) "Pause playback" else "Resume playback"
                            },
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(62.dp),
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            haptics.tick()
                            onSkipNext()
                        },
                        enabled = track != null,
                        shape = RoundedCornerShape(28.dp),
                        color = Color(0xFF1A1A20),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier
                            .size(width = 86.dp, height = 86.dp)
                            .testTag("driving_mode_next")
                            .semantics { contentDescription = "Next track" },
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }
                }

                // Secondary large-target actions: Like & Shuffle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val liked = track?.isLiked == true
                    Surface(
                        onClick = {
                            if (track != null) {
                                if (liked) haptics.tick() else haptics.pattern(Haptics.Pattern.LIKE)
                                onToggleLike(track)
                            }
                        },
                        enabled = track != null,
                        shape = RoundedCornerShape(22.dp),
                        color = if (liked) Color(0xFF3A101B) else Color(0xFF18181D),
                        border = BorderStroke(
                            1.dp,
                            if (liked) Color(0xFFFF4D6D).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.16f),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 64.dp)
                            .testTag("driving_mode_like")
                            .semantics {
                                contentDescription = if (liked) "Remove from liked songs" else "Save to liked songs"
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = null,
                                tint = if (liked) Color(0xFFFF4D6D) else Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (liked) "Liked" else "Like",
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }

                    val shuffleOn = playbackState.shuffleEnabled
                    Surface(
                        onClick = {
                            haptics.pattern(Haptics.Pattern.SHUFFLE)
                            onToggleShuffle()
                        },
                        enabled = track != null,
                        shape = RoundedCornerShape(22.dp),
                        color = if (shuffleOn) accent.copy(alpha = 0.24f) else Color(0xFF18181D),
                        border = BorderStroke(
                            1.dp,
                            if (shuffleOn) accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.16f),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 64.dp)
                            .testTag("driving_mode_shuffle")
                            .semantics {
                                contentDescription = if (shuffleOn) "Disable shuffle" else "Enable shuffle"
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = null,
                                tint = if (shuffleOn) accent else Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (shuffleOn) "Shuffle On" else "Shuffle",
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }
                }
            }
        }
    }
}
