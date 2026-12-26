package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the single shared full-period gain & curve model ([computePeriodGain])
 * guarantees that a story card and its Top-5 overview row ALWAYS agree on the
 * exact same gain and span label for the same item and period.
 */
class PeriodGainTest {

    private val now = 1_700_100_000L
    private val daySec = 86_400L
    private val sixHoursSec = 6 * 3_600L

    private fun hnStory(
        id: String,
        title: String,
        score: Double,
        createdAt: Long,
        spark: List<Double> = emptyList(),
    ) = Story(
        id = id,
        title = title,
        url = "https://example.com/$id",
        talk = "https://news.ycombinator.com/item?id=$id",
        score = score,
        extra = 100.0,
        meta = "alice",
        blurb = "",
        t = createdAt,
        spark = spark,
        createdAt = createdAt,
    )

    private fun ghStory(
        id: String,
        title: String,
        stars: Double,
        createdAt: Long,
        extra: Double = 0.0,
        spark: List<Double> = emptyList(),
    ) = Story(
        id = id,
        title = title,
        url = "https://github.com/$title",
        talk = "https://github.com/$title",
        score = stars,
        extra = extra,
        meta = "TypeScript",
        blurb = "",
        t = now - 600L,
        spark = spark,
        createdAt = createdAt,
    )

    private fun assertCardMatchesOverview(
        story: Story,
        feedId: FeedId,
        periodSec: Long,
        samples: List<TimedScore>,
        repoMeta: MergedRepoMeta? = null,
    ): Pair<PeriodGainResult, MoverSeries> {
        val metaMap = if (repoMeta != null) mapOf(story.id to repoMeta) else emptyMap()
        val sampleMap = if (samples.isNotEmpty()) mapOf(story.id to samples) else emptyMap()

        val card = computePeriodGain(
            story = story,
            periodSec = periodSec,
            nowSec = now,
            samples = samples,
            repoMeta = repoMeta,
        )
        val overview = buildTopOverview(
            stories = listOf(story),
            feedId = feedId,
            samplesById = sampleMap,
            nowSec = now,
            windowSec = periodSec,
            deltaMode = true,
            mode = Mode.HOT,
            repoMetaById = metaMap,
        ).series.single()

        assertEquals("gain mismatch for ${story.id}", card.gain ?: 0.0, overview.delta, 0.01)
        assertEquals("spanLabel mismatch for ${story.id}", card.spanLabel, overview.gainSpanLabel)
        assertEquals("measured mismatch for ${story.id}", card.measured, overview.measured)
        val overviewLabel = if (overview.hasGain) {
            val base = "+${formatCompactCount(overview.delta)}"
            if (overview.gainSpanLabel != null) "$base in ${overview.gainSpanLabel}" else base
        } else ""
        assertEquals("formatted label mismatch for ${story.id}", card.formatGainLabel(), overviewLabel)
        return card to overview
    }

