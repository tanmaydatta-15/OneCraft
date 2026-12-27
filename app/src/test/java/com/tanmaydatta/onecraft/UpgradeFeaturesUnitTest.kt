package com.tanmaydatta.onecraft

import com.tanmaydatta.onecraft.downloader.SpotifyDownloadItem
import com.tanmaydatta.onecraft.downloader.SpotifyTrackResolver
import com.tanmaydatta.onecraft.updater.AutoComponentUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class UpgradeFeaturesUnitTest {

    @Test
    fun spotifyDeduplicateRemovesDuplicateIdsAndTitleArtistPairs() {
        val items = listOf(
            SpotifyDownloadItem(id = "1", title = "Tum Hi Ho", artist = "Arijit Singh"),
            SpotifyDownloadItem(id = "1", title = "Tum Hi Ho", artist = "Arijit Singh"),
            SpotifyDownloadItem(id = "2", title = "tum hi ho", artist = "arijit singh"),
            SpotifyDownloadItem(id = "3", title = "Kesariya", artist = "Arijit Singh"),
        )
        val deduped = SpotifyTrackResolver.deduplicateItems(items)
        assertEquals(2, deduped.size)
        assertEquals("Tum Hi Ho", deduped[0].title)
        assertEquals("Kesariya", deduped[1].title)
    }

    @Test
    fun spotifyResolverDetectsYouTubeUrls() {
        assertTrue(SpotifyTrackResolver.isYouTubeUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertTrue(SpotifyTrackResolver.isYouTubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(SpotifyTrackResolver.isYouTubeUrl("https://music.youtube.com/watch?v=abc123"))
        assertFalse(SpotifyTrackResolver.isYouTubeUrl("https://open.spotify.com/track/123"))
        assertFalse(SpotifyTrackResolver.isYouTubeUrl("kesariya arijit singh"))
    }

    @Test
    fun autoComponentUpdaterComputesSha256AndSwapsAtomically() {
        val dir = createTempDirectory("onecraft_updater_test").toFile()
        try {
            val target = File(dir, "bundle.json").apply { writeText("old-data") }
            val tmp = File(dir, ".bundle.json.tmp").apply { writeText("new-data") }
            val backup = File(dir, ".bundle.json.bak")

            val hash = AutoComponentUpdater.sha256Hex(tmp)
            assertEquals(64, hash.length)

            val swapped = AutoComponentUpdater.atomicReplaceWithRollback(tmp, target, backup)
            assertTrue(swapped)
            assertEquals("new-data", target.readText())
            assertFalse(tmp.exists())
            assertFalse(backup.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
