package com.tanmaydatta.onecraft.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.tanmaydatta.onecraft.R
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme
import com.tanmaydatta.onecraft.data.settings.PaletteStyleOption
import com.tanmaydatta.onecraft.data.settings.ThemeMode
import com.tanmaydatta.onecraft.data.settings.ThemeSettings

private const val LEGACY_INDIGO_ARGB: Int = 0xFF6366F1.toInt()
val DEFAULT_ONECRAFT_ACCENT: Color = Color(0xFFFA243C)

/** Resolve user-selected accent color, remapping legacy indigo default to OneCraft crimson. */
fun resolveOneCraftAccent(seedColorArgb: Int): Color =
    if (seedColorArgb == 0 || seedColorArgb == LEGACY_INDIGO_ARGB) DEFAULT_ONECRAFT_ACCENT
    else Color(seedColorArgb)

/** High-contrast foreground ink for solid accent buttons and pills. */
fun contrastInkFor(background: Color): Color =
    if (background.luminance() > 0.55f) Color(0xFF111114) else Color.White

@Immutable
data class OneCraftThemeState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val isDark: Boolean = true,
    val pureBlack: Boolean = true,
    val accentColor: Color = DEFAULT_ONECRAFT_ACCENT,
    val materialLook: Boolean = false,
    val colorFromArtwork: Boolean = true,
)

@Immutable
data class OneCraftPalette(
    val bg: Color,
    val card: Color,
    val cardHigh: Color,
    val cardPressed: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val divider: Color,
    val glassFill: Color,
    val glassPillFill: Color,
    val glassBorder: Color,
    val activeTabPill: Color,
    val isDark: Boolean,
)

private fun buildOneCraftPalette(
    isDark: Boolean,
    pureBlack: Boolean,
    accent: Color,
): OneCraftPalette {
    val hasBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val onAccent = contrastInkFor(accent)
    return if (isDark) {
        val bg = if (pureBlack) Color(0xFF000000) else Color(0xFF0E0E11)
        val card = if (pureBlack) Color(0xFF121215) else Color(0xFF1C1C20)
        val cardHigh = if (pureBlack) Color(0xFF1F1F24) else Color(0xFF2B2B30)
        OneCraftPalette(
            bg = bg,
            card = card,
            cardHigh = cardHigh,
            cardPressed = Color(0xFF34343A),
            accent = accent,
            accentSoft = accent.copy(alpha = 0.22f),
            onAccent = onAccent,
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFA8A8B2),
            textTertiary = Color(0xFF787882),
            divider = Color.White.copy(alpha = 0.10f),
            glassFill = if (hasBlur) Color(0xDC141418) else Color(0xF0141418),
            glassPillFill = if (hasBlur) Color(0xD4121216) else Color(0xEE121216),
            glassBorder = Color.White.copy(alpha = 0.16f),
            activeTabPill = Color.White.copy(alpha = 0.16f),
            isDark = true,
        )
    } else {
        OneCraftPalette(
            bg = Color(0xFFF4F4F7),
            card = Color(0xFFFFFFFF),
            cardHigh = Color(0xFFE9E9EE),
            cardPressed = Color(0xFFDADAE2),
            accent = accent,
            accentSoft = accent.copy(alpha = 0.13f),
            onAccent = onAccent,
            textPrimary = Color(0xFF111116),
            textSecondary = Color(0xFF52525B),
            textTertiary = Color(0xFF6E6E78),
            divider = Color.Black.copy(alpha = 0.10f),
            glassFill = if (hasBlur) Color(0xECFFFFFF) else Color(0xF8FFFFFF),
            glassPillFill = if (hasBlur) Color(0xE8FFFFFF) else Color(0xF6FFFFFF),
            glassBorder = Color.Black.copy(alpha = 0.12f),
            activeTabPill = Color.Black.copy(alpha = 0.08f),
            isDark = false,
        )
    }
}

val LocalOneCraftThemeState = staticCompositionLocalOf { OneCraftThemeState() }

val LocalOneCraftPalette = compositionLocalOf {
    buildOneCraftPalette(isDark = true, pureBlack = true, accent = DEFAULT_ONECRAFT_ACCENT)
}