    @Test
    fun phoneExamples_github21hReposAndHnEndOfAnEra_matchCardAndOverview() {
        // Example 1a: anomalyco/bloodshot — 21h old, 2.5k stars, snapshots cover only last 6h (+760).
        val bloodshot = ghStory(
            id = "gh:101",
            title = "anomalyco/bloodshot",
            stars = 2_500.0,
            createdAt = now - 21 * 3_600L,
            spark = listOf(1_740.0, 2_100.0, 2_500.0),
        )
        val bloodshotSnaps = listOf(
            TimedScore(now - 6 * 3_600L, 1_740.0),
            TimedScore(now - 3 * 3_600L, 2_100.0),
            TimedScore(now - 300L, 2_480.0),
        )
        val (bsCard, bsOverview) = assertCardMatchesOverview(bloodshot, FeedId.GITHUB, daySec, bloodshotSnaps)
        assertEquals(PeriodGainKind.CREATED_IN_PERIOD, bsCard.kind)
        assertEquals(2_500.0, bsCard.gain!!, 0.01)
        assertEquals("+2.5k", bsCard.formatGainLabel())
        assertNull(bsCard.spanLabel)
        // Curve starts at creation time (21h ago), NOT near right edge (6h ago)!
        assertEquals(now - 21 * 3_600L, bsOverview.points.first().t)
        assertEquals(0.0, bsOverview.points.first().score, 0.01)
        assertEquals(2_500.0, bsOverview.points.last().score, 0.01)
        // Unrecorded creation -> first snapshot stretch is softer; recorded tail is bright.
        assertFalse(bsCard.segmentMeasured.first())
        assertTrue(bsCard.segmentMeasured.last())

        // Example 1b: context-dot-dev/blood-browser — 20h old, 1.8k stars, snapshots cover last 6h (+510).
        val bloodBrowser = ghStory(
            id = "gh:102",
            title = "context-dot-dev/blood-browser",
            stars = 1_800.0,
            createdAt = now - 20 * 3_600L,
            spark = listOf(1_290.0, 1_550.0, 1_800.0),
        )
        val bbSnaps = listOf(
            TimedScore(now - 6 * 3_600L, 1_290.0),
            TimedScore(now - 2 * 3_600L, 1_650.0),
        )
        val (bbCard, bbOverview) = assertCardMatchesOverview(bloodBrowser, FeedId.GITHUB, daySec, bbSnaps)
        assertEquals(PeriodGainKind.CREATED_IN_PERIOD, bbCard.kind)
        assertEquals(1_800.0, bbCard.gain!!, 0.01)
        assertEquals("+1.8k", bbCard.formatGainLabel())
        assertEquals(now - 20 * 3_600L, bbOverview.points.first().t)

        // Example 2: HN "End of an Era" — 21h old, 865 pts, snapshots cover last 6h (+437).
        val endOfAnEra = hnStory(
            id = "hn:999",
            title = "End of an Era",
            score = 865.0,
            createdAt = now - 21 * 3_600L,
            spark = listOf(428.0, 620.0, 865.0),
        )
        val eraSnaps = listOf(
            TimedScore(now - 6 * 3_600L, 428.0),
            TimedScore(now - 3 * 3_600L, 620.0),
        )
        val (eraCard, eraOverview) = assertCardMatchesOverview(endOfAnEra, FeedId.HN, daySec, eraSnaps)
        assertEquals(PeriodGainKind.CREATED_IN_PERIOD, eraCard.kind)
        assertEquals(864.0, eraCard.gain!!, 0.01) // score - 1 = 864 on BOTH card and overview!
        assertEquals("+864", eraCard.formatGainLabel())
        assertEquals(now - 21 * 3_600L, eraOverview.points.first().t)
        assertFalse(eraCard.segmentMeasured.first())
        assertTrue(eraCard.segmentMeasured.last())
    }

