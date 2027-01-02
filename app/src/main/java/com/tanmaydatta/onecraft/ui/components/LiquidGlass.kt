package com.tanmaydatta.onecraft.ui.components

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.Display
import android.hardware.display.DisplayManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.shadow.Shadow
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** Dual-mode shell: Video Mode (MeeTube) vs Music Mode (MeeTune). */
enum class AppShellMode(val label: String, val wordmark: String) {
    VIDEO("Video", "OneCraft"),
    MUSIC("Music", "OneTune"),
}

/** 3 hardware-aware performance tiers controlling blur, glow, and motion. */
enum class EffectsTier(val title: String, val subtitle: String) {
    FULL("Full", "Liquid glass + glowing videos + animations"),
    BALANCED("Balanced", "Frosted glass + main glows (smoother scrolling)"),
    LIGHT("Light", "Plain surfaces, zero blur (fastest on older hardware)"),
}

/** Selectable bottom-sheet surface treatment. */
enum class GlassSheetStyle(val label: String) {
    GLASS("Glass"),
    AMOLED("AMOLED"),
    MIST("Mist"),
}

/** Selectable full-screen player layout style. */
enum class MeeTunePlayerLayout(val label: String, val subtitle: String) {
    MEETUNE("MeeTune Style", "Large rounded artwork, ambient glow & codec pill"),
    GLACIER("Glacier Style", "Frosted glass card with crisp centered controls"),
    ELASTIC_GLACIER("Elastic Glacier Style", "Springy blended artwork & bold waveform bar"),
    MINIMAL("Minimal Style", "Clean distraction-free typography & cover"),
}

/** What metadata the player displays. */
enum class PlayerDetailLevel(val label: String, val subtitle: String) {
    MINIMAL("Minimal", "Artwork, title & essential controls"),
    ESSENTIALS("Essentials", "Adds quality badge & output device"),
    EVERYTHING("Everything", "Shows lyrics preview, codec & full actions"),
}

/** 8 selectable circular accent swatches matching MeeTube / MeeTune palette. */
@Immutable
data class AccentSwatch(
    val key: String,
    val label: String,
    val lightArgb: Int,
    val darkArgb: Int,
) {
    fun colorFor(isDark: Boolean): Color = Color(if (isDark) darkArgb else lightArgb)
    fun argbFor(isDark: Boolean): Int = if (isDark) darkArgb else lightArgb
}

val ONE_CRAFT_ACCENT_SWATCHES: List<AccentSwatch> = listOf(
    AccentSwatch("ember", "Ember", 0xFFFF4D4D.toInt(), 0xFFFF4D4D.toInt()),
    AccentSwatch("sakura", "Sakura", 0xFFFF5FA2.toInt(), 0xFFFF5FA2.toInt()),
    AccentSwatch("sunset", "Sunset", 0xFFFF8A3D.toInt(), 0xFFFF8A3D.toInt()),
    AccentSwatch("honey", "Honey", 0xFFE6B800.toInt(), 0xFFE6B800.toInt()),
    AccentSwatch("jade", "Jade", 0xFF10B981.toInt(), 0xFF10B981.toInt()),
    AccentSwatch("ocean", "Ocean", 0xFF00A8E8.toInt(), 0xFF00A8E8.toInt()),
    AccentSwatch("amethyst", "Amethyst", 0xFF8B5CF6.toInt(), 0xFF8B5CF6.toInt()),
    AccentSwatch("pearl", "Pearl", 0xFF1A1A1A.toInt(), 0xFFF2F2F2.toInt()),
)

@Immutable
data class LiquidGlassPreferences(
    val shellMode: AppShellMode = AppShellMode.VIDEO,
    val switchTooltipDismissed: Boolean = false,
    val tier: EffectsTier = EffectsTier.BALANCED,
    val frostedBlur: Boolean = true,
    val liquidGlass: Boolean = true,
    val progressGlow: Boolean = true,
    val searchGlow: Boolean = true,
    val redWatchedLine: Boolean = true,
    val iconsOnTimePills: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val sheetStyle: GlassSheetStyle = GlassSheetStyle.GLASS,
    val ogMode: Boolean = false,
    val accentKey: String = "ember",
    val playerLayout: MeeTunePlayerLayout = MeeTunePlayerLayout.MEETUNE,
    val playerDetailLevel: PlayerDetailLevel = PlayerDetailLevel.EVERYTHING,
) {
    val activeSwatch: AccentSwatch
        get() = ONE_CRAFT_ACCENT_SWATCHES.firstOrNull { it.key == accentKey }
            ?: ONE_CRAFT_ACCENT_SWATCHES.first()

    val effectiveBlurRadiusPx: Float
        get() = when {
            ogMode || tier == EffectsTier.LIGHT || !frostedBlur -> 0f
            tier == EffectsTier.FULL -> 24f
            else -> 14f
        }

    val useLiquidLens: Boolean
        get() = !ogMode && tier == EffectsTier.FULL && liquidGlass && frostedBlur

    val useFrostedBlur: Boolean
        get() = !ogMode && tier != EffectsTier.LIGHT && frostedBlur
}

