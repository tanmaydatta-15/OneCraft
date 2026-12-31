package com.tanmaydatta.onecraft

import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.docs.SavedSignatureEntry
import com.tanmaydatta.onecraft.docs.SavedSignatureStore
import com.tanmaydatta.onecraft.docs.SignatureAppearanceMode
import com.tanmaydatta.onecraft.ui.screens.buildBatchRenamedFileName
import com.tanmaydatta.onecraft.ui.screens.buildHistoryCsv
import com.tanmaydatta.onecraft.ui.screens.computeHorizontalSeekTargetMs
import com.tanmaydatta.onecraft.ui.screens.escapeCsvCell
import com.tanmaydatta.onecraft.ui.screens.formatAppLockTimeout
import com.tanmaydatta.onecraft.ui.screens.formatSeekDeltaMs
import com.tanmaydatta.onecraft.ui.screens.formatShortFileBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Round8UpgradesTest {

    @Test
    fun horizontalSeek_computesForwardBackwardAndClamps() {
        val forward = computeHorizontalSeekTargetMs(
            startPositionMs = 30_000L,
            dragDeltaPx = 250f,
            surfaceWidthPx = 1000f,
            durationMs = 240_000L,
            maxSweepMs = 120_000L
        )
        assertEquals(60_000L, forward)

        val clampedStart = computeHorizontalSeekTargetMs(
            startPositionMs = 5_000L,
            dragDeltaPx = -500f,
            surfaceWidthPx = 1000f,
            durationMs = 240_000L,
            maxSweepMs = 120_000L
        )
        assertEquals(0L, clampedStart)

        val clampedEnd = computeHorizontalSeekTargetMs(
            startPositionMs = 230_000L,
            dragDeltaPx = 500f,
            surfaceWidthPx = 1000f,
            durationMs = 240_000L,
            maxSweepMs = 120_000L
        )
        assertEquals(240_000L, clampedEnd)
    }

    @Test
    fun formatSeekDelta_formatsPositiveAndNegative() {
        assertEquals("+0:15", formatSeekDeltaMs(15_000L))
        assertEquals("-1:05", formatSeekDeltaMs(-65_000L))
        assertEquals("+0:00", formatSeekDeltaMs(0L))
    }

    @Test
    fun batchRename_preservesExtensionZeroPadsAndSanitizes() {
        assertEquals("Invoice_01.pdf", buildBatchRenamedFileName("scan.pdf", "Invoice", 1))
        assertEquals("trip_photo_12.jpg", buildBatchRenamedFileName("IMG_99.jpg", "trip:photo", 12))
        assertEquals("file_00", buildBatchRenamedFileName("README", "   ", 0))
    }

    @Test
    fun formatShortFileBytes_formatsHumanReadable() {
        assertEquals("0 B", formatShortFileBytes(0L))
        assertEquals("512 B", formatShortFileBytes(512L))
        assertEquals("1.5 KB", formatShortFileBytes(1536L))
        assertEquals("2.0 MB", formatShortFileBytes(2L * 1024L * 1024L))
    }

    @Test
    fun formatAppLockTimeout_labelsAllOptions() {
        assertEquals("Immediately", formatAppLockTimeout(0))
        assertEquals("30s", formatAppLockTimeout(30))
        assertEquals("1m", formatAppLockTimeout(60))
        assertEquals("5m", formatAppLockTimeout(300))
        assertEquals("Until restart", formatAppLockTimeout(-1))
    }

    @Test
    fun historyCsv_escapesQuotesCommasAndNewlines() {
        assertEquals("\"Hello, \"\"World\"\"\"", escapeCsvCell("Hello, \"World\""))
        assertEquals("PlainTitle", escapeCsvCell("PlainTitle"))

        val tracks = listOf(
            MediaTrack(
                id = "t1",
                title = "Live, \"Unplugged\"",
                artist = "A & B",
                album = "Set",
                durationMs = 123_456L,
                uriString = "content://media/1",
                mediaType = MediaType.AUDIO,
                playCount = 4,
                lastPlayedAt = 1_700_000_000_000L
            )
        )
        val csv = buildHistoryCsv(tracks)
        val lines = csv.trimEnd().lines()
        assertEquals("Title,Artist,Type,DurationMs,PlayCount,LastPlayedIso", lines[0])
        assertTrue(lines[1].startsWith("\"Live, \"\"Unplugged\"\"\",A & B,AUDIO,123456,4,"))
        assertTrue(lines[1].endsWith("Z"))
    }

    @Test
    fun savedSignatureStore_jsonRoundTripPreservesDrawnAndTyped() {
        val entries = listOf(
            SavedSignatureEntry(
                id = "sig-1",
                label = "Work Sig",
                mode = SignatureAppearanceMode.DRAWN,
                strokes = listOf(listOf(0.1f to 0.2f, 0.8f to 0.6f)),
                createdAtMs = 1000L
            ),
            SavedSignatureEntry(
                id = "sig-2",
                label = "Typed Name",
                mode = SignatureAppearanceMode.TYPED,
                typedText = "Tanmay Datta",
                createdAtMs = 2000L
            )
        )
        val json = SavedSignatureStore.toJson(entries)
        val parsed = SavedSignatureStore.fromJson(json)
        assertEquals(2, parsed.size)
        assertEquals("sig-1", parsed[0].id)
        assertEquals(SignatureAppearanceMode.DRAWN, parsed[0].mode)
        assertEquals(1, parsed[0].strokes.size)
        assertEquals(2, parsed[0].strokes[0].size)
        assertEquals(0.1f, parsed[0].strokes[0][0].first, 0.001f)
        assertEquals(0.6f, parsed[0].strokes[0][1].second, 0.001f)
        assertEquals("Tanmay Datta", parsed[1].typedText)
    }
}
