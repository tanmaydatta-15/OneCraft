package com.tanmaydatta.onecraft.downloader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class ChunkedAndRouterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // --- 1. Chunk Range Math ---

    @Test
    fun `planChunks produces non-overlapping gap-free ranges for exact and odd sizes`() {
        val total = 10_000_003L // odd prime-ish size >= 2 MB
        val plan = ChunkedDownloadEngine.planChunks(total, requestedStreams = 4, supportsRanges = true)
        assertTrue(plan.parallel)
        assertEquals(4, plan.chunks.size)
        assertEquals(0L, plan.chunks.first().start)
        assertEquals(total - 1L, plan.chunks.last().end)
        var expectedNext = 0L
        var covered = 0L
        for (chunk in plan.chunks) {
            assertEquals("Chunks must be contiguous with no overlap or gap", expectedNext, chunk.start)
            assertTrue(chunk.end >= chunk.start)
            expectedNext = chunk.end + 1L
            covered += chunk.totalBytes
        }
        assertEquals(total, covered)
    }

    @Test
    fun `planChunks handles 1-byte file and below-threshold files as single stream`() {
        val oneByte = ChunkedDownloadEngine.planChunks(1L, requestedStreams = 8, supportsRanges = true)
        assertFalse(oneByte.parallel)
        assertEquals(1, oneByte.streamCount)
        assertEquals(0L, oneByte.chunks.single().start)
        assertEquals(0L, oneByte.chunks.single().end)

        val small = ChunkedDownloadEngine.planChunks(512L * 1024L, requestedStreams = 4, supportsRanges = true)
        assertFalse(small.parallel)
        assertEquals(1, small.streamCount)
    }

    @Test
    fun `planChunks clamps stream count to 1 through 8 and falls back on no ranges`() {
        val high = ChunkedDownloadEngine.planChunks(20L * 1024L * 1024L, requestedStreams = 99, supportsRanges = true)
        assertEquals(8, high.streamCount)
        assertEquals(8, high.chunks.size)

        val low = ChunkedDownloadEngine.planChunks(20L * 1024L * 1024L, requestedStreams = 0, supportsRanges = true)
        assertFalse(low.parallel)
        assertEquals(1, low.streamCount)

        val noRanges = ChunkedDownloadEngine.planChunks(20L * 1024L * 1024L, requestedStreams = 4, supportsRanges = false)
        assertFalse(noRanges.parallel)
        assertEquals(1, noRanges.streamCount)

        val unknown = ChunkedDownloadEngine.planChunks(-1L, requestedStreams = 4, supportsRanges = true)
        assertFalse(unknown.parallel)
        assertTrue(unknown.chunks.isEmpty())
    }

    // --- 2. HTTP 200 vs 206 Fallback ---

    @Test
    fun `download uses parallel 206 ranges when supported and matches exact bytes`() = runBlocking {
        val payload = ByteArray(100_003) { idx -> (idx % 251).toByte() }
        val rangeCalls = AtomicInteger(0)
        val server = LocalRangeTestServer(payload, supportRanges = true, onRangeCall = { rangeCalls.incrementAndGet() })
        server.use {
            val engine = ChunkedDownloadEngine(minParallelBytes = 10_000L, progressIntervalMs = 50L)
            val dest = File(tempFolder.root, "parallel.bin")
            val result = engine.download(
                url = "http://127.0.0.1:${server.port}/parallel.bin",
                destination = dest,
                requestedStreams = 4,
            )
            assertEquals(dest, result)
            assertArrayEquals(payload, dest.readBytes())
            assertTrue("Expected multiple range requests, got ${rangeCalls.get()}", rangeCalls.get() >= 4)
            assertFalse("Temp .part file should be cleaned up", ChunkedDownloadEngine.partFileFor(dest).exists())
            assertFalse("Temp meta file should be cleaned up", ChunkedDownloadEngine.metaFileFor(dest).exists())
        }
    }

    @Test
    fun `download falls back to single HTTP 200 stream when server ignores Range`() = runBlocking {
        val payload = ByteArray(64_000) { idx -> ((idx * 7) % 256).toByte() }
        val server = LocalRangeTestServer(payload, supportRanges = false)
        server.use {
            val engine = ChunkedDownloadEngine(minParallelBytes = 10_000L, progressIntervalMs = 50L)
            val dest = File(tempFolder.root, "single.bin")
            val result = engine.download(
                url = "http://127.0.0.1:${server.port}/single.bin",
                destination = dest,
                requestedStreams = 4,
            )
            assertEquals(dest, result)
            assertArrayEquals(payload, dest.readBytes())
            assertFalse(ChunkedDownloadEngine.partFileFor(dest).exists())
        }
    }

    // --- 3. Partial Chunk Resume Without Corrupting .part ---

    @Test
    fun `download resumes partially completed chunks without corrupting part file`() = runBlocking {
        val payload = ByteArray(80_000) { idx -> ((idx * 13 + 3) % 256).toByte() }
        val server = LocalRangeTestServer(payload, supportRanges = true)
        server.use {
            val engine = ChunkedDownloadEngine(minParallelBytes = 10_000L, progressIntervalMs = 50L)
            val dest = File(tempFolder.root, "resume.bin")
            val partFile = ChunkedDownloadEngine.partFileFor(dest)
            val metaFile = ChunkedDownloadEngine.metaFileFor(dest)
            val url = "http://127.0.0.1:${server.port}/resume.bin"

            val plan = ChunkedDownloadEngine.planChunks(payload.size.toLong(), requestedStreams = 4, supportsRanges = true, minParallelBytes = 10_000L)
            // Pre-populate chunk 0 completely and half of chunk 2 inside .part
            RandomAccessFile(partFile, "rw").use { raf ->
                raf.setLength(payload.size.toLong())
                raf.seek(plan.chunks[0].start)
                raf.write(payload, plan.chunks[0].start.toInt(), plan.chunks[0].totalBytes.toInt())
                val halfLen = (plan.chunks[2].totalBytes / 2L).toInt()
                raf.seek(plan.chunks[2].start)
                raf.write(payload, plan.chunks[2].start.toInt(), halfLen)
            }
            val partialStates = plan.chunks.mapIndexed { idx, chunk ->
                when (idx) {
                    0 -> chunk.copy(downloadedBytes = chunk.totalBytes, status = ChunkStatus.DONE)
                    2 -> chunk.copy(downloadedBytes = chunk.totalBytes / 2L, status = ChunkStatus.PENDING)
                    else -> chunk
                }
            }
            metaFile.writeText(ChunkedDownloadEngine.serializeMeta(url, payload.size.toLong(), partialStates))

            val result = engine.download(url = url, destination = dest, requestedStreams = 4)
            assertEquals(dest, result)
            assertArrayEquals(payload, dest.readBytes())
            assertFalse(partFile.exists())
            assertFalse(metaFile.exists())
        }
    }

    // --- 4. URL Sanitization & Classification ---

    @Test
    fun `sanitizeUrl strips tracking params and rejects non-HTTP schemes`() {
        val cleaned = UniversalLinkRouter.sanitizeUrl(
            "  https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=abc123&utm_source=share&igsh=xyz&pp=999  "
        )
        assertNotNull(cleaned)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", cleaned)

        assertNull(UniversalLinkRouter.sanitizeUrl("ftp://example.com/file.mp4"))
        assertNull(UniversalLinkRouter.sanitizeUrl("javascript:alert(1)"))
        assertNull(UniversalLinkRouter.sanitizeUrl("content://media/external/audio/1"))
        assertNull(UniversalLinkRouter.sanitizeUrl("   "))
    }

    @Test
    fun `classify routes direct files, YouTube variants, Spotify, Apple Music, social, and unsupported`() {
        assertEquals(LinkRouteKind.DIRECT_FILE, UniversalLinkRouter.classify("https://cdn.example.com/song.opus?token=1").kind)
        assertEquals(LinkRouteKind.DIRECT_FILE, UniversalLinkRouter.classify("https://example.com/dl?id=42", contentType = "video/mp4").kind)
        assertEquals(LinkRouteKind.DIRECT_FILE, UniversalLinkRouter.classify("https://example.com/file.apk").kind)

        val ytWatch = UniversalLinkRouter.classify("https://www.youtube.com/watch?v=abc123&si=zzz")
        assertEquals(LinkRouteKind.YOUTUBE_MEDIA, ytWatch.kind)
        assertFalse(ytWatch.isShorts)

        val ytShort = UniversalLinkRouter.classify("https://youtube.com/shorts/abc123?feature=share")
        assertEquals(LinkRouteKind.YOUTUBE_MEDIA, ytShort.kind)
        assertTrue(ytShort.isShorts)

        val ytPlaylist = UniversalLinkRouter.classify("https://music.youtube.com/playlist?list=PL12345")
        assertEquals(LinkRouteKind.YOUTUBE_MEDIA, ytPlaylist.kind)
        assertTrue(ytPlaylist.isPlaylist)

        assertEquals(LinkRouteKind.SPOTIFY, UniversalLinkRouter.classify("https://open.spotify.com/track/123?si=abc").kind)
        assertEquals(LinkRouteKind.APPLE_MUSIC, UniversalLinkRouter.classify("https://music.apple.com/us/album/test/123").kind)
        assertEquals(LinkRouteKind.SOCIAL_MEDIA, UniversalLinkRouter.classify("https://www.instagram.com/reel/xyz/?igsh=123").kind)
        assertEquals(LinkRouteKind.SOCIAL_MEDIA, UniversalLinkRouter.classify("https://x.com/user/status/12345").kind)
        assertEquals(LinkRouteKind.SOCIAL_MEDIA, UniversalLinkRouter.classify("https://www.tiktok.com/@u/video/123").kind)
        assertEquals(LinkRouteKind.UNSUPPORTED, UniversalLinkRouter.classify("https://example.org/about").kind)
        assertEquals(LinkRouteKind.UNSUPPORTED, UniversalLinkRouter.classify("file:///etc/passwd").kind)
    }

    /** Minimal localhost HTTP server supporting optional byte-range 206 responses for tests. */
    private class LocalRangeTestServer(
        private val data: ByteArray,
        private val supportRanges: Boolean,
        private val onRangeCall: () -> Unit = {},
    ) : AutoCloseable {
        private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val executor = Executors.newCachedThreadPool()
        val port: Int get() = serverSocket.localPort

        init {
            executor.submit {
                while (!serverSocket.isClosed) {
                    val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                    executor.submit { handleClient(socket) }
                }
            }
        }

        private fun handleClient(socket: Socket) {
            socket.use { s ->
                val reader = s.getInputStream().bufferedReader()
                val requestLine = reader.readLine() ?: return
                val method = requestLine.substringBefore(' ').uppercase()
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }

                val out = s.getOutputStream()
                val rangeHeader = headers["range"]
                if (supportRanges && rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                    val spec = rangeHeader.removePrefix("bytes=").substringBefore(',')
                    val start = spec.substringBefore('-').toIntOrNull() ?: 0
                    val endRaw = spec.substringAfter('-', "").toIntOrNull() ?: (data.size - 1)
                    val end = endRaw.coerceAtMost(data.size - 1).coerceAtLeast(start)
                    val sliceLen = end - start + 1
                    if (!(start == 0 && end == 0)) onRangeCall()

                    val hdr = buildString {
                        append("HTTP/1.1 206 Partial Content\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Content-Range: bytes $start-$end/${data.size}\r\n")
                        append("Content-Length: $sliceLen\r\n")
                        append("Content-Type: application/octet-stream\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(hdr.toByteArray())
                    if (method != "HEAD") out.write(data, start, sliceLen)
                } else {
                    val hdr = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        if (supportRanges) append("Accept-Ranges: bytes\r\n")
                        append("Content-Length: ${data.size}\r\n")
                        append("Content-Type: application/octet-stream\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(hdr.toByteArray())
                    if (method != "HEAD") out.write(data)
                }
                out.flush()
            }
        }

        override fun close() {
            runCatching { serverSocket.close() }
            executor.shutdownNow()
        }
    }
}
