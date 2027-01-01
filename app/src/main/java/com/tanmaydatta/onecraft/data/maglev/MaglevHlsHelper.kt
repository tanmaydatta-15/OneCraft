/*
 * Adapted from Kaos599/Maglev stream/fetch.rs and mod.rs (GPL-3.0). See THIRD_PARTY_NOTICES.md.
 */
package com.tanmaydatta.onecraft.data.maglev

import java.net.URI
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class HlsKeySpec(
    val method: String,
    val uri: String? = null,
    val iv: ByteArray? = null,
)

data class HlsSegment(
    val uri: String,
    val sequence: Long,
    val key: HlsKeySpec? = null,
    val byteRangeLength: Long? = null,
    val byteRangeOffset: Long? = null,
)

data class HlsVariant(
    val uri: String,
    val bandwidth: Long,
    val resolution: String? = null,
)

sealed class HlsPlaylist {
    data class Master(val variants: List<HlsVariant>) : HlsPlaylist()
    data class Media(
        val segments: List<HlsSegment>,
        val targetSequence: Long,
        val isEnded: Boolean,
        val initSegmentUri: String? = null,
    ) : HlsPlaylist()
}

data class ParsedContentRange(
    val start: Long,
    val end: Long,
    val total: Long,
)

object MaglevHlsHelper {
    const val MAX_PLAYLIST_BYTES = 2 * 1024 * 1024
    const val MAX_SEGMENTS = 20_000
    const val MAX_SEGMENT_BYTES = 48L * 1024L * 1024L

    fun looksLikeHlsPlaylist(url: String, contentType: String?, bodyPrefix: String? = null): Boolean {
        val ext = MaglevFoundClassifier.extensionOf(url)
        if (ext == "m3u8") return true
        if (MaglevFoundClassifier.classifyByMime(url, contentType)?.streamType == "hls") return true
        val trimmed = bodyPrefix?.trimStart() ?: return false
        return trimmed.startsWith("#EXTM3U")
    }

    fun isHtmlDocument(contentType: String?, bodyPrefix: String? = null): Boolean {
        val mime = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        if (mime == "text/html" || mime == "application/xhtml+xml") return true
        val head = bodyPrefix?.trimStart()?.lowercase().orEmpty()
        return head.startsWith("<!doctype html") || head.startsWith("<html")
    }

    fun parseContentRange(header: String?): ParsedContentRange? {
        if (header.isNullOrBlank()) return null
        val match = Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$", RegexOption.IGNORE_CASE)
            .matchEntire(header.trim()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        val total = match.groupValues[3].toLongOrNull() ?: -1L
        if (end < start) return null
        return ParsedContentRange(start = start, end = end, total = total)
    }

    fun resolveRelativeUrl(baseUrl: String, ref: String): String? {
        val clean = ref.trim()
        if (clean.isEmpty()) return null
        return try {
            val resolved = URI(baseUrl).resolve(clean).toString()
            if (MaglevFoundClassifier.isAllowedHttpUrl(resolved)) resolved else null
        } catch (_: Exception) {
            null
        }
    }

    fun parsePlaylist(baseUrl: String, text: String): HlsPlaylist {
        val lines = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            val variants = mutableListOf<HlsVariant>()
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                if (line.startsWith("#EXT-X-STREAM-INF:")) {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val bw = attrs["BANDWIDTH"]?.toLongOrNull() ?: attrs["AVERAGE-BANDWIDTH"]?.toLongOrNull() ?: 0L
                    val res = attrs["RESOLUTION"]
                    val nextUrlLine = lines.drop(i + 1).firstOrNull { !it.startsWith('#') }
                    if (nextUrlLine != null) {
                        resolveRelativeUrl(baseUrl, nextUrlLine)?.let { resolved ->
                            variants.add(HlsVariant(uri = resolved, bandwidth = bw, resolution = res))
                        }
                    }
                }
                i++
            }
            return HlsPlaylist.Master(variants.sortedByDescending { it.bandwidth })
        }

