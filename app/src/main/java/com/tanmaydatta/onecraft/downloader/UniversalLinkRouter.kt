package com.tanmaydatta.onecraft.downloader

import java.net.URI
import java.util.Locale

enum class LinkRouteKind(val label: String) {
    DIRECT_FILE("Direct file"),
    YOUTUBE_MEDIA("YouTube"),
    SPOTIFY("Spotify"),
    APPLE_MUSIC("Apple Music"),
    SOCIAL_MEDIA("Social media"),
    UNSUPPORTED("Unsupported"),
}

data class ClassifiedLink(
    val normalizedUrl: String,
    val kind: LinkRouteKind,
    val host: String,
    val fileExtension: String? = null,
    val isPlaylist: Boolean = false,
    val isShorts: Boolean = false,
    val reason: String? = null,
)

/**
 * Pure JVM URL sanitizer and router (Seal-style).
 * Strips tracking parameters, rejects non-HTTP(S) schemes, and classifies links for
 * direct multi-stream downloading, NewPipe extraction, Spotify/Apple Music resolution,
 * or social/general web extractors.
 */
object UniversalLinkRouter {
    private val TRACKING_PARAM_EXACT = setOf(
        "si", "igsh", "igshid", "fbclid", "gclid", "dclid", "msclkid",
        "feature", "pp", "spm", "ref", "ref_src", "ref_url", "source",
        "mc_cid", "mc_eid", "s", "t_id", "_hsenc", "_hsmi", "s_kwcid",
    )

    private val DIRECT_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "m4v",
        "mp3", "opus", "ogg", "m4a", "aac", "flac", "wav",
        "zip", "rar", "7z", "tar", "gz", "apk", "pdf", "epub",
        "jpg", "jpeg", "png", "webp", "gif", "iso", "bin",
    )

    private val SOCIAL_HOSTS = setOf(
        "instagram.com", "instagr.am",
        "twitter.com", "x.com", "t.co", "fxtwitter.com", "vxtwitter.com",
        "tiktok.com", "vm.tiktok.com", "vt.tiktok.com",
        "reddit.com", "redd.it", "v.redd.it",
        "soundcloud.com", "bandcamp.com",
        "vimeo.com", "dailymotion.com", "dai.ly",
        "facebook.com", "fb.watch", "m.facebook.com",
        "pinterest.com", "pin.it", "twitch.tv", "clips.twitch.tv",
        "threads.net", "bilibili.com", "b23.tv",
    )

    /**
     * Trims whitespace, strips known tracking parameters, and normalizes YouTube Shorts URLs.
     * Returns null if the URL is blank or uses a non-HTTP(S) scheme.
     */
    fun sanitizeUrl(rawUrl: String): String? {
        val candidate = rawUrl.trim()
        if (candidate.isEmpty()) return null

        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: return null

        val cleanedQuery = uri.rawQuery
            ?.split('&')
            ?.filter { part ->
                if (part.isBlank()) return@filter false
                val key = part.substringBefore('=').lowercase(Locale.US)
                !key.startsWith("utm_") && key !in TRACKING_PARAM_EXACT
            }
            ?.joinToString("&")
            ?.takeIf { it.isNotBlank() }

        val path = uri.rawPath.orEmpty()
        val rebuilt = runCatching {
            URI(
                scheme,
                uri.rawUserInfo,
                host,
                uri.port,
                path,
                cleanedQuery,
                null,
            ).toASCIIString()
        }.getOrNull() ?: return null

        return rebuilt
    }

    fun classify(
        rawUrl: String,
        contentType: String? = null,
        contentDisposition: String? = null,
    ): ClassifiedLink {
        val sanitized = sanitizeUrl(rawUrl)
            ?: return ClassifiedLink(
                normalizedUrl = rawUrl.trim(),
                kind = LinkRouteKind.UNSUPPORTED,
                host = "",
                reason = "Only valid http:// and https:// links are supported.",
            )

        val uri = URI(sanitized)
        val host = uri.host.orEmpty().lowercase(Locale.US).removePrefix("www.").removePrefix("m.")
        val path = uri.rawPath.orEmpty().lowercase(Locale.US)
        val query = uri.rawQuery.orEmpty().lowercase(Locale.US)

        // 1. Explicit attachment / binary Content-Disposition or media MIME hint
        val dispExt = extractExtensionFromDisposition(contentDisposition)
        val pathExt = path.substringAfterLast('/', "")
            .substringAfterLast('.', "")
            .takeIf { it.isNotBlank() && it != path.substringAfterLast('/', "") }
        val effectiveExt = dispExt ?: pathExt
        val mime = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        val isDirectMime = mime.startsWith("video/") ||
            mime.startsWith("audio/") ||
            mime == "application/octet-stream" ||
            mime == "application/pdf" ||
            mime == "application/zip" ||
            mime == "application/vnd.android.package-archive"

        if ((effectiveExt != null && effectiveExt in DIRECT_EXTENSIONS) || isDirectMime) {
            return ClassifiedLink(
                normalizedUrl = sanitized,
                kind = LinkRouteKind.DIRECT_FILE,
                host = host,
                fileExtension = effectiveExt,
            )
        }

        // 2. YouTube / YouTube Music / Shorts / Playlists
        if (host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")) {
            val isShorts = path.startsWith("/shorts/")
            val isPlaylist = path.startsWith("/playlist") ||
                (query.contains("list=") && !query.contains("v=") && !isShorts)
            return ClassifiedLink(
                normalizedUrl = sanitized,
                kind = LinkRouteKind.YOUTUBE_MEDIA,
                host = host,
                isPlaylist = isPlaylist,
                isShorts = isShorts,
            )
        }

        // 3. Spotify links
        if (host == "open.spotify.com" || host == "spotify.link" || host == "spotify.com" || host.endsWith(".spotify.com")) {
            val isPlaylist = path.contains("/playlist/") || path.contains("/album/")
            return ClassifiedLink(
                normalizedUrl = sanitized,
                kind = LinkRouteKind.SPOTIFY,
                host = host,
                isPlaylist = isPlaylist,
            )
        }

        // 4. Apple Music links
        if (host == "music.apple.com" || host == "itunes.apple.com") {
            val isPlaylist = path.contains("/playlist/") || path.contains("/album/")
            return ClassifiedLink(
                normalizedUrl = sanitized,
                kind = LinkRouteKind.APPLE_MUSIC,
                host = host,
                isPlaylist = isPlaylist,
            )
        }

        // 5. Known social / general web media hosts
        if (SOCIAL_HOSTS.any { host == it || host.endsWith(".$it") }) {
            return ClassifiedLink(
                normalizedUrl = sanitized,
                kind = LinkRouteKind.SOCIAL_MEDIA,
                host = host,
            )
        }

        return ClassifiedLink(
            normalizedUrl = sanitized,
            kind = LinkRouteKind.UNSUPPORTED,
            host = host,
            reason = "Unsupported host ($host). Paste a direct file link, YouTube, Spotify, Apple Music, or social media URL.",
        )
    }

    private fun extractExtensionFromDisposition(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        val match = Regex("""filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?""", RegexOption.IGNORE_CASE)
            .find(disposition)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?: return null
        val ext = match.substringAfterLast('.', "").lowercase(Locale.US)
        return ext.takeIf { it.isNotBlank() && it != match.lowercase(Locale.US) }
    }
}
