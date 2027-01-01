package com.tanmaydatta.onecraft

import com.tanmaydatta.onecraft.data.model.MediaSource
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.data.subscriptions.SubscribedChannel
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
    fun subscriptionsJsonStoreRoundTripsWithoutRoom() = runTest {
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
        SubscriptionsJsonStore.setBrowseLocallyDismissedPrompt(true)

        // Reload straight from disk to prove JSON persistence
        SubscriptionsJsonStore.reload()
        val loaded = SubscriptionsJsonStore.state.value
        assertEquals(1, loaded.channels.size)
        assertEquals("Local Creator", loaded.channels.first().name)
        assertTrue(loaded.isFollowing("UC_LOCAL_1"))
        assertEquals(1, loaded.videos.size)
        assertEquals("Acoustic Session", loaded.videos.first().title)
        assertTrue(loaded.browseLocallyDismissedPrompt)

        // Google sync replaces only google_sync channels and preserves local ones
        val syncedCh = SubscribedChannel(
            id = "UC_SYNC_1",
            name = "Synced Music Channel",
            source = SubscribedChannel.SOURCE_GOOGLE_SYNC,
        )
        SubscriptionsJsonStore.replaceGoogleSyncedChannels(listOf(syncedCh))
        assertEquals(2, SubscriptionsJsonStore.state.value.channels.size)

        // Sign out clears only google_sync channels
        SubscriptionsJsonStore.clearSyncedAccountData()
        assertEquals(1, SubscriptionsJsonStore.state.value.channels.size)
        assertEquals("UC_LOCAL_1", SubscriptionsJsonStore.state.value.channels.first().id)

        // Unfollow removes channel and its cached videos
        SubscriptionsJsonStore.unfollowChannel("UC_LOCAL_1")
        assertEquals(SubscriptionsSnapshot(browseLocallyDismissedPrompt = false), SubscriptionsJsonStore.state.value.copy(lastRefreshedMs = 0L))
    }
}