@Composable
fun ThemeSettings.isDark(): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

fun PaletteStyleOption.toPaletteStyle(): PaletteStyle = PaletteStyle.valueOf(name)

/** The colour read from the playing song's cover, or null with nothing playing; set whatever the theme follows. */
val LocalArtworkSeed = compositionLocalOf<Color?> { null }

/**
 * The playing song's own accent pair (primary, tertiary) from a scheme seeded
 * by its cover, for small touches that follow the music even when the app's
 * theme doesn't; the theme's own when nothing is playing. Eases between songs.
 */
@Composable
fun songAccents(): Pair<Color, Color> {
    val seed = LocalArtworkSeed.current
    val theme = MaterialTheme.colorScheme
    if (seed == null) return theme.primary to theme.tertiary
    val scheme = rememberDynamicColorScheme(
        seedColor = seed,
        isDark = theme.background.red + theme.background.green + theme.background.blue < 1.5f,
        isAmoled = false,
        style = PaletteStyle.Vibrant,
    )
    val primary by animateColorAsState(scheme.primary, tween(600), label = "songPrimary")
    val tertiary by animateColorAsState(scheme.tertiary, tween(600), label = "songTertiary")
    return primary to tertiary
}

@Composable
fun OpenTuneTheme(
    settings: ThemeSettings,
    artworkSeed: Color? = null,
    content: @Composable () -> Unit,
) {
    val dark = settings.isDark()
    val ui = com.tanmaydatta.onecraft.data.settings.AppSettings.ui.collectAsState().value
    val userAccent = resolveOneCraftAccent(settings.seedColor)
    val seed = artworkSeed?.takeIf { settings.colorFromArtwork && ui.materialLook }
    val useWallpaper = seed == null && settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val expressive = expressiveLook()
    val context = LocalContext.current

    val generated = rememberDynamicColorScheme(
        seedColor = seed ?: userAccent,
        isDark = dark,
        isAmoled = dark && settings.pureBlack,
        style = settings.paletteStyle.toPaletteStyle(),
    )
    val wallpaper = if (useWallpaper) wallpaperScheme(context, dark) else null
    val accentSeed = seed ?: wallpaper?.primary ?: userAccent
    val base = when {
        expressive -> remember(generated, accentSeed, dark) { expressiveScheme(generated, accentSeed, dark) }
        wallpaper != null -> wallpaper
        else -> generated
    }

    // Resolve the single accent driving both MaterialTheme.colorScheme.primary and VoxPalette.Accent.
    val resolvedAccent = when {
        useWallpaper && settings.seedColor == LEGACY_INDIGO_ARGB -> wallpaper?.primary ?: userAccent
        else -> userAccent
    }
    val onAccent = contrastInkFor(resolvedAccent)
    val palette = remember(dark, settings.pureBlack, resolvedAccent) {
        buildOneCraftPalette(isDark = dark, pureBlack = settings.pureBlack, accent = resolvedAccent)
    }
    val themeState = remember(settings.mode, dark, settings.pureBlack, resolvedAccent, ui.materialLook, settings.colorFromArtwork) {
        OneCraftThemeState(
            themeMode = settings.mode,
            isDark = dark,
            pureBlack = settings.pureBlack,
            accentColor = resolvedAccent,
            materialLook = ui.materialLook,
            colorFromArtwork = settings.colorFromArtwork,
        )
    }

    val accentContainer = if (dark) {
        resolvedAccent.copy(alpha = 0.24f)
    } else {
        resolvedAccent.copy(alpha = 0.14f)
    }
    val onAccentContainer = if (dark) Color.White else Color(0xFF1C1C1E)

    val scheme = if (dark) {
        val styled = if (settings.pureBlack) base.toPureBlack() else base.toNeutralDark()
        styled.copy(
            primary = resolvedAccent,
            onPrimary = onAccent,
            primaryContainer = accentContainer,
            onPrimaryContainer = onAccentContainer,
            tertiary = resolvedAccent,
            onTertiary = onAccent,
        )
    } else {
        base.toCleanLight().copy(
            primary = resolvedAccent,
            onPrimary = onAccent,
            primaryContainer = accentContainer,
            onPrimaryContainer = onAccentContainer,
            tertiary = resolvedAccent,
            onTertiary = onAccent,
        )
    }
    val shapes = shapesFor(expressive)

    MaterialTheme(
        colorScheme = scheme.animated(),
        typography = rememberAppTypography(settings),
        shapes = shapes,
    ) {
        CompositionLocalProvider(
            LocalOneCraftThemeState provides themeState,
            LocalOneCraftPalette provides palette,
            LocalArtworkSeed provides artworkSeed,
            LocalAppShapes provides shapes,
            com.tanmaydatta.onecraft.ui.components.LocalFocusRingColor provides MaterialTheme.colorScheme.primary,
            content = content,
        )
    }
}

