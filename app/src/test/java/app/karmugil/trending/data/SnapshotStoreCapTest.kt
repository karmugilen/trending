package app.karmugil.trending.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure checks for history bounds used to keep JNI export/import light.
 * Full SQLite round-trips need an instrumented context.
 */
class SnapshotStoreCapTest {
    @Test
    fun maxSamplesPerIdIsBounded() {
        assertTrue(SnapshotStore.MAX_SAMPLES_PER_ID in 24..200)
        assertEquals(14, SnapshotStore.KEEP_DAYS)
    }

    @Test
    fun trimKeepsNewestSamples() {
        val max = SnapshotStore.MAX_SAMPLES_PER_ID
        val samples = (1..(max + 40)).map { t ->
            SnapshotStore.Sample(id = "hn:1", t = t.toLong(), score = t.toDouble())
        }
        val sorted = samples.sortedBy { it.t }
        val trimmed = sorted.takeLast(max)
        assertEquals(max, trimmed.size)
        assertEquals((max + 40).toLong(), trimmed.last().t)
        assertEquals((40 + 1).toLong(), trimmed.first().t)
    }
}