/** Device capability snapshot shown on "Tuned for your phone". */
@Immutable
data class DeviceHardwareSnapshot(
    val ramGbLabel: String,
    val cpuSpeedLabel: String,
    val coresLabel: String,
    val refreshHzLabel: String,
)

/**
 * Single persisted source of truth for OneCraft's dual-mode Video/Music shell,
 * Liquid Glass blur settings, accent palette, and MeeTune player preferences.
 * Backed by SharedPreferences so zero Room migrations are required.
 */
object LiquidGlassStore {
    private const val PREFS_NAME = "onecraft_liquid_glass_prefs"

    private val _state = MutableStateFlow(LiquidGlassPreferences())
    val state: StateFlow<LiquidGlassPreferences> = _state.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        val mode = runCatching {
            AppShellMode.valueOf(p.getString("shell_mode", AppShellMode.VIDEO.name).orEmpty())
        }.getOrDefault(AppShellMode.VIDEO)
        val tier = runCatching {
            EffectsTier.valueOf(p.getString("effects_tier", EffectsTier.BALANCED.name).orEmpty())
        }.getOrDefault(EffectsTier.BALANCED)
        val sheetStyle = runCatching {
            GlassSheetStyle.valueOf(p.getString("sheet_style", GlassSheetStyle.GLASS.name).orEmpty())
        }.getOrDefault(GlassSheetStyle.GLASS)
        val playerLayout = runCatching {
            MeeTunePlayerLayout.valueOf(p.getString("player_layout", MeeTunePlayerLayout.MEETUNE.name).orEmpty())
        }.getOrDefault(MeeTunePlayerLayout.MEETUNE)
        val detailLevel = runCatching {
            PlayerDetailLevel.valueOf(p.getString("player_detail", PlayerDetailLevel.EVERYTHING.name).orEmpty())
        }.getOrDefault(PlayerDetailLevel.EVERYTHING)