/**
 * A dark glass scheme for the full audio player: always reads as an immersive
 * dark surface whatever the app theme is, while keeping the primary Play/Pause
 * button & key accents locked to the user's selected accent color (never drifting
 * purple/periwinkle from cool album artwork).
 */
@Composable
fun PlayerTheme(seed: Color?, settings: ThemeSettings, neutral: Boolean = false, active: Boolean = true, content: @Composable () -> Unit) {
    val expressive = expressiveLook()
    val userAccent = resolveOneCraftAccent(settings.seedColor)
    val onAccent = contrastInkFor(userAccent)
    val effectiveSeed = seed ?: userAccent
    val rawScheme = rememberDynamicColorScheme(
        seedColor = effectiveSeed,
        isDark = true,
        isAmoled = true,
        style = if (expressive) PaletteStyle.Content else PaletteStyle.Vibrant,
    )
    // Keep immersive #000000 / #1C1C1E dark glass surfaces and lock primary/tertiary to user accentColor.
    val scheme = rawScheme.toPureBlack().copy(
        primary = userAccent,
        onPrimary = onAccent,
        primaryContainer = userAccent.copy(alpha = 0.24f),
        onPrimaryContainer = Color.White,
        secondary = Color.White,
        onSecondary = Color.Black,
        tertiary = userAccent,
        onTertiary = onAccent,
    )
    val amoled = settings.playerBackground == com.tanmaydatta.onecraft.data.settings.PlayerBackground.AMOLED
    val playerScheme = if (neutral) scheme.copy(
        primary = Color.White, onPrimary = Color.Black, secondary = Color.White, tertiary = Color.White,
        background = Color.Black, surface = Color.Black, onSurface = Color.White,
        onBackground = Color.White, onSurfaceVariant = Color(0xFF9A9AA0),
        surfaceContainer = Color(0xFF1C1C1E), surfaceContainerHigh = Color(0xFF2C2C2E),
    ) else scheme
    val playerPalette = remember(userAccent, neutral) {
        buildOneCraftPalette(
            isDark = true,
            pureBlack = true,
            accent = if (neutral) Color.White else userAccent,
        )
    }
    MaterialTheme(
        colorScheme = if (!active) MaterialTheme.colorScheme else if (amoled) rememberSteadyScheme(playerScheme.toPureBlack()) else playerScheme.animated(),
        typography = rememberAppTypography(settings),
        shapes = shapesFor(expressive),
    ) {
        CompositionLocalProvider(
            LocalOneCraftPalette provides playerPalette,
            LocalAppShapes provides shapesFor(expressive),
            content = content,
        )
    }
}

/**
 * OLED black backgrounds with Apple Music / Voxtrona neutral gray cards.
 */
private fun ColorScheme.toPureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceVariant = Color(0xFF1F1F24),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF121215),
    surfaceContainer = Color(0xFF16161A),
    surfaceContainerHigh = Color(0xFF222227),
    surfaceContainerHighest = Color(0xFF303036),
    onSurface = Color(0xFFFFFFFF),
    onBackground = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFA8A8B2),
    outline = Color(0xFF52525B),
    outlineVariant = Color(0xFF27272E),
)

