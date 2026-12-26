package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [buildMoversOverTime], [MoverSeries], and [MoversOverTimeChart].
 */
class MoversOverTimeTest {

    private val now = 1_700_000_000L
    private val windowSec = 86_400L

    private fun story(
        id: String,
        title: String = id,
        heat: Double = 10.0,
        extra: Double = 0.0,
        score: Double = 100.0,
        spark: List<Double> = emptyList(),
        t: Long = now - 3_600L,
    ): Story = Story(
        id = id,
        title = title,
        url = "https://example.com/$id",
        talk = "",
        score = score,
        extra = extra,
        meta = "",
        blurb = "",
        t = t,
        heat = heat,
        spark = spark,
    )

    private fun samples(vararg pairs: Pair<Long, Double>): List<TimedScore> =
        pairs.map { TimedScore(it.first, it.second) }

    @Test
    fun ranksBySpeed_andCapsAtPlotLimitFive() {
        val stories = (1..10).map { i ->
            story(id = "hn:$i", title = "Post $i", heat = i.toDouble())
        }
        val samplesById = stories.associate { s ->
            s.id to samples(
                now - 3_600L to 10.0,
                now - 1_800L to 20.0,
                now to 30.0 + s.heat,
            )
        }

        val chart = buildMoversOverTime(
            stories = stories,
            samplesById = samplesById,
            nowSec = now,
            windowSec = windowSec,
            plotLimit = 5,
        )

        assertEquals(5, chart.series.size)
        assertEquals("hn:10", chart.series[0].id)
        assertEquals("hn:6", chart.series[4].id)
        assertEquals(0, chart.series[0].colorIndex)
        assertEquals(4, chart.series[4].colorIndex)
        assertTrue(chart.series[0].speed > chart.series[1].speed)
        assertEquals(now - windowSec, chart.windowStart)
        assertEquals(now, chart.windowEnd)
    }

    @Test
    fun deltaMode_subtractsFirstInWindowFromPoints() {
        // No card curve (estimates off, no spark) → timed samples drive the series.
        val s = story("hn:a", heat = 50.0, score = 0.0)
        val samplesById = mapOf(
            s.id to samples(
                now - 3_600L to 100.0,
                now - 1_800L to 140.0,
                now to 180.0,
            ),
        )

        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = samplesById,
            nowSec = now,
            windowSec = windowSec,
            deltaMode = true,
            allowEstimate = false,
        )

