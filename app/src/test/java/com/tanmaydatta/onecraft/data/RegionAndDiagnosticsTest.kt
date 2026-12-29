package com.tanmaydatta.onecraft.data

import com.tanmaydatta.onecraft.data.diagnostics.PlaybackReportLogger
import com.tanmaydatta.onecraft.data.sources.RegionResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionAndDiagnosticsTest {

    @Test
    fun regionResolverRespectsOverrideAndAutoFallback() {
        RegionResolver.setOverride("in")
        assertEquals("IN", RegionResolver.resolve(context = null))
        assertEquals("India", RegionResolver.labelFor("IN"))

        RegionResolver.setOverride("AUTO")
        val fallback = RegionResolver.resolve(context = null)
        assertEquals(2, fallback.length)
        assertTrue(fallback.all { it in 'A'..'Z' })
    }

    @Test
    fun playbackReportLoggerRecordsAndClearsEntries() {
        PlaybackReportLogger.clear()
        PlaybackReportLogger.log("NewPipe", "Selected OPUS/opus · itag=251 · 160 kbps")
        PlaybackReportLogger.updateStream(
            title = "Test Track",
            source = "NewPipe",
            container = "opus",
            codec = "OPUS",
            itag = 251,
            bitrateKbps = 160,
        )
        assertEquals(1, PlaybackReportLogger.entries.value.size)
        assertEquals(251, PlaybackReportLogger.snapshot.value.itag)
        assertEquals("OPUS", PlaybackReportLogger.snapshot.value.codec)

        PlaybackReportLogger.clear()
        assertTrue(PlaybackReportLogger.entries.value.isEmpty())
    }
}
