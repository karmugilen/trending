package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [growthSeries], [GrowthSeries], [ChartStyle], and [ChartMethod].
 */
class GrowthTest {

    private fun story(
        id: String = "hn:1",
        score: Double = 100.0,
        extra: Double = 0.0,
        meta: String = "",
        t: Long = 1_700_000_000L,
        heat: Double = 5.0,
        flags: Int = 0,
        spark: List<Double> = emptyList(),
    ): Story = Story(
        id = id,
        title = "Test",
        url = "https://example.com",
        talk = "",
        score = score,
        extra = extra,
        meta = meta,
        blurb = "",
        t = t,
        heat = heat,
        flags = flags,
        spark = spark,
    )

    @Test
    fun realSparkCoveringGrowth_isMeasuredAndMatchesCumulative() {
        val spark = listOf(0.0, 20.0, 40.0, 60.0, 80.0, 100.0)
        val s = story(score = 100.0, spark = spark)
        val series = growthSeries(s, nowSec = s.t + 3600)

        assertTrue(series.measured)
        assertEquals(spark.map { it.toFloat() }, series.cumulative)
        assertTrue(series.delta >= 0f)
        assertTrue(series.rates.any { it > 0f })
        assertTrue(series.spikeMask.any { it })
    }

    @Test
    fun flatRecentOnlySpark_fallsBackToEstimate_whenAllowEstimate() {
        // High floor, tiny tip delta — does not cover full growth of a ~968-pt post.
        val spark = listOf(962.0, 964.0, 966.0, 968.0)
        val s = story(score = 968.0, heat = 10.0, spark = spark)
        val series = growthSeries(s, nowSec = s.t + 6 * 3600, allowEstimate = true)

        assertFalse(series.measured)
        assertTrue(series.cumulative.isNotEmpty())
        assertTrue(series.delta >= 0f)
        assertTrue(series.rates.any { it > 0f })
        assertTrue(series.spikeMask.any { it })
    }

    @Test
    fun flatRecentOnlySpark_returnsEmpty_whenAllowEstimateFalse() {
        val spark = listOf(962.0, 964.0, 966.0, 968.0)
        val s = story(score = 968.0, heat = 10.0, spark = spark)
        val series = growthSeries(s, nowSec = s.t + 6 * 3600, allowEstimate = false)

        assertEquals(GrowthSeries.EMPTY, series)
    }

    @Test
    fun ghTrending_withTinyMetrics_returnsEmpty() {
        val s = story(
            id = "gh:trending:owner/repo",
            score = 0.5,
            extra = 0.5,
            heat = 0.5,
        )
        val series = growthSeries(s, nowSec = 1_700_000_000L, allowEstimate = true)

        assertEquals(GrowthSeries.EMPTY, series)
    }

    @Test
    fun ghTrending_withAllowEstimateFalse_returnsEmpty() {
        val s = story(
            id = "gh:trending:owner/busy-repo",
            score = 12_000.0,
            extra = 400.0,
            heat = 50.0,
            meta = "TypeScript",
        )
        val series = growthSeries(s, nowSec = 1_700_000_000L, allowEstimate = false)

        assertEquals(GrowthSeries.EMPTY, series)
    }

    @Test
    fun estimates_areDeterministic_andDifferById() {
        val now = 1_700_010_000L
        val a = story(id = "hn:alpha", score = 200.0, heat = 12.0, t = now - 8 * 3600)
        val b = story(id = "hn:beta", score = 200.0, heat = 12.0, t = now - 8 * 3600)

        val a1 = growthSeries(a, nowSec = now, allowEstimate = true)
        val a2 = growthSeries(a, nowSec = now, allowEstimate = true)
        val b1 = growthSeries(b, nowSec = now, allowEstimate = true)

        assertFalse(a1.measured)
        assertEquals(a1, a2)
        assertNotEquals(a1.cumulative, b1.cumulative)
        assertTrue(a1.delta >= 0f)
        assertTrue(b1.delta >= 0f)
        assertTrue(a1.rates.any { it > 0f })
        assertTrue(a1.spikeMask.any { it })
    }

    @Test
    fun ghTrending_estimate_hasPositiveDeltaAndSpike() {
        val s = story(
            id = "gh:trending:owner/cool-repo",
            score = 8_000.0,
            extra = 320.0,
            heat = 40.0,
            meta = "Rust",
            t = 0L,
        )
        val series = growthSeries(s, nowSec = 1_700_000_000L, allowEstimate = true)

        assertFalse(series.measured)
        assertTrue(series.cumulative.isNotEmpty())
        assertTrue(series.delta >= 0f)
        assertTrue(series.rates.any { it > 0f })
        assertTrue(series.spikeMask.any { it })
    }