    @Test
    fun allFourCases_cardAndOverviewAlwaysMatchOnHnAndGitHub() {
        // --- CASE 1: Created inside period (no snapshots yet -> est.) --------
        val hnFresh = hnStory("hn:c1", "Fresh HN", score = 150.0, createdAt = now - 3 * 3_600L)
        val (hnC1, _) = assertCardMatchesOverview(hnFresh, FeedId.HN, sixHoursSec, emptyList())
        assertEquals(PeriodGainKind.CREATED_IN_PERIOD, hnC1.kind)
        assertEquals(149.0, hnC1.gain!!, 0.01)
        assertFalse(hnC1.measured)

        val ghFresh = ghStory("gh:c1", "org/fresh", stars = 320.0, createdAt = now - 4 * 3_600L)
        val (ghC1, _) = assertCardMatchesOverview(ghFresh, FeedId.GITHUB, daySec, emptyList())
        assertEquals(PeriodGainKind.CREATED_IN_PERIOD, ghC1.kind)
        assertEquals(320.0, ghC1.gain!!, 0.01)
        assertFalse(ghC1.measured)

        // --- CASE 2: Snapshots reaching within ~10% of period start ----------
        // Older HN post (20h old) viewed in 6h window; earliest snapshot is 5h45m ago (within 10% = 36m).
        val hnOld = hnStory("hn:c2", "Old HN", score = 700.0, createdAt = now - 20 * 3_600L)
        val hnFullSnaps = listOf(
            TimedScore(now - sixHoursSec + 900L, 450.0), // 15m after window start (< 36m tolerance)
            TimedScore(now - 3 * 3_600L, 580.0),
        )
        val (hnC2, _) = assertCardMatchesOverview(hnOld, FeedId.HN, sixHoursSec, hnFullSnaps)
        assertEquals(PeriodGainKind.FULL_SNAPSHOTS, hnC2.kind)
        assertEquals(250.0, hnC2.gain!!, 0.01)
        assertEquals("+250", hnC2.formatGainLabel())
        assertTrue(hnC2.measured)
        assertNull(hnC2.spanLabel)

        // Older GitHub repo (1y old) viewed in Today (24h); snapshot exists just before windowStart -> exact interpolation.
        val ghOld = ghStory("gh:c2", "org/established", stars = 50_000.0, createdAt = now - 365 * daySec)
        val ghFullSnaps = listOf(
            TimedScore(now - daySec - 3_600L, 48_800.0), // 25h ago
            TimedScore(now - daySec + 3_600L, 49_000.0), // 23h ago -> linear interp at 24h ago = 48_900
            TimedScore(now - 6 * 3_600L, 49_700.0),
        )
        val (ghC2, ghC2Ov) = assertCardMatchesOverview(ghOld, FeedId.GITHUB, daySec, ghFullSnaps)
        assertEquals(PeriodGainKind.FULL_SNAPSHOTS, ghC2.kind)
        assertEquals(1_100.0, ghC2.gain!!, 0.5)
        assertEquals("+1.1k", ghC2.formatGainLabel())
        assertTrue(ghC2.measured)
        assertEquals(now - daySec, ghC2Ov.points.first().t)
        assertTrue(ghC2.segmentMeasured.all { it })

        // --- CASE 3: Reported period gain + partial snapshots shaping tail ---
        val ghReported = ghStory("gh:c3", "org/trending", stars = 20_000.0, createdAt = now - 100 * daySec)
        val ghMeta = MergedRepoMeta(
            canonicalKey = "org/trending",
            sources = listOf(GitHubSourceTag.TRENDING, GitHubSourceTag.TRENDSHIFT),
            aliasIds = setOf("gh:c3", "ts:1:3"),
            bestRank = 1,
            starsGained = 3_000.0,
            fromTrendshift = true,
            createdAtSec = now - 100 * daySec,
        )
        // 3a) Reported (3000) > partial snapshot diff (600): uses 3000, recent 6h shaped by snapshots.
        val partialSmall = listOf(
            TimedScore(now - 6 * 3_600L, 19_400.0),
            TimedScore(now - 2 * 3_600L, 19_800.0),
        )
        val (ghC3a, ghC3aOv) = assertCardMatchesOverview(ghReported, FeedId.GITHUB, daySec, partialSmall, ghMeta)
        assertEquals(PeriodGainKind.REPORTED_PERIOD, ghC3a.kind)
        assertEquals(3_000.0, ghC3a.gain!!, 0.01)
        assertEquals("+3k", ghC3a.formatGainLabel())
        assertEquals(now - daySec, ghC3aOv.points.first().t)
        assertFalse(ghC3a.segmentMeasured.first()) // unrecorded 0..18h stretch is softer
        assertTrue(ghC3a.segmentMeasured.last()) // recorded 18..24h stretch is bright

        // 3b) Observed snapshot diff (3600) > reported (3000): uses larger (3600).
        val partialLarger = listOf(
            TimedScore(now - 6 * 3_600L, 16_400.0),
            TimedScore(now - 2 * 3_600L, 18_500.0),
        )
        val (ghC3b, _) = assertCardMatchesOverview(ghReported, FeedId.GITHUB, daySec, partialLarger, ghMeta)
        assertEquals(PeriodGainKind.REPORTED_PERIOD, ghC3b.kind)
        assertEquals(3_600.0, ghC3b.gain!!, 0.01)
        assertEquals("+3.6k", ghC3b.formatGainLabel())

        // --- CASE 4: Partial snapshots only -> snapshot diff with span label -
        // Older GitHub repo (no Trendshift reported gain), snapshots cover last 6h (+760).
        val ghPartialOnly = ghStory("gh:c4", "org/partial", stars = 12_000.0, createdAt = now - 200 * daySec)
        val sixHourSnaps = listOf(
            TimedScore(now - 6 * 3_600L, 11_240.0),
            TimedScore(now - 3 * 3_600L, 11_600.0),
        )
        val (ghC4, ghC4Ov) = assertCardMatchesOverview(ghPartialOnly, FeedId.GITHUB, daySec, sixHourSnaps)
        assertEquals(PeriodGainKind.PARTIAL_SNAPSHOTS, ghC4.kind)
        assertEquals(760.0, ghC4.gain!!, 0.01)
        assertEquals("6h", ghC4.spanLabel)
        assertEquals("+760 in 6h", ghC4.formatGainLabel())
        assertEquals(now - daySec, ghC4Ov.points.first().t) // starts at period start
        assertFalse(ghC4.segmentMeasured.first()) // softer unrecorded lead-in
        assertTrue(ghC4.segmentMeasured.last()) // bright recorded tail

        // Older HN post (20h old) in 6h window, snapshots cover only last 2h (+80 -> "+80 in 2h").
        val hnPartialOnly = hnStory("hn:c4", "Older HN partial", score = 500.0, createdAt = now - 20 * 3_600L)
        val twoHourSnaps = listOf(
            TimedScore(now - 2 * 3_600L, 420.0),
            TimedScore(now - 1 * 3_600L, 465.0),
        )
        val (hnC4, hnC4Ov) = assertCardMatchesOverview(hnPartialOnly, FeedId.HN, sixHoursSec, twoHourSnaps)
        assertEquals(PeriodGainKind.PARTIAL_SNAPSHOTS, hnC4.kind)
        assertEquals(80.0, hnC4.gain!!, 0.01)
        assertEquals("2h", hnC4.spanLabel)
        assertEquals("+80 in 2h", hnC4.formatGainLabel())
        assertEquals(now - sixHoursSec, hnC4Ov.points.first().t)
        assertFalse(hnC4.segmentMeasured.first())
        assertTrue(hnC4.segmentMeasured.last())
    }

    @Test
    fun buildPeriodDotColumns_marksUnrecordedStretchSofterAndRecordedStretchBrighter() {
        val bloodshot = ghStory(
            id = "gh:101",
            title = "anomalyco/bloodshot",
            stars = 2_500.0,
            createdAt = now - 21 * 3_600L,
        )
        val snaps = listOf(
            TimedScore(now - 6 * 3_600L, 1_740.0),
            TimedScore(now - 3 * 3_600L, 2_100.0),
        )
        val result = computePeriodGain(bloodshot, daySec, now, snaps)
        val cols = buildPeriodDotColumns(result, cols = 21, rows = 7, heightScale = 1f)

        assertEquals(21, cols.size)
        // Early columns (unrecorded 0..15h of the 21h life) are softer (colMeasured == false).
        assertFalse(cols.colMeasured[0])
        assertFalse(cols.colMeasured[5])
        // Recent columns (recorded last 6h) are bright (colMeasured == true).
        assertTrue(cols.colMeasured[18])
        assertTrue(cols.colMeasured[20])
        assertEquals(7, cols.heights.last())
    }
}
