package com.tanmaydatta.onecraft.ui.music

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tanmaydatta.onecraft.playback.SleepTimer
import com.tanmaydatta.onecraft.ui.components.rememberHaptics
import kotlinx.coroutines.delay

/**
 * Compact frosted shortcut pill that surfaces the live Sleep Timer status
 * and opens the existing [com.tanmaydatta.onecraft.ui.player.SleepTimerDialog].
 */
@Composable
fun SleepTimerPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "sleep_timer_pill",
) {
    val state by SleepTimer.state.collectAsState()
    val haptics = rememberHaptics()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(state) {
        while (state is SleepTimer.State.At) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val isActive = state != SleepTimer.State.Off
    val label = when (val s = state) {
        SleepTimer.State.Off -> "Sleep"
        SleepTimer.State.EndOfTrack -> "End of song"
        is SleepTimer.State.At -> {
            val remainingSec = ((s.endsAtMs - nowMs) / 1000L).coerceAtLeast(0L)
            val mins = remainingSec / 60L
            val secs = remainingSec % 60L
            if (mins >= 1L) "${mins}m left" else "${secs}s left"
        }
    }

    Surface(
        onClick = {
            haptics.tick()
            onClick()
        },
        shape = CircleShape,
        color = if (isActive) VoxPalette.AccentSoft else VoxPalette.Card,
        border = BorderStroke(
            width = 0.7.dp,
            color = if (isActive) VoxPalette.Accent.copy(alpha = 0.55f) else VoxPalette.Divider,
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Bedtime,
                contentDescription = "Sleep timer",
                tint = if (isActive) VoxPalette.Accent else VoxPalette.TextSecondary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                ),
                color = if (isActive) VoxPalette.Accent else VoxPalette.TextPrimary,
                maxLines = 1,
            )
        }
    }
}
