package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DotChartMathTest {

    @Test
    fun buildDotChartColumns_handlesEmptySingleFlatFallingAndNonFinite() {
        assertTrue(buildDotChartColumns(emptyList(), emptyList(), emptyList(), cols = 20, rows = 7, measured = true).isEmpty)
        assertTrue(buildDotChartColumns(listOf(10f), listOf(10f), listOf(false), cols = 20, rows = 7, measured = true).isEmpty)
        assertTrue(buildDotChartColumns(listOf(10f, 20f), listOf(0f, 10f), listOf(false, false), cols = 0, rows = 7, measured = true).isEmpty)

        // Flat positive series produces uniform height and SLOW speed (no fake bursts).
        val flat = buildDotChartColumns(listOf(50f, 50f, 50f, 50f), listOf(0f, 0f, 0f, 0f), listOf(false, false, false, false), cols = 12, rows = 7, measured = true)
        assertEquals(12, flat.size)
        assertTrue(flat.heights.all { it == flat.heights[0] && it in 1..7 })
        assertEquals(SpeedLevel.SLOW, flat.peakSpeed)

        // Falling series plots descending heights with no invented bursts.
        val falling = buildDotChartColumns(listOf(100f, 80f, 40f, 10f), listOf(0f, 0f, 0f, 0f), listOf(false, false, false, false), cols = 8, rows = 7, measured = true)
        assertTrue(falling.heights.first() > falling.heights.last())
        assertEquals(SpeedLevel.SLOW, falling.peakSpeed)

        // NaN and Infinity inputs never crash or produce out-of-range heights.
        val bad = buildDotChartColumns(
            cumulative = listOf(Float.NaN, Float.POSITIVE_INFINITY, 10f, 40f),
            rates = listOf(Float.NaN, Float.NEGATIVE_INFINITY, 10f, 30f),
            spikeMask = listOf(false, true, false, false),
            cols = 10,
            rows = 7,
            measured = true,
        )
        assertEquals(10, bad.size)
        assertTrue(bad.heights.all { it in 0..7 })
    }

    @Test
    fun buildDotChartColumns_interpolatesFewerPointsWithoutInventingBursts() {
        // 2 recorded points stretched across 40 columns: linear ramp, NEVER invents a burst.
        val two = buildDotChartColumns(
            cumulative = listOf(10f, 110f),
            rates = listOf(0f, 100f),
            spikeMask = listOf(false, true),
            cols = 40,
            rows = 7,
            measured = true,
        )
        assertEquals(40, two.size)
        assertTrue(two.heights.last() >= two.heights.first())
        assertTrue(two.speedLevels.none { it == SpeedLevel.BURST.index })

        // 4 recorded points with one real burst interval: burst appears ONLY on the real burst segment.
        val four = buildDotChartColumns(
            cumulative = listOf(10f, 15f, 95f, 100f),
            rates = listOf(0f, 5f, 80f, 5f),
            spikeMask = listOf(false, false, true, false),
            cols = 30,
            rows = 7,
            measured = true,
        )
        assertEquals(SpeedLevel.BURST, four.peakSpeed)
        assertTrue(four.speedLevels.any { it == SpeedLevel.BURST.index })
        // First and last segments are slow/medium, not burst.
        assertFalse(four.speedLevels.first() == SpeedLevel.BURST.index)
        assertFalse(four.speedLevels.last() == SpeedLevel.BURST.index)
    }

    @Test
    fun buildDotChartColumns_bucketsMorePointsThanColumnsPreservingBursts() {
        val n = 60
        val cum = List(n) { i -> (i * 5).toFloat() + if (i >= 30) 120f else 0f }
        val rates = List(n) { i -> if (i == 30) 125f else 5f }
        val spikes = List(n) { i -> i == 30 }

        val bucketed = buildDotChartColumns(cum, rates, spikes, cols = 15, rows = 7, measured = true)
        assertEquals(15, bucketed.size)
        assertEquals(SpeedLevel.BURST, bucketed.peakSpeed)
        assertTrue(bucketed.speedLevels.any { it == SpeedLevel.BURST.index })
        assertEquals(7, bucketed.heights.last())
    }

    @Test
    fun estimateHeightScale_hidesTinyGainsAndScalesAgainstMaxListGain() {
        assertEquals(0f, estimateHeightScale(1.0, 500.0, rows = 7), 0f)
        assertEquals(0f, estimateHeightScale(2.0, 500.0, rows = 7), 0f)
        assertEquals(0f, estimateHeightScale(Double.NaN, 500.0, rows = 7), 0f)

        val small = estimateHeightScale(10.0, 400.0, rows = 7)
        val medium = estimateHeightScale(100.0, 400.0, rows = 7)
        val top = estimateHeightScale(400.0, 400.0, rows = 7)

        assertTrue(small >= 1f / 7f)
        assertTrue(small < medium)
        assertTrue(medium < top)
        assertEquals(1f, top, 0.001f)

        // Estimated columns always stay at SLOW (muted) and respect heightScale.
        val estCols = buildDotChartColumns(
            cumulative = listOf(0f, 5f, 10f),
            rates = listOf(0f, 5f, 5f),
            spikeMask = listOf(false, true, true),
            cols = 20,
            rows = 7,
            measured = false,
            heightScale = small,
        )
        assertFalse(estCols.measured)
        assertEquals(SpeedLevel.SLOW, estCols.peakSpeed)
        assertTrue(estCols.speedLevels.all { it == SpeedLevel.SLOW.index })
        assertTrue(estCols.heights.max() < 7)
        assertTrue(estCols.heights.max() >= 1)
    }

    @Test
    fun composeMoversDotGrid_selectedWinsOverlapThenHigherRank() {
        val start = 1000L
        val end = 2000L
        // Two flat overlapping curves at score = 50.0.
        val rank0 = MoverSeries(
            id = "a", title = "A", url = "", speed = 10.0, colorIndex = 0,
            points = listOf(TimedScore(start, 50.0), TimedScore(end, 50.0)),
            measured = true, delta = 50.0,
        )
        val rank1 = MoverSeries(
            id = "b", title = "B", url = "", speed = 5.0, colorIndex = 1,
            points = listOf(TimedScore(start, 50.0), TimedScore(end, 50.0)),
            measured = true, delta = 50.0,
        )
        val rank2 = MoverSeries(
            id = "c", title = "C", url = "", speed = 2.0, colorIndex = 2,
            points = listOf(TimedScore(start, 50.0), TimedScore(end, 50.0)),
            measured = true, delta = 50.0,
        )

        // Select rank2 ("c"): selected curve must win the overlap row!
        val gridSel2 = composeMoversDotGrid(
            series = listOf(rank0, rank1, rank2),
            selectedId = "c",
            windowStart = start,
            windowEnd = end,
            cols = 10,
            rows = 5,
            deltaMode = true,
        )
        // Top row (row = 4) holds score 50.0; every cell on row 4 must belong to colorIndex 2 (selected).
        for (c in 0 until 10) {
            val idx = 4 * 10 + c
            assertEquals(2, gridSel2.colorIndex[idx])
            assertTrue((gridSel2.flags[idx].toInt() and MoversDotFlags.SELECTED.toInt()) != 0)
        }
        // Cells below row 4 carry the dotted fill of selected story 2.
        assertEquals(2, gridSel2.colorIndex[2 * 10 + 5])
        assertTrue((gridSel2.flags[2 * 10 + 5].toInt() and MoversDotFlags.FILL.toInt()) != 0)

        // Select a separate non-overlapping story ("d" at score 10); where rank0 and rank1 meet at score 50, rank0 wins!
        val rank3 = MoverSeries(
            id = "d", title = "D", url = "", speed = 1.0, colorIndex = 3,
            points = listOf(TimedScore(start, 10.0), TimedScore(end, 10.0)),
            measured = true, delta = 10.0,
        )
        val gridSel3 = composeMoversDotGrid(
            series = listOf(rank0, rank1, rank3),
            selectedId = "d",
            windowStart = start,
            windowEnd = end,
            cols = 10,
            rows = 5,
            deltaMode = true,
        )
        for (c in 0 until 10) {
            assertEquals(0, gridSel3.colorIndex[4 * 10 + c])
        }
    }

    @Test
    fun collapsedMoversBars_sizesBarsByGain() {
        val s1 = MoverSeries("1", "A", "", 10.0, 0, emptyList(), true, delta = 400.0)
        val s2 = MoverSeries("2", "B", "", 5.0, 1, emptyList(), true, delta = 100.0)
        val s3 = MoverSeries("3", "C", "", 1.0, 2, emptyList(), true, delta = 10.0)

        val bars = collapsedMoversBars(listOf(s1, s2, s3), maxDots = 5)
        assertEquals(3, bars.size)
        assertEquals(5, bars[0].litDots)
        assertTrue(bars[1].litDots in 2..4)
        assertEquals(1, bars[2].litDots)
        assertTrue(collapsedMoversBars(emptyList()).isEmpty())
    }

    @Test
    fun willShowGrowthChart_matchesRenderRulesSoRepoGainIsNotDuplicated() {
        val now = 1_700_010_000L
        val repoWithGain = Story(
            id = "ts:1:42",
            title = "org/fast",
            url = "https://github.com/org/fast",
            talk = "",
            score = 5_600.0,
            extra = 2_900.0,
            meta = "Rust",
            blurb = "",
            t = now - 3_600L,
        )
        // Chart visible with estimates on -> returns true (card drops duplicate +2.9k from meta line).
        assertTrue(
            willShowGrowthChart(
                story = repoWithGain,
                style = ChartStyle.DOTS,
                allowEstimate = true,
                nowSec = now,
                maxListGain = 2_900.0,
                compact = true,
            ),
        )
        // Chart off -> returns false (card keeps +2.9k in meta line).
        assertFalse(
            willShowGrowthChart(
                story = repoWithGain,
                style = ChartStyle.OFF,
                allowEstimate = true,
                nowSec = now,
                maxListGain = 2_900.0,
                compact = true,
            ),
        )
        // Real-only mode with no recorded snapshots -> returns false (card keeps +2.9k in meta line).
        assertFalse(
            willShowGrowthChart(
                story = repoWithGain,
                style = ChartStyle.DOTS,
                allowEstimate = false,
                nowSec = now,
                maxListGain = 2_900.0,
                compact = true,
            ),
        )
    }
}
