package com.tanmaydatta.onecraft.ui.music

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.tanmaydatta.onecraft.audio.VoiceMemoRecorder
import com.tanmaydatta.onecraft.ui.theme.TabularMonoTextStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MemoState { IDLE, RECORDING, PAUSED, REVIEW }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceMemoRecorderSheet(
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember(context) { VoiceMemoRecorder(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (!granted) {
            onShowMessage("Microphone permission is required to record voice memos.")
        }
    }

    var state by remember { mutableStateOf(MemoState.IDLE) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var latestLevel by remember { mutableFloatStateOf(0f) }
    val levelBars = remember { mutableStateListOf<Float>() }
    var recordedFile by remember { mutableStateOf<File?>(null) }
    var savedFile by remember { mutableStateOf<File?>(null) }
    var memoTitle by remember {
        mutableStateOf("Memo ${SimpleDateFormat("MMM d HHmm", Locale.US).format(Date())}")
    }
    var isSaving by remember { mutableStateOf(false) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun releasePreview() {
        runCatching {
            previewPlayer?.stop()
            previewPlayer?.release()
        }
        previewPlayer = null
        isPreviewPlaying = false
    }

    DisposableEffect(Unit) {
        onDispose {
            releasePreview()
            recorder.stopSilently()
        }
    }

    LaunchedEffect(state) {
        while (state == MemoState.RECORDING) {
            delay(80L)
            elapsedMs += 80L
            val amp = recorder.maxAmplitudeNormalized()
            latestLevel = amp
            levelBars.add(amp)
            if (levelBars.size > 44) {
                levelBars.removeAt(0)
            }
        }
    }

    fun startRecording() {
        releasePreview()
        runCatching {
            recordedFile = null
            savedFile = null
            levelBars.clear()
            elapsedMs = 0L
            memoTitle = "Memo ${SimpleDateFormat("MMM d HHmm", Locale.US).format(Date())}"
            recorder.start()
            state = MemoState.RECORDING
        }.onFailure { err ->
            onShowMessage("Could not start recording: ${err.localizedMessage ?: "mic busy"}")
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    ModalBottomSheet(
        onDismissRequest = {
            releasePreview()
            if (state == MemoState.RECORDING || state == MemoState.PAUSED) {
                recorder.discard()
            }
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag("voice_memo_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Voice Memo",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = when (state) {
                            MemoState.IDLE -> "Record AAC/M4A directly to Music/OneCraft Memos"
                            MemoState.RECORDING -> "Recording live from microphone…"
                            MemoState.PAUSED -> "Paused"
                            MemoState.REVIEW -> "Preview, save or share your memo"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = {
                    releasePreview()
                    if (state == MemoState.RECORDING || state == MemoState.PAUSED) recorder.discard()
                    onDismiss()
                }) {
                    Text("Close")
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = formatElapsed(elapsedMs),
                        style = TabularMonoTextStyle.copy(
                            fontSize = MaterialTheme.typography.headlineLarge.fontSize,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (state == MemoState.RECORDING) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        val barCount = 44
                        val gap = 4.dp.toPx()
                        val barWidth = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(2f)
                        val centerY = size.height / 2f
                        for (i in 0 until barCount) {
                            val amp = levelBars.getOrNull(i) ?: 0f
                            val h = (amp * size.height * 0.92f).coerceAtLeast(4.dp.toPx())
                            drawRoundRect(
                                color = if (amp > 0.02f) primaryColor else trackColor,
                                topLeft = Offset(i * (barWidth + gap), centerY - h / 2f),
                                size = Size(barWidth, h),
                                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                            )
                        }
                    }
                    if (state == MemoState.RECORDING) {
                        Text(
                            text = "Input level ${(latestLevel * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (!hasMicPermission) {
                Button(
                    onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("voice_memo_grant_mic_btn"),
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Allow Microphone Access")
                }
            } else {
                when (state) {
                    MemoState.IDLE -> {
                        Button(
                            onClick = { startRecording() },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("voice_memo_start_btn"),
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Start Recording")
                        }
                    }
                    MemoState.RECORDING, MemoState.PAUSED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    if (state == MemoState.RECORDING) {
                                        if (recorder.pause()) state = MemoState.PAUSED
                                    } else {
                                        if (recorder.resume()) state = MemoState.RECORDING
                                    }
                                },
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("voice_memo_pause_resume_btn"),
                            ) {
                                Icon(
                                    imageVector = if (state == MemoState.RECORDING) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (state == MemoState.RECORDING) "Pause" else "Resume")
                            }
                            Button(
                                onClick = {
                                    val file = recorder.stop()
                                    if (file != null) {
                                        recordedFile = file
                                        state = MemoState.REVIEW
                                    } else {
                                        state = MemoState.IDLE
                                        onShowMessage("Recording was empty.")
                                    }
                                },
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("voice_memo_stop_btn"),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Stop")
                            }
                        }
                    }
                    MemoState.REVIEW -> {
                        OutlinedTextField(
                            value = memoTitle,
                            onValueChange = { memoTitle = it },
                            label = { Text("Memo name") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    val target = savedFile ?: recordedFile ?: return@FilledTonalButton
                                    if (isPreviewPlaying) {
                                        releasePreview()
                                    } else {
                                        runCatching {
                                            val mp = MediaPlayer().apply {
                                                setDataSource(target.absolutePath)
                                                setOnCompletionListener { releasePreview() }
                                                prepare()
                                                start()
                                            }
                                            previewPlayer = mp
                                            isPreviewPlaying = true
                                        }.onFailure {
                                            onShowMessage("Unable to play recording.")
                                        }
                                    }
                                },
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("voice_memo_play_btn"),
                            ) {
                                Icon(
                                    imageVector = if (isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPreviewPlaying) "Pause" else "Play")
                            }
                            OutlinedButton(
                                onClick = {
                                    val target = savedFile ?: recordedFile ?: return@OutlinedButton
                                    runCatching { VoiceMemoRecorder.shareFile(context, target) }
                                        .onFailure { onShowMessage("Share failed.") }
                                },
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("voice_memo_share_btn"),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                onClick = {
                                    releasePreview()
                                    recorder.discard()
                                    recordedFile = null
                                    savedFile = null
                                    elapsedMs = 0L
                                    levelBars.clear()
                                    state = MemoState.IDLE
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Discard")
                            }
                            Button(
                                onClick = {
                                    val file = recordedFile ?: return@Button
                                    if (isSaving) return@Button
                                    isSaving = true
                                    scope.launch {
                                        val res = VoiceMemoRecorder.saveToDeviceLibrary(context, file, memoTitle)
                                        savedFile = res.file
                                        isSaving = false
                                        onShowMessage("Saved ${res.displayName} to Music/OneCraft Memos")
                                    }
                                },
                                enabled = !isSaving && savedFile == null,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("voice_memo_save_btn"),
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (savedFile != null) "Saved" else if (isSaving) "Saving…" else "Save to Device")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatElapsed(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
