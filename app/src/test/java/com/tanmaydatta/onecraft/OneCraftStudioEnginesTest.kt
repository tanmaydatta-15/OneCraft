package com.tanmaydatta.onecraft

import com.tanmaydatta.onecraft.converter.Media3MediaEngine
import com.tanmaydatta.onecraft.metadata.AutoTagEngine
import com.tanmaydatta.onecraft.ui.screens.buildChaptersForVideo
import com.tanmaydatta.onecraft.ui.studio.parsePageRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OneCraftStudioEnginesTest {

    @Test
    fun autoTagEngine_cleansFilenameAndInfersArtist() {
        val (title, artist) = AutoTagEngine.cleanFilenameFallback(
            rawTitle = "SpotiDown.App - Arijit Singh - Tum Hi Ho (Official Video).mp3",
            rawArtist = "<unknown>"
        )
        assertEquals("Arijit Singh", artist)
        assertEquals("Tum Hi Ho", title)
    }

    @Test
    fun pdfCraft_parsePageRangeHandlesSingleAndRangeSpans() {
        val pages = parsePageRange("1, 3-5, 2, 99", totalPages = 6)
        assertEquals(listOf(0, 1, 2, 3, 4), pages)
        assertTrue(parsePageRange("invalid", totalPages = 5).isEmpty())
    }

    @Test
    fun media3AndVideoPlayerHelpers_normalizeCodecsAndBuildChapters() {
        assertEquals("AV1", Media3MediaEngine.normalizeCodecBadge("video/av01"))
        assertEquals("HEVC", Media3MediaEngine.normalizeCodecBadge("video/hevc"))
        assertEquals("H.264", Media3MediaEngine.normalizeCodecBadge("video/avc"))
        assertEquals("OPUS", Media3MediaEngine.normalizeCodecBadge("audio/opus"))
        assertEquals("AAC", Media3MediaEngine.normalizeCodecBadge("audio/mp4a-latm"))

        val chapters = buildChaptersForVideo(durationMs = 240_000L)
        assertTrue("Expected at least 3 chapters for 4-minute video", chapters.size >= 3)
        assertEquals(0L, chapters.first().startMs)
        assertTrue(chapters.last().startMs < 240_000L)
    }
}
