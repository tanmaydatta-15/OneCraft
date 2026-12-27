package com.tanmaydatta.onecraft.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.ui.screens.VideoChapterItem
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val SCREEN_RECORD_REGEX = Regex(
    """^(?i)(?:Record|Screen[_\s-]?Record(?:ing)?)[_\s-]?(\d{4})[-_]?(\d{2})[-_]?(\d{2})[-_\sT]?(\d{2})[-_:]?(\d{2})[-_:]?(\d{2}).*$"""
)

private val CAMERA_VIDEO_REGEX = Regex(
    """^(?i)(?:VID|VIDEO|MOV)[_\s-]?(\d{4})[-_]?(\d{2})[-_]?(\d{2})[-_\sT]?(\d{2})[-_:]?(\d{2})[-_:]?(\d{2}).*$"""
)

private val KNOWN_VIDEO_EXT_REGEX = Regex("""\.(mp4|mkv|webm|mov|avi|m4v|3gp|ts|flv)$""", RegexOption.IGNORE_CASE)

/**
 * Formats noisy device filenames (e.g. `Record_2026-12-26-23-24-53_com.app`)
 * into readable display titles (`Screen Recording · Dec 26, 11:24 PM`).
 */
internal fun formatVideoDisplayTitle(rawTitle: String): String {
    val trimmed = rawTitle.trim().removeSuffix(".").replace(KNOWN_VIDEO_EXT_REGEX, "").trim()
    if (trimmed.isBlank()) return "Untitled video"

    SCREEN_RECORD_REGEX.matchEntire(trimmed)?.let { m ->
        val stamp = formatCapturedTimestamp(m.groupValues)
        if (stamp != null) return "Screen Recording · $stamp"
    }
    CAMERA_VIDEO_REGEX.matchEntire(trimmed)?.let { m ->
        val stamp = formatCapturedTimestamp(m.groupValues)
        if (stamp != null) return "Video · $stamp"
    }
    return trimmed
        .replace('_', ' ')
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
        .ifBlank { "Untitled video" }
}

private fun formatCapturedTimestamp(groups: List<String>): String? = runCatching {
    val year = groups[1].toInt()
    val month = groups[2].toInt() - 1
    val day = groups[3].toInt()
    val hour = groups[4].toInt()
    val minute = groups[5].toInt()
    val second = groups[6].toInt()
    val cal = Calendar.getInstance().apply {
        set(year, month, day, hour, minute, second)
        set(Calendar.MILLISECOND, 0)
    }
    SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(cal.time)
}.getOrNull()

internal fun formatFileSizeCompact(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

internal fun extractContainerLabel(track: MediaTrack): String {
    val uriExt = track.uriString.substringBefore('?').substringAfterLast('.', "")
        .uppercase(Locale.US)
        .takeIf { it in setOf("MP4", "MKV", "WEBM", "MOV", "AVI", "M4V", "3GP", "TS", "FLV") }
    if (uriExt != null) return uriExt
    val mime = track.mimeType.lowercase(Locale.US)
    return when {
        "mp4" in mime -> "MP4"
        "matroska" in mime -> "MKV"
        "webm" in mime -> "WEBM"
        "quicktime" in mime -> "MOV"
        "x-msvideo" in mime || "avi" in mime -> "AVI"
        "3gpp" in mime -> "3GP"
        else -> ""
    }
}

internal fun extractFolderDisplayName(track: MediaTrack): String {
    val raw = track.folderPath.trim().trimEnd('/', '\\')
    if (raw.isNotBlank()) return raw.substringAfterLast('/').substringAfterLast('\\')
    if (track.uriString.startsWith("file://")) {
        val parent = runCatching { File(Uri.parse(track.uriString).path ?: "").parentFile?.name }.getOrNull()
        if (!parent.isNullOrBlank()) return parent
    }
    return ""
}

internal fun formatLocalVideoMetadataLine(
    track: MediaTrack,
    resolutionLabel: String?,
): String {
    val parts = mutableListOf<String>()
    resolutionLabel?.takeIf { it.isNotBlank() && !it.equals("Auto", true) && !it.equals("HD", true) }
        ?.let(parts::add)
    extractContainerLabel(track).takeIf { it.isNotBlank() }?.let(parts::add)
    formatFileSizeCompact(track.sizeBytes).takeIf { it.isNotBlank() }?.let(parts::add)
    if (track.dateAdded > 0L) {
        runCatching {
            SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(track.dateAdded))
        }.getOrNull()?.let(parts::add)
    }
    return parts.joinToString(" · ")
}

internal fun formatVideoShelfSubtitle(
    durationMs: Long,
    resolutionLabel: String? = null,
    sizeBytes: Long = 0L,
): String {
    val parts = mutableListOf<String>()
    if (durationMs > 0L) {
        val total = durationMs / 1000L
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        parts += if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }
    resolutionLabel?.takeIf { it.isNotBlank() && !it.equals("Auto", true) && !it.equals("HD", true) }
        ?.let(parts::add)
    if (parts.size < 2 && sizeBytes > 0L) {
        formatFileSizeCompact(sizeBytes).takeIf { it.isNotBlank() }?.let(parts::add)
    }
    return parts.joinToString(" · ")
}

internal fun extractResolutionHintFromTitle(title: String): String? {
    val m = Regex("""\b(2160|1440|1080|720|480|360)p\b""", RegexOption.IGNORE_CASE).find(title)
    return m?.value?.lowercase(Locale.US)
}

