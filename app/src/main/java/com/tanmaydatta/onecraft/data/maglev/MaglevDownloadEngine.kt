/*
 * Adapted from Kaos599/Maglev transfer.rs, redirect.rs, dispatch.rs, and stream/fetch.rs (GPL-3.0).
 * See THIRD_PARTY_NOTICES.md.
 */
package com.tanmaydatta.onecraft.data.maglev

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

class SafeRedirectException(message: String) : IOException(message)

class MaglevDownloadEngine(private val context: Context) {

    val store = MaglevDownloadStore(context)
    val items: StateFlow<List<MaglevDownloadItem>> = store.items

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .build()

    private fun downloadDir(): File {
        val ext = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val base = if (ext != null) File(ext, "Maglev") else File(context.filesDir, "maglev_downloads")
        if (!base.exists()) base.mkdirs()
        return base
    }

    private fun partFileFor(item: MaglevDownloadItem): File {
        val target = MaglevFoundClassifier.resolveSafeTargetFile(downloadDir(), item.fileName)
        return File(target.parentFile, "${target.name}.part")
    }

    private fun finalFileFor(item: MaglevDownloadItem): File =
        MaglevFoundClassifier.resolveSafeTargetFile(downloadDir(), item.fileName)

    fun enqueue(
        rawUrl: String,
        customFileName: String? = null,
        referer: String? = null,
        userAgent: String? = null,
        mimeType: String? = null,
        startImmediately: Boolean = true,
    ): Result<MaglevDownloadItem> {
        val url = rawUrl.trim()
        if (!MaglevFoundClassifier.isAllowedHttpUrl(url)) {
            return Result.failure(IllegalArgumentException("Enter a valid http:// or https:// URL"))
        }
        val baseName = customFileName?.takeIf { it.isNotBlank() } ?: MaglevFoundClassifier.nameOf(url)
        val safeName = ensureUniqueName(MaglevFoundClassifier.sanitizeFileName(baseName))
        val looksHls = MaglevHlsHelper.looksLikeHlsPlaylist(url, mimeType)
        val item = MaglevDownloadItem(
            id = UUID.randomUUID().toString().replace("-", "").take(12),
            url = url,
            fileName = if (looksHls && !safeName.endsWith(".ts", ignoreCase = true) && !safeName.endsWith(".mp4", ignoreCase = true)) {
                safeName.substringBeforeLast('.') + ".ts"
            } else {
                safeName
            },
            mimeType = mimeType,
            state = if (startImmediately) MaglevDownloadState.QUEUED else MaglevDownloadState.PAUSED,
            isHls = looksHls,
            createdAtMs = System.currentTimeMillis(),
            referer = referer?.takeIf { MaglevFoundClassifier.isAllowedHttpUrl(it) },
            userAgent = userAgent?.takeIf { it.isNotBlank() },
        )
        store.upsert(item, persist = true)
        if (startImmediately) startJob(item.id)
        return Result.success(item)
    }

    fun pause(id: String) {
        activeJobs.remove(id)?.cancel()
        store.update(id, persist = true) { current ->
            if (current.state == MaglevDownloadState.COMPLETED) current
            else current.copy(
                state = MaglevDownloadState.PAUSED,
                speedBps = 0L,
                etaSeconds = -1L,
                statusNote = "Paused",
            )
        }
    }

    fun resume(id: String) {
        val item = store.getById(id) ?: return
        if (item.state == MaglevDownloadState.COMPLETED) return
        if (activeJobs[id]?.isActive == true) return
        store.update(id, persist = true) { current ->
            current.copy(
                state = MaglevDownloadState.QUEUED,
                errorMessage = null,
                statusNote = "Resuming…",
            )
        }
        startJob(id)
    }

    fun retry(id: String) = resume(id)

    fun remove(id: String, deleteFiles: Boolean = true) {
        activeJobs.remove(id)?.cancel()
        val removed = store.remove(id) ?: return
        if (deleteFiles) {
            runCatching { partFileFor(removed).delete() }
            removed.localPath?.let { path ->
                runCatching {
                    val f = File(path)
                    val base = downloadDir().canonicalPath + File.separator
                    if (f.canonicalPath.startsWith(base)) f.delete()
                }
            }
        }
    }

