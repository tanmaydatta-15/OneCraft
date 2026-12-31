package com.tanmaydatta.onecraft.ui.components

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Aggregated storage usage snapshot across Media, Documents, and Downloads. */
data class StorageUsageSnapshot(
    val mediaBytes: Long = 0L,
    val mediaCount: Int = 0,
    val documentsBytes: Long = 0L,
    val documentsCount: Int = 0,
    val downloadsBytes: Long = 0L,
    val downloadsCount: Int = 0,
    val deviceFreeBytes: Long = 0L,
    val deviceTotalBytes: Long = 0L,
) {
    val totalTrackedBytes: Long
        get() = (mediaBytes + documentsBytes + downloadsBytes).coerceAtLeast(0L)

    fun fractionOf(bytes: Long): Float {
        val total = totalTrackedBytes
        if (total <= 0L || bytes <= 0L) return 0f
        return (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    fun percentOf(bytes: Long): Int = (fractionOf(bytes) * 100f).roundToInt()
}

data class StorageChartSlice(
    val key: String,
    val label: String,
    val bytes: Long,
    val count: Int,
    val color: Color,
    val detail: String,
)

/**
 * Pure helper used by both the Canvas donut chart and unit tests.
 * Maps a tap angle in degrees (clockwise from 12 o'clock, 0..360) to a slice key.
 */
internal fun findSliceAtAngle(
    angleFromTopDegrees: Float,
    slices: List<StorageChartSlice>,
): String? {
    val total = slices.sumOf { it.bytes.coerceAtLeast(0L) }
    if (total <= 0L) return null
    val normalized = ((angleFromTopDegrees % 360f) + 360f) % 360f
    var cursor = 0f
    for (slice in slices) {
        if (slice.bytes <= 0L) continue
        val sweep = (slice.bytes.toFloat() / total.toFloat()) * 360f
        if (normalized >= cursor && normalized < cursor + sweep) {
            return slice.key
        }
        cursor += sweep
    }
    return slices.lastOrNull { it.bytes > 0L }?.key
}

/**
 * Computes real on-device storage distribution across Media, Documents, and Downloads
 * while deduplicating canonical paths so nested folders are never double-counted.
 */
object StorageUsageScanner {

    private data class Accumulator(var bytes: Long = 0L, var count: Int = 0)

    private val documentExtensions = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "rtf", "epub", "odt",
    )

    suspend fun scan(
        context: Context,
        extraAudioCacheBytes: Long = 0L,
        extraArtworkCacheBytes: Long = 0L,
        extraUpdatesBytes: Long = 0L,
    ): StorageUsageSnapshot = withContext(Dispatchers.IO) {
        val seenPaths = HashSet<String>(128)
        val media = Accumulator()
        val docs = Accumulator()
        val downloads = Accumulator()

        fun addDir(dir: File?, target: Accumulator, onlyDocExt: Boolean = false) {
            if (dir == null) return
            runCatching {
                if (!dir.exists()) return
                val stack = ArrayDeque<File>()
                stack.add(dir)
                var visited = 0
                while (stack.isNotEmpty() && visited < 4_000) {
                    val current = stack.removeLast()
                    val children = current.listFiles() ?: continue
                    for (child in children) {
                        visited++
                        if (child.isDirectory) {
                            stack.add(child)
                        } else if (child.isFile) {
                            val key = runCatching { child.canonicalPath }.getOrDefault(child.absolutePath)
                            if (!seenPaths.add(key)) continue
                            if (onlyDocExt) {
                                val ext = child.extension.lowercase()
                                if (ext !in documentExtensions) continue
                            }
                            target.bytes += child.length().coerceAtLeast(0L)
                            target.count++
                        }
                    }
                }
            }
        }

        val app = context.applicationContext

        // Media: app-scoped audio/video/artwork caches, voice memos, and exported Music/OneCraft files
        addDir(File(app.cacheDir, "onecraft_image_cache"), media)
        addDir(File(app.cacheDir, "image_cache"), media)
        addDir(File(app.filesDir, "artist_artwork"), media)
        addDir(File(app.cacheDir, "audio"), media)
        addDir(File(app.cacheDir, "media_cache"), media)
        addDir(app.getExternalFilesDir(Environment.DIRECTORY_MUSIC), media)
        addDir(app.getExternalFilesDir(Environment.DIRECTORY_MOVIES), media)
        addDir(app.getExternalFilesDir(Environment.DIRECTORY_PICTURES), media)
        runCatching {
            val publicMusic = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            addDir(File(publicMusic, "OneCraft"), media)
            addDir(File(publicMusic, "OneCraft Memos"), media)
        }

        // Documents: app-managed PDFs, exports, office templates, and OneCraft Documents folders
        addDir(app.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), docs)
        addDir(File(app.filesDir, "documents"), docs)
        addDir(File(app.filesDir, "pdf_cache"), docs)
        addDir(File(app.cacheDir, "pdf"), docs)
        addDir(File(app.cacheDir, "exports"), docs)
        runCatching {
            val publicDocs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            addDir(File(publicDocs, "OneCraft"), docs)
            if (docs.count == 0) {
                addDir(publicDocs, docs, onlyDocExt = true)
            }
        }

        // Downloads: OneCraft download folders, updates cache, and shared temp exports
        addDir(app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), downloads)
        addDir(File(app.filesDir, "downloads"), downloads)
        addDir(File(app.cacheDir, "updates"), downloads)
        addDir(File(app.cacheDir, "shared"), downloads)
        runCatching {
            val publicDl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            addDir(File(publicDl, "OneCraft"), downloads)
        }

        val mediaTotal = maxOf(media.bytes, (extraAudioCacheBytes + extraArtworkCacheBytes).coerceAtLeast(0L))
        val downloadsTotal = maxOf(downloads.bytes, extraUpdatesBytes.coerceAtLeast(0L))

        val (freeBytes, totalBytes) = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.availableBytes to stat.totalBytes
        }.getOrDefault(0L to 0L)

        StorageUsageSnapshot(
            mediaBytes = mediaTotal,
            mediaCount = media.count,
            documentsBytes = docs.bytes,
            documentsCount = docs.count,
            downloadsBytes = downloadsTotal,
            downloadsCount = downloads.count,
            deviceFreeBytes = freeBytes,
            deviceTotalBytes = totalBytes,
        )
    }
}

