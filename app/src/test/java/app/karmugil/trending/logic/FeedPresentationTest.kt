package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedPresentationTest {

    private fun story(
        id: String = "hn:1",
        title: String = "Rust compiler speeds up incremental builds",
        url: String = "https://blog.rust-lang.org/2026/incremental",
        domain: String = "blog.rust-lang.org",
        score: Double = 180.0,
        extra: Double = 42.0,
        meta: String = "alice",
        t: Long = 1_700_000_000L,
        heat: Double = 35.0,
        flags: Int = 0,
        tag: String = "",
        matched: String = "",
        affectsStack: String = "",
        crossSource: Boolean = false,
        spark: List<Double> = emptyList(),
    ) = Story(
        id = id,
        title = title,
        url = url,
        talk = "https://news.ycombinator.com/item?id=1",
        score = score,
        extra = extra,
        meta = meta,
        blurb = "",
        t = t,
        heat = heat,
        flags = flags,
        tag = tag,
        matched = matched,
        domain = domain,
        spark = spark,
        affectsStack = affectsStack,
        crossSource = crossSource,
    )

    @Test
    fun compactBadgeRespectsExactPriorityOrder() {
        val all = story(
            affectsStack = "openssl",
            tag = "CVE-2026-1234",
            crossSource = true,
            flags = Flags.STACK_AFFECTED or Flags.SECURITY or Flags.BREAKOUT or Flags.CROSS_SOURCE or Flags.RISING,
        )
        assertEquals(
            listOf(StoryBadge(BadgeKind.STACK_AFFECTED, "Stack: openssl", critical = true)),
            storyBadges(all, compact = true),
        )

        val secFirst = all.copy(affectsStack = "", flags = Flags.SECURITY or Flags.BREAKOUT or Flags.CROSS_SOURCE or Flags.RISING)
        assertEquals(
            listOf(StoryBadge(BadgeKind.SECURITY, "CVE-2026-1234", critical = true)),
            storyBadges(secFirst, compact = true),
        )

        val breakoutFirst = secFirst.copy(tag = "", flags = Flags.BREAKOUT or Flags.CROSS_SOURCE or Flags.RISING)
        assertEquals(
            listOf(StoryBadge(BadgeKind.BREAKOUT, "Breakout", accented = true)),
            storyBadges(breakoutFirst, compact = true),
        )

        val crossFirst = breakoutFirst.copy(flags = Flags.CROSS_SOURCE or Flags.RISING)
        assertEquals(
            listOf(StoryBadge(BadgeKind.CROSS_SOURCE, "HN + GitHub")),
            storyBadges(crossFirst, compact = true),
        )

        val risingOnly = crossFirst.copy(crossSource = false, flags = Flags.RISING)
        assertEquals(
            listOf(StoryBadge(BadgeKind.RISING, "Rising", accented = true)),
            storyBadges(risingOnly, compact = true),
        )
    }

    @Test
    fun compactBadgeIgnoresSecondaryBadges() {
        val s = story(
            matched = "rust",
            flags = Flags.INTEREST or Flags.NEW_AND_TRENDING or Flags.SPAM,
        )
        assertTrue(storyBadges(s, compact = true, spikeSourceLabel = "HN").isEmpty())
    }

    @Test
    fun comfortableModeReturnsAtMostTwoBadges() {
        val s = story(
            affectsStack = "tokio",
            tag = "RCE",
            flags = Flags.STACK_AFFECTED or Flags.SECURITY or Flags.BREAKOUT or Flags.RISING,
        )
        val badges = storyBadges(s, compact = false)
        assertEquals(2, badges.size)
        assertEquals(BadgeKind.STACK_AFFECTED, badges[0].kind)
        assertEquals(BadgeKind.SECURITY, badges[1].kind)

        val secondary = story(
            matched = "linux",
            flags = Flags.NEW_AND_TRENDING or Flags.INTEREST,
        )
        val secBadges = storyBadges(secondary, compact = false, spikeSourceLabel = "HN")
        assertEquals(2, secBadges.size)
        assertEquals(BadgeKind.NEW_AND_TRENDING, secBadges[0].kind)
        assertEquals(BadgeKind.INTEREST, secBadges[1].kind)
        assertEquals("linux", secBadges[1].label)
    }

    @Test
    fun criticalStoryMatchesOnlyStackAffectedOrSecurity() {
        assertTrue(isCriticalStory(story(affectsStack = "sqlite")))
        assertTrue(isCriticalStory(story(flags = Flags.STACK_AFFECTED)))
        assertTrue(isCriticalStory(story(flags = Flags.SECURITY)))
        assertFalse(isCriticalStory(story(flags = Flags.BREAKOUT or Flags.RISING)))
    }

    @Test
    fun feedSummaryFormatsEveryFeedAndCountsActiveFilters() {
        val hn = feedSummary(
            feedId = FeedId.HN,
            hours = 24,
            mode = Mode.RISING,
            filter = Filter.UNREAD,
            topic = "rust",
            lang = "",
        )
        assertEquals("24h · Rising", hn.text)
        assertEquals(2, hn.activeFilterCount)

        val hnSpikes = feedSummary(
            feedId = FeedId.HN,
            hours = 12,
            mode = Mode.SPIKES,
            filter = Filter.INTERESTS,
            topic = "",
            lang = "",
            spikesCreatedWithin = 12,
            spikesView = SpikesView.WORDS,
        )
        assertEquals("≤12h · Words", hnSpikes.text)
        assertEquals(2, hnSpikes.activeFilterCount)

        val github = feedSummary(
            feedId = FeedId.GITHUB,
            hours = 6,
            mode = Mode.HOT,
            filter = Filter.ALL,
            topic = "",
            lang = "Kotlin",
            ghSource = GitHubSourceFilter.TRENDSHIFT,
            ghSort = GitHubSort.STARS,
        )
        assertEquals("Week · Trendshift", github.text)
        assertEquals(3, github.activeFilterCount)

        val githubDefault = feedSummary(
            feedId = FeedId.GITHUB,
            hours = 24,
            mode = Mode.HOT,
            filter = Filter.ALL,
            topic = "",
            lang = "",
        )
        assertEquals("Month", githubDefault.text)
        assertEquals(0, githubDefault.activeFilterCount)

        val world = feedSummary(
            feedId = FeedId.WORLD,
            hours = 6,
            mode = Mode.HOT,
            filter = Filter.ALL,
            topic = "",
            lang = "",
        )
        assertEquals("", world.text)
        assertEquals(0, world.activeFilterCount)
    }

    @Test
    fun muteSuggestionsNormalizesDomainAndExcludesForbiddenHosts() {
        val regular = muteSuggestionsFor(
            story(
                domain = "WWW.Example.com",
                title = "Zig adds async I/O",
                matched = "zig",
            ),
        )
        assertEquals("example.com", regular.site)
        assertEquals("zig", regular.topic)

        val github = muteSuggestionsFor(
            story(
                id = "gh:123",
                domain = "github.com",
                url = "https://github.com/torvalds/linux",
                meta = "C",
            ),
        )
        assertNull(github.site)
        assertNotNull(github.topic)

        val githubWww = muteSuggestionsFor(
            story(
                id = "hn:2",
                domain = "www.github.com",
                url = "https://www.github.com/foo/bar",
            ),
        )
        assertNull(githubWww.site)

        val askHn = muteSuggestionsFor(
            story(
                id = "hn:3",
                domain = "",
                url = "https://news.ycombinator.com/item?id=3",
                title = "Ask HN: Best PostgreSQL backup strategy?",
            ),
        )
        assertNull(askHn.site)
        assertEquals("postgresql", askHn.topic)

        val emptySite = muteSuggestionsFor(
            story(
                id = "hn:4",
                domain = "   ",
                url = "",
                title = "SQLite storage engine internals",
            ),
        )
        assertNull(emptySite.site)
        assertEquals("internals", emptySite.topic)
    }

    @Test
    fun readProgressCountsUniqueShownStoriesInSeenSet() {
        val s1 = story(id = "hn:1")
        val s2 = story(id = "hn:2")
        val s3 = story(id = "hn:3")
        val p = readProgress(listOf(s1, s2, s3, s1), setOf("hn:1", "hn:3", "hn:999"))
        assertEquals(ReadProgress(read = 2, shown = 3), p)
        assertEquals(ReadProgress(read = 0, shown = 0), readProgress(emptyList(), setOf("hn:1")))
    }

    @Test
    fun collapsedMoversPreviewUsesRealGainOnlyAndPicksLargest() {
        val now = 1_700_010_000L
        val noSpark = story(id = "hn:10", title = "Fast SQLite", score = 200.0, heat = 80.0, t = now - 3600L)
        // Purely estimated story without snapshots hides Movers.
        assertNull(
            collapsedMoversPreview(
                stories = listOf(noSpark),
                mode = Mode.RISING,
                nowSec = now,
                windowSec = 21_600L,
            ),
        )

        // Search-backed repo with huge total stars but no snapshots is never counted as growth.
        val hugeTotal = story(id = "gh:505", title = "public-apis/public-apis", score = 505_000.0, extra = 57_000.0)
        assertNull(
            collapsedMoversPreview(
                stories = listOf(hugeTotal),
                mode = Mode.HOT,
                nowSec = now,
                windowSec = 86_400L,
            ),
        )

        // Picks the story with the largest real gain from spark snapshots.
        val smaller = noSpark.copy(id = "hn:11", title = "Smaller", spark = listOf(10.0, 50.0))
        val larger = noSpark.copy(id = "hn:12", title = "Fast SQLite", spark = listOf(10.0, 60.0, 200.0))
        val measured = collapsedMoversPreview(
            stories = listOf(hugeTotal, smaller, larger),
            mode = Mode.HOT,
            nowSec = now,
            windowSec = 21_600L,
        )
        assertNotNull(measured)
        assertEquals("Fast SQLite", measured!!.title)
        assertEquals(190.0, measured.delta, 0.01)

        // Trendshift uses real period star gain (extra), not total stars (score).
        val shiftA = story(id = "ts:1:1", title = "org/huge", score = 28_000.0, extra = 110.0)
        val shiftB = story(id = "ts:1:2", title = "org/fast", score = 2_000.0, extra = 890.0)
        val shiftTop = collapsedMoversPreview(
            stories = listOf(shiftA, shiftB),
            mode = Mode.NEW,
            nowSec = now,
            windowSec = 86_400L,
        )
        assertNotNull(shiftTop)
        assertEquals("org/fast", shiftTop!!.title)
        assertEquals(890.0, shiftTop.delta, 0.5)
    }

    @Test
    fun canResetFiltersCoversEveryFeed() {
        assertFalse(canResetFilters(FeedId.WORLD, 6, Mode.HOT, Filter.ALL, "", ""))
        assertFalse(canResetFilters(FeedId.GITHUB, 1, Mode.HOT, Filter.ALL, "", ""))
        assertTrue(canResetFilters(FeedId.GITHUB, 1, Mode.HOT, Filter.ALL, "", "", ghSource = GitHubSourceFilter.NEW))
        assertTrue(canResetFilters(FeedId.GITHUB, 1, Mode.HOT, Filter.ALL, "", "", ghSort = GitHubSort.NEWEST))
        assertTrue(canResetFilters(FeedId.GITHUB, 1, Mode.HOT, Filter.ALL, "", "", ghMinForks = 5))
        assertFalse(canResetFilters(FeedId.HN, 24, Mode.HOT, Filter.ALL, "", ""))
        assertTrue(canResetFilters(FeedId.HN, 24, Mode.HOT, Filter.SINCE_LAST_LOOK, "", ""))
        assertTrue(canResetFilters(FeedId.HN, 6, Mode.SPIKES, Filter.ALL, "", "", spikesCreatedWithin = 6))
    }

    @Test
    fun fallbackLabelsAndSpikeSourceLabelsWork() {
        val stackFallback = story(affectsStack = "", flags = Flags.STACK_AFFECTED)
        assertEquals("In your stack", storyBadges(stackFallback, compact = true).single().label)

        val secFallback = story(tag = "", flags = Flags.SECURITY)
        assertEquals("Security", storyBadges(secFallback, compact = true).single().label)

        assertNull(spikeSourceLabelFor(story(id = "hn:1"), spikes = false))
        assertEquals("HN", spikeSourceLabelFor(story(id = "hn:1"), spikes = true))
        assertEquals("Trending", spikeSourceLabelFor(story(id = "gh:trending:foo"), spikes = true))
        assertEquals("New", spikeSourceLabelFor(story(id = "gh:999"), spikes = true))
    }

    @Test
    fun muteSuggestionsUsesUrlFallbackAndDeduplicatesTopic() {
        val fromUrl = muteSuggestionsFor(
            story(
                id = "hn:5",
                domain = "",
                url = "https://www.lwn.net/Articles/12345/",
                title = "Kernel scheduler update",
            ),
        )
        assertEquals("lwn.net", fromUrl.site)
        assertEquals("scheduler", fromUrl.topic)

        val sameAsSite = muteSuggestionsFor(
            story(
                id = "hn:6",
                domain = "sqlite.org",
                url = "https://sqlite.org/index.html",
                matched = "sqlite.org",
            ),
        )
        assertEquals("sqlite.org", sameAsSite.site)
        assertNull(sameAsSite.topic)
    }

    @Test
    fun feedSummaryCoversHnSpikesAndGithubSources() {
        val ghNew = feedSummary(
            feedId = FeedId.GITHUB,
            hours = 1,
            mode = Mode.HOT,
            filter = Filter.ALL,
            topic = "",
            lang = "Rust",
            ghSource = GitHubSourceFilter.NEW,
        )
        assertEquals("Today · New", ghNew.text)
        assertEquals(2, ghNew.activeFilterCount)

        val spikesDefault = feedSummary(
            feedId = FeedId.HN,
            hours = 24,
            mode = Mode.SPIKES,
            filter = Filter.ALL,
            topic = "",
            lang = "",
            spikesCreatedWithin = 24,
            spikesView = SpikesView.STORIES,
        )
        assertEquals("≤24h · Spikes", spikesDefault.text)
        assertEquals(0, spikesDefault.activeFilterCount)
    }

    @Test
    fun cardTitleMaxLines_allowsThreeLinesAtLargeFontScales() {
        assertEquals(2, cardTitleMaxLines(1.0f))
        assertEquals(2, cardTitleMaxLines(1.25f))
        assertEquals(3, cardTitleMaxLines(1.3f))
        assertEquals(3, cardTitleMaxLines(1.5f))
    }

    @Test
    fun formatPointsAndStars_usesSingularForOne() {
        assertEquals("1 pt", formatPoints(1.0))
        assertEquals("0 pts", formatPoints(0.0))
        assertEquals("2 pts", formatPoints(2.0))
        assertEquals("1.2k pts", formatPoints(1200.0))

        assertEquals("1 point", formatPointsLong(1.0))
        assertEquals("42 points", formatPointsLong(42.0))

        assertEquals("1 star", formatStars(1.0))
        assertEquals("5 stars", formatStars(5.0))

        assertEquals("1 fork", formatForks(1.0))
        assertEquals("0 forks", formatForks(0.0))
    }

    @Test
    fun repoDescriptionLine_returnsCleanSingleLine() {
        val withTags = story(id = "ts:1:5").copy(blurb = "Fast HTTP server\nRust · Networking")
        assertEquals("Fast HTTP server", repoDescriptionLine(withTags))
        assertEquals("", repoDescriptionLine(story(id = "gh:5")))
    }

    @Test
    fun plainTroubleMessage_isPlainAndConsistentAcrossAllSources() {
        assertEquals(
            "Couldn't reach Trendshift. Check your connection.",
            plainTroubleMessage("Trendshift", httpCode = null),
        )
        assertEquals(
            "Couldn't reach Wikipedia. Check your connection.",
            plainTroubleMessage("Wikipedia", httpCode = null),
        )
        assertEquals(
            "Couldn't reach Hacker News. Check your connection.",
            plainTroubleMessage("Hacker News", httpCode = null),
        )
        assertEquals(
            "GitHub is limiting requests. Try again in 45 seconds.",
            plainTroubleMessage("GitHub", httpCode = 403, retryAfterSec = 45L),
        )
        assertEquals(
            "Trendshift is having trouble right now (error 503).",
            plainTroubleMessage("Trendshift", httpCode = 503),
        )
    }
}
