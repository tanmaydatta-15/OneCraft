/*
 * Adapted from Kaos599/Maglev FoundClassifier.kt (GPL-3.0). See THIRD_PARTY_NOTICES.md.
 */
package com.tanmaydatta.onecraft.data.maglev

import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

data class MaglevClassified(
    val kind: String,
    val ext: String?,
    val streamType: String?,
)

/**
 * Pure Kotlin media stream classifier, URL normalizer, segment filter, and path sanitizer
 * ported from Kaos599/Maglev's FoundClassifier.
 */
object MaglevFoundClassifier {
    val videoExtensions = setOf("mp4", "m4v", "webm", "mkv", "mov", "avi", "ts")
    val audioExtensions = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav")
    private val hlsMimes = setOf(
        "application/vnd.apple.mpegurl",
        "application/x-mpegurl",
        "audio/mpegurl",
        "audio/x-mpegurl",
    )
    private val dropQueryParams = setOf("range", "bytes", "_hls_msn", "_hls_part", "_hls_skip")
    private val httpUrlRegex = Regex("^(https?)://([^/?#]*)([^?#]*)(\\?[^#]*)?(#.*)?$", RegexOption.IGNORE_CASE)
    private val invalidFileChars = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+")
    private val digitsRegex = Regex("\\d+")
    private val initWordRegex = Regex("(?:^|[^a-z])init(?![a-z])")
    private val pieceWordRegex = Regex("(?:^|[^a-z])(?:seg|segment|frag|fragment|chunk)(?![a-z])")

    const val MAX_ITEMS = 250

    fun isAllowedHttpUrl(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val m = httpUrlRegex.matchEntire(trimmed) ?: return false
        val scheme = m.groupValues[1].lowercase(Locale.US)
        val authority = m.groupValues[2]
        if (scheme != "http" && scheme != "https") return false
        val host = authority.substringAfterLast('@').substringBefore(':')
        return host.isNotBlank()
    }

    /** Lowercases scheme/host, drops fragment & delivery params, rejects non-http(s) URLs. */
    fun normalize(url: String?): String? {
        val trimmed = url?.trim() ?: return null
        val m = httpUrlRegex.matchEntire(trimmed) ?: return null
        val scheme = m.groupValues[1].lowercase(Locale.US)
        val authority = m.groupValues[2]
        if (authority.isEmpty()) return null
        val at = authority.lastIndexOf('@')
        val userInfo = if (at >= 0) authority.substring(0, at + 1) else ""
        val hostPort = authority.substring(at + 1).lowercase(Locale.US)
        if (hostPort.isEmpty()) return null
        val path = m.groupValues[3].ifEmpty { "/" }
        val query = m.groupValues[4].removePrefix("?")
        val kept = if (query.isEmpty()) emptyList() else query.split('&').filter { part ->
            part.isNotEmpty() && part.substringBefore('=').lowercase(Locale.US) !in dropQueryParams
        }
        val q = if (kept.isEmpty()) "" else "?" + kept.joinToString("&")
        return "$scheme://$userInfo$hostPort$path$q"
    }

    fun requestAddress(url: String?): String? {
        val trimmed = url?.trim() ?: return null
        val m = httpUrlRegex.matchEntire(trimmed) ?: return null
        val authority = m.groupValues[2]
        val at = authority.lastIndexOf('@')
        val user = if (at >= 0) authority.substring(0, at + 1) else ""
        val host = authority.substring(at + 1).lowercase(Locale.US)
        if (host.isEmpty()) return null
        val path = m.groupValues[3].ifEmpty { "/" }
        return "${m.groupValues[1].lowercase(Locale.US)}://$user$host$path${m.groupValues[4]}"
    }