/**
 * Resolves real embedded MP4/M4V Nero (`chpl`) chapters only.
 * Never fabricates synthetic chapters for local videos.
 */
internal fun resolveRealVideoChapters(context: Context, track: MediaTrack): List<VideoChapterItem> {
    return runCatching {
        val uri = Uri.parse(track.uriString)
        val inputStream = when {
            track.uriString.startsWith("content://") -> context.contentResolver.openInputStream(uri)
            track.uriString.startsWith("file://") -> uri.path?.let { File(it) }?.takeIf { it.exists() }?.inputStream()
            File(track.uriString).exists() -> File(track.uriString).inputStream()
            else -> null
        } ?: return@runCatching emptyList()

        inputStream.use { stream ->
            // Read up to first 2 MB + avoid large allocations on huge recordings.
            val maxScan = 2 * 1024 * 1024
            val buffer = ByteArray(maxScan)
            var total = 0
            while (total < maxScan) {
                val read = stream.read(buffer, total, maxScan - total)
                if (read <= 0) break
                total += read
            }
            parseChplChapters(buffer, total)
        }
    }.getOrDefault(emptyList())
}

private fun parseChplChapters(data: ByteArray, length: Int): List<VideoChapterItem> {
    if (length < 16) return emptyList()
    // Look for ISO BMFF 'chpl' atom signature (0x63 0x68 0x70 0x6C)
    val sig = byteArrayOf('c'.code.toByte(), 'h'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte())
    var idx = 4
    while (idx + 12 < length) {
        if (data[idx] == sig[0] && data[idx + 1] == sig[1] && data[idx + 2] == sig[2] && data[idx + 3] == sig[3]) {
            val boxSize = readIntBE(data, idx - 4)
            if (boxSize < 16 || idx - 4 + boxSize > length) return emptyList()
            val countOffset = idx + 12
            if (countOffset >= length) return emptyList()
            val count = data[countOffset].toInt() and 0xFF
            if (count <= 0 || count > 200) return emptyList()
            val raw = mutableListOf<Pair<String, Long>>()
            var pos = countOffset + 1
            for (i in 0 until count) {
                if (pos + 9 > length) break
                val start100ns = readLongBE(data, pos)
                val titleLen = data[pos + 8].toInt() and 0xFF
                pos += 9
                if (pos + titleLen > length) break
                val title = String(data, pos, titleLen, Charsets.UTF_8).trim()
                pos += titleLen
                val startMs = (start100ns / 10_000L).coerceAtLeast(0L)
                if (title.isNotBlank()) {
                    raw += title to startMs
                }
            }
            if (raw.isNotEmpty()) {
                return raw.mapIndexed { idx, (title, startMs) ->
                    val endMs = raw.getOrNull(idx + 1)?.second ?: (startMs + 1_000L)
                    VideoChapterItem(
                        index = idx,
                        title = title,
                        startMs = startMs,
                        endMs = endMs.coerceAtLeast(startMs),
                    )
                }
            }
        }
        idx++
    }
    return emptyList()
}

private fun readIntBE(data: ByteArray, offset: Int): Int =
    ((data[offset].toInt() and 0xFF) shl 24) or
        ((data[offset + 1].toInt() and 0xFF) shl 16) or
        ((data[offset + 2].toInt() and 0xFF) shl 8) or
        (data[offset + 3].toInt() and 0xFF)

private fun readLongBE(data: ByteArray, offset: Int): Long {
    var result = 0L
    for (i in 0..7) {
        result = (result shl 8) or (data[offset + i].toLong() and 0xFFL)
    }
    return result
}

/**
 * Loads a local video thumbnail reliably on a background thread without getting stuck on a spinner.
 */
internal fun loadLocalVideoThumbnailBitmap(
    context: Context,
    uriString: String,
    targetWidthPx: Int = 480,
    targetHeightPx: Int = 270,
): Bitmap? {
    if (uriString.isBlank()) return null
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uriString.startsWith("content://")) {
        runCatching {
            return context.contentResolver.loadThumbnail(uri, Size(targetWidthPx, targetHeightPx), null)
        }
    }

    val retriever = MediaMetadataRetriever()
    try {
        when {
            uriString.startsWith("content://") -> retriever.setDataSource(context, uri)
            uriString.startsWith("file://") -> uri.path?.let { retriever.setDataSource(it) }
            else -> retriever.setDataSource(uriString)
        }
        retriever.embeddedPicture?.let { pic ->
            BitmapFactory.decodeByteArray(pic, 0, pic.size)?.let { return it }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(
                1_000_000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                targetWidthPx,
                targetHeightPx,
            )?.let { return it }
        }
        retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { return it }
        retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { return it }
    } catch (_: Throwable) {
        // Fallback below
    } finally {
        runCatching { retriever.release() }
    }

    return runCatching {
        val filePath = when {
            uriString.startsWith("file://") -> uri.path
            File(uriString).exists() -> uriString
            else -> null
        } ?: return@runCatching null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ThumbnailUtils.createVideoThumbnail(File(filePath), Size(targetWidthPx, targetHeightPx), null)
        } else {
            @Suppress("DEPRECATION")
            ThumbnailUtils.createVideoThumbnail(filePath, MediaStore.Video.Thumbnails.MINI_KIND)
        }
    }.getOrNull()
}