/**
 * Interactive native Canvas storage usage breakdown card displaying distribution
 * across Media, Documents, and Downloads with a donut chart, stacked bar, and legend.
 */
@Composable
fun StorageUsageBreakdownCard(
    modifier: Modifier = Modifier,
    refreshKey: Any? = Unit,
    extraAudioCacheBytes: Long = 0L,
    extraArtworkCacheBytes: Long = 0L,
    extraUpdatesBytes: Long = 0L,
    onRefreshRequested: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf(StorageUsageSnapshot()) }
    var isScanning by remember { mutableStateOf(true) }
    var selectedKey by remember { mutableStateOf<String?>(null) }

    suspend fun runScan() {
        isScanning = true
        snapshot = StorageUsageScanner.scan(
            context = context,
            extraAudioCacheBytes = extraAudioCacheBytes,
            extraArtworkCacheBytes = extraArtworkCacheBytes,
            extraUpdatesBytes = extraUpdatesBytes,
        )
        isScanning = false
    }

    LaunchedEffect(refreshKey, extraAudioCacheBytes, extraArtworkCacheBytes, extraUpdatesBytes) {
        runScan()
    }

    val mediaColor = MaterialTheme.colorScheme.primary
    val docsColor = MaterialTheme.colorScheme.tertiary
    val downloadsColor = MaterialTheme.colorScheme.secondary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    val slices = remember(snapshot, mediaColor, docsColor, downloadsColor) {
        listOf(
            StorageChartSlice(
                key = "media",
                label = "Media",
                bytes = snapshot.mediaBytes,
                count = snapshot.mediaCount,
                color = mediaColor,
                detail = "Audio cache, artwork & voice memos",
            ),
            StorageChartSlice(
                key = "documents",
                label = "Documents",
                bytes = snapshot.documentsBytes,
                count = snapshot.documentsCount,
                color = docsColor,
                detail = "PDFs, exports & saved documents",
            ),
            StorageChartSlice(
                key = "downloads",
                label = "Downloads",
                bytes = snapshot.downloadsBytes,
                count = snapshot.downloadsCount,
                color = downloadsColor,
                detail = "Offline files, updates & shared temp",
            ),
        )
    }

    val activeSlice = remember(selectedKey, slices) {
        slices.firstOrNull { it.key == selectedKey }
    }
    val animationProgress by animateFloatAsState(
        targetValue = if (isScanning) 0.25f else 1f,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "storage_donut_progress",
    )

    val totalTracked = snapshot.totalTrackedBytes
    val centerTitle = activeSlice?.label ?: "Total used"
    val centerSize = Formatter.formatShortFileSize(
        context,
        activeSlice?.bytes ?: totalTracked,
    )
    val centerSub = when {
        activeSlice != null && totalTracked > 0L ->
            "${snapshot.percentOf(activeSlice.bytes)}% of tracked"
        totalTracked > 0L ->
            if (snapshot.deviceFreeBytes > 0L) {
                "${Formatter.formatShortFileSize(context, snapshot.deviceFreeBytes)} free"
            } else {
                "Media, docs & downloads"
            }
        else -> "No files yet"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .testTag("storage_usage_chart_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Storage distribution",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Media, documents & downloads (tap a slice)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        onRefreshRequested?.invoke()
                        scope.launch { runScan() }
                    },
                    modifier = Modifier.testTag("storage_chart_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh storage usage breakdown",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .semantics {
                        contentDescription = buildString {
                            append("Storage distribution chart. ")
                            slices.forEach {
                                append("${it.label} ${Formatter.formatShortFileSize(context, it.bytes)} (${snapshot.percentOf(it.bytes)} percent). ")
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    modifier = Modifier
                        .size(164.dp)
                        .testTag("storage_usage_donut_canvas")
                        .pointerInput(slices) {
                            detectTapGestures { offset ->
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val dx = offset.x - center.x
                                val dy = offset.y - center.y
                                val dist = hypot(dx, dy)
                                val outerRadius = minOf(size.width, size.height) / 2f
                                if (dist < outerRadius * 0.42f) {
                                    selectedKey = null
                                } else {
                                    val rad = atan2(dy.toDouble(), dx.toDouble())
                                    val degFromTop = ((rad * 180.0 / PI) + 90.0 + 360.0) % 360.0
                                    val hit = findSliceAtAngle(degFromTop.toFloat(), slices)
                                    selectedKey = if (hit == selectedKey) null else hit
                                }
                            }
                        },
                ) {
                    val baseStroke = 18.dp.toPx()
                    val selectedStroke = 23.dp.toPx()
                    val inset = selectedStroke / 2f + 2.dp.toPx()
                    val diameter = minOf(size.width, size.height) - inset * 2f
                    val arcSize = Size(diameter, diameter)
                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)

                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = baseStroke, cap = StrokeCap.Round),
                    )

                    if (totalTracked > 0L) {
                        val nonZeroCount = slices.count { it.bytes > 0L }
                        val gapDeg = if (nonZeroCount > 1) 4f else 0f
                        var startDeg = -90f
                        slices.forEach { slice ->
                            if (slice.bytes > 0L) {
                                val rawSweep = (slice.bytes.toFloat() / totalTracked.toFloat()) * 360f * animationProgress
                                val drawSweep = (rawSweep - gapDeg).coerceAtLeast(1.5f)
                                val isSelected = selectedKey == slice.key
                                val alpha = if (selectedKey == null || isSelected) 1f else 0.35f
                                drawArc(
                                    color = slice.color.copy(alpha = alpha),
                                    startAngle = startDeg + gapDeg / 2f,
                                    sweepAngle = drawSweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(
                                        width = if (isSelected) selectedStroke else baseStroke,
                                        cap = StrokeCap.Round,
                                    ),
                                )
                                startDeg += rawSweep
                            }
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) {
                    Text(
                        text = centerTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = centerSize,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    Text(
                        text = centerSub,
                        style = MaterialTheme.typography.labelSmall,
                        color = activeSlice?.color ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(CircleShape)
                    .testTag("storage_usage_bar_canvas"),
            ) {
                drawRoundRect(
                    color = trackColor,
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                    size = size,
                )
                if (totalTracked > 0L) {
                    var xOffset = 0f
                    val barGap = 2.dp.toPx()
                    slices.forEach { slice ->
                        if (slice.bytes > 0L) {
                            val segWidth = (slice.bytes.toFloat() / totalTracked.toFloat()) * size.width * animationProgress
                            val w = (segWidth - barGap).coerceAtLeast(3.dp.toPx())
                            val alpha = if (selectedKey == null || selectedKey == slice.key) 1f else 0.35f
                            drawRoundRect(
                                color = slice.color.copy(alpha = alpha),
                                topLeft = Offset(xOffset, 0f),
                                size = Size(w.coerceAtMost((size.width - xOffset).coerceAtLeast(0f)), size.height),
                                cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                            )
                            xOffset += segWidth
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                slices.forEach { slice ->
                    val isSelected = selectedKey == slice.key
                    val pct = snapshot.percentOf(slice.bytes)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.surfaceContainerHighest
                                else Color.Transparent,
                            )
                            .clickable {
                                selectedKey = if (isSelected) null else slice.key
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("storage_slice_${slice.key}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(slice.color),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = slice.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (slice.count > 0) {
                                    "${slice.detail} · ${slice.count} files"
                                } else {
                                    slice.detail
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = Formatter.formatShortFileSize(context, slice.bytes),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = slice.color,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}