    fun idOf(normalized: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    fun extensionOf(url: String): String? {
        val path = pathOf(url)
        val seg = path.substringAfterLast('/')
        val dot = seg.lastIndexOf('.')
        if (dot < 0 || dot == seg.length - 1) return null
        val ext = seg.substring(dot + 1).lowercase(Locale.US)
        return if (ext.length in 1..7 && ext.all { it.isLetterOrDigit() }) ext else null
    }

    fun nameOf(url: String): String {
        val m = httpUrlRegex.matchEntire(url.trim())
        val seg = pathOf(url).trimEnd('/').substringAfterLast('/')
        val decoded = percentDecode(seg)
        if (decoded.isNotBlank()) return sanitizeFileName(decoded)
        val host = m?.groupValues?.get(2)?.substringAfterLast('@')?.substringBefore(':')
        return sanitizeFileName(host?.takeIf { it.isNotBlank() } ?: "download.bin")
    }

    fun sanitizeFileName(raw: String, fallback: String = "download.bin"): String {
        val stripped = raw
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("..", "_")
            .replace(invalidFileChars, "_")
            .trim(' ', '.')
        val candidate = stripped.ifBlank { fallback }
        return if (candidate.length <= 160) candidate else {
            val ext = candidate.substringAfterLast('.', "").takeIf { it.length in 1..8 }
            if (ext != null) candidate.take(160 - ext.length - 1) + "." + ext else candidate.take(160)
        }
    }

    /** Ensures the resolved file stays strictly inside [baseDir]. */
    fun resolveSafeTargetFile(baseDir: File, rawFileName: String): File {
        val cleanName = sanitizeFileName(rawFileName)
        val baseCanonical = baseDir.canonicalPath + File.separator
        val candidate = File(baseDir, cleanName)
        val targetCanonical = candidate.canonicalPath
        if (!targetCanonical.startsWith(baseCanonical)) {
            throw SecurityException("Target file path escapes download directory")
        }
        return candidate
    }

    fun isLocalOrPrivateHost(hostRaw: String?): Boolean {
        val host = hostRaw?.trim()?.trim('[', ']')?.lowercase(Locale.US).orEmpty()
        if (host.isEmpty()) return true
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return true
        return try {
            val addrs = InetAddress.getAllByName(host)
            addrs.any { addr ->
                addr.isLoopbackAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isAnyLocalAddress ||
                    addr.isMulticastAddress
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Checks literal IPv4/IPv6 ranges without DNS lookup (safe for fast URL validation on main thread).
     */
    fun isLiteralPrivateIp(url: String): Boolean {
        val host = try {
            URI(url).host?.trim('[', ']')?.lowercase(Locale.US)
        } catch (_: Exception) {
            null
        } ?: return true
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return true
        if (host == "::1" || host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")) return true
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            return a == 0 || a == 10 || a == 127 || (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) || (a == 192 && b == 168) || a >= 224
        }
        return false
    }

    private fun pathOf(url: String): String {
        val m = httpUrlRegex.matchEntire(url.trim())
        return m?.groupValues?.get(3) ?: url.substringBefore('#').substringBefore('?')
    }

    private fun percentDecode(value: String): String {
        if (!value.contains('%')) return value
        val out = ByteArrayOutputStream()
        val bytes = value.toByteArray(Charsets.UTF_8)
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i].toInt()
            if (b == '%'.code && i + 2 < bytes.size) {
                val hi = Character.digit(bytes[i + 1].toInt().toChar(), 16)
                val lo = Character.digit(bytes[i + 2].toInt().toChar(), 16)
                if (hi >= 0 && lo >= 0) {
                    out.write(hi * 16 + lo)
                    i += 3
                    continue
                }
            }
            out.write(b)
            i++
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun byExtension(ext: String?): MaglevClassified? {
        if (ext == null) return null
        return when (ext) {
            "m3u8" -> MaglevClassified("video", ext, "hls")
            "mpd" -> MaglevClassified("video", ext, "dash")
            in videoExtensions -> MaglevClassified("video", ext, null)
            in audioExtensions -> MaglevClassified("audio", ext, null)
            else -> null
        }
    }

    fun classifyNetwork(
        url: String,
        accept: String? = null,
        hasRange: Boolean = false,
        hlsSeen: Boolean = false,
    ): MaglevClassified? {
        if (normalize(url) == null) return null
        val ext = extensionOf(url)
        val byExt = byExtension(ext)
        if (byExt != null) {
            if (ext == "ts" && hlsSeen && isNumberedSegment(url)) return null
            return byExt
        }
        if (hasRange && !accept.isNullOrBlank()) {
            val a = accept.trim().lowercase(Locale.US)
            if (a.startsWith("video/")) return MaglevClassified("video", ext, null)
            if (a.startsWith("audio/")) return MaglevClassified("audio", ext, null)
        }
        return null
    }

    fun classifyByMime(url: String, mime: String?): MaglevClassified? {
        if (normalize(url) == null) return null
        val clean = mime?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return null
        return when (clean) {
            in hlsMimes -> MaglevClassified("video", "m3u8", "hls")
            "application/dash+xml" -> MaglevClassified("video", "mpd", "dash")
            else -> null
        }
    }

    fun isNumberedSegment(url: String): Boolean {
        val stem = pathOf(url).substringAfterLast('/').substringBeforeLast('.').lowercase(Locale.US)
        return stem.any { it.isDigit() } && (
            extensionOf(url) == "ts" ||
                initWordRegex.containsMatchIn(stem) ||
                pieceWordRegex.containsMatchIn(stem) ||
                digitsRegex.containsMatchIn(stem)
            )
    }

    fun forLog(url: String?): String = if (url.isNullOrEmpty()) "" else "<media address>"
}

/**
 * Thread-safe per-page detector that dedupes detected media streams, tracks whether an HLS
 * playlist has been seen (to suppress numbered `.ts` segments), and keeps streams ahead of
 * plain files when approaching [cap].
 */
class MaglevFoundTracker(private val cap: Int = MaglevFoundClassifier.MAX_ITEMS) {
    private val items = LinkedHashMap<String, DetectedMediaItem>()
    private var orderCounter = 0L
    private var hlsSeen = false

    @Synchronized
    fun hasSeenHls(): Boolean = hlsSeen

    @Synchronized
    fun recordRequest(
        url: String,
        headers: Map<String, String>?,
        pageUrl: String,
        pageTitle: String,
        fallbackUserAgent: String? = null,
    ): DetectedMediaItem? {
        val accept = headers?.entries?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }?.value
        val range = headers?.entries?.firstOrNull { it.key.equals("Range", ignoreCase = true) }?.value
        val referer = headers?.entries?.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
            ?.takeIf { MaglevFoundClassifier.isAllowedHttpUrl(it) }
        val userAgent = headers?.entries?.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
            ?.takeIf { it.isNotBlank() } ?: fallbackUserAgent?.takeIf { it.isNotBlank() }

        val classified = MaglevFoundClassifier.classifyNetwork(
            url = url,
            accept = accept,
            hasRange = !range.isNullOrBlank(),
            hlsSeen = hlsSeen,
        ) ?: return null

        val normalized = MaglevFoundClassifier.normalize(url) ?: return null
        val identity = MaglevFoundClassifier.requestAddress(url) ?: return null
        val id = MaglevFoundClassifier.idOf(identity)

        if (classified.streamType == "hls") {
            hlsSeen = true
            // Remove previously captured numbered .ts segments once an HLS manifest is detected.
            val iterator = items.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next().value
                if (entry.ext == "ts" && entry.streamType == null && MaglevFoundClassifier.isNumberedSegment(entry.url)) {
                    iterator.remove()
                }
            }
        }

        val existing = items[id]
        if (existing != null) {
            val merged = existing.copy(
                referer = existing.referer ?: referer,
                userAgent = existing.userAgent ?: userAgent,
                pageTitle = existing.pageTitle.ifBlank { pageTitle },
            )
            items[id] = merged
            return merged
        }

        val displayName = buildDisplayName(url, classified, pageTitle)
        val created = DetectedMediaItem(
            id = id,
            url = if (classified.streamType == "hls") url else normalized,
            normalizedUrl = normalized,
            name = displayName,
            ext = classified.ext,
            kind = classified.kind,
            streamType = classified.streamType,
            referer = referer,
            userAgent = userAgent,
            pageUrl = pageUrl,
            pageTitle = pageTitle,
            askedOrder = ++orderCounter,
        )
        items[id] = created
        while (items.size > cap) {
            val dropKey = items.values.firstOrNull { it.streamType == null }?.id ?: items.keys.first()
            items.remove(dropKey)
        }
        return created
    }

    private fun buildDisplayName(url: String, classified: MaglevClassified, pageTitle: String): String {
        val rawName = MaglevFoundClassifier.nameOf(url)
        val isGeneric = rawName.substringBeforeLast('.').lowercase(Locale.US) in setOf(
            "index", "master", "playlist", "manifest", "chunklist", "video", "stream", "media", "file",
        )
        if (isGeneric && pageTitle.isNotBlank()) {
            val ext = classified.ext?.let { ".$it" } ?: if (classified.streamType == "hls") ".m3u8" else ".mp4"
            val cleanTitle = MaglevFoundClassifier.sanitizeFileName(pageTitle.take(64), "stream")
            return if (cleanTitle.endsWith(ext, ignoreCase = true)) cleanTitle else "$cleanTitle$ext"
        }
        return rawName
    }

    @Synchronized
    fun snapshot(): List<DetectedMediaItem> =
        items.values.sortedWith(
            compareByDescending<DetectedMediaItem> { it.streamType != null }
                .thenByDescending { it.askedOrder }
        )

    @Synchronized
    fun clear() {
        items.clear()
        hlsSeen = false
        orderCounter = 0L
    }
}