    private fun ensureUniqueName(candidate: String): String {
        val existing = store.items.value.map { it.fileName.lowercase(Locale.US) }.toSet()
        if (candidate.lowercase(Locale.US) !in existing && !File(downloadDir(), candidate).exists()) {
            return candidate
        }
        val dot = candidate.lastIndexOf('.')
        val stem = if (dot > 0) candidate.substring(0, dot) else candidate
        val ext = if (dot > 0) candidate.substring(dot) else ""
        var counter = 2
        while (counter < 1000) {
            val next = "$stem ($counter)$ext"
            if (next.lowercase(Locale.US) !in existing && !File(downloadDir(), next).exists()) {
                return next
            }
            counter++
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }

    private fun startJob(id: String) {
        val job = scope.launch {
            try {
                runDownload(id)
            } catch (_: CancellationException) {
                // Pause/cancel handled by caller.
            } catch (e: Exception) {
                store.update(id, persist = true) { current ->
                    if (current.state == MaglevDownloadState.PAUSED) current
                    else current.copy(
                        state = MaglevDownloadState.FAILED,
                        speedBps = 0L,
                        etaSeconds = -1L,
                        errorMessage = e.message?.take(160) ?: "Download failed",
                        statusNote = null,
                    )
                }
            } finally {
                activeJobs.remove(id)
            }
        }
        activeJobs[id] = job
    }

    private suspend fun runDownload(id: String) {
        var item = store.getById(id) ?: return
        val startedAt = if (item.startedAtMs > 0L) item.startedAtMs else System.currentTimeMillis()
        item = store.update(id, persist = true) {
            it.copy(
                state = MaglevDownloadState.RESOLVING,
                startedAtMs = startedAt,
                errorMessage = null,
                statusNote = "Connecting…",
                attempts = it.attempts + 1,
            )
        } ?: return

        val urlToCheck = item.resolvedUrl ?: item.url
        if (item.isHls || MaglevHlsHelper.looksLikeHlsPlaylist(urlToCheck, item.mimeType)) {
            runHlsDownload(id, urlToCheck)
            return
        }

        // Probe first or resume directly; if response turns out to be an HLS playlist, switch engines.
        var lastError: Exception? = null
        for (attempt in 0 until MAX_ATTEMPTS) {
            try {
                val switchedToHls = runHttpDownloadOnce(id)
                if (switchedToHls != null) {
                    runHlsDownload(id, switchedToHls)
                }
                return
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: TransientDownloadException) {
                lastError = e
                val delayMs = (1000L * (1L shl attempt.coerceAtMost(4))).coerceAtMost(12_000L)
                store.update(id, persist = false) {
                    it.copy(
                        state = MaglevDownloadState.RESOLVING,
                        speedBps = 0L,
                        statusNote = "Retrying (${attempt + 1}/$MAX_ATTEMPTS)…",
                    )
                }
                delay(delayMs)
            }
        }
        throw lastError ?: IOException("Download failed after $MAX_ATTEMPTS attempts")
    }

    /**
     * Returns a URL if the server responded with an HLS playlist and we should pivot to HLS download;
     * otherwise completes the HTTP file download and returns null.
     */
    private fun runHttpDownloadOnce(id: String): String? {
        val item = store.getById(id) ?: return null
        val partFile = partFileFor(item)
        var existingOffset = if (partFile.exists()) partFile.length() else 0L

        val headers = linkedMapOf<String, String>()
        item.referer?.let { headers["Referer"] = it }
        headers["User-Agent"] = item.userAgent ?: DEFAULT_USER_AGENT
        if (existingOffset > 0L) {
            headers["Range"] = "bytes=$existingOffset-"
            val validator = item.etag ?: item.lastModified
            if (!validator.isNullOrBlank()) {
                headers["If-Range"] = validator
            }
        }

        val (response, finalUrl) = executeWithSafeRedirects(item.url, headers)
        response.use { resp ->
            val code = resp.code
            if (code in RETRY_STATUSES) {
                throw TransientDownloadException("Server returned HTTP $code")
            }
            if (code == 416 && existingOffset > 0L) {
                // Local .part size exceeds or mismatches server range; restart cleanly.
                partFile.delete()
                existingOffset = 0L
                throw TransientDownloadException("Range reset, restarting…")
            }
            if (code !in 200..299) {
                throw IOException("HTTP $code: ${resp.message.ifBlank { "Request failed" }}")
            }

            val body = resp.body ?: throw IOException("Empty server response")
            val contentType = resp.header("Content-Type")
            val etag = resp.header("ETag") ?: item.etag
            val lastModified = resp.header("Last-Modified") ?: item.lastModified

            val input = body.byteStream()
            val peekBuf = ByteArray(512)
            val peekRead = input.read(peekBuf)
            val prefix = if (peekRead > 0) String(peekBuf, 0, peekRead, Charsets.UTF_8) else ""

            if (MaglevHlsHelper.looksLikeHlsPlaylist(finalUrl, contentType, prefix)) {
                val targetName = item.fileName.substringBeforeLast('.') + ".ts"
                store.update(id, persist = true) {
                    it.copy(
                        isHls = true,
                        resolvedUrl = finalUrl,
                        fileName = ensureUniqueNameIfChanged(it.fileName, targetName),
                        mimeType = "video/mp2t",
                        statusNote = "HLS stream detected",
                    )
                }
                return finalUrl
            }

            if (existingOffset == 0L && MaglevHlsHelper.isHtmlDocument(contentType, prefix)) {
                throw IOException("URL returned a web page instead of a media file")
            }

            val isPartial = code == 206
            val contentRange = if (isPartial) MaglevHlsHelper.parseContentRange(resp.header("Content-Range")) else null
            val append = isPartial && contentRange != null && contentRange.start == existingOffset
            val startOffset = if (append) existingOffset else 0L
            val totalBytes = when {
                contentRange != null && contentRange.total > 0L -> contentRange.total
                body.contentLength() > 0L -> if (append) startOffset + body.contentLength() else body.contentLength()
                else -> item.totalBytes
            }

            store.update(id, persist = true) {
                it.copy(
                    state = MaglevDownloadState.DOWNLOADING,
                    resolvedUrl = finalUrl,
                    totalBytes = totalBytes,
                    downloadedBytes = startOffset,
                    etag = etag,
                    lastModified = lastModified,
                    mimeType = contentType?.substringBefore(';')?.trim() ?: it.mimeType,
                    statusNote = if (append) "Resumed" else "Downloading",
                )
            }

            val startedWall = item.startedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
            var written = startOffset
            var windowBytes = 0L
            var windowStartMs = System.currentTimeMillis()
            var lastUiMs = windowStartMs
            var lastFlushMs = windowStartMs

            val outStream = if (append) {
                RandomAccessFile(partFile, "rw").use { raf ->
                    raf.seek(startOffset)
                }
                FileOutputStream(partFile, true)
            } else {
                partFile.parentFile?.mkdirs()
                FileOutputStream(partFile, false)
            }

            outStream.use { out ->
                if (peekRead > 0) {
                    out.write(peekBuf, 0, peekRead)
                    written += peekRead
                    windowBytes += peekRead
                }
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    if (Thread.currentThread().isInterrupted || store.getById(id)?.state == MaglevDownloadState.PAUSED) {
                        store.flush()
                        throw CancellationException("Paused")
                    }
                    val read = input.read(buffer)
                    if (read == -1) break
                    out.write(buffer, 0, read)
                    written += read
                    windowBytes += read

                    val now = System.currentTimeMillis()
                    if (now - lastUiMs >= PROGRESS_UPDATE_MS) {
                        val dtSec = ((now - windowStartMs).coerceAtLeast(1L)) / 1000.0
                        val speed = (windowBytes / dtSec).roundToLong()
                        val eta = if (totalBytes > 0L && speed > 0L) {
                            ((totalBytes - written).coerceAtLeast(0L) / speed)
                        } else -1L
                        val shouldFlush = now - lastFlushMs >= SIDECAR_FLUSH_MS
                        store.update(id, persist = shouldFlush) { current ->
                            current.copy(
                                state = MaglevDownloadState.DOWNLOADING,
                                downloadedBytes = written,
                                totalBytes = totalBytes,
                                speedBps = speed,
                                etaSeconds = eta,
                            )
                        }
                        lastUiMs = now
                        if (shouldFlush) lastFlushMs = now
                        if (now - windowStartMs >= 2000L) {
                            windowStartMs = now
                            windowBytes = 0L
                        }
                    }
                }
                out.flush()
            }

            val latest = store.getById(id) ?: return null
            val target = finalFileFor(latest)
            if (target.exists()) target.delete()
            if (!partFile.renameTo(target)) {
                partFile.copyTo(target, overwrite = true)
                partFile.delete()
            }
            val finishedMs = System.currentTimeMillis()
            val elapsedSecs = ((finishedMs - startedWall).coerceAtLeast(0L) / 1000.0).roundToLong()
            store.update(id, persist = true) { current ->
                current.copy(
                    state = MaglevDownloadState.COMPLETED,
                    downloadedBytes = target.length(),
                    totalBytes = target.length(),
                    speedBps = 0L,
                    etaSeconds = 0L,
                    finishedAtMs = finishedMs,
                    elapsedSeconds = elapsedSecs,
                    localPath = target.absolutePath,
                    statusNote = null,
                    errorMessage = null,
                )
            }
        }
        return null
    }

