package com.tanmaydatta.onecraft.ui.settings

import com.tanmaydatta.onecraft.ui.theme.AppIcons

/** A page of settings, reached from the list on the main Settings page. */
internal class SettingsCategory(
    val key: String,
    val title: String,
    val summary: String,
    val iconRes: androidx.compose.ui.graphics.vector.ImageVector,
    /** Subsections, each a heading and the titles of the settings under it, in order. */
    val groups: List<Pair<String, List<String>>>,
)

/**
 * Subsections that show only their first few settings until "See more" is
 * tapped, by heading. Search always shows every match.
 */
internal val FOLDED_GROUPS = mapOf(
    "Seek bar" to 2,
    "Between songs" to 3,
    "Pages" to 3,
    "Music videos" to 3,
    "On the player" to 3,
)

/** Subsections drawn as a card with no heading over it: the page's title already says what it is. */
internal val UNLABELLED_GROUPS = setOf("Updates")

/** Subsections whose settings sit side by side in one row instead of stacked. */
internal val SIDE_BY_SIDE_GROUPS = emptySet<String>()

/** Settings shown as a row on the main Settings page instead of on their category's page; search still finds them. */
internal val MAIN_PAGE_ONLY = emptySet<String>()

/** A short line under a subsection's card, saying what it's for. */
internal val GROUP_NOTES = mapOf(
    "Project" to "100% offline-first media, PDF, and browser toolkit with zero accounts and zero telemetry.",
)

