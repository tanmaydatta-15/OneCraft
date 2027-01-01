package com.tanmaydatta.onecraft

import com.tanmaydatta.onecraft.data.maglev.HlsPlaylist
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadFilter
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadItem
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadState
import com.tanmaydatta.onecraft.data.maglev.MaglevDownloadStore
import com.tanmaydatta.onecraft.data.maglev.MaglevFoundClassifier
import com.tanmaydatta.onecraft.data.maglev.MaglevFoundTracker
import com.tanmaydatta.onecraft.data.maglev.MaglevHlsHelper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MaglevDownloaderTest {

    @Test
    fun classifierDetectsSupportedMediaAndRejectsUnsafeSchemes() {
        assertEquals("mp4", MaglevFoundClassifier.classifyNetwork("https://cdn.example.com/movie.mp4")?.ext)
        assertEquals("webm", MaglevFoundClassifier.classifyNetwork("https://cdn.example.com/clip.webm")?.ext)
        assertEquals("hls", MaglevFoundClassifier.classifyNetwork("https://cdn.example.com/live/master.m3u8")?.streamType)
        assertEquals("dash", MaglevFoundClassifier.classifyNetwork("https://cdn.example.com/video/manifest.mpd")?.streamType)
        assertEquals("ts", MaglevFoundClassifier.classifyNetwork("https://cdn.example.com/stream.ts", hlsSeen = false)?.ext)
        assertNull(MaglevFoundClassifier.classifyNetwork("javascript:alert(1)"))
        assertNull(MaglevFoundClassifier.classifyNetwork("file:///etc/passwd.mp4"))
        assertFalse(MaglevFoundClassifier.isAllowedHttpUrl("intent://example.com#Intent;end"))
    }

    @Test
    fun trackerSuppressesNumberedTsSegmentsAfterHlsPlaylist() {
        val tracker = MaglevFoundTracker()
        tracker.recordRequest(
            url = "https://cdn.example.com/vod/seg_001.ts",
            headers = null,
            pageUrl = "https://example.com/watch",
            pageTitle = "Demo Video",
        )
        assertEquals(1, tracker.snapshot().size)

        tracker.recordRequest(
            url = "https://cdn.example.com/vod/master.m3u8",
            headers = null,
            pageUrl = "https://example.com/watch",
            pageTitle = "Demo Video",
        )
        // seg_001.ts must be pruned once HLS is seen
        val snap = tracker.snapshot()
        assertEquals(1, snap.size)
        assertEquals("hls", snap.first().streamType)

        // Subsequent numbered segment must be ignored
        val ignored = tracker.recordRequest(
            url = "https://cdn.example.com/vod/seg_002.ts",
            headers = null,
            pageUrl = "https://example.com/watch",
            pageTitle = "Demo Video",
        )
        assertNull(ignored)
        assertEquals(1, tracker.snapshot().size)
    }

    @Test
    fun normalizeDropsRangeAndFragmentParameters() {
        val normalized = MaglevFoundClassifier.normalize(
            "HTTPS://CDN.Example.COM/video.mp4?token=abc&range=0-100&_hls_msn=4#top"
        )
        assertEquals("https://cdn.example.com/video.mp4?token=abc", normalized)
    }

    @Test
    fun sanitizeAndResolveSafeTargetFilePreventsTraversal() {
        val tmpDir = File.createTempFile("maglev_safe_", "_dir").apply {
            delete()
            mkdirs()
        }
        try {
            val safe = MaglevFoundClassifier.resolveSafeTargetFile(tmpDir, "../../etc/passwd?.mp4")
            assertTrue(safe.canonicalPath.startsWith(tmpDir.canonicalPath + File.separator))
            assertFalse(safe.name.contains(".."))
            assertFalse(safe.name.contains("/"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun hlsParserReadsMasterAndEncryptedMediaPlaylists() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720
            high/index.m3u8
        """.trimIndent()
        val parsedMaster = MaglevHlsHelper.parsePlaylist("https://cdn.example.com/vod/master.m3u8", master)
        assertTrue(parsedMaster is HlsPlaylist.Master)
        val best = (parsedMaster as HlsPlaylist.Master).variants.first()
        assertEquals("https://cdn.example.com/vod/high/index.m3u8", best.uri)

        val mediaText = """
            #EXTM3U
            #EXT-X-MEDIA-SEQUENCE:10
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin"
            #EXTINF:4.0,
            seg10.ts
            #EXTINF:4.0,
            seg11.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val parsedMedia = MaglevHlsHelper.parsePlaylist("https://cdn.example.com/vod/high/index.m3u8", mediaText) as HlsPlaylist.Media
        assertTrue(parsedMedia.isEnded)
        assertEquals(2, parsedMedia.segments.size)
        assertEquals(10L, parsedMedia.segments[0].sequence)
        assertEquals("https://cdn.example.com/vod/high/key.bin", parsedMedia.segments[0].key?.uri)
    }

    @Test
    fun aes128CbcDecryptsRoundTrip() {
        val key = ByteArray(16) { (it + 1).toByte() }
        val iv = MaglevHlsHelper.sequenceIv(42L)
        val plain = "OneCraft HLS payload check!".toByteArray(Charsets.UTF_8)
        val encCipher = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        }
        val encrypted = encCipher.doFinal(plain)
        val decrypted = MaglevHlsHelper.decryptAes128Cbc(encrypted, key, iv)
        assertArrayEquals(plain, decrypted)
    }

    @Test
    fun contentRangeParsesValidHeaders() {
        val parsed = MaglevHlsHelper.parseContentRange("bytes 100-499/1000")
        assertNotNull(parsed)
        assertEquals(100L, parsed?.start)
        assertEquals(499L, parsed?.end)
        assertEquals(1000L, parsed?.total)
        assertNull(MaglevHlsHelper.parseContentRange("items 0-10/20"))
    }

    @Test
    fun downloadStorePersistsAndResetsActiveItemsToPausedOnReload() {
        val tmpFile = File.createTempFile("downloads_", ".json")
        try {
            val store1 = MaglevDownloadStore(tmpFile)
            store1.upsert(
                MaglevDownloadItem(
                    id = "abc1",
                    url = "https://cdn.example.com/a.mp4",
                    fileName = "a.mp4",
                    state = MaglevDownloadState.DOWNLOADING,
                    downloadedBytes = 1024L,
                    totalBytes = 4096L,
                )
            )
            store1.upsert(
                MaglevDownloadItem(
                    id = "abc2",
                    url = "https://cdn.example.com/b.mp4",
                    fileName = "b.mp4",
                    state = MaglevDownloadState.COMPLETED,
                    downloadedBytes = 2048L,
                    totalBytes = 2048L,
                    elapsedSeconds = 4L,
                )
            )

            val store2 = MaglevDownloadStore(tmpFile)
            val loaded = store2.items.value
            assertEquals(2, loaded.size)
            assertEquals(MaglevDownloadState.PAUSED, store2.getById("abc1")?.state)
            assertEquals(MaglevDownloadState.COMPLETED, store2.getById("abc2")?.state)
            assertEquals("Done in 4s", store2.getById("abc2")?.doneLabel())
            assertEquals(1, MaglevDownloadStore.countForFilter(loaded, MaglevDownloadFilter.PAUSED))
            assertEquals(1, MaglevDownloadStore.countForFilter(loaded, MaglevDownloadFilter.COMPLETED))
            assertEquals(0, MaglevDownloadStore.countForFilter(loaded, MaglevDownloadFilter.DOWNLOADING))
        } finally {
            tmpFile.delete()
        }
    }
}
