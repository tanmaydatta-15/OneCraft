package com.tanmaydatta.onecraft.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanmaydatta.onecraft.data.settings.AppSettings
import com.tanmaydatta.onecraft.data.settings.ThemeMode
import com.tanmaydatta.onecraft.ui.components.EffectsTier
import com.tanmaydatta.onecraft.ui.components.GlassSheetStyle
import com.tanmaydatta.onecraft.ui.components.LiquidGlassStore
import com.tanmaydatta.onecraft.ui.components.MeeTunePlayerLayout
import com.tanmaydatta.onecraft.ui.components.ONE_CRAFT_ACCENT_SWATCHES
import com.tanmaydatta.onecraft.ui.components.PlayerDetailLevel
import com.tanmaydatta.onecraft.ui.music.VoxPalette

/**
 * Grouped rounded card (24dp radius) for "Tuned for your phone" / "Effects and feedback".
 */
@Composable
fun EffectsAndFeedbackCard(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs by LiquidGlassStore.state.collectAsState()
    val hw = remember(context) { LiquidGlassStore.readHardwareSnapshot(context) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = VoxPalette.Card,
        border = BorderStroke(0.5.dp, VoxPalette.Divider),
        modifier = modifier.fillMaxWidth().testTag("settings_effects_card"),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Effects and feedback",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = VoxPalette.TextPrimary,
                )
                Text(
                    text = "Tuned for your phone",
                    style = MaterialTheme.typography.bodySmall,
                    color = VoxPalette.TextSecondary,
                )
            }

            // Hardware summary row: RAM, CPU speed, Cores, Display Hz
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VoxPalette.CardHigh)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HardwareMetric("RAM", hw.ramGbLabel)
                HardwareMetric("CPU", hw.cpuSpeedLabel)
                HardwareMetric("Cores", hw.coresLabel)
                HardwareMetric("Display", hw.refreshHzLabel)
            }

            // 3 Tier cards: Full, Balanced, Light
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EffectsTier.entries.forEach { tier ->
                    val selected = prefs.tier == tier
                    Surface(
                        onClick = { LiquidGlassStore.applyTier(tier) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) VoxPalette.AccentSoft else VoxPalette.CardHigh,
                        border = BorderStroke(
                            width = if (selected) 1.25.dp else 0.5.dp,
                            color = if (selected) VoxPalette.Accent else VoxPalette.Divider,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("effects_tier_${tier.name.lowercase()}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = tier.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = VoxPalette.TextPrimary,
                                    )
                                    if (tier == EffectsTier.BALANCED) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(VoxPalette.Accent)
                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = "Recommended",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                                color = VoxPalette.OnAccent,
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = tier.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VoxPalette.TextSecondary,
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = VoxPalette.Accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)

            // Individual toggles
            GlassToggleItem("Frosted blur", "Real RenderEffect backdrop blur on API 31+", prefs.frostedBlur) { v ->
                LiquidGlassStore.update { it.copy(frostedBlur = v) }
            }
            GlassToggleItem("Liquid glass", "Specular lens & edge sheen on floating bars", prefs.liquidGlass) { v ->
                LiquidGlassStore.update { it.copy(liquidGlass = v) }
            }
            GlassToggleItem("Progress glow", "Ambient accent glow on playback sliders", prefs.progressGlow) { v ->
                LiquidGlassStore.update { it.copy(progressGlow = v) }
            }
            GlassToggleItem("Search glow", "Soft frosted accent highlight on Search", prefs.searchGlow) { v ->
                LiquidGlassStore.update { it.copy(searchGlow = v) }
            }
            GlassToggleItem("Red watched line on thumbnails", "Show playback progress along card bottoms", prefs.redWatchedLine) { v ->
                LiquidGlassStore.update { it.copy(redWatchedLine = v) }
            }
            GlassToggleItem("Icons on time pills", "Show small clock icon inside duration badges", prefs.iconsOnTimePills) { v ->
                LiquidGlassStore.update { it.copy(iconsOnTimePills = v) }
            }
            GlassToggleItem("Haptics", "Subtle tactile ticks on dock & player actions", prefs.hapticsEnabled) { v ->
                LiquidGlassStore.update { it.copy(hapticsEnabled = v) }
            }

            // Sheet style selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Sheet style",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = VoxPalette.TextPrimary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassSheetStyle.entries.forEach { style ->
                        val selected = prefs.sheetStyle == style
                        Surface(
                            onClick = { LiquidGlassStore.update { it.copy(sheetStyle = style) } },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) VoxPalette.TextPrimary else VoxPalette.CardHigh,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("sheet_style_${style.name.lowercase()}"),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                                Text(
                                    text = style.label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) VoxPalette.Bg else VoxPalette.TextPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Grouped rounded card (24dp radius) for "Make it yours":
 * Theme mode (System default / Light / Dark), 8 accent swatches, OG Mode, and MeeTune player preferences.
 */
@Composable
fun MakeItYoursCard(
    modifier: Modifier = Modifier,
) {
    val isDark = VoxPalette.IsDark
    val prefs by LiquidGlassStore.state.collectAsState()
    val theme by AppSettings.theme.collectAsState()

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = VoxPalette.Card,
        border = BorderStroke(0.5.dp, VoxPalette.Divider),
        modifier = modifier.fillMaxWidth().testTag("settings_make_it_yours_card"),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Make it yours",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = VoxPalette.TextPrimary,
                )
                Text(
                    text = "Theme mode, accent swatches & player style",
                    style = MaterialTheme.typography.bodySmall,
                    color = VoxPalette.TextSecondary,
                )
            }

            // 3 theme mode buttons: System default / Light / Dark
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    ThemeMode.SYSTEM to "System default",
                    ThemeMode.LIGHT to "Light",
                    ThemeMode.DARK to "Dark",
                ).forEach { (mode, label) ->
                    val selected = theme.mode == mode
                    Surface(
                        onClick = { AppSettings.updateTheme { it.copy(mode = mode) } },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) VoxPalette.TextPrimary else VoxPalette.CardHigh,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("theme_mode_${mode.name.lowercase()}"),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) VoxPalette.Bg else VoxPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // 8 circular accent swatches
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Accent color",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = VoxPalette.TextPrimary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ONE_CRAFT_ACCENT_SWATCHES.forEach { swatch ->
                        val selected = prefs.accentKey == swatch.key
                        val swatchColor = swatch.colorFor(isDark)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .border(
                                    width = if (selected) 2.5.dp else 0.dp,
                                    color = if (selected) VoxPalette.TextPrimary else Color.Transparent,
                                    shape = CircleShape,
                                )
                                .padding(3.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .clickable {
                                    LiquidGlassStore.update { it.copy(accentKey = swatch.key) }
                                    AppSettings.updateTheme {
                                        it.copy(seedColor = swatch.argbFor(isDark), dynamicColor = false)
                                    }
                                }
                                .testTag("accent_swatch_${swatch.key}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = swatch.label,
                                    tint = if (swatch.key == "pearl" && isDark) Color.Black else Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }

            // OG Mode toggle
            GlassToggleItem(
                title = "OG Mode",
                subtitle = "Classic sharp 0dp edge-to-edge cards, plain surfaces & zero blur",
                checked = prefs.ogMode,
            ) { v ->
                LiquidGlassStore.update { it.copy(ogMode = v) }
            }

            HorizontalDivider(color = VoxPalette.Divider, thickness = 0.5.dp)

            // MeeTune Player layout selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Player style",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = VoxPalette.TextPrimary,
                )
                MeeTunePlayerLayout.entries.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { layout ->
                            val selected = prefs.playerLayout == layout
                            Surface(
                                onClick = { LiquidGlassStore.update { it.copy(playerLayout = layout) } },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) VoxPalette.AccentSoft else VoxPalette.CardHigh,
                                border = BorderStroke(
                                    width = if (selected) 1.25.dp else 0.5.dp,
                                    color = if (selected) VoxPalette.Accent else VoxPalette.Divider,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .testTag("player_style_${layout.name.lowercase()}"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = layout.label,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = VoxPalette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Player detail level
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "What it shows",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = VoxPalette.TextPrimary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerDetailLevel.entries.forEach { level ->
                        val selected = prefs.playerDetailLevel == level
                        Surface(
                            onClick = { LiquidGlassStore.update { it.copy(playerDetailLevel = level) } },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) VoxPalette.TextPrimary else VoxPalette.CardHigh,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("player_detail_${level.name.lowercase()}"),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)) {
                                Text(
                                    text = level.label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) VoxPalette.Bg else VoxPalette.TextPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HardwareMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = VoxPalette.TextPrimary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = VoxPalette.TextSecondary,
        )
    }
}

@Composable
private fun GlassToggleItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = VoxPalette.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VoxPalette.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = VoxPalette.Accent),
        )
    }
}