        val segments = mutableListOf<HlsSegment>()
        var sequence = 0L
        var currentKey: HlsKeySpec? = null
        var isEnded = false
        var initUri: String? = null
        var pendingRange: Pair<Long, Long?>? = null
        var lastRangeEnd = 0L

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    sequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val method = attrs["METHOD"]?.uppercase() ?: "NONE"
                    currentKey = if (method == "NONE") {
                        null
                    } else {
                        val keyUri = attrs["URI"]?.let { resolveRelativeUrl(baseUrl, it) }
                        val iv = attrs["IV"]?.let { parseHexIv(it) }
                        HlsKeySpec(method = method, uri = keyUri, iv = iv)
                    }
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val mapUri = attrs["URI"]?.let { resolveRelativeUrl(baseUrl, it) }
                    if (mapUri != null && initUri == null) initUri = mapUri
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val spec = line.substringAfter(':').trim()
                    val len = spec.substringBefore('@').toLongOrNull()
                    val offset = if ('@' in spec) spec.substringAfter('@').toLongOrNull() else lastRangeEnd
                    if (len != null && len > 0L) {
                        pendingRange = len to offset
                    }
                }
                line.startsWith("#EXT-X-ENDLIST") -> {
                    isEnded = true
                }
                line.startsWith('#') -> Unit
                else -> {
                    if (segments.size >= MAX_SEGMENTS) break
                    val segUri = resolveRelativeUrl(baseUrl, line) ?: continue
                    val range = pendingRange
                    pendingRange = null
                    if (range != null && range.second != null) {
                        lastRangeEnd = range.second!! + range.first
                    }
                    segments.add(
                        HlsSegment(
                            uri = segUri,
                            sequence = sequence + segments.size,
                            key = currentKey,
                            byteRangeLength = range?.first,
                            byteRangeOffset = range?.second,
                        )
                    )
                }
            }
        }

        return HlsPlaylist.Media(
            segments = segments,
            targetSequence = sequence,
            isEnded = isEnded,
            initSegmentUri = initUri,
        )
    }

    fun sequenceIv(sequence: Long): ByteArray {
        val iv = ByteArray(16)
        var value = sequence
        for (i in 15 downTo 8) {
            iv[i] = (value and 0xFFL).toByte()
            value = value ushr 8
        }
        return iv
    }

    fun decryptAes128Cbc(encrypted: ByteArray, keyBytes: ByteArray, ivBytes: ByteArray): ByteArray {
        require(keyBytes.size == 16) { "AES-128 key must be 16 bytes" }
        require(ivBytes.size == 16) { "AES-128 IV must be 16 bytes" }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
        return cipher.doFinal(encrypted)
    }

    private fun parseHexIv(raw: String): ByteArray? {
        val hex = raw.trim().removePrefix("0x").removePrefix("0X")
        if (hex.length > 32 || hex.isEmpty()) return null
        val padded = hex.padStart(32, '0')
        return try {
            ByteArray(16) { idx ->
                padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseAttributes(input: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var i = 0
        val n = input.length
        while (i < n) {
            while (i < n && (input[i] == ',' || input[i].isWhitespace())) i++
            val keyStart = i
            while (i < n && input[i] != '=' && input[i] != ',') i++
            if (i >= n || input[i] != '=') break
            val key = input.substring(keyStart, i).trim().uppercase()
            i++ // skip '='
            val value = if (i < n && input[i] == '"') {
                i++
                val vStart = i
                while (i < n && input[i] != '"') i++
                val v = input.substring(vStart, i)
                if (i < n && input[i] == '"') i++
                v
            } else {
                val vStart = i
                while (i < n && input[i] != ',') i++
                input.substring(vStart, i).trim()
            }
            if (key.isNotEmpty()) result[key] = value
        }
        return result
    }
}
