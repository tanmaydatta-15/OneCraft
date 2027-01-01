package com.tanmaydatta.onecraft

import com.tanmaydatta.onecraft.data.model.MediaSource
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.data.subscriptions.LocalWatchSignalsStore
import com.tanmaydatta.onecraft.data.subscriptions.SubscribedChannel
import com.tanmaydatta.onecraft.data.subscriptions.SubscriptionImporter
import com.tanmaydatta.onecraft.data.subscriptions.SubscriptionVideoItem
import com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsJsonStore
import com.tanmaydatta.onecraft.data.subscriptions.SubscriptionsSnapshot
import com.tanmaydatta.onecraft.ui.component.cleanArtistLabel
import com.tanmaydatta.onecraft.ui.component.isUnknownArtistValue
import com.tanmaydatta.onecraft.ui.music.dedupeRadioStations
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubscriptionsAndBugFixesTest {

    private fun track(
        id: String,
        title: String,
        artist: String,
        uri: String,
        artworkUri: String? = null,
        source: MediaSource = MediaSource.LOCAL,
    ) = MediaTrack(
        id = id,
        title = title,
        artist = artist,
        album = "",
        durationMs = 180_000L,
        uriString = uri,
        mimeType = "audio/mpeg",
        artworkUriString = artworkUri,
        source = source,
        mediaType = MediaType.AUDIO,
    )

    @Test
    fun unknownArtistFilterRejectsDirectAndOneCraftAudio() {
        assertTrue(isUnknownArtistValue("Direct"))
        assertTrue(isUnknownArtistValue("Direct Stream"))
        assertTrue(isUnknownArtistValue("direct link"))
        assertTrue(isUnknownArtistValue("OneCraft Audio"))
        assertTrue(isUnknownArtistValue("Unknown Artist"))
        assertTrue(isUnknownArtistValue(""))
        assertFalse(isUnknownArtistValue("Karan Aujla"))
        assertFalse(isUnknownArtistValue("Arijit Singh"))
    }

    @Test
    fun cleanArtistLabelParsesArtistDashTitleWhenDirect() {
        val t = track(
            id = "1",
            title = "Karan Aujla - Softly",
            artist = "Direct",
            uri = "content://media/external/audio/media/1",
        )
        assertEquals("Karan Aujla", cleanArtistLabel(t))
    }

    @Test
    fun radioStationsDeduplicatePreferringLocalAndKnownArtist() {
        val localRich = track(
            id = "local_1",
            title = "Ashke",
            artist = "Karan Aujla",
            uri = "content://media/external/audio/media/42",
            artworkUri = "file:///cache/ashke.jpg",
            source = MediaSource.LOCAL,
        )
        val duplicateUnknown = track(
            id = "dup_1",
            title = "Ashke",
            artist = "Direct",
            uri = "https://example.com/ashke.opus",
            artworkUri = null,
            source = MediaSource.DOWNLOADED,
        )
        val duplicateSameArtist = track(
            id = "dup_2",
            title = "Ashke (Official Audio)",
            artist = "Karan Aujla",
            uri = "content://media/external/audio/media/43",
            artworkUri = null,
            source = MediaSource.LOCAL,
        )
        val secondSong = track(
            id = "s2",
            title = "Straight Up",
            artist = "Sunny Khan",
            uri = "content://media/external/audio/media/44",
        )

        val deduped = dedupeRadioStations(listOf(duplicateUnknown, duplicateSameArtist, secondSong, localRich))
        assertEquals(2, deduped.size)
        assertEquals("local_1", deduped.first().id)
        assertTrue(deduped.any { it.id == "s2" })
    }

    @Test
    fun subscriptionsJsonStoreRoundTripsAndMergesImportsWithoutRoom() = runTest {
        val tempFile = File.createTempFile("subscriptions_test", ".json").apply { deleteOnExit() }
        SubscriptionsJsonStore.initForFile(tempFile)

        val localCh = SubscribedChannel(
            id = "UC_LOCAL_1",
            name = "Local Creator",
            avatarUrl = "https://example.com/a.jpg",
            handle = "@localcreator",
            source = SubscribedChannel.SOURCE_LOCAL,
            addedAtMs = 1000L,
        )
        SubscriptionsJsonStore.followChannel(localCh)

        val video = SubscriptionVideoItem(
            id = "vid123",
            channelId = "UC_LOCAL_1",
            channelName = "Local Creator",
            title = "Acoustic Session",
            thumbnailUrl = "https://example.com/t.jpg",
            durationMs = 245_000L,
            publishedText = "2 hours ago",
            publishedAtMs = 2000L,
            videoUrl = "https://www.youtube.com/watch?v=vid123",
            isLive = false,
            isMusicVideo = true,
        )
        SubscriptionsJsonStore.updateFeedVideos(listOf(video), refreshedAtMs = 3000L)

        // Reload straight from disk to prove JSON persistence
        SubscriptionsJsonStore.reload()
        val loaded = SubscriptionsJsonStore.state.value
        assertEquals(1, loaded.channels.size)
        assertEquals("Local Creator", loaded.channels.first().name)
        assertTrue(loaded.isFollowing("UC_LOCAL_1"))
        assertEquals(1, loaded.videos.size)
        assertEquals("Acoustic Session", loaded.videos.first().title)

        // Merging imported channels adds new ones and deduplicates existing ones
        val added = SubscriptionsJsonStore.mergeChannels(
            listOf(
                SubscribedChannel(id = "UC_LOCAL_1", name = "Local Creator", source = SubscribedChannel.SOURCE_IMPORTED),
                SubscribedChannel(id = "UC_IMPORTED_1", name = "Imported Music Channel", source = SubscribedChannel.SOURCE_IMPORTED),
            )
        )
        assertEquals(1, added)
        assertEquals(2, SubscriptionsJsonStore.state.value.channels.size)
        assertTrue(SubscriptionsJsonStore.state.value.browseLocallyDismissedPrompt)

        // Unfollow removes channel and its cached videos
        SubscriptionsJsonStore.unfollowChannel("UC_LOCAL_1")
        SubscriptionsJsonStore.unfollowChannel("UC_IMPORTED_1")
        assertEquals(
            SubscriptionsSnapshot(browseLocallyDismissedPrompt = true),
            SubscriptionsJsonStore.state.value.copy(lastRefreshedMs = 0L),
        )
    }

    @Test
    fun subscriptionImporterParsesNewPipeLibreTubeYouTubeAndOpml() {
        val newPipeJson = """
            {
              "app_version": "0.27.1",
              "subscriptions": [
                {"service_id": 0, "url": "https://www.youtube.com/channel/UC1234567890123456789012", "name": "Tiny Desk"},
                {"service_id": 1, "url": "https://soundcloud.com/ignored", "name": "Ignored SoundCloud"}
              ]
            }
        """.trimIndent()
        val np = SubscriptionImporter.parse(newPipeJson)
        assertEquals("NewPipe JSON", np.formatName)
        assertEquals(1, np.channels.size)
        assertEquals("UC1234567890123456789012", np.channels.first().id)
        assertEquals("Tiny Desk", np.channels.first().name)
        assertEquals(1, np.skippedCount)

        val libreTubeJson = """
            [
              {"url": "https://www.youtube.com/@lofigirl", "name": "Lofi Girl", "avatar": "https://img/lofi.jpg"}
            ]
        """.trimIndent()
        val lt = SubscriptionImporter.parse(libreTubeJson)
        assertEquals(1, lt.channels.size)
        assertEquals("@lofigirl", lt.channels.first().handle)
        assertEquals("https://img/lofi.jpg", lt.channels.first().avatarUrl)

        val takeoutJson = """
            [
              {
                "snippet": {
                  "title": "KEXP",
                  "resourceId": {"channelId": "UC3I2GFN_F8WudD_2jUZbojA"}
                }
              }
            ]
        """.trimIndent()
        val yt = SubscriptionImporter.parse(takeoutJson)
        assertEquals("YouTube Takeout JSON", yt.formatName)
        assertEquals(1, yt.channels.size)
        assertEquals("UC3I2GFN_F8WudD_2jUZbojA", yt.channels.first().id)
        assertEquals("KEXP", yt.channels.first().name)

        // Intentionally includes unescaped '&' to verify regex fallback works on real-world exports
        val opml = """
            <opml version="1.1">
              <body>
                <outline text="Indie Folk & Chill" title="Indie Folk & Chill" type="rss"
                  xmlUrl="https://www.youtube.com/feeds/videos.xml?channel_id=UCabcdef1234567890123456" />
              </body>
            </opml>
        """.trimIndent()
        val op = SubscriptionImporter.parse(opml)
        assertEquals("OPML", op.formatName)
        assertEquals(1, op.channels.size)
        assertEquals("UCabcdef1234567890123456", op.channels.first().id)
        assertEquals("Indie Folk & Chill", op.channels.first().name)
    }

    @Test
    fun localWatchSignalsStoreRanksWatchedChannelsAboveSkipped() = runTest {
        val tempFile = File.createTempFile("watch_signals_test", ".json").apply { deleteOnExit() }
        LocalWatchSignalsStore.initForFile(tempFile)
        LocalWatchSignalsStore.resetSignals()

        val now = 1_000_000_000L
        val favVideo = SubscriptionVideoItem(
            id = "v1",
            channelId = "UC_FAV",
            channelName = "Fav Artist",
            title = "Live Acoustic",
            videoUrl = "https://youtube.com/watch?v=v1",
            publishedAtMs = now - 36_000_000L, // older (10h ago)
            isMusicVideo = true,
        )
        val skippedVideo = SubscriptionVideoItem(
            id = "v2",
            channelId = "UC_SKIP",
            channelName = "Skipped Channel",
            title = "Random Upload",
            videoUrl = "https://youtube.com/watch?v=v2",
            publishedAtMs = now - 3_600_000L, // newer (1h ago)
            isMusicVideo = false,
        )

        LocalWatchSignalsStore.recordOpen(channelId = "UC_FAV", channelName = "Fav Artist", topic = "music", nowMs = now)
        LocalWatchSignalsStore.recordWatchDuration(channelId = "UC_FAV", durationMs = 15 * 60_000L, nowMs = now)
        LocalWatchSignalsStore.recordSkip(channelId = "UC_SKIP", channelName = "Skipped Channel", topic = "video")
        LocalWatchSignalsStore.recordSkip(channelId = "UC_SKIP", channelName = "Skipped Channel", topic = "video")

        LocalWatchSignalsStore.reload()
        val ranked = LocalWatchSignalsStore.state.value.rankVideos(listOf(skippedVideo, favVideo), nowMs = now)
        assertEquals("v1", ranked.first().id)
        assertEquals(listOf("uc_fav"), LocalWatchSignalsStore.state.value.topWatchedChannelNames(1))
    }
}