        _state.value = LiquidGlassPreferences(
            shellMode = mode,
            switchTooltipDismissed = p.getBoolean("switch_tooltip_dismissed", false),
            tier = tier,
            frostedBlur = p.getBoolean("frosted_blur", tier != EffectsTier.LIGHT),
            liquidGlass = p.getBoolean("liquid_glass", tier == EffectsTier.FULL),
            progressGlow = p.getBoolean("progress_glow", tier != EffectsTier.LIGHT),
            searchGlow = p.getBoolean("search_glow", tier != EffectsTier.LIGHT),
            redWatchedLine = p.getBoolean("red_watched_line", true),
            iconsOnTimePills = p.getBoolean("icons_on_time_pills", true),
            hapticsEnabled = p.getBoolean("haptics_enabled", true),
            sheetStyle = sheetStyle,
            ogMode = p.getBoolean("og_mode", false),
            accentKey = p.getString("accent_key", "ember") ?: "ember",
            playerLayout = playerLayout,
            playerDetailLevel = detailLevel,
        )
    }

    fun update(transform: (LiquidGlassPreferences) -> LiquidGlassPreferences) {
        _state.update { prev ->
            val next = transform(prev)
            persist(next)
            next
        }
    }

    fun toggleShellMode(): AppShellMode {
        var result = AppShellMode.VIDEO
        update { cur ->
            result = if (cur.shellMode == AppShellMode.VIDEO) AppShellMode.MUSIC else AppShellMode.VIDEO
            cur.copy(shellMode = result, switchTooltipDismissed = true)
        }
        return result
    }

    fun setShellMode(mode: AppShellMode) {
        update { it.copy(shellMode = mode) }
    }

    fun dismissSwitchTooltip() {
        update { it.copy(switchTooltipDismissed = true) }
    }

    fun applyTier(tier: EffectsTier) {
        update { cur ->
            when (tier) {
                EffectsTier.FULL -> cur.copy(
                    tier = tier,
                    frostedBlur = true,
                    liquidGlass = true,
                    progressGlow = true,
                    searchGlow = true,
                )
                EffectsTier.BALANCED -> cur.copy(
                    tier = tier,
                    frostedBlur = true,
                    liquidGlass = false,
                    progressGlow = true,
                    searchGlow = true,
                )
                EffectsTier.LIGHT -> cur.copy(
                    tier = tier,
                    frostedBlur = false,
                    liquidGlass = false,
                    progressGlow = false,
                    searchGlow = false,
                )
            }
        }
    }

    private fun persist(s: LiquidGlassPreferences) {
        prefs?.edit()?.apply {
            putString("shell_mode", s.shellMode.name)
            putBoolean("switch_tooltip_dismissed", s.switchTooltipDismissed)
            putString("effects_tier", s.tier.name)
            putBoolean("frosted_blur", s.frostedBlur)
            putBoolean("liquid_glass", s.liquidGlass)
            putBoolean("progress_glow", s.progressGlow)
            putBoolean("search_glow", s.searchGlow)
            putBoolean("red_watched_line", s.redWatchedLine)
            putBoolean("icons_on_time_pills", s.iconsOnTimePills)
            putBoolean("haptics_enabled", s.hapticsEnabled)
            putString("sheet_style", s.sheetStyle.name)
            putBoolean("og_mode", s.ogMode)
            putString("accent_key", s.accentKey)
            putString("player_layout", s.playerLayout.name)
            putString("player_detail", s.playerDetailLevel.name)
            apply()
        }
    }

    fun readHardwareSnapshot(context: Context): DeviceHardwareSnapshot {
        val ramLabel = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val info = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(info)
            val gb = info.totalMem / (1024.0 * 1024.0 * 1024.0)
            String.format(Locale.US, "%.0f GB", gb.coerceAtLeast(1.0))
        }.getOrDefault("—")

        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val cpuSpeedLabel = runCatching {
            val maxKHz = (0 until cores).mapNotNull { idx ->
                val f = File("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
                if (f.canRead()) f.readText().trim().toLongOrNull() else null
            }.maxOrNull()
            if (maxKHz != null && maxKHz > 0L) {
                String.format(Locale.US, "%.1f GHz", maxKHz / 1_000_000.0)
            } else {
                "Auto"
            }
        }.getOrDefault("Auto")

        val refreshHz = runCatching {
            val dm = context.getSystemService(DisplayManager::class.java)
            val rate = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: 60f
            "${rate.roundToInt()} Hz"
        }.getOrDefault("60 Hz")

        return DeviceHardwareSnapshot(
            ramGbLabel = ramLabel,
            cpuSpeedLabel = cpuSpeedLabel,
            coresLabel = "$cores cores",
            refreshHzLabel = refreshHz,
        )
    }
}

/**
 * Exact MeeTube / MeeTune Liquid Glass color & stroke helper.
 */
object LiquidGlass {
    // Light surface tokens
    val LightBg = Color(0xFFFFFFFF)
    val LightWash = Color(0xFFF6F6F8)
    val LightCard = Color(0xFFF3F3F5)
    val LightCardAlt = Color(0xFFF2F2F4)
    val LightTextPrimary = Color(0xFF0F0F0F)
    val LightTextSecondary = Color(0xFF666666)
    val LightHairline = Color(0x0F000000)      // rgba(0,0,0,0.06)
    val LightDockFill = Color(0xB8FFFFFF)      // rgba(255,255,255,0.72)
    val LightSheetFill = Color(0xD1FFFFFF)     // rgba(255,255,255,0.82)
    val LightOuterStroke = Color(0x14000000)   // rgba(0,0,0,0.08)

    // Dark AMOLED surface tokens
    val DarkBg = Color(0xFF000000)
    val DarkCard = Color(0xFF18181B)
    val DarkTextPrimary = Color(0xFFF5F5F5)
    val DarkTextSecondary = Color(0xFF9E9EA7)
    val DarkHairline = Color(0x14FFFFFF)       // rgba(255,255,255,0.08)
    val DarkDockFill = Color(0xAD1C1C20)       // rgba(28,28,32,0.68)
    val DarkSheetFill = Color(0xC21C1C20)

