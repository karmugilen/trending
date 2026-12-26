package app.karmugil.trending.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * These cases encode the e7a43c1 data-loss bug: saving before restore, and
 * importing disk history over samples already ingested into Rust.
 */
class HistoryMergeTest {
    @Test
    fun cannotSaveUntilRestored() {
        assertFalse(HistoryMerge.canSave(restored = false))
        assertTrue(HistoryMerge.canSave(restored = true))
    }

    @Test
    fun mergeKeepsLiveSamplesWhenDiskAlsoHasId() {
        val disk = """{"hn:1":[{"t":100,"score":1.0,"extra":0.0},{"t":200,"score":2.0,"extra":0.0}]}"""
        val live = """{"hn:1":[{"t":300,"score":9.0,"extra":1.0}],"hn:2":[{"t":50,"score":5.0,"extra":0.0}]}"""
        val merged = HistoryMerge.mergeJson(disk, live)
        val map = HistoryMerge.parse(merged)
        assertEquals(listOf(100L, 200L, 300L), map.getValue("hn:1").map { it.t })
        assertEquals(9.0, map.getValue("hn:1").last().score, 0.0)
        assertEquals(listOf(50L), map.getValue("hn:2").map { it.t })
    }

    @Test
    fun liveWinsOnSameTimestamp() {
        val disk = listOf(HistoryMerge.Point(10L, score = 1.0))
        val live = listOf(HistoryMerge.Point(10L, score = 7.0, extra = 2.0))
        val merged = HistoryMerge.mergePoints(disk, live)
        assertEquals(1, merged.size)
        assertEquals(7.0, merged[0].score, 0.0)
        assertEquals(2.0, merged[0].extra, 0.0)
    }

    @Test
    fun emptySidesStayEmptyObject() {
        assertEquals("{}", HistoryMerge.mergeJson("{}", "{}"))
        assertEquals("{}", HistoryMerge.mergeJson("", ""))
    }

    @Test
    fun restoreSucceededRequiresLiveExportAndImport() {
        assertTrue(HistoryMerge.restoreSucceeded(liveExportFailed = false, importFailed = false))
        assertFalse(HistoryMerge.restoreSucceeded(liveExportFailed = true, importFailed = false))
        assertFalse(HistoryMerge.restoreSucceeded(liveExportFailed = false, importFailed = true))
    }
}
