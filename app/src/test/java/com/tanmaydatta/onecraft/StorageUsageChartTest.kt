package com.tanmaydatta.onecraft

import androidx.compose.ui.graphics.Color
import com.tanmaydatta.onecraft.ui.components.StorageChartSlice
import com.tanmaydatta.onecraft.ui.components.StorageUsageSnapshot
import com.tanmaydatta.onecraft.ui.components.findSliceAtAngle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StorageUsageChartTest {

    @Test
    fun snapshotComputesTotalsAndPercentages() {
        val snap = StorageUsageSnapshot(
            mediaBytes = 500L,
            mediaCount = 10,
            documentsBytes = 300L,
            documentsCount = 4,
            downloadsBytes = 200L,
            downloadsCount = 2,
        )
        assertEquals(1000L, snap.totalTrackedBytes)
        assertEquals(0.5f, snap.fractionOf(snap.mediaBytes), 0.001f)
        assertEquals(50, snap.percentOf(snap.mediaBytes))
        assertEquals(30, snap.percentOf(snap.documentsBytes))
        assertEquals(20, snap.percentOf(snap.downloadsBytes))
    }

    @Test
    fun snapshotHandlesEmptyStateSafely() {
        val snap = StorageUsageSnapshot()
        assertEquals(0L, snap.totalTrackedBytes)
        assertEquals(0f, snap.fractionOf(0L), 0.001f)
        assertEquals(0, snap.percentOf(0L))
    }

    @Test
    fun angleHitTestingSelectsCorrectSlice() {
        val slices = listOf(
            StorageChartSlice("media", "Media", 500L, 1, Color.Blue, "Media"),
            StorageChartSlice("documents", "Documents", 250L, 1, Color.Green, "Docs"),
            StorageChartSlice("downloads", "Downloads", 250L, 1, Color.Magenta, "Downloads"),
        )
        assertEquals("media", findSliceAtAngle(10f, slices))
        assertEquals("media", findSliceAtAngle(179f, slices))
        assertEquals("documents", findSliceAtAngle(200f, slices))
        assertEquals("downloads", findSliceAtAngle(300f, slices))
        assertNull(findSliceAtAngle(45f, slices.map { it.copy(bytes = 0L) }))
    }
}