/** Standard dark mode surfaces when pureBlack/AMOLED is off. */
private fun ColorScheme.toNeutralDark(): ColorScheme = copy(
    background = Color(0xFF0E0E11),
    surface = Color(0xFF0E0E11),
    surfaceVariant = Color(0xFF2B2B30),
    surfaceContainerLowest = Color(0xFF0A0A0D),
    surfaceContainerLow = Color(0xFF17171B),
    surfaceContainer = Color(0xFF1C1C20),
    surfaceContainerHigh = Color(0xFF2B2B30),
    surfaceContainerHighest = Color(0xFF383840),
    onSurface = Color(0xFFFFFFFF),
    onBackground = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFA8A8B2),
    outline = Color(0xFF52525B),
    outlineVariant = Color(0xFF2E2E35),
)

/** Clean Apple-inspired light surfaces with crisp contrast. */
private fun ColorScheme.toCleanLight(): ColorScheme = copy(
    background = Color(0xFFF4F4F7),
    surface = Color(0xFFF4F4F7),
    surfaceVariant = Color(0xFFE5E5EC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFECECF1),
    surfaceContainerHigh = Color(0xFFE4E4EB),
    surfaceContainerHighest = Color(0xFFD6D6DF),
    onSurface = Color(0xFF111116),
    onBackground = Color(0xFF111116),
    onSurfaceVariant = Color(0xFF52525B),
    outline = Color(0xFFB4B4C0),
    outlineVariant = Color(0xFFDADAE2),
)

/**
 * The scheme with every colour easing to its new value, so a change of seed fades rather than snaps.
 *
 * Material's scheme is one fixed object handed down to everything under the theme, and any new
 * one makes all of it compose again, skipping nothing (the whole app under [OpenTuneTheme], the
 * whole player under [PlayerTheme]). So the same object is handed down for as long as the
 * colours stay the same ([rememberSteadyScheme]); a fresh copy on every pass had the whole player
 * built again at each play, pause or buffering change, and the whole app at each new song.
 * While the colours fade it is still a new scheme every frame, for [SCHEME_FADE_MS]; where
 * frames are short of time ([schemeFades]) the colours change at once instead.
 */
@Composable
internal fun ColorScheme.animated(fade: Boolean = schemeFades()): ColorScheme {
    if (!fade) return rememberSteadyScheme(this)
    val spec = tween<Color>(durationMillis = SCHEME_FADE_MS)
    @Composable
    fun Color.a() = animateColorAsState(this, spec, label = "scheme").value
    return rememberSteadyScheme(copy(
        primary = primary.a(),
        onPrimary = onPrimary.a(),
        primaryContainer = primaryContainer.a(),
        onPrimaryContainer = onPrimaryContainer.a(),
        secondary = secondary.a(),
        onSecondary = onSecondary.a(),
        secondaryContainer = secondaryContainer.a(),
        onSecondaryContainer = onSecondaryContainer.a(),
        tertiary = tertiary.a(),
        tertiaryContainer = tertiaryContainer.a(),
        onTertiaryContainer = onTertiaryContainer.a(),
        background = background.a(),
        onBackground = onBackground.a(),
        surface = surface.a(),
        onSurface = onSurface.a(),
        surfaceVariant = surfaceVariant.a(),
        onSurfaceVariant = onSurfaceVariant.a(),
        surfaceContainerLowest = surfaceContainerLowest.a(),
        surfaceContainerLow = surfaceContainerLow.a(),
        surfaceContainer = surfaceContainer.a(),
        surfaceContainerHigh = surfaceContainerHigh.a(),
        surfaceContainerHighest = surfaceContainerHighest.a(),
        outline = outline.a(),
        outlineVariant = outlineVariant.a(),
    ))
}

/** How long a scheme takes to fade to a new song's colours. */
internal const val SCHEME_FADE_MS = 600

/**
 * Whether a theme's colours fade between songs, or change at once: at once with motion
 * reduced, in Lite mode, on Battery saver, and on a phone whose frames ran late under glass,
 * as each frame of the fade builds everything under the theme again.
 */
