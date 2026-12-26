package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DotMathTest {
    @Test
    fun dotColumnHeights_scalesLinearCumulative() {
        val heights = dotColumnHeights(listOf(0f, 20f, 40f, 60f, 80f, 100f), rows = 6)
        assertEquals(listOf(0, 1, 2, 4, 5, 6), heights)
    }

    @Test
    fun dotColumnHeights_positiveTinyValueLightsAtLeastOneDot() {
        val heights = dotColumnHeights(listOf(0f, 0.001f, 1000f), rows = 6)
        assertEquals(listOf(0, 1, 6), heights)
    }

    @Test
    fun dotColumnHeights_safeForNanInfinityNegativeAndEmpty() {
        assertEquals(emptyList<Int>(), dotColumnHeights(emptyList(), rows = 6))
        assertEquals(listOf(0, 0), dotColumnHeights(listOf(10f, 20f), rows = 0))
        assertEquals(listOf(0, 0), dotColumnHeights(listOf(10f, 20f), rows = -3))

        val mixed = dotColumnHeights(
            listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -5f, 0f, 50f, 100f),
            rows = 6,
        )
        assertEquals(listOf(0, 0, 0, 0, 0, 3, 6), mixed)

        val allBad = dotColumnHeights(listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f), rows = 6)
        assertEquals(listOf(0, 0, 0), allBad)
    }

    @Test
    fun dotProgressCounts_fitsOneToOne() {
        assertEquals(DotProgressCounts(5, 0), dotProgressCounts(done = 0, total = 5, maxDots = 10))
        assertEquals(DotProgressCounts(5, 3), dotProgressCounts(done = 3, total = 5, maxDots = 10))
        assertEquals(DotProgressCounts(5, 5), dotProgressCounts(done = 5, total = 5, maxDots = 10))
        assertEquals(DotProgressCounts(5, 5), dotProgressCounts(done = 9, total = 5, maxDots = 10))
        assertEquals(DotProgressCounts(5, 0), dotProgressCounts(done = -2, total = 5, maxDots = 10))
    }

    @Test
    fun dotProgressCounts_groupsEvenlyWhenTotalExceedsMaxDots() {
        assertEquals(DotProgressCounts(10, 0), dotProgressCounts(done = 0, total = 30, maxDots = 10))
        assertEquals(DotProgressCounts(10, 5), dotProgressCounts(done = 15, total = 30, maxDots = 10))
        assertEquals(DotProgressCounts(10, 9), dotProgressCounts(done = 29, total = 30, maxDots = 10))
        assertEquals(DotProgressCounts(10, 10), dotProgressCounts(done = 30, total = 30, maxDots = 10))
    }

    @Test
    fun dotProgressCounts_monotonicAndHandlesZeroBounds() {
        assertEquals(DotProgressCounts(0, 0), dotProgressCounts(done = 0, total = 0, maxDots = 10))
        assertEquals(DotProgressCounts(0, 0), dotProgressCounts(done = 3, total = -1, maxDots = 10))
        assertEquals(DotProgressCounts(0, 0), dotProgressCounts(done = 3, total = 10, maxDots = 0))
        assertEquals(DotProgressCounts(1, 0), dotProgressCounts(done = 1, total = 5, maxDots = 1))
        assertEquals(DotProgressCounts(1, 1), dotProgressCounts(done = 5, total = 5, maxDots = 1))

        var prev = 0
        for (done in 0..40) {
            val c = dotProgressCounts(done = done, total = 40, maxDots = 12)
            assertEquals(12, c.dots)
            assertTrue("filled dropped at done=$done", c.filled >= prev)
            if (done < 40) assertTrue("filled full too early at done=$done", c.filled < 12)
            prev = c.filled
        }
        assertEquals(12, prev)
    }
}