    private fun ensureUniqueNameIfChanged(oldName: String, newName: String): String =
        if (oldName.equals(newName, ignoreCase = true)) oldName else ensureUniqueName(newName)

    private fun runHlsDownload(id: String, playlistUrl: String) {
        val item = store.getById(id) ?: return
        val baseHeaders = linkedMapOf<String, String>()
        item.referer?.let { baseHeaders["Referer"] = it }
        baseHeaders["User-Agent"] = item.userAgent ?: DEFAULT_USER_AGENT

        var activeUrl = playlistUrl
        var media: HlsPlaylist.Media? = null

        for (depth in 0..3) {
            val text = fetchSmallText(activeUrl, baseHeaders)
            val parsed = MaglevHlsHelper.parsePlaylist(activeUrl, text)
            when (parsed) {
                is HlsPlaylist.Master -> {
                    val best = parsed.variants.firstOrNull()
                        ?: throw IOException("HLS master playlist contains no playable streams")
                    activeUrl = best.uri
                }
                is HlsPlaylist.Media -> {
                    media = parsed
                    break
                }
            }
        }

        val playlist = media ?: throw IOException("Could not resolve HLS media playlist")
        if (playlist.segments.isEmpty()) throw IOException("HLS playlist has no segments")
        if (!playlist.isEnded) throw IOException("Live HLS streams are not supported for offline download")

        val partFile = partFileFor(item)
        val resumeIndex = item.segmentsDone.coerceIn(0, playlist.segments.size)
        val append = resumeIndex > 0 && partFile.exists()
        var writtenBytes = if (append) partFile.length() else 0L
        val startIndex = if (append) resumeIndex else 0

        val startedWall = item.startedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        store.update(id, persist = true) {
            it.copy(
                state = MaglevDownloadState.DOWNLOADING,
                isHls = true,
                resolvedUrl = activeUrl,
                segmentsDone = startIndex,
                segmentsTotal = playlist.segments.size,
                downloadedBytes = writtenBytes,
                statusNote = "Downloading HLS (0/${playlist.segments.size})",
            )
        }

        val keyCache = HashMap<String, ByteArray>()
        var windowBytes = 0L
        var windowStartMs = System.currentTimeMillis()
        var lastFlushMs = windowStartMs

        partFile.parentFile?.mkdirs()
        FileOutputStream(partFile, append).use { out ->
            if (startIndex == 0 && !playlist.initSegmentUri.isNullOrBlank()) {
                val initBytes = fetchBytes(playlist.initSegmentUri, baseHeaders, null, null)
                out.write(initBytes)
                writtenBytes += initBytes.size
                windowBytes += initBytes.size
            }

            for (idx in startIndex until playlist.segments.size) {
                if (Thread.currentThread().isInterrupted || store.getById(id)?.state == MaglevDownloadState.PAUSED) {
                    out.flush()
                    store.flush()
                    throw CancellationException("Paused")
                }
                val seg = playlist.segments[idx]
                var segBytes = fetchBytes(seg.uri, baseHeaders, seg.byteRangeLength, seg.byteRangeOffset)
                val keySpec = seg.key
                if (keySpec != null && keySpec.method == "AES-128") {
                    val keyUri = keySpec.uri ?: throw IOException("HLS AES-128 key URI missing")
                    val keyBytes = keyCache.getOrPut(keyUri) {
                        fetchBytes(keyUri, baseHeaders, null, null)
                    }
                    val ivBytes = keySpec.iv ?: MaglevHlsHelper.sequenceIv(seg.sequence)
                    segBytes = MaglevHlsHelper.decryptAes128Cbc(segBytes, keyBytes, ivBytes)
                } else if (keySpec != null && keySpec.method != "NONE") {
                    throw IOException("Unsupported HLS encryption: ${keySpec.method}")
                }
                out.write(segBytes)
                writtenBytes += segBytes.size
                windowBytes += segBytes.size

                val doneCount = idx + 1
                val now = System.currentTimeMillis()
                val dtSec = ((now - windowStartMs).coerceAtLeast(1L)) / 1000.0
                val speed = (windowBytes / dtSec).roundToLong()
                val avgSegBytes = (writtenBytes / doneCount.coerceAtLeast(1))
                val estTotal = avgSegBytes * playlist.segments.size
                val eta = if (speed > 0L && estTotal > writtenBytes) (estTotal - writtenBytes) / speed else -1L
                val shouldFlush = now - lastFlushMs >= SIDECAR_FLUSH_MS || doneCount == playlist.segments.size
                store.update(id, persist = shouldFlush) { current ->
                    current.copy(
                        state = MaglevDownloadState.DOWNLOADING,
                        segmentsDone = doneCount,
                        segmentsTotal = playlist.segments.size,
                        downloadedBytes = writtenBytes,
                        totalBytes = estTotal,
                        speedBps = speed,
                        etaSeconds = eta,
                        statusNote = "HLS segment $doneCount/${playlist.segments.size}",
                    )
                }
                if (shouldFlush) lastFlushMs = now
                if (now - windowStartMs >= 2500L) {
                    windowStartMs = now
                    windowBytes = 0L
                }
            }
            out.flush()
        }

        val latest = store.getById(id) ?: return
        val target = finalFileFor(latest)
        if (target.exists()) target.delete()
        if (!partFile.renameTo(target)) {
            partFile.copyTo(target, overwrite = true)
            partFile.delete()
        }
        val finishedMs = System.currentTimeMillis()
        val elapsedSecs = ((finishedMs - startedWall).coerceAtLeast(0L) / 1000.0).roundToLong()
        store.update(id, persist = true) { current ->
            current.copy(
                state = MaglevDownloadState.COMPLETED,
                segmentsDone = playlist.segments.size,
                segmentsTotal = playlist.segments.size,
                downloadedBytes = target.length(),
                totalBytes = target.length(),
                speedBps = 0L,
                etaSeconds = 0L,
                finishedAtMs = finishedMs,
                elapsedSeconds = elapsedSecs,
                localPath = target.absolutePath,
                statusNote = null,
                errorMessage = null,
            )
        }
    }

