/*
 * Adapted from Kaos599/Maglev (GPL-3.0). See THIRD_PARTY_NOTICES.md.
 */
package com.tanmaydatta.onecraft.data.maglev

import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToLong

enum class MaglevDownloadState {
    QUEUED,
    RESOLVING,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED;

    val isActive: Boolean
        get() = this == QUEUED || this == RESOLVING || this == DOWNLOADING

    companion object {
        fun fromName(raw: String?): MaglevDownloadState =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PAUSED
    }
}

enum class MaglevDownloadFilter(val label: String) {
    ALL("All"),
    DOWNLOADING("Downloading"),
    COMPLETED("Completed"),
    PAUSED("Paused"),
}

data class MaglevDownloadItem(
    val id: String,
    val url: String,
    val resolvedUrl: String? = null,
    val fileName: String,
    val mimeType: String? = null,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBps: Long = 0L,
    val etaSeconds: Long = -1L,
    val state: MaglevDownloadState = MaglevDownloadState.QUEUED,
    val etag: String? = null,
    val lastModified: String? = null,
    val isHls: Boolean = false,
    val segmentsDone: Int = 0,
    val segmentsTotal: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long = 0L,
    val elapsedSeconds: Long = -1L,
    val localPath: String? = null,
    val errorMessage: String? = null,
    val statusNote: String? = null,
    val referer: String? = null,
    val userAgent: String? = null,
    val attempts: Int = 0,
) {
    val progressFraction: Float
        get() = when {
            state == MaglevDownloadState.COMPLETED -> 1f
            isHls && segmentsTotal > 0 -> (segmentsDone.toFloat() / segmentsTotal.toFloat()).coerceIn(0f, 1f)
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    val isIndeterminate: Boolean
        get() = state.isActive && (
            state == MaglevDownloadState.RESOLVING ||
                (isHls && segmentsTotal <= 0) ||
                (!isHls && totalBytes <= 0L)
            )

    fun doneLabel(): String {
        val secs = when {
            elapsedSeconds >= 0L -> elapsedSeconds
            startedAtMs > 0L && finishedAtMs >= startedAtMs -> ((finishedAtMs - startedAtMs) / 1000.0).roundToLong()
            else -> -1L
        }
        return if (secs >= 0L) {
            if (secs < 60L) "Done in ${secs}s"
            else "Done in ${secs / 60L}m ${secs % 60L}s"
        } else {
            "Done"
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("url", url)
        if (!resolvedUrl.isNullOrBlank()) put("resolvedUrl", resolvedUrl)
        put("fileName", fileName)
        if (!mimeType.isNullOrBlank()) put("mimeType", mimeType)
        put("totalBytes", totalBytes)
        put("downloadedBytes", downloadedBytes)
        put("speedBps", speedBps)
        put("etaSeconds", etaSeconds)
        put("state", state.name)
        if (!etag.isNullOrBlank()) put("etag", etag)
        if (!lastModified.isNullOrBlank()) put("lastModified", lastModified)
        put("isHls", isHls)
        put("segmentsDone", segmentsDone)
        put("segmentsTotal", segmentsTotal)
        put("createdAtMs", createdAtMs)
        put("startedAtMs", startedAtMs)
        put("finishedAtMs", finishedAtMs)
        put("elapsedSeconds", elapsedSeconds)
        if (!localPath.isNullOrBlank()) put("localPath", localPath)
        if (!errorMessage.isNullOrBlank()) put("errorMessage", errorMessage)
        if (!statusNote.isNullOrBlank()) put("statusNote", statusNote)
        if (!referer.isNullOrBlank()) put("referer", referer)
        if (!userAgent.isNullOrBlank()) put("userAgent", userAgent)
        put("attempts", attempts)
    }

    companion object {
        fun fromJson(obj: JSONObject): MaglevDownloadItem? {
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            val url = obj.optString("url").takeIf { it.isNotBlank() } ?: return null
            val fileName = obj.optString("fileName").takeIf { it.isNotBlank() } ?: "download.bin"
            return MaglevDownloadItem(
                id = id,
                url = url,
                resolvedUrl = obj.optString("resolvedUrl").takeIf { it.isNotBlank() },
                fileName = fileName,
                mimeType = obj.optString("mimeType").takeIf { it.isNotBlank() },
                totalBytes = obj.optLong("totalBytes", -1L),
                downloadedBytes = obj.optLong("downloadedBytes", 0L).coerceAtLeast(0L),
                speedBps = obj.optLong("speedBps", 0L).coerceAtLeast(0L),
                etaSeconds = obj.optLong("etaSeconds", -1L),
                state = MaglevDownloadState.fromName(obj.optString("state")),
                etag = obj.optString("etag").takeIf { it.isNotBlank() },
                lastModified = obj.optString("lastModified").takeIf { it.isNotBlank() },
                isHls = obj.optBoolean("isHls", false),
                segmentsDone = obj.optInt("segmentsDone", 0).coerceAtLeast(0),
                segmentsTotal = obj.optInt("segmentsTotal", 0).coerceAtLeast(0),
                createdAtMs = obj.optLong("createdAtMs", 0L),
                startedAtMs = obj.optLong("startedAtMs", 0L),
                finishedAtMs = obj.optLong("finishedAtMs", 0L),
                elapsedSeconds = obj.optLong("elapsedSeconds", -1L),
                localPath = obj.optString("localPath").takeIf { it.isNotBlank() },
                errorMessage = obj.optString("errorMessage").takeIf { it.isNotBlank() },
                statusNote = obj.optString("statusNote").takeIf { it.isNotBlank() },
                referer = obj.optString("referer").takeIf { it.isNotBlank() },
                userAgent = obj.optString("userAgent").takeIf { it.isNotBlank() },
                attempts = obj.optInt("attempts", 0).coerceAtLeast(0),
            )
        }
    }
}

data class DetectedMediaItem(
    val id: String,
    val url: String,
    val normalizedUrl: String,
    val name: String,
    val ext: String?,
    val kind: String,
    val streamType: String?,
    val mimeType: String? = null,
    val referer: String? = null,
    val userAgent: String? = null,
    val pageUrl: String = "",
    val pageTitle: String = "",
    val askedOrder: Long = 0L,
    val detectedAtMs: Long = System.currentTimeMillis(),
) {
    val badgeLabel: String
        get() = when {
            streamType == "hls" -> "HLS"
            streamType == "dash" -> "DASH"
            !ext.isNullOrBlank() -> ext.uppercase(Locale.US)
            kind == "audio" -> "AUDIO"
            else -> "VIDEO"
        }
}

object MaglevFormatters {
    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "Unknown"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bps: Long): String {
        if (bps <= 0L) return ""
        return "${formatBytes(bps)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return ""
        if (seconds < 60L) return "${seconds}s left"
        val mins = seconds / 60L
        val secs = seconds % 60L
        if (mins < 60L) return "${mins}m ${secs}s left"
        val hrs = mins / 60L
        return "${hrs}h ${mins % 60L}m left"
    }
}
