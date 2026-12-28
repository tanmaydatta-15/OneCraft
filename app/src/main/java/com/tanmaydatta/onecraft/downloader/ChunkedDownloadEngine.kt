package com.tanmaydatta.onecraft.downloader

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.random.Random

enum class ChunkStatus {
    PENDING,
    RUNNING,
    DONE,
    FAILED,
}

data class ChunkState(
    val index: Int,
    val start: Long,
    val end: Long,
    val downloadedBytes: Long = 0L,
    val status: ChunkStatus = ChunkStatus.PENDING,
) {
    val totalBytes: Long get() = (end - start + 1L).coerceAtLeast(0L)
    val isComplete: Boolean get() = status == ChunkStatus.DONE || downloadedBytes >= totalBytes
    val resumeOffset: Long get() = (start + downloadedBytes.coerceIn(0L, totalBytes))
}

data class ChunkDownloadPlan(
    val totalBytes: Long,
    val parallel: Boolean,
    val streamCount: Int,
    val chunks: List<ChunkState>,
)

data class ProbeResult(
    val url: String,
    val totalBytes: Long,
    val supportsRanges: Boolean,
    val contentType: String? = null,
    val contentDisposition: String? = null,
)

data class ChunkProgressSnapshot(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val activeStreams: Int,
    val etaSeconds: Long?,
)

/**
 * Multi-stream parallel HTTP Range downloader.
 * - Probes with HEAD (falling back to GET Range: bytes=0-0) to detect Content-Length & Accept-Ranges.
 * - Splits files >= 2 MB across 1..8 concurrent streams (default 4), writing via FileChannel offsets.
 * - Persists per-chunk state to `<target>.part.meta.json` for safe resume across interruptions.
 * - Auto-throttles concurrency on HTTP 429/503, falls back to a single stream on HTTP 200/unknown size.
 * - Reports combined progress at ~4 Hz with 15s stall timeout and exponential backoff + jitter.
 */