internal val SETTINGS_CATEGORIES = listOf(
    SettingsCategory(
        "playback", "Playback", "Autoplay, headphones, video mode & loading ahead", AppIcons.PlayCircle,
        listOf(
            "Loading ahead" to listOf("Data saver", "Preload upcoming songs", "Preload whole lossless songs", "Boost preloading on Wi-Fi"),
            "Autoplay and suggestions" to listOf("Autoplay", "Smart shuffle", "Songs, not music videos", "Don't repeat songs in current session"),
            "Headphones and background" to listOf("Resume when headphones connect", "Resume after other apps", "Pause at zero volume", "Background playback", "Stop music on close from recents"),
            "Music videos" to listOf("Video mode", "Grow video while playing", "Video takes the screen", "Lyrics line stays", "Video quality on Wi-Fi", "Video quality on mobile data"),
        ),
    ),
    SettingsCategory(
        "audio", "Sound", "Output precision, loudness, effects & bit-perfect", AppIcons.GraphicEq,
        listOf(
            "Loudness" to listOf("Loudness normalization", "Volume level", "Normalize on the phone speaker"),
            "Effects" to listOf("Equalizer", "Clarity", "Spatial audio", "System audio effects"),
            "Output and bit-perfect" to listOf("Bit-perfect output", "Output precision", "Prefer USB DAC", "Codec Radar"),
        ),
    ),
    SettingsCategory(
        "crossfade", "Crossfade & Automix", "Tempo match, smooth transitions & gapless albums", AppIcons.AutoAwesome,
        listOf(
            "Between songs" to listOf("Automix", "Automix performance", "Automix length", "Tempo match", "Always mix", "Crossfade", "Keep albums gapless", "Fade on pause and skip", "Fade length", "Skip silence"),
        ),
    ),
    SettingsCategory(
        "look", "Appearance", "Theme, accent color, glass & language", AppIcons.Palette,
        listOf(
            "Theme" to listOf("Theme", "Material look", "Pure black", "Fonts & readability"),
            "Colour" to listOf("Color from artwork", "Material You", "Accent color", "Palette style", "Mini player takes the cover's colour"),
            "Pages" to listOf(
                "Page layout", "Page buttons", "Full-screen playlist covers", "Playlist page background", "Liked Music cover",
                "Artist pages take the photo's colour", "Artist page shade", "Artist signatures", "Choice menus",
            ),
            "Glass" to listOf("Glass style", "Lighter Liquid Glass", "Frosted top edge", "Solid system bars", "Reduce dynamic blur", "Sheet style"),
            "Language and icon" to listOf("App language", "App icon"),
        ),
    ),
    SettingsCategory(
        "player", "Player", "Layout, cover art, seek bar & controls", AppIcons.Album,
        listOf(
            "Layout" to listOf("Player layout", "Player background", "Player buttons", "Player beside the page"),
            "Cover art" to listOf("Full-screen cover art", "Match background to cover", "Cover corners", "Glow under the cover", "Song change", "Album covers"),
            "Seek bar" to listOf("Wavy seek bar", "Seek bar waveform", "Lyric preview while seeking", "Seek bar thickness", "Seek bar handle", "Seek bar colour", "Seek bar time", "Song part marks"),
            "On the player" to listOf("Lyrics preview", "Audio quality label", "Audio details page", "Skip to chorus", "Like button colour", "Double-tap to skip 10 seconds", "Show stats for nerds"),
            "Hide from the player" to listOf("Hide volume bar", "Hide device volume bar", "Hide song status", "Hide output device"),
        ),
    ),
    SettingsCategory(
        "lyrics", "Lyrics", "Sync, animation, size & sources", AppIcons.Lyrics,
        listOf(
            "Display" to listOf("Synced lyrics", "Lyrics text size", "Lyrics alignment"),
            "Effects" to listOf("Lyrics animation", "Glow on the sung line", "Blur unfocused lyrics"),
            "Lyrics page" to listOf("Lyrics take the screen", "Keep the screen on for lyrics", "Hide the navigation bar on the lyrics page", "Hide the status bar on the lyrics page"),
            "Outside the app" to listOf("Lyrics on widgets", "Floating lyrics"),
            "Sources" to listOf("Lyrics sources"),
        ),
    ),
    SettingsCategory(
        "library", "Home & library", "Region, playlists, PDF Studio & history", AppIcons.LibraryMusic,
        listOf(
            "Productivity & Workspace" to listOf("PDF Studio", "Browser & Search Engine"),
            "Home and tabs" to listOf("Speed dial", "Wide-screen layout"),
            "Library" to listOf("Playlists in Library", "Swipe songs to queue them"),
            "New releases" to listOf("New-release alerts", "Followed artists"),
            "Your year" to listOf("Replay", "Wrapped", "Clear listening history"),
            "What's hidden" to listOf("Hide explicit content", "Hidden songs and artists"),
        ),
    ),
    SettingsCategory(
        "motion", "Performance", "Motion, haptics, smoothness & battery", AppIcons.Animation,
        listOf(
            "Dock" to listOf("Dock animation", "Dock lens", "Dock slides away"),
            "Pages and player" to listOf("Opening animation", "Page transitions", "Liquid song start"),
            "Feel" to listOf("Haptic feedback", "Show tips", "Show tips again"),
            "Smoothness" to listOf("Performance profile", "High performance mode", "Lite mode", "Reduce animation", "Lite three-dot menu"),
        ),
    ),
    SettingsCategory(
        "data", "Downloads & storage", "Downloads, local folder, cache & App Lock", AppIcons.Storage,
        listOf(
            "Downloads" to listOf(
                "Downloads manager", "Downloaded songs", "Download quality", "Download on Wi-Fi only",
                "Prefer the download when it's as good", "Export compatible downloads",
            ),
            "Smart downloads" to listOf("Smart downloads", "Keep today's mixes offline", "Smart download limit", "Smart download battery"),
            "Music on this phone" to listOf("Local music folder", "Filter non-music audio"),
            "Space used" to listOf("Storage analytics", "Song cache limit", "Clear song cache", "Cache playlists", "Clear playlist cache", "Clear image cache", "Delete downloaded updates"),
            "Security" to listOf("App Lock", "App Lock auto-lock", "Block screenshots"),
        ),
    ),
    SettingsCategory(
        "backup", "Backup", "Local JSON & M3U export and restore", AppIcons.History,
        listOf(
            "Backup" to listOf("Export data", "Import data"),
        ),
    ),
    SettingsCategory(
        "network", "Network", "Updates & streaming bandwidth", AppIcons.Update,
        listOf(
            "Updates" to listOf("Automatic updates", "What's new"),
        ),
    ),
    SettingsCategory(
        "about", "About", "What's New & playback report", AppIcons.Info,
        listOf(
            "Project" to listOf("About OneCraft", "Show the welcome again", "Export diagnostics"),
        ),
    ),
)

/** Exact Voxtrona-style Settings order on the main page. */
internal val SETTINGS_HOME = listOf(
    "Listening" to listOf("playback", "audio", "crossfade"),
    "Look & Player" to listOf("look", "player", "lyrics"),
    "Library & System" to listOf("library", "motion", "data", "backup", "network"),
    "Info" to listOf("about"),
)

/** For a setting no category names: the page its old section belongs on. */
internal val SECTION_HOME = mapOf(
    "Audio quality" to "audio",
    "Playback" to "playback",
    "Appearance" to "look",
    "Lyrics" to "lyrics",
    "New releases" to "library",
    "Content" to "library",
    "Downloads" to "data",
    "Local music" to "data",
    "Storage" to "data",
    "Your data" to "backup",
    "Miscellaneous" to "player",
    "Advanced" to "about",
)