@Composable
internal fun schemeFades(): Boolean {
    val ui = com.tanmaydatta.onecraft.data.settings.AppSettings.ui.collectAsState().value
    return !ui.reduceAnimation && !ui.liteMode &&
        ui.performanceProfile != com.tanmaydatta.onecraft.data.settings.PerformanceProfile.BATTERY_SAVER &&
        !com.tanmaydatta.onecraft.ui.components.GlassPerformance.lite
}

/**
 * [scheme], or the one returned last time when every colour in it is the same: Material
 * hands its scheme down as one fixed object compared by identity, so an equal copy would
 * still rebuild everything under the theme. Plain memory, not state.
 */
@Composable
internal fun rememberSteadyScheme(scheme: ColorScheme): ColorScheme {
    val last = remember { arrayOfNulls<ColorScheme>(1) }
    val kept = last[0]
    if (kept != null && kept.sameColorsAs(scheme)) return kept
    last[0] = scheme
    return scheme
}

/** Whether every colour of the two schemes is the same. */
internal fun ColorScheme.sameColorsAs(other: ColorScheme): Boolean = this === other || (
    primary == other.primary && onPrimary == other.onPrimary && primaryContainer == other.primaryContainer &&
        onPrimaryContainer == other.onPrimaryContainer && inversePrimary == other.inversePrimary &&
        secondary == other.secondary && onSecondary == other.onSecondary && secondaryContainer == other.secondaryContainer &&
        onSecondaryContainer == other.onSecondaryContainer && tertiary == other.tertiary && onTertiary == other.onTertiary &&
        tertiaryContainer == other.tertiaryContainer && onTertiaryContainer == other.onTertiaryContainer &&
        background == other.background && onBackground == other.onBackground && surface == other.surface &&
        onSurface == other.onSurface && surfaceVariant == other.surfaceVariant && onSurfaceVariant == other.onSurfaceVariant &&
        surfaceTint == other.surfaceTint && inverseSurface == other.inverseSurface && inverseOnSurface == other.inverseOnSurface &&
        error == other.error && onError == other.onError && errorContainer == other.errorContainer &&
        onErrorContainer == other.onErrorContainer && outline == other.outline && outlineVariant == other.outlineVariant &&
        scrim == other.scrim && surfaceBright == other.surfaceBright && surfaceDim == other.surfaceDim &&
        surfaceContainer == other.surfaceContainer && surfaceContainerHigh == other.surfaceContainerHigh &&
        surfaceContainerHighest == other.surfaceContainerHighest && surfaceContainerLow == other.surfaceContainerLow &&
        surfaceContainerLowest == other.surfaceContainerLowest &&
        primaryFixed == other.primaryFixed && primaryFixedDim == other.primaryFixedDim && onPrimaryFixed == other.onPrimaryFixed &&
        onPrimaryFixedVariant == other.onPrimaryFixedVariant && secondaryFixed == other.secondaryFixed &&
        secondaryFixedDim == other.secondaryFixedDim && onSecondaryFixed == other.onSecondaryFixed &&
        onSecondaryFixedVariant == other.onSecondaryFixedVariant && tertiaryFixed == other.tertiaryFixed &&
        tertiaryFixedDim == other.tertiaryFixedDim && onTertiaryFixed == other.onTertiaryFixed &&
        onTertiaryFixedVariant == other.onTertiaryFixedVariant
    )

private val baseType = Typography()

/**
 * Outfit, OpenTune's typeface: a geometric sans with round, open letters
 * (SIL Open Font License; see third_party/outfit). One variable font file,
 * instanced at the weights the app uses.
 */
