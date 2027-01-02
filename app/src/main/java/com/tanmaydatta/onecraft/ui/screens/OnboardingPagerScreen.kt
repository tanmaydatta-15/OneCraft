package com.tanmaydatta.onecraft.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanmaydatta.onecraft.data.settings.AppSettings
import com.tanmaydatta.onecraft.data.settings.ThemeMode
import com.tanmaydatta.onecraft.ui.components.EffectsTier
import com.tanmaydatta.onecraft.ui.components.LiquidGlassStore
import com.tanmaydatta.onecraft.ui.components.MeeTunePlayerLayout
import com.tanmaydatta.onecraft.ui.components.ONE_CRAFT_ACCENT_SWATCHES
import com.tanmaydatta.onecraft.ui.components.PlayerDetailLevel
import com.tanmaydatta.onecraft.ui.music.VoxPalette
import kotlinx.coroutines.launch

/**
 * Exact 3-step first-run onboarding:
 * 1. Tuned for your phone (RAM, CPU speed, Cores, Display Hz + Full / Balanced / Light)
 * 2. Make it yours (System default / Light / Dark mini cards + 8 swatches + OG Mode)
 * 3. Your music player (What it shows + 4 Player styles)
 */
@Composable
fun OnboardingPagerScreen(
    onFinished: (rescanMedia: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val prefs by LiquidGlassStore.state.collectAsState()
    val theme by AppSettings.theme.collectAsState()
    val isDark = VoxPalette.IsDark
    val hw = remember(context) { LiquidGlassStore.readHardwareSnapshot(context) }

    Surface(
        modifier = Modifier.fillMaxSize().testTag("onboarding_pager"),
        color = VoxPalette.Bg,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            // Segmented top progress dots + Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    repeat(3) { idx ->
                        val active = idx <= pagerState.currentPage
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) VoxPalette.TextPrimary
                                    else VoxPalette.TextSecondary.copy(alpha = 0.25f)
                                ),
                        )
                    }
                }
                TextButton(
                    onClick = { onFinished(false) },
                    modifier = Modifier.testTag("onboarding_skip_btn"),
                ) {
                    Text("Skip", color = VoxPalette.TextSecondary)
                }
            }

            Spacer(Modifier.height(10.dp))

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { page ->
                when (page) {
                    0 -> OnboardingStepEffects(hw = hw, selectedTier = prefs.tier)
                    1 -> OnboardingStepMakeItYours(
                        selectedMode = theme.mode,
                        selectedAccentKey = prefs.accentKey,
                        ogMode = prefs.ogMode,
                        isDark = isDark,
                    )
                    else -> OnboardingStepPlayer(
                        selectedDetail = prefs.playerDetailLevel,
                        selectedLayout = prefs.playerLayout,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Full-width black/high-contrast pill Next / Done button
            Button(
                onClick = {
                    if (pagerState.currentPage < 2) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    } else {
                        onFinished(true)
                    }
                },
                shape = RoundedCornerShape(28.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDark) Color(0xFFF5F5F5) else Color(0xFF0F0F0F),
                    contentColor = if (isDark) Color(0xFF0F0F0F) else Color.White,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("onboarding_next_btn"),
            ) {
                Text(
                    text = if (pagerState.currentPage < 2) "Next" else "Get started",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

@Composable
private fun OnboardingStepEffects(
    hw: com.tanmaydatta.onecraft.ui.components.DeviceHardwareSnapshot,
    selectedTier: EffectsTier,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Tuned for your phone",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = VoxPalette.TextPrimary,
            )
            Text(
                text = "OneCraft adapts Liquid Glass blur and animations to your hardware for silky 60–120fps scrolling.",
                style = MaterialTheme.typography.bodyMedium,
                color = VoxPalette.TextSecondary,
            )
        }

        // Hardware summary card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = VoxPalette.Card,
            border = BorderStroke(0.5.dp, VoxPalette.Divider),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                OnboardingMetric("RAM", hw.ramGbLabel)
                OnboardingMetric("CPU", hw.cpuSpeedLabel)
                OnboardingMetric("Cores", hw.coresLabel)
                OnboardingMetric("Display", hw.refreshHzLabel)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            EffectsTier.entries.forEach { tier ->
                val selected = selectedTier == tier
                Surface(
                    onClick = { LiquidGlassStore.applyTier(tier) },
                    shape = RoundedCornerShape(20.dp),
                    color = if (selected) VoxPalette.AccentSoft else VoxPalette.Card,
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 0.5.dp,
                        color = if (selected) VoxPalette.Accent else VoxPalette.Divider,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("onboarding_tier_${tier.name.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = tier.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = VoxPalette.TextPrimary,
                                )
                                if (tier == EffectsTier.BALANCED) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(VoxPalette.Accent)
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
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
                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = VoxPalette.Accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingStepMakeItYours(
    selectedMode: ThemeMode,
    selectedAccentKey: String,
    ogMode: Boolean,
    isDark: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Make it yours",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = VoxPalette.TextPrimary,
            )
            Text(
                text = "Pick your theme mode, signature accent swatch, and card geometry.",
                style = MaterialTheme.typography.bodyMedium,
                color = VoxPalette.TextSecondary,
            )
        }

        // 3 mini theme cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ThemeMiniCard("System", Icons.Rounded.PhoneAndroid, selectedMode == ThemeMode.SYSTEM, Modifier.weight(1f)) {
                AppSettings.updateTheme { it.copy(mode = ThemeMode.SYSTEM) }
            }
            ThemeMiniCard("Light", Icons.Rounded.LightMode, selectedMode == ThemeMode.LIGHT, Modifier.weight(1f)) {
                AppSettings.updateTheme { it.copy(mode = ThemeMode.LIGHT) }
            }
            ThemeMiniCard("Dark", Icons.Rounded.DarkMode, selectedMode == ThemeMode.DARK, Modifier.weight(1f)) {
                AppSettings.updateTheme { it.copy(mode = ThemeMode.DARK) }
            }
        }

        // 8 circular swatches
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = VoxPalette.Card,
            border = BorderStroke(0.5.dp, VoxPalette.Divider),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Accent color",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = VoxPalette.TextPrimary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ONE_CRAFT_ACCENT_SWATCHES.forEach { swatch ->
                        val selected = selectedAccentKey == swatch.key
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .border(
                                    width = if (selected) 2.5.dp else 0.dp,
                                    color = if (selected) VoxPalette.TextPrimary else Color.Transparent,
                                    shape = CircleShape,
                                )
                                .padding(3.dp)
                                .clip(CircleShape)
                                .background(swatch.colorFor(isDark))
                                .clickable {
                                    LiquidGlassStore.update { it.copy(accentKey = swatch.key) }
                                    AppSettings.updateTheme { it.copy(seedColor = swatch.argbFor(isDark), dynamicColor = false) }
                                }
                                .testTag("onboarding_swatch_${swatch.key}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = swatch.label,
                                    tint = if (swatch.key == "pearl" && isDark) Color.Black else Color.White,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // OG Mode switch card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = VoxPalette.Card,
            border = BorderStroke(0.5.dp, VoxPalette.Divider),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { LiquidGlassStore.update { it.copy(ogMode = !ogMode) } }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OG Mode",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = VoxPalette.TextPrimary,
                    )
                    Text(
                        text = "Sharp edge-to-edge thumbnails and flat zero-blur surfaces.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VoxPalette.TextSecondary,
                    )
                }
                Switch(
                    checked = ogMode,
                    onCheckedChange = { v -> LiquidGlassStore.update { it.copy(ogMode = v) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = VoxPalette.Accent),
                )
            }
        }
    }
}