    /** Real Android 12+ RenderEffect blur using Shader.TileMode.CLAMP. */
    fun createBlurRenderEffect(radiusPx: Float = 24f): RenderEffect? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radiusPx > 0f) {
            RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
        } else {
            null
        }
    }

    fun dockFill(isDark: Boolean, prefs: LiquidGlassPreferences): Color = when {
        prefs.ogMode || prefs.tier == EffectsTier.LIGHT || !prefs.frostedBlur ->
            if (isDark) DarkCard else Color(0xFFF7F7F9)
        isDark -> DarkDockFill
        else -> LightDockFill
    }

    fun sheetFill(isDark: Boolean, prefs: LiquidGlassPreferences): Color = when (prefs.sheetStyle) {
        GlassSheetStyle.AMOLED -> if (isDark) Color(0xFF0A0A0C) else Color(0xFFFFFFFF)
        GlassSheetStyle.MIST -> if (isDark) Color(0xE0202026) else Color(0xF0F4F4F7)
        GlassSheetStyle.GLASS -> if (prefs.useFrostedBlur) {
            if (isDark) DarkSheetFill else LightSheetFill
        } else {
            if (isDark) DarkCard else Color(0xFFFFFFFF)
        }
    }

    fun rimBrush(isDark: Boolean): Brush = if (isDark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.22f),
            1f to Color.White.copy(alpha = 0.04f),
        )
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.95f),
            1f to Color.White.copy(alpha = 0.25f),
        )
    }
}

/**
 * Applies RenderEffect blur (24f CLAMP) directly on Android 12+ (API 31+) layers.
 */
fun Modifier.renderEffectBlur(radiusPx: Float = 24f): Modifier = this.graphicsLayer {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radiusPx > 0f) {
        val effect = LiquidGlass.createBlurRenderEffect(radiusPx)
        if (effect != null) {
            renderEffect = effect.asComposeRenderEffect()
        }
    }
}

/**
 * Reusable Liquid Glass frosted modifier wired to [LiquidGlassStore] performance tiers.
 * Uses Android 12+ backdrop RenderEffect blur (`24f` in Full, `14f` in Balanced, off in Light/OG),
 * Haze fallback on older Android versions, and specular rim lighting.
 */
@Composable
fun Modifier.liquidGlassSurface(
    shape: Shape,
    isDark: Boolean,
    prefs: LiquidGlassPreferences,
    forSheet: Boolean = false,
    elevation: Dp = 14.dp,
): Modifier {
    val backdrop = LocalBackdrop.current
    val haze = LocalHazeState.current
    val fill = if (forSheet) LiquidGlass.sheetFill(isDark, prefs) else LiquidGlass.dockFill(isDark, prefs)
    val radiusPx = prefs.effectiveBlurRadiusPx
    val useBlur = prefs.useFrostedBlur && radiusPx > 0f && (!forSheet || prefs.sheetStyle == GlassSheetStyle.GLASS)
    val outerHairline = if (!isDark) {
        Modifier.border(0.5.dp, LiquidGlass.LightOuterStroke, shape)
    } else {
        Modifier
    }

    val surfaceMod: Modifier = when {
        useBlur && backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            this
                .shadow(elevation = elevation, shape = shape, clip = false)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        if (prefs.useLiquidLens && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            vibrancy()
                            blur(radiusPx.coerceAtLeast(12.dp.toPx()))
                            val depth = (size.minDimension * 0.22f).coerceAtMost(20.dp.toPx())
                            lens(depth, depth * 1.85f, depthEffect = true, chromaticAberration = false)
                        } else {
                            colorControls(saturation = if (prefs.tier == EffectsTier.FULL) 1.45f else 1.25f)
                            blur(radiusPx)
                        }
                    },
                    shadow = { Shadow.Default },
                    onDrawSurface = {
                        drawRect(fill)
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.White.copy(alpha = if (isDark) 0.08f else 0.16f),
                                0.5f to Color.Transparent,
                            )
                        )
                    },
                )
        }
        useBlur && haze != null -> {
            this
                .shadow(elevation = elevation, shape = shape, clip = false)
                .clip(shape)
                .hazeEffect(
                    state = haze,
                    style = HazeStyle(
                        backgroundColor = if (isDark) LiquidGlass.DarkCard else Color.White,
                        tint = HazeTint(fill),
                        blurRadius = if (prefs.tier == EffectsTier.FULL) 22.dp else 14.dp,
                        noiseFactor = 0f,
                    ),
                )
        }
        else -> {
            this
                .shadow(elevation = if (prefs.tier == EffectsTier.LIGHT) 4.dp else elevation, shape = shape, clip = false)
                .clip(shape)
                .background(fill)
        }
    }

    return surfaceMod
        .border(width = 1.dp, brush = LiquidGlass.rimBrush(isDark), shape = shape)
        .then(outerHairline)
}