    private fun fetchSmallText(url: String, headers: Map<String, String>): String {
        val (resp, _) = executeWithSafeRedirects(url, headers)
        resp.use { r ->
            if (!r.isSuccessful) throw IOException("Playlist HTTP ${r.code}")
            val bytes = r.body?.bytes() ?: throw IOException("Empty playlist")
            if (bytes.size > MaglevHlsHelper.MAX_PLAYLIST_BYTES) {
                throw IOException("Playlist exceeds size limit")
            }
            return String(bytes, Charsets.UTF_8)
        }
    }

    private fun fetchBytes(
        url: String,
        baseHeaders: Map<String, String>,
        rangeLen: Long?,
        rangeOffset: Long?,
    ): ByteArray {
        val headers = LinkedHashMap(baseHeaders)
        if (rangeLen != null && rangeOffset != null) {
            headers["Range"] = "bytes=$rangeOffset-${rangeOffset + rangeLen - 1}"
        }
        val (resp, _) = executeWithSafeRedirects(url, headers)
        resp.use { r ->
            if (r.code !in 200..299) throw IOException("Segment HTTP ${r.code}")
            val len = r.body?.contentLength() ?: -1L
            if (len > MaglevHlsHelper.MAX_SEGMENT_BYTES) {
                throw IOException("Segment exceeds size limit")
            }
            val bytes = r.body?.bytes() ?: throw IOException("Empty segment")
            if (bytes.size > MaglevHlsHelper.MAX_SEGMENT_BYTES) {
                throw IOException("Segment exceeds size limit")
            }
            return bytes
        }
    }

