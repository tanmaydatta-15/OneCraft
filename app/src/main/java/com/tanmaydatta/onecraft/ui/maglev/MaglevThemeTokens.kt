/*
 * Visual palette adapted from Kaos599/Maglev dark neon design language.
 */
package com.tanmaydatta.onecraft.ui.maglev

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object MaglevColors {
    val Background = Color(0xFF0A0B0E)
    val Card = Color(0xFF14161D)
    val CardElevated = Color(0xFF1B1E28)
    val Border = Color(0xFF232734)
    val Cyan = Color(0xFF00D4FF)
    val CyanSoft = Color(0x2600D4FF)
    val Lime = Color(0xFFCCFF00)
    val LimeSoft = Color(0x24CCFF00)
    val Amber = Color(0xFFFFB020)
    val AmberSoft = Color(0x26FFB020)
    val Error = Color(0xFFFF5A5F)
    val ErrorSoft = Color(0x26FF5A5F)
    val TextPrimary = Color(0xFFF4F6FA)
    val TextSecondary = Color(0xFF8E95A9)
    val TextMuted = Color(0xFF646B80)
    val OnAccent = Color(0xFF0A0B0E)
}

@Composable
fun MaglevProgressBar(
    progress: Float,
    color: Color,
    indeterminate: Boolean = false,
    height: Dp = 5.dp,
    modifier: Modifier = Modifier,
) {
    if (indeterminate) {
        LinearProgressIndicator(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .clip(CircleShape),
            color = color,
            trackColor = MaglevColors.Border,
            strokeCap = StrokeCap.Round,
        )
    } else {
        val clamped = progress.coerceIn(0f, 1f)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .clip(CircleShape)
                .background(MaglevColors.Border)
        ) {
            if (clamped > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clamped)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }
    }
}