class ChunkedDownloadEngine(
    private val client: OkHttpClient = defaultClient(),
    private val minParallelBytes: Long = DEFAULT_MIN_PARALLEL_BYTES,
    private val stallTimeoutMs: Long = DEFAULT_STALL_TIMEOUT_MS,
    private val maxRetriesPerChunk: Int = 3,
    private val progressIntervalMs: Long = 250L,
) {
    companion object {
        const val DEFAULT_STREAMS = 4
        const val MIN_STREAMS = 1
        const val MAX_STREAMS = 8
        const val DEFAULT_MIN_PARALLEL_BYTES = 2L * 1024L * 1024L // 2 MB
        const val DEFAULT_STALL_TIMEOUT_MS = 15_000L
        private const val BUFFER_BYTES = 64 * 1024

        fun defaultClient(): OkHttpClient {
            val dispatcher = Dispatcher().apply {
                maxRequests = 48
                maxRequestsPerHost = 12
            }
            return OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(ConnectionPool(24, 5, TimeUnit.MINUTES))
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        /**
         * Pure chunk planner guaranteeing non-overlapping, gap-free coverage of [0, totalBytes - 1].
         * Handles odd sizes, 1-byte files, unknown sizes, and clamps streamCount to 1..8.
         */
        fun planChunks(
            totalBytes: Long,
            requestedStreams: Int = DEFAULT_STREAMS,
            supportsRanges: Boolean = true,
            minParallelBytes: Long = DEFAULT_MIN_PARALLEL_BYTES,
        ): ChunkDownloadPlan {
            val clampedStreams = requestedStreams.coerceIn(MIN_STREAMS, MAX_STREAMS)
            if (totalBytes <= 0L) {
                return ChunkDownloadPlan(
                    totalBytes = -1L,
                    parallel = false,
                    streamCount = 1,
                    chunks = emptyList(),
                )
            }
            if (!supportsRanges || totalBytes < minParallelBytes || clampedStreams == 1) {
                return ChunkDownloadPlan(
                    totalBytes = totalBytes,
                    parallel = false,
                    streamCount = 1,
                    chunks = listOf(ChunkState(index = 0, start = 0L, end = totalBytes - 1L)),
                )
            }

            val effectiveStreams = min(clampedStreams.toLong(), totalBytes).toInt().coerceAtLeast(1)
            val baseSize = totalBytes / effectiveStreams
            val remainder = totalBytes % effectiveStreams
            val chunks = ArrayList<ChunkState>(effectiveStreams)
            var cursor = 0L
            for (i in 0 until effectiveStreams) {
                val extra = if (i < remainder) 1L else 0L
                val size = baseSize + extra
                val end = cursor + size - 1L
                chunks += ChunkState(index = i, start = cursor, end = end)
                cursor = end + 1L
            }
            return ChunkDownloadPlan(
                totalBytes = totalBytes,
                parallel = effectiveStreams > 1,
                streamCount = effectiveStreams,
                chunks = chunks,
            )
        }

        private fun escapeJson(value: String): String = buildString(value.length + 8) {
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }

        private fun unescapeJson(value: String): String = buildString(value.length) {
            var i = 0
            while (i < value.length) {
                val ch = value[i]
                if (ch == '\\' && i + 1 < value.length) {
                    when (val next = value[i + 1]) {
                        '\\' -> append('\\')
                        '"' -> append('"')
                        'n' -> append('\n')
                        'r' -> append('\r')
                        't' -> append('\t')
                        '/' -> append('/')
                        else -> append(next)
                    }
                    i += 2
                } else {
                    append(ch)
                    i += 1
                }
            }
        }

        private val META_URL_REGEX = Regex("\"url\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        private val META_TOTAL_REGEX = Regex("\"totalBytes\"\\s*:\\s*(-?\\d+)")
        private val META_CHUNKS_BLOCK_REGEX = Regex("\"chunks\"\\s*:\\s*\\[(.*)]", RegexOption.DOT_MATCHES_ALL)
        private val META_OBJ_REGEX = Regex("\\{([^{}]*)}")
        private val FIELD_INDEX_REGEX = Regex("\"index\"\\s*:\\s*(\\d+)")
        private val FIELD_START_REGEX = Regex("\"start\"\\s*:\\s*(\\d+)")
        private val FIELD_END_REGEX = Regex("\"end\"\\s*:\\s*(\\d+)")
        private val FIELD_DOWNLOADED_REGEX = Regex("\"downloadedBytes\"\\s*:\\s*(\\d+)")
        private val FIELD_STATUS_REGEX = Regex("\"status\"\\s*:\\s*\"([A-Z_]+)\"")

        fun serializeMeta(url: String, totalBytes: Long, chunks: List<ChunkState>): String = buildString {
            append("{\"url\":\"")
            append(escapeJson(url))
            append("\",\"totalBytes\":")
            append(totalBytes)
            append(",\"chunks\":[")
            chunks.forEachIndexed { idx, c ->
                if (idx > 0) append(',')
                append("{\"index\":")
                append(c.index)
                append(",\"start\":")
                append(c.start)
                append(",\"end\":")
                append(c.end)
                append(",\"downloadedBytes\":")
                append(c.downloadedBytes)
                append(",\"status\":\"")
                append(c.status.name)
                append("\"}")
            }
            append("]}")
        }

        fun deserializeMeta(raw: String, expectedUrl: String, expectedTotalBytes: Long): List<ChunkState>? =
            runCatching {
                val urlMatch = META_URL_REGEX.find(raw) ?: return@runCatching null
                if (unescapeJson(urlMatch.groupValues[1]) != expectedUrl) return@runCatching null
                val totalMatch = META_TOTAL_REGEX.find(raw) ?: return@runCatching null
                if (totalMatch.groupValues[1].toLongOrNull() != expectedTotalBytes) return@runCatching null
                val chunksBlock = META_CHUNKS_BLOCK_REGEX.find(raw)?.groupValues?.get(1) ?: return@runCatching null
                val out = mutableListOf<ChunkState>()
                META_OBJ_REGEX.findAll(chunksBlock).forEachIndexed { i, match ->
                    val obj = match.groupValues[1]
                    val start = FIELD_START_REGEX.find(obj)?.groupValues?.get(1)?.toLongOrNull() ?: return@runCatching null
                    val end = FIELD_END_REGEX.find(obj)?.groupValues?.get(1)?.toLongOrNull() ?: return@runCatching null
                    if (start < 0L || end < start) return@runCatching null
                    val maxLen = end - start + 1L
                    val downloaded = (FIELD_DOWNLOADED_REGEX.find(obj)?.groupValues?.get(1)?.toLongOrNull() ?: 0L)
                        .coerceIn(0L, maxLen)
                    val statusRaw = FIELD_STATUS_REGEX.find(obj)?.groupValues?.get(1).orEmpty()
                    val status = runCatching { ChunkStatus.valueOf(statusRaw) }.getOrDefault(ChunkStatus.PENDING)
                    val index = FIELD_INDEX_REGEX.find(obj)?.groupValues?.get(1)?.toIntOrNull() ?: i
                    out += ChunkState(
                        index = index,
                        start = start,
                        end = end,
                        downloadedBytes = downloaded,
                        status = if (downloaded >= maxLen) ChunkStatus.DONE else status,
                    )
                }
                out.takeIf { it.isNotEmpty() }
            }.getOrNull()

        fun partFileFor(destination: File): File = File(destination.parentFile, "${destination.name}.part")
        fun metaFileFor(destination: File): File = File(destination.parentFile, "${destination.name}.part.meta.json")
    }

    suspend fun probe(url: String, headers: Map<String, String> = emptyMap()): ProbeResult =
        withContext(Dispatchers.IO) {
            // 1. Try HEAD first
            val headResult = runCatching {
                val reqBuilder = Request.Builder().url(url).head()
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                    ProbeResult(
                        url = resp.request.url.toString(),
                        totalBytes = len,
                        supportsRanges = acceptRanges && len > 0L,
                        contentType = resp.header("Content-Type"),
                        contentDisposition = resp.header("Content-Disposition"),
                    )
                }
            }.getOrNull()
            if (headResult != null && headResult.totalBytes > 0L && headResult.supportsRanges) {
                return@withContext headResult
            }

            // 2. Fallback: GET Range: bytes=0-0
            val rangeReq = Request.Builder().url(url).header("Range", "bytes=0-0")
            headers.forEach { (k, v) -> rangeReq.header(k, v) }
            client.newCall(rangeReq.build()).execute().use { resp ->
                if (resp.code == 206) {
                    val contentRange = resp.header("Content-Range").orEmpty()
                    val total = contentRange.substringAfterLast('/', "").toLongOrNull()
                        ?: headResult?.totalBytes
                        ?: -1L
                    ProbeResult(
                        url = resp.request.url.toString(),
                        totalBytes = total,
                        supportsRanges = total > 0L,
                        contentType = resp.header("Content-Type") ?: headResult?.contentType,
                        contentDisposition = resp.header("Content-Disposition") ?: headResult?.contentDisposition,
                    )
                } else if (resp.isSuccessful) {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: headResult?.totalBytes ?: -1L
                    ProbeResult(
                        url = resp.request.url.toString(),
                        totalBytes = len,
                        supportsRanges = false,
                        contentType = resp.header("Content-Type") ?: headResult?.contentType,
                        contentDisposition = resp.header("Content-Disposition") ?: headResult?.contentDisposition,
                    )
                } else {
                    throw IOException("HTTP ${resp.code} probing URL")
                }
            }
        }

    suspend fun download(
        url: String,
        destination: File,
        requestedStreams: Int = DEFAULT_STREAMS,
        headers: Map<String, String> = emptyMap(),
        onProgress: (ChunkProgressSnapshot) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        destination.parentFile?.mkdirs()
        val partFile = partFileFor(destination)
        val metaFile = metaFileFor(destination)

        val probeInfo = probe(url, headers)
        val plan = planChunks(
            totalBytes = probeInfo.totalBytes,
            requestedStreams = requestedStreams,
            supportsRanges = probeInfo.supportsRanges,
            minParallelBytes = minParallelBytes,
        )

        if (!plan.parallel) {
            return@withContext downloadSingleStream(
                url = probeInfo.url,
                destination = destination,
                partFile = partFile,
                metaFile = metaFile,
                expectedTotalBytes = probeInfo.totalBytes,
                headers = headers,
                onProgress = onProgress,
            )
        }

        // Load saved per-chunk resume state only if URL, totalBytes, and .part file exist cleanly
        val savedChunks = if (partFile.exists() && partFile.length() == plan.totalBytes && metaFile.exists()) {
            deserializeMeta(runCatching { metaFile.readText() }.getOrDefault(""), probeInfo.url, plan.totalBytes)
        } else {
            null
        }
        val chunks = (savedChunks ?: plan.chunks).toMutableList()
        if (!partFile.exists() || partFile.length() != plan.totalBytes) {
            RandomAccessFile(partFile, "rw").use { raf -> raf.setLength(plan.totalBytes) }
            metaFile.writeText(serializeMeta(probeInfo.url, plan.totalBytes, chunks))
        }

        val totalDownloaded = AtomicLong(chunks.sumOf { it.downloadedBytes })
        val activeStreams = AtomicInteger(0)
        val maxPermits = AtomicInteger(plan.streamCount.coerceIn(MIN_STREAMS, MAX_STREAMS))
        val semaphore = Semaphore(maxPermits.get())
        val metaLock = Any()

        fun persistMetaLocked() {
            runCatching { metaFile.writeText(serializeMeta(probeInfo.url, plan.totalBytes, chunks)) }
        }

        coroutineScope {
            // Single ~4 Hz progress aggregator
            val progressJob = launch {
                var lastBytes = totalDownloaded.get()
                var lastTime = System.currentTimeMillis()
                while (isActive) {
                    delay(progressIntervalMs)
                    val now = System.currentTimeMillis()
                    val current = totalDownloaded.get()
                    val dtMs = (now - lastTime).coerceAtLeast(1L)
                    val speed = ((current - lastBytes).coerceAtLeast(0L) * 1000L) / dtMs
                    lastBytes = current
                    lastTime = now
                    val remaining = (plan.totalBytes - current).coerceAtLeast(0L)
                    val eta = if (speed > 0L) remaining / speed else null
                    onProgress(
                        ChunkProgressSnapshot(
                            downloadedBytes = current.coerceAtMost(plan.totalBytes),
                            totalBytes = plan.totalBytes,
                            speedBytesPerSec = speed,
                            activeStreams = activeStreams.get(),
                            etaSeconds = eta,
                        )
                    )
                }
            }

            try {
                val jobs = chunks.indices.map { idx ->
                    async {
                        if (chunks[idx].isComplete) return@async
                        semaphore.withPermit {
                            // Respect auto-throttle when 429/503 lowered concurrency
                            while (activeStreams.get() >= maxPermits.get() && activeStreams.get() > 0) {
                                delay(120L)
                            }
                            activeStreams.incrementAndGet()
                            try {
                                downloadChunkWithRetry(
                                    url = probeInfo.url,
                                    partFile = partFile,
                                    chunkIndex = idx,
                                    chunks = chunks,
                                    headers = headers,
                                    totalDownloaded = totalDownloaded,
                                    maxPermits = maxPermits,
                                    metaLock = metaLock,
                                    persistMeta = ::persistMetaLocked,
                                )
                            } finally {
                                activeStreams.decrementAndGet()
                            }
                        }
                    }
                }
                jobs.awaitAll()
            } finally {
                progressJob.cancel()
            }
        }

        val finalSize = partFile.length()
        if (plan.totalBytes > 0L && finalSize != plan.totalBytes) {
            throw IOException("Incomplete download: expected ${plan.totalBytes} bytes, got $finalSize bytes")
        }
        onProgress(
            ChunkProgressSnapshot(
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                speedBytesPerSec = 0L,
                activeStreams = 0,
                etaSeconds = 0L,
            )
        )
        atomicRename(partFile, destination)
        metaFile.delete()
        destination
    }

    private suspend fun downloadChunkWithRetry(
        url: String,
        partFile: File,
        chunkIndex: Int,
        chunks: MutableList<ChunkState>,
        headers: Map<String, String>,
        totalDownloaded: AtomicLong,
        maxPermits: AtomicInteger,
        metaLock: Any,
        persistMeta: () -> Unit,
    ) {
        var attempt = 0
        while (true) {
            val state = synchronized(metaLock) {
                val current = chunks[chunkIndex]
                chunks[chunkIndex] = current.copy(status = ChunkStatus.RUNNING)
                persistMeta()
                current
            }
            if (state.isComplete) return

            val rangeStart = state.resumeOffset
            val rangeEnd = state.end
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("Range", "bytes=$rangeStart-$rangeEnd")
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }

                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 429 || resp.code == 503) {
                        val currentLimit = maxPermits.get()
                        if (currentLimit > 1) {
                            maxPermits.compareAndSet(currentLimit, (currentLimit - 1).coerceAtLeast(1))
                        }
                        throw RetryableHttpException(resp.code)
                    }
                    if (resp.code != 206 && !(resp.code == 200 && rangeStart == 0L)) {
                        throw IOException("Unexpected HTTP ${resp.code} for range bytes=$rangeStart-$rangeEnd")
                    }
                    val body = resp.body ?: throw IOException("Empty response body for chunk $chunkIndex")
                    streamIntoFileOffset(
                        resp = resp,
                        partFile = partFile,
                        initialOffset = rangeStart,
                        chunkIndex = chunkIndex,
                        chunks = chunks,
                        totalDownloaded = totalDownloaded,
                        metaLock = metaLock,
                        persistMeta = persistMeta,
                        expectedEnd = rangeEnd,
                    )
                    body.close()
                }
                synchronized(metaLock) {
                    val done = chunks[chunkIndex]
                    chunks[chunkIndex] = done.copy(status = ChunkStatus.DONE, downloadedBytes = done.totalBytes)
                    persistMeta()
                }
                return
            } catch (ce: CancellationException) {
                synchronized(metaLock) {
                    val cur = chunks[chunkIndex]
                    if (!cur.isComplete) chunks[chunkIndex] = cur.copy(status = ChunkStatus.PENDING)
                    persistMeta()
                }
                throw ce
            } catch (e: Throwable) {
                attempt++
                if (attempt > maxRetriesPerChunk) {
                    synchronized(metaLock) {
                        val cur = chunks[chunkIndex]
                        chunks[chunkIndex] = cur.copy(status = ChunkStatus.FAILED)
                        persistMeta()
                    }
                    throw e
                }
                val baseBackoff = 400L * (1L shl (attempt - 1).coerceAtMost(4))
                val jitter = Random.nextLong(50L, 300L)
                delay(baseBackoff + jitter)
            }
        }
    }

    private fun streamIntoFileOffset(
        resp: Response,
        partFile: File,
        initialOffset: Long,
        chunkIndex: Int,
        chunks: MutableList<ChunkState>,
        totalDownloaded: AtomicLong,
        metaLock: Any,
        persistMeta: () -> Unit,
        expectedEnd: Long,
    ) {
        val input = resp.body?.byteStream() ?: throw IOException("Missing stream")
        val buffer = ByteArray(BUFFER_BYTES)
        var writePos = initialOffset
        var lastProgressAt = System.currentTimeMillis()
        var lastMetaFlushAt = lastProgressAt

        RandomAccessFile(partFile, "rw").use { raf ->
            val channel = raf.channel
            while (writePos <= expectedEnd) {
                val read = input.read(buffer, 0, min(buffer.size.toLong(), expectedEnd - writePos + 1L).toInt())
                if (read == -1) break
                val now = System.currentTimeMillis()
                if (read == 0) {
                    if (now - lastProgressAt > stallTimeoutMs) {
                        throw IOException("Chunk $chunkIndex stalled for ${stallTimeoutMs / 1000}s")
                    }
                    continue
                }
                lastProgressAt = now
                channel.write(ByteBuffer.wrap(buffer, 0, read), writePos)
                writePos += read
                totalDownloaded.addAndGet(read.toLong())

                if (now - lastMetaFlushAt >= 1000L) {
                    lastMetaFlushAt = now
                    synchronized(metaLock) {
                        val cur = chunks[chunkIndex]
                        chunks[chunkIndex] = cur.copy(downloadedBytes = (writePos - cur.start).coerceAtMost(cur.totalBytes))
                        persistMeta()
                    }
                }
            }
        }
        synchronized(metaLock) {
            val cur = chunks[chunkIndex]
            chunks[chunkIndex] = cur.copy(downloadedBytes = (writePos - cur.start).coerceAtMost(cur.totalBytes))
            persistMeta()
        }
    }

    private suspend fun downloadSingleStream(
        url: String,
        destination: File,
        partFile: File,
        metaFile: File,
        expectedTotalBytes: Long,
        headers: Map<String, String>,
        onProgress: (ChunkProgressSnapshot) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val reqBuilder = Request.Builder().url(url)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} downloading file")
            val body = resp.body ?: throw IOException("Empty response body")
            val total = if (expectedTotalBytes > 0L) expectedTotalBytes else body.contentLength()
            val buffer = ByteArray(BUFFER_BYTES)
            var downloaded = 0L
            var lastBytes = 0L
            var lastReportAt = System.currentTimeMillis()
            var lastDataAt = lastReportAt

            partFile.outputStream().use { out ->
                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        val now = System.currentTimeMillis()
                        if (read == 0) {
                            if (now - lastDataAt > stallTimeoutMs) {
                                throw IOException("Stream stalled for ${stallTimeoutMs / 1000}s")
                            }
                            continue
                        }
                        lastDataAt = now
                        out.write(buffer, 0, read)
                        downloaded += read
                        if (now - lastReportAt >= progressIntervalMs) {
                            val dtMs = (now - lastReportAt).coerceAtLeast(1L)
                            val speed = ((downloaded - lastBytes).coerceAtLeast(0L) * 1000L) / dtMs
                            lastBytes = downloaded
                            lastReportAt = now
                            val eta = if (total > 0L && speed > 0L) (total - downloaded).coerceAtLeast(0L) / speed else null
                            onProgress(ChunkProgressSnapshot(downloaded, total, speed, 1, eta))
                        }
                    }
                }
            }
            if (total > 0L && downloaded != total) {
                throw IOException("Incomplete download: expected $total bytes, got $downloaded bytes")
            }
            onProgress(ChunkProgressSnapshot(downloaded, downloaded, 0L, 0, 0L))
        }
        atomicRename(partFile, destination)
        metaFile.delete()
        destination
    }

    private fun atomicRename(source: File, target: File) {
        if (target.exists() && !target.delete()) {
            throw IOException("Failed to replace existing file: ${target.name}")
        }
        if (!source.renameTo(target)) {
            source.copyTo(target, overwrite = true)
            source.delete()
        }
    }

    private class RetryableHttpException(code: Int) : IOException("Throttled with HTTP $code")
}