    /**
     * Manual redirect loop modeled on Maglev's `redirect.rs`:
     * - Max 10 hops
     * - Only http/https schemes allowed
     * - Blocks HTTPS -> HTTP downgrade
     * - Blocks loopback / private / link-local destinations
     * - Strips Cookie / Authorization / Origin when crossing origins
     */
    private fun executeWithSafeRedirects(
        startUrl: String,
        initialHeaders: Map<String, String>,
    ): Pair<Response, String> {
        var currentUrl = startUrl
        var currentHeaders = LinkedHashMap(initialHeaders)
        var initialHttpUrl = startUrl.toHttpUrlOrNull()
            ?: throw SafeRedirectException("Invalid download URL")

        for (hop in 0..MAX_REDIRECT_HOPS) {
            val parsed = currentUrl.toHttpUrlOrNull()
                ?: throw SafeRedirectException("Blocked invalid redirect URL")
            if (parsed.scheme != "http" && parsed.scheme != "https") {
                throw SafeRedirectException("Blocked non-HTTP(S) scheme")
            }
            if (MaglevFoundClassifier.isLocalOrPrivateHost(parsed.host)) {
                throw SafeRedirectException("Blocked local or private network address")
            }

            val reqBuilder = Request.Builder().url(parsed).get()
            currentHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
            val response = httpClient.newCall(reqBuilder.build()).execute()
            val code = response.code
            if (code in 300..399 && code != 304) {
                val location = response.header("Location")
                response.close()
                if (location.isNullOrBlank()) {
                    throw SafeRedirectException("Redirect missing Location header")
                }
                val next = parsed.resolve(location)
                    ?: throw SafeRedirectException("Invalid redirect target")
                if (next.scheme != "http" && next.scheme != "https") {
                    throw SafeRedirectException("Blocked redirect to unsupported scheme")
                }
                if (parsed.scheme == "https" && next.scheme == "http") {
                    throw SafeRedirectException("Blocked insecure HTTPS to HTTP redirect")
                }
                if (!sameOrigin(initialHttpUrl.host, initialHttpUrl.port, initialHttpUrl.scheme, next.host, next.port, next.scheme)) {
                    currentHeaders.entries.removeIf { (k, _) ->
                        k.equals("Authorization", ignoreCase = true) ||
                            k.equals("Cookie", ignoreCase = true) ||
                            k.equals("Origin", ignoreCase = true)
                    }
                }
                initialHttpUrl = next
                currentUrl = next.toString()
                continue
            }
            return response to currentUrl
        }
        throw SafeRedirectException("Too many redirects (>$MAX_REDIRECT_HOPS)")
    }