@Composable
private fun OnboardingStepPlayer(
    selectedDetail: PlayerDetailLevel,
    selectedLayout: MeeTunePlayerLayout,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Your music player",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = VoxPalette.TextPrimary,
            )
            Text(
                text = "Choose how much detail appears and which layout OneTune uses.",
                style = MaterialTheme.typography.bodyMedium,
                color = VoxPalette.TextSecondary,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "What it shows",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = VoxPalette.TextPrimary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlayerDetailLevel.entries.forEach { level ->
                    val selected = selectedDetail == level
                    Surface(
                        onClick = { LiquidGlassStore.update { it.copy(playerDetailLevel = level) } },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) VoxPalette.TextPrimary else VoxPalette.Card,
                        border = BorderStroke(0.5.dp, VoxPalette.Divider),
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = level.label,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) VoxPalette.Bg else VoxPalette.TextPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Player style",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = VoxPalette.TextPrimary,
            )
            MeeTunePlayerLayout.entries.forEach { layout ->
                val selected = selectedLayout == layout
                Surface(
                    onClick = { LiquidGlassStore.update { it.copy(playerLayout = layout) } },
                    shape = RoundedCornerShape(18.dp),
                    color = if (selected) VoxPalette.AccentSoft else VoxPalette.Card,
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 0.5.dp,
                        color = if (selected) VoxPalette.Accent else VoxPalette.Divider,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("onboarding_player_${layout.name.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = layout.label,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = VoxPalette.TextPrimary,
                            )
                            Text(
                                text = layout.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = VoxPalette.TextSecondary,
                            )
                        }
                        if (selected) {
                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = VoxPalette.Accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = VoxPalette.TextPrimary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = VoxPalette.TextSecondary)
    }
}

@Composable
private fun ThemeMiniCard(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) VoxPalette.TextPrimary else VoxPalette.Card,
        border = BorderStroke(0.5.dp, VoxPalette.Divider),
        modifier = modifier.height(84.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) VoxPalette.Bg else VoxPalette.TextPrimary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(6.dp))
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
