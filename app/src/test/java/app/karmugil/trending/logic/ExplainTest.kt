package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplainTest {
    private val now = 1_800_000_000L

    private fun story(
        id: String = "hn:1",
        score: Double = 0.0,
        extra: Double = 0.0,
        agoSec: Long = 0,
        flags: Int = 0,
        tag: String = "",
        matched: String = "",
        affectsStack: String = "",
        crossSource: Boolean = false,
    ) = Story(
        id = id, title = "t", url = "u", talk = "", score = score, extra = extra, meta = "", blurb = "",
        t = if (agoSec > 0) now - agoSec else 0L, flags = flags, tag = tag, matched = matched,
        affectsStack = affectsStack, crossSource = crossSource,
    )

    @Test
    fun spanRounding() {
        assertEquals(Span(1, SpanUnit.MINUTES), spanOf(0))
        assertEquals(Span(1, SpanUnit.MINUTES), spanOf(30))
        assertEquals(Span(45, SpanUnit.MINUTES), spanOf(45 * 60))
        assertEquals(Span(1, SpanUnit.HOURS), spanOf(3600))
        assertEquals(Span(2, SpanUnit.HOURS), spanOf(2 * 3600 + 59 * 60))
        assertEquals(Span(47, SpanUnit.HOURS), spanOf(47 * 3600))
        assertEquals(Span(2, SpanUnit.DAYS), spanOf(48 * 3600))
        assertEquals(Span(1, SpanUnit.MINUTES), spanOf(-5))
    }

    @Test
    fun kindFromId() {
        assertEquals(StoryKind.HN, StoryKind.of(story(id = "hn:42")))
        assertEquals(StoryKind.GH_TRENDING, StoryKind.of(story(id = "gh:trending:a/b")))
        assertEquals(StoryKind.GH_NEW, StoryKind.of(story(id = "gh:a/b")))
    }

    @Test
    fun hackerNewsPointsAndComments() {
        val parts = explain(story(score = 120.0, extra = 85.0, agoSec = 2 * 3600), now)
        assertEquals(listOf(Why.Points(120, Span(2, SpanUnit.HOURS)), Why.Comments(85)), parts)
    }

    @Test
    fun hackerNewsWithoutCommentsOrAge() {
        assertEquals(listOf(Why.Points(10, Span(5, SpanUnit.MINUTES))), explain(story(score = 10.0, agoSec = 300), now))
        // No timestamp: points alone can't say "in N hours", comments still help.
        assertEquals(listOf(Why.Comments(3)), explain(story(score = 10.0, extra = 3.0), now))
        assertTrue(explain(story(), now).isEmpty())
    }

    @Test
    fun futureTimestampIsIgnored() {
        val s = story(score = 5.0).copy(t = now + 600)
        assertTrue(explain(s, now).isEmpty())
    }

    @Test
    fun trendingRepoPeriodStars() {
        val s = story(id = "gh:trending:a/b", score = 12_000.0, extra = 340.0, agoSec = 400 * 86_400)
        assertEquals(listOf(Why.PeriodStars(340, Period.WEEK)), explain(s, now, period = Period.WEEK))
        val noPeriod = story(id = "gh:trending:a/b", score = 12_000.0)
        assertEquals(listOf(Why.TotalStars(12_000)), explain(noPeriod, now))
    }

    @Test
    fun newRepoStarsSinceCreated() {
        val s = story(id = "gh:a/b", score = 150.0, extra = 9.0, agoSec = 5 * 3600)
        assertEquals(listOf(Why.NewStars(150, Span(5, SpanUnit.HOURS))), explain(s, now))
    }

    @Test
    fun reasonsFromFlags() {
        val s = story(
            score = 50.0, agoSec = 3600, flags = Flags.SECURITY or Flags.INTEREST,
            tag = " CVE-2026-1 ", matched = "rust",
        )
        assertEquals(
            listOf(Why.Points(50, Span(1, SpanUnit.HOURS)), Why.Security("CVE-2026-1"), Why.Interest("rust")),
            explain(s, now),
        )
    }

    @Test
    fun stackBeatsSecurityAndCapsAtThree() {
        val s = story(
            score = 50.0, extra = 4.0, agoSec = 3600, flags = Flags.SECURITY or Flags.INTEREST or Flags.CROSS_SOURCE,
            tag = "RCE", matched = "rust", affectsStack = "lodash",
        )
        val parts = explain(s, now)
        assertEquals(MAX_WHY_PARTS, parts.size)
        assertEquals(Why.AffectsYou("lodash"), parts[2])
        assertTrue(parts.none { it is Why.Security })
    }

    @Test
    fun crossSourceFromFieldOrFlag() {
        assertEquals(listOf(Why.BothSites), explain(story(crossSource = true), now))
        assertEquals(listOf(Why.BothSites), explain(story(flags = Flags.CROSS_SOURCE), now))
    }

    @Test
    fun interestNeedsAWord() {
        assertTrue(explain(story(flags = Flags.INTEREST, matched = " "), now).isEmpty())
    }

    @Test
    fun periodForTrendingHours() {
        assertEquals(Period.TODAY, periodForHours(1))
        assertEquals(Period.WEEK, periodForHours(6))
        assertEquals(Period.MONTH, periodForHours(24))
        assertEquals(Period.TODAY, periodForHours(12))
    }

    @Test
    fun formatWhyJoinsParts() {
        val parts = explain(story(score = 120.0, extra = 85.0, agoSec = 2 * 3600), now)
        assertEquals(
            "Up 120 points in 2 hours · 85 comments",
            formatWhy(parts),
        )
        assertEquals("", formatWhy(emptyList()))
    }
}