    private fun sameOrigin(
        h1: String, p1: Int, s1: String,
        h2: String, p2: Int, s2: String,
    ): Boolean = s1.equals(s2, true) && h1.equals(h2, true) && p1 == p2

    fun openDownloadedFile(context: Context, item: MaglevDownloadItem): Result<Unit> {
        val path = item.localPath ?: return Result.failure(IOException("File path unavailable"))
        val file = File(path)
        if (!file.exists()) return Result.failure(IOException("File no longer exists"))
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val ext = file.extension.lowercase(Locale.US)
            val mime = item.mimeType?.takeIf { it.isNotBlank() }
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: when (ext) {
                    "ts" -> "video/mp2t"
                    "mp4", "m4v" -> "video/mp4"
                    "webm" -> "video/webm"
                    "mp3" -> "audio/mpeg"
                    "m4a" -> "audio/mp4"
                    else -> "*/*"
                }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    private class TransientDownloadException(message: String) : IOException(message)

    companion object {
        private const val MAX_REDIRECT_HOPS = 10
        private const val MAX_ATTEMPTS = 5
        private const val PROGRESS_UPDATE_MS = 250L
        private const val SIDECAR_FLUSH_MS = 2000L
        private val RETRY_STATUSES = setOf(408, 429, 500, 502, 503, 504)
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

        @Volatile
        private var instance: MaglevDownloadEngine? = null

        fun getInstance(context: Context): MaglevDownloadEngine =
            instance ?: synchronized(this) {
                instance ?: MaglevDownloadEngine(context.applicationContext).also { instance = it }
            }
    }
}