        assertTrue(chart.deltaMode)
        val series = chart.series.single()
        assertEquals(3, series.points.size)
        assertEquals(0.0, series.points[0].score, 0.0)
        assertEquals(40.0, series.points[1].score, 0.0)
        assertEquals(80.0, series.points[2].score, 0.0)
        assertEquals(80.0, series.delta, 0.0)
        assertEquals(now - 3_600L, series.points[0].t)
        assertEquals(now, series.points[2].t)
    }

    @Test
    fun absoluteMode_keepsRawScores() {
        val s = story("hn:a", heat = 50.0, score = 0.0)
        val samplesById = mapOf(
            s.id to samples(
                now - 3_600L to 100.0,
                now to 180.0,
            ),
        )

        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = samplesById,
            nowSec = now,
            windowSec = windowSec,
            deltaMode = false,
            allowEstimate = false,
        )

        assertFalse(chart.deltaMode)
        val series = chart.series.single()
        assertEquals(100.0, series.points[0].score, 0.0)
        assertEquals(180.0, series.points[1].score, 0.0)
        assertEquals(80.0, series.delta, 0.0)
    }

    @Test
    fun emptyWhenNoCurveAndEstimatesDisallowed() {
        val stories = listOf(
            story("hn:a", heat = 0.0, score = 0.0),
            story("hn:b", heat = 0.0, score = 0.0, spark = listOf(1.0)),
        )
        val chart = buildMoversOverTime(
            stories = stories,
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            allowEstimate = false,
            minSpeed = 0.0,
        )
        assertTrue(chart.series.isEmpty())
    }

    @Test
    fun usesCardGrowthSeries_whenNoTimedSamples() {
        // Same covering spark the card GrowthSpark trusts as measured.
        val spark = listOf(0.0, 20.0, 40.0, 60.0, 80.0, 100.0)
        val s = story("hn:card", heat = 40.0, score = 100.0, spark = spark)
        val expected = growthSeries(s, now, allowEstimate = true)

        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            deltaMode = false,
            allowEstimate = true,
        )

        val series = chart.series.single()
        assertTrue(series.measured)
        assertEquals(expected.measured, series.measured)
        assertEquals(expected.cumulative.map { it.toDouble() }, series.points.map { it.score })
        assertEquals(chart.windowStart, series.points.first().t)
        assertEquals(chart.windowEnd, series.points.last().t)
    }

    @Test
    fun emptyWhenAllBelowMinSpeed() {
        val s = story("hn:slow", heat = 0.5, spark = listOf(1.0, 2.0, 3.0))
        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            minSpeed = 1.0,
        )
        assertTrue(chart.series.isEmpty())
    }

    @Test
    fun coveringSpark_measuredTrue_matchesGrowthSeries() {
        val spark = listOf(10.0, 20.0, 40.0, 80.0)
        val s = story("hn:spark", heat = 40.0, score = 80.0, spark = spark)
        val growth = growthSeries(s, now, allowEstimate = true)

        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            deltaMode = false,
        )

        val series = chart.series.single()
        assertTrue(series.measured)
        assertEquals(growth.cumulative.map { it.toDouble() }, series.points.map { it.score })
        val span = chart.windowEnd - chart.windowStart
        assertEquals(chart.windowStart + span / 3, series.points[1].t)
        assertEquals(chart.windowStart + 2 * span / 3, series.points[2].t)
    }

    @Test
    fun growthSeriesFallback_deltaMode() {
        val s = story("hn:spark", heat = 40.0, score = 50.0, spark = listOf(10.0, 30.0, 50.0))
        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            deltaMode = true,
        )
        val series = chart.series.single()
        assertTrue(series.measured)
        assertEquals(listOf(0.0, 20.0, 40.0), series.points.map { it.score })
        assertEquals(40.0, series.delta, 0.0)
    }

    @Test
    fun cardGrowthSeriesPreferredOverTimedSamples() {
        // Covering spark → card path wins even when timed samples exist.
        val spark = listOf(0.0, 25.0, 50.0, 75.0, 100.0)
        val s = story("hn:both", heat = 55.0, score = 100.0, spark = spark)
        val growth = growthSeries(s, now, allowEstimate = true)
        val timed = samples(
            now - 2_000L to 50.0,
            now - 1_000L to 70.0,
            now to 90.0,
        )
        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = mapOf(s.id to timed),
            nowSec = now,
            windowSec = windowSec,
            deltaMode = false,
        )
        val series = chart.series.single()
        assertEquals(growth.measured, series.measured)
        assertEquals(growth.cumulative.map { it.toDouble() }, series.points.map { it.score })
        assertEquals(growth.rates, series.rates)
        assertEquals(growth.spikeMask, series.spikeMask)
        assertTrue(series.spikeMask.any { it })
    }

    @Test
    fun timedSamplesUsedOnlyWhenCardCurveEmpty() {
        val s = story("hn:timed", heat = 55.0, score = 0.0, spark = emptyList())
        val timed = samples(
            now - 2_000L to 50.0,
            now - 1_000L to 70.0,
            now to 90.0,
        )
        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = mapOf(s.id to timed),
            nowSec = now,
            windowSec = windowSec,
            deltaMode = false,
            allowEstimate = false,
        )
        val series = chart.series.single()
        assertTrue(series.measured)
        assertEquals(listOf(50.0, 70.0, 90.0), series.points.map { it.score })
        assertTrue(series.rates.isEmpty())
    }

    @Test
    fun windowFiltering_dropsPointsOutsideSharedWindow() {
        val s = story("hn:win", heat = 30.0, score = 0.0)
        val samplesById = mapOf(
            s.id to samples(
                now - windowSec - 100L to 1.0,
                now - windowSec to 10.0,
                now - 1_000L to 20.0,
                now to 30.0,
                now + 10L to 99.0,
            ),
        )
        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = samplesById,
            nowSec = now,
            windowSec = windowSec,
            deltaMode = false,
            allowEstimate = false,
        )
        val series = chart.series.single()
        assertTrue(series.measured)
        assertEquals(3, series.points.size)
        assertEquals(listOf(10.0, 20.0, 30.0), series.points.map { it.score })
        assertEquals(chart.windowStart, series.points.first().t)
        assertEquals(chart.windowEnd, series.points.last().t)
        assertEquals(20.0, series.delta, 0.0)
    }

    @Test
    fun sparseTimed_fallsBackToCardGrowthSeries() {
        val spark = listOf(5.0, 15.0, 25.0)
        val s = story("hn:sparse", heat = 25.0, score = 25.0, spark = spark)
        val samplesById = mapOf(
            s.id to samples(
                now - windowSec - 50L to 1.0,
                now - 500L to 12.0,
                now + 50L to 99.0,
            ),
        )
        val growth = growthSeries(s, now, allowEstimate = true)
        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = samplesById,
            nowSec = now,
            windowSec = windowSec,
            deltaMode = false,
        )
        val series = chart.series.single()
        assertEquals(growth.measured, series.measured)
        assertEquals(growth.cumulative.map { it.toDouble() }, series.points.map { it.score })
    }

    @Test
    fun skipsStoriesWithoutCurve_whenEstimatesOff_fillsFromNextRanked() {
        val noData = story("hn:nodata", heat = 100.0, score = 0.0)
        val withData = story("hn:data", heat = 50.0)
        val samplesById = mapOf(
            withData.id to samples(now - 1_000L to 10.0, now to 40.0),
        )
        val chart = buildMoversOverTime(
            stories = listOf(noData, withData),
            samplesById = samplesById,
            nowSec = now,
            windowSec = windowSec,
            plotLimit = 5,
            allowEstimate = false,
        )
        assertEquals(1, chart.series.size)
        assertEquals("hn:data", chart.series.single().id)
        assertEquals(0, chart.series.single().colorIndex)
    }

    @Test
    fun noTimed_usesEstimateLikeCard_whenAllowed() {
        val noSpark = story("hn:nodata", heat = 100.0, score = 200.0)
        val chart = buildMoversOverTime(
            stories = listOf(noSpark),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            allowEstimate = true,
            deltaMode = false,
        )
        val series = chart.series.single()
        val growth = growthSeries(noSpark, now, allowEstimate = true)
        assertFalse(series.measured)
        assertEquals(growth.cumulative.map { it.toDouble() }, series.points.map { it.score })
        assertTrue(series.points.size >= 2)
    }

    @Test
    fun plotLimitZero_orNonPositiveWindow_returnsEmptySeries() {
        val s = story("hn:a", heat = 40.0, spark = listOf(1.0, 2.0))
        val zeroLimit = buildMoversOverTime(
            stories = listOf(s),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            plotLimit = 0,
        )
        assertTrue(zeroLimit.series.isEmpty())

        val zeroWindow = buildMoversOverTime(
            stories = listOf(s),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = 0L,
            plotLimit = 5,
        )
        assertTrue(zeroWindow.series.isEmpty())
        assertEquals(now, zeroWindow.windowStart)
        assertEquals(now, zeroWindow.windowEnd)
    }

    @Test
    fun ghTrending_usesStorySpeedAndCardEstimateCurve() {
        val s = story(
            id = "gh:trending:owner/repo",
            heat = 3.0,
            extra = 420.0,
            score = 420.0,
            spark = listOf(100.0, 200.0, 420.0),
        )
        val growth = growthSeries(s, now, allowEstimate = true)
        val chart = buildMoversOverTime(
            stories = listOf(s),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            deltaMode = true,
            allowEstimate = true,
        )
        val series = chart.series.single()
        assertEquals(420.0, series.speed, 0.0)
        assertFalse(series.measured)
        assertEquals(growth.measured, series.measured)
        assertEquals(0.0, series.points.first().score, 0.001)
        assertTrue(series.points.size >= 2)
        assertEquals(
            growth.cumulative.last() - growth.cumulative.first(),
            series.delta.toFloat(),
            0.5f,
        )
    }

    @Test
    fun hotMode_ranksByScoreNotHeat() {
        val fastLowScore = story("hn:fast", heat = 500.0, score = 10.0, spark = listOf(1.0, 10.0), t = now - 100)
        val slowHighScore = story("hn:top", heat = 2.0, score = 900.0, spark = listOf(100.0, 900.0), t = now - 5_000)
        val mid = story("hn:mid", heat = 50.0, score = 200.0, spark = listOf(20.0, 200.0), t = now - 2_000)

        val chart = buildMoversOverTime(
            stories = listOf(fastLowScore, mid, slowHighScore),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            mode = Mode.HOT,
            allowEstimate = false,
        )

        assertEquals(Mode.HOT, chart.mode)
        assertEquals(listOf("hn:top", "hn:mid", "hn:fast"), chart.series.map { it.id })
    }

    @Test
    fun newMode_ranksByNewestEvenWhenSlow() {
        val oldFast = story("hn:old", heat = 400.0, score = 400.0, spark = listOf(10.0, 400.0), t = now - 20_000)
        val newest = story("hn:new", heat = 0.2, score = 4.0, spark = listOf(1.0, 4.0), t = now - 30)
        val middle = story("hn:mid", heat = 40.0, score = 40.0, spark = listOf(5.0, 40.0), t = now - 3_000)

        val chart = buildMoversOverTime(
            stories = listOf(oldFast, middle, newest),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            mode = Mode.NEW,
            allowEstimate = false,
            minSpeed = 1.0,
        )

        assertEquals(Mode.NEW, chart.mode)
        assertEquals(listOf("hn:new", "hn:mid", "hn:old"), chart.series.map { it.id })
    }

    @Test
    fun risingMode_stillDropsSlowRows() {
        val slow = story("hn:slow", heat = 0.4, score = 800.0, spark = listOf(100.0, 800.0), t = now - 10)
        val fast = story("hn:fast", heat = 12.0, score = 20.0, spark = listOf(2.0, 20.0), t = now - 9_000)

        val chart = buildMoversOverTime(
            stories = listOf(slow, fast),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
            mode = Mode.RISING,
            allowEstimate = false,
        )

        assertEquals(Mode.RISING, chart.mode)
        assertEquals(listOf("hn:fast"), chart.series.map { it.id })
    }

    @Test
    fun buildRealMovers_neverCountsTotalStarsAsGrowth_andPicksLargestPeriodGain() {
        // Search-backed repo with huge total stars + forks but no snapshots must NOT show +505k.
        val publicApis = story(
            id = "gh:999",
            title = "public-apis/public-apis",
            score = 505_000.0,
            extra = 57_000.0,
            heat = 500.0,
            spark = emptyList(),
        )
        val smallGain = story(
            id = "gh:100",
            title = "owner/small",
            score = 800.0,
            spark = listOf(760.0, 800.0),
        )
        val bigGain = story(
            id = "gh:200",
            title = "owner/big-gain",
            score = 1_200.0,
            spark = listOf(900.0, 1_200.0),
        )

        val chart = buildRealMovers(
            stories = listOf(publicApis, smallGain, bigGain),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = windowSec,
        )

        assertEquals(listOf("gh:200", "gh:100"), chart.series.map { it.id })
        assertEquals(300.0, chart.series[0].delta, 0.01)
        assertEquals(40.0, chart.series[1].delta, 0.01)
        assertTrue(chart.series.all { it.measured })
    }

    @Test
    fun buildRealMovers_shiftUsesPeriodStarGainNotTotalStars() {
        val hugeTotalSmallGain = story(
            id = "ts:1:1",
            title = "org/huge",
            score = 28_000.0,
            extra = 120.0,
        )
        val smallerTotalHugeGain = story(
            id = "ts:1:2",
            title = "org/rocket",
            score = 4_500.0,
            extra = 1_450.0,
        )

        val chart = buildRealMovers(
            stories = listOf(hugeTotalSmallGain, smallerTotalHugeGain),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = 86_400L,
            deltaMode = true,
        )

        assertEquals(listOf("ts:1:2", "ts:1:1"), chart.series.map { it.id })
        assertEquals(1_450.0, chart.series[0].delta, 0.5)
        assertEquals(120.0, chart.series[1].delta, 0.5)
        // Without multi-point snapshots, curve shape is estimated so legend row shows "est.".
        assertTrue(chart.series.all { !it.measured })

        // Once timed snapshots exist, the line becomes measured and drops "est.".
        val withSnapshots = buildRealMovers(
            stories = listOf(smallerTotalHugeGain),
            samplesById = mapOf(
                smallerTotalHugeGain.id to samples(
                    now - 3_600L to 3_050.0,
                    now to 4_500.0,
                ),
            ),
            nowSec = now,
            windowSec = 86_400L,
            deltaMode = true,
        )
        assertTrue(withSnapshots.series.single().measured)
    }

    @Test
    fun buildRealMovers_hidesWhenAllEstimatedOrTinyGains() {
        val brandNew = (1..5).map { i ->
            story(id = "hn:$i", score = 1.0, heat = 1.0, spark = emptyList(), t = now - 60L)
        }
        val emptyNew = buildRealMovers(
            stories = brandNew,
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = 3_600L,
            mode = Mode.NEW,
        )
        assertTrue(emptyNew.series.isEmpty())

        val tinyGain = story(id = "hn:tiny", score = 3.0, spark = listOf(1.0, 3.0))
        val emptyTiny = buildRealMovers(
            stories = listOf(tinyGain),
            samplesById = emptyMap(),
            nowSec = now,
            windowSec = 3_600L,
        )
        assertTrue(emptyTiny.series.isEmpty())
    }

    @Test
    fun moversAxisSpec_followsActiveFeedWithoutLeakingHnMode() {
        val ghToday = moversAxisSpec(FeedId.GITHUB, mode = Mode.NEW, hours = 1)
        assertEquals("Gainers today", ghToday.title)
        assertEquals("today → now", ghToday.windowSubtitle)
        assertEquals("24h", ghToday.startLabel)
        assertEquals("12h", ghToday.midLabel)
        assertEquals(86_400L, ghToday.windowSec)

        val ghWeek = moversAxisSpec(FeedId.GITHUB, mode = Mode.NEW, hours = 6)
        assertEquals("Gainers this week", ghWeek.title)
        assertEquals("7d → now", ghWeek.windowSubtitle)
        assertEquals("7d", ghWeek.startLabel)

        val ghMonth = moversAxisSpec(FeedId.GITHUB, mode = Mode.HOT, hours = 24)
        assertEquals("Gainers this month", ghMonth.title)
        assertEquals("30d → now", ghMonth.windowSubtitle)
        assertEquals("30d", ghMonth.startLabel)

        val spikes12 = moversAxisSpec(FeedId.HN, mode = Mode.SPIKES, hours = 1, spikesCreatedWithin = 12)
        assertEquals("Spikes over time", spikes12.title)
        assertEquals("12h → now", spikes12.windowSubtitle)
        assertEquals("12h", spikes12.startLabel)
        assertEquals("6h", spikes12.midLabel)

        val hn1h = moversAxisSpec(FeedId.HN, mode = Mode.NEW, hours = 1)
        assertEquals("New over time", hn1h.title)
        assertEquals("1h → now", hn1h.windowSubtitle)
        assertEquals("30m", hn1h.midLabel)
    }
}
