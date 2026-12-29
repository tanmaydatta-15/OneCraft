package com.tanmaydatta.onecraft.data.diagnostics

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.tanmaydatta.onecraft.BuildConfig
import com.tanmaydatta.onecraft.data.sources.RegionResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PlaybackLogEntry(
    val timestampMs: Long,
    val tag: String,
    val message: String,
    val isError: Boolean = false,
)

data class ActiveStreamSnapshot(
    val title: String = "",
    val source: String = "",
    val container: String = "",
    val codec: String = "",
    val itag: Int? = null,
    val bitrateKbps: Int = 0,
    val httpStatus: Int? = null,
    val urlHost: String = "",
)

/**
 * Zero-overhead in-memory ring buffer capturing stream resolution, codecs, itags, HTTP status,
 * and download pipeline events for the live Playback report diagnostic screen.
 */
object PlaybackReportLogger {
    private const val MAX_ENTRIES = 120
    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    private val lock = Any()
    private val buffer = ArrayDeque<PlaybackLogEntry>(MAX_ENTRIES)

    private val _entries = MutableStateFlow<List<PlaybackLogEntry>>(emptyList())
    val entries: StateFlow<List<PlaybackLogEntry>> = _entries.asStateFlow()

    private val _snapshot = MutableStateFlow(ActiveStreamSnapshot())
    val snapshot: StateFlow<ActiveStreamSnapshot> = _snapshot.asStateFlow()

    fun log(tag: String, message: String, isError: Boolean = false) {
        val entry = PlaybackLogEntry(
            timestampMs = System.currentTimeMillis(),
            tag = tag,
            message = message,
            isError = isError,
        )
        synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) buffer.removeFirst()
            buffer.addLast(entry)
            _entries.value = buffer.toList()
        }
    }

    fun updateStream(
        title: String? = null,
        source: String? = null,
        container: String? = null,
        codec: String? = null,
        itag: Int? = null,
        bitrateKbps: Int? = null,
        httpStatus: Int? = null,
        urlHost: String? = null,
    ) {
        val cur = _snapshot.value
        _snapshot.value = cur.copy(
            title = title ?: cur.title,
            source = source ?: cur.source,
            container = container ?: cur.container,
            codec = codec ?: cur.codec,
            itag = itag ?: cur.itag,
            bitrateKbps = bitrateKbps ?: cur.bitrateKbps,
            httpStatus = httpStatus ?: cur.httpStatus,
            urlHost = urlHost ?: cur.urlHost,
        )
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _entries.value = emptyList()
        }
    }

    fun detectNetworkType(context: Context): String {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "Unknown"
        val network = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(network) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Connected"
        }
    }

    fun buildReport(context: Context, qualityLabel: String = "Adaptive / Opus"): String {
        val snap = _snapshot.value
        val logs = _entries.value
        val region = RegionResolver.resolve(context)
        val regionOverride = RegionResolver.getOverride()
        val network = detectNetworkType(context)
        val fmt = timeFormat.get() ?: SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

        return buildString {
            appendLine("OneCraft Playback Report")
            appendLine("========================")
            appendLine("App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Network: $network")
            appendLine("Active region: $region (setting: $regionOverride)")
            appendLine("Quality setting: $qualityLabel")
            if (snap.container.isNotBlank() || snap.codec.isNotBlank()) {
                val itagStr = snap.itag?.let { " · itag $it" }.orEmpty()
                val brStr = if (snap.bitrateKbps > 0) " · ${snap.bitrateKbps} kbps" else ""
                appendLine("Active stream: ${snap.codec.ifBlank { "?" }} / ${snap.container.ifBlank { "?" }}$itagStr$brStr")
            }
            if (snap.httpStatus != null) {
                appendLine("Last HTTP status: ${snap.httpStatus}${if (snap.urlHost.isNotBlank()) " (${snap.urlHost})" else ""}")
            }
            if (snap.title.isNotBlank()) {
                appendLine("Track: ${snap.title}${if (snap.source.isNotBlank()) " [${snap.source}]" else ""}")
            }
            appendLine()
            appendLine("Stream Resolution Logs (${logs.size}):")
            if (logs.isEmpty()) {
                appendLine("  (No stream events recorded yet)")
            } else {
                logs.asReversed().forEach { e ->
                    val lvl = if (e.isError) "ERR" else "OK "
                    appendLine("  [${fmt.format(Date(e.timestampMs))}] $lvl [${e.tag}] ${e.message}")
                }
            }
        }
    }
}