    @Test
    fun chartStyle_from_roundTrips_andFallsBackToDots() {
        for (style in ChartStyle.entries) {
            assertEquals(style, ChartStyle.from(style.key))
        }
        assertEquals(ChartStyle.BARS, ChartStyle.from("bars"))
        assertEquals(ChartStyle.DOTS, ChartStyle.from(null))
        assertEquals(ChartStyle.DOTS, ChartStyle.from(""))
        assertEquals(ChartStyle.DOTS, ChartStyle.from("unknown-style"))
    }

    @Test
    fun chartMethod_from_roundTrips_andFallsBackToEstimate() {
        for (method in ChartMethod.entries) {
            assertEquals(method, ChartMethod.from(method.key))
        }
        assertEquals(ChartMethod.ESTIMATE, ChartMethod.from(null))
        assertEquals(ChartMethod.ESTIMATE, ChartMethod.from(""))
        assertEquals(ChartMethod.ESTIMATE, ChartMethod.from("unknown-method"))
        assertTrue(ChartMethod.ESTIMATE.allowEstimate)
        assertFalse(ChartMethod.MEASURED.allowEstimate)
    }

    @Test
    fun growthSeriesEmpty_hasZeroDeltaAndEmptyLists() {
        assertTrue(GrowthSeries.EMPTY.cumulative.isEmpty())
        assertTrue(GrowthSeries.EMPTY.rates.isEmpty())
        assertTrue(GrowthSeries.EMPTY.spikeMask.isEmpty())
        assertEquals(0f, GrowthSeries.EMPTY.delta, 0f)
        assertFalse(GrowthSeries.EMPTY.measured)
        assertEquals(0, GrowthSeries.EMPTY.spikeCount)
    }

    @Test
    fun compactMeasuredGrowth_requiresThreeRealSnapshotsWithShape() {
        val now = 1_700_003_600L
        val brandNew = story(id = "hn:1", score = 1.0, heat = 1.0, t = now - 60L, spark = emptyList())
        assertNull(compactMeasuredGrowth(brandNew, now))

        val twoPoints = story(id = "hn:2", score = 40.0, t = now - 600L, spark = listOf(10.0, 40.0))
        assertNull(compactMeasuredGrowth(twoPoints, now))

        val flatThree = story(id = "hn:3", score = 50.0, t = now - 1800L, spark = listOf(50.0, 50.0, 50.0))
        assertNull(compactMeasuredGrowth(flatThree, now))

        val shiftNoSpark = story(id = "ts:1:9", score = 28_000.0, extra = 420.0, t = now - 3600L, spark = emptyList())
        assertNull(compactMeasuredGrowth(shiftNoSpark, now))

        val realThree = story(id = "hn:4", score = 120.0, t = now - 3600L, spark = listOf(10.0, 45.0, 120.0))
        val compact = compactMeasuredGrowth(realThree, now)
        assertNotNull(compact)
        assertTrue(compact!!.measured)
        assertEquals(3, compact.cumulative.size)
        assertEquals(110f, compact.delta, 0.01f)
    }

    @Test
    fun trendshift_chartsPeriodGainNotTotalStars() {
        val s = story(id = "ts:1:42", score = 28_000.0, extra = 350.0, heat = 400.0)
        val series = growthSeries(s, nowSec = 1_700_000_000L, allowEstimate = true)
        assertFalse(series.measured)
        assertEquals(350f, series.delta, 1f)

        val noGain = story(id = "ts:1:43", score = 28_000.0, extra = 0.0, heat = 10.0)
        assertEquals(GrowthSeries.EMPTY, growthSeries(noGain, nowSec = 1_700_000_000L, allowEstimate = true))

        // Search-backed gh:* repo without knownGain must NEVER treat total stars as gain.
        val ghEstablished = story(id = "gh:500000", score = 500_000.0, extra = 50_000.0, heat = 200.0)
        assertEquals(GrowthSeries.EMPTY, growthSeries(ghEstablished, nowSec = 1_700_000_000L, allowEstimate = true))

        // Passing an honest knownGain (e.g. from Trendshift merge or age average) charts that exact gain.
        val withKnown = growthSeries(ghEstablished, nowSec = 1_700_000_000L, allowEstimate = true, knownGain = 137.0)
        assertFalse(withKnown.measured)
        assertEquals(137f, withKnown.delta, 1f)
    }
}