@OptIn(ExperimentalTextApi::class)
val Outfit = FontFamily(
    listOf(300, 400, 500, 600, 700, 800).map { w ->
        Font(R.font.outfit, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

private fun TextStyle.outfit(weight: FontWeight? = null, spacing: Float? = null) =
    copy(fontFamily = Outfit, fontWeight = weight ?: fontWeight, letterSpacing = spacing?.sp ?: letterSpacing)

val AppTypography = Typography(
    displayLarge = baseType.displayLarge.outfit(FontWeight.Bold, -1.2f),
    displayMedium = baseType.displayMedium.outfit(FontWeight.Bold, -1f),
    displaySmall = baseType.displaySmall.outfit(FontWeight.Bold, -0.6f),
    headlineLarge = baseType.headlineLarge.outfit(FontWeight.Bold, -0.4f),
    headlineMedium = baseType.headlineMedium.outfit(FontWeight.SemiBold, -0.3f),
    headlineSmall = baseType.headlineSmall.outfit(FontWeight.SemiBold, -0.2f),
    titleLarge = baseType.titleLarge.outfit(FontWeight.SemiBold, -0.1f),
    titleMedium = baseType.titleMedium.outfit(FontWeight.Medium),
    titleSmall = baseType.titleSmall.outfit(FontWeight.Medium),
    bodyLarge = baseType.bodyLarge.outfit(),
    bodyMedium = baseType.bodyMedium.outfit(),
    bodySmall = baseType.bodySmall.outfit(),
    labelLarge = baseType.labelLarge.outfit(FontWeight.Medium),
    labelMedium = baseType.labelMedium.outfit(FontWeight.Medium),
    labelSmall = baseType.labelSmall.outfit(FontWeight.Medium),
)

/** Large, heavy lyric lines, read at a glance from arm's length. */
val LyricsTextStyle = TextStyle(
    fontFamily = Outfit,
    fontSize = 34.sp,
    lineHeight = 41.sp,
    fontWeight = FontWeight.ExtraBold,
    letterSpacing = (-0.6).sp,
)

/** Figures of one width, for numbers that change while they're on screen (times, percentages), so they don't jiggle. */
val TextStyle.tabular: TextStyle get() = copy(fontFeatureSettings = "tnum")

@Composable
fun rememberSeedSwatches(colors: List<Int>): List<Color> = remember(colors) { colors.map { Color(it) } }

/** System sans avoids thin OEM/variable-font rendering; imported files fall back safely if removed. */
@Composable
internal fun rememberAppFont(settings: ThemeSettings): FontFamily {
    val context = LocalContext.current
    return remember(settings.font, settings.customFontId) {
        when (settings.font) {
            com.tanmaydatta.onecraft.data.settings.AppFont.SYSTEM -> FontFamily.SansSerif
            com.tanmaydatta.onecraft.data.settings.AppFont.OUTFIT -> Outfit
            com.tanmaydatta.onecraft.data.settings.AppFont.SERIF -> FontFamily.Serif
            com.tanmaydatta.onecraft.data.settings.AppFont.MONO -> FontFamily.Monospace
            com.tanmaydatta.onecraft.data.settings.AppFont.CUSTOM -> runCatching {
                val file = requireNotNull(ImportedFonts.file(context, settings.customFontId))
                FontFamily(requireNotNull(android.graphics.Typeface.Builder(file).build()))
            }.getOrDefault(FontFamily.SansSerif)
        }
    }
}

@Composable
private fun rememberAppTypography(settings: ThemeSettings): Typography {
    val family = rememberAppFont(settings)
    return remember(family, settings.textWeight) {
        fun TextStyle.readable() = copy(fontFamily = family,
            fontWeight = FontWeight(maxOf(fontWeight?.weight ?: 400, settings.textWeight.minimum)))
        AppTypography.run { copy(
            displayLarge = displayLarge.readable(), displayMedium = displayMedium.readable(), displaySmall = displaySmall.readable(),
            headlineLarge = headlineLarge.readable(), headlineMedium = headlineMedium.readable(), headlineSmall = headlineSmall.readable(),
            titleLarge = titleLarge.readable(), titleMedium = titleMedium.readable(), titleSmall = titleSmall.readable(),
            bodyLarge = bodyLarge.readable(), bodyMedium = bodyMedium.readable(), bodySmall = bodySmall.readable(),
            labelLarge = labelLarge.readable(), labelMedium = labelMedium.readable(), labelSmall = labelSmall.readable(),
        ) }
    }
}

/**
 * The wallpaper's colours, on Android 12 and later; null before. The check is here beside the
 * calls because lint under Kotlin 2.4 doesn't follow a check made in the caller.
 */
@android.annotation.SuppressLint("NewApi")
private fun wallpaperScheme(context: android.content.Context, dark: Boolean): androidx.compose.material3.ColorScheme? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
}
