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
            spikesCreatedWithin = 24,
            spikesSource = SpikesSource.ALL,
            spikesView = SpikesView.STORIES,
        )
        assertEquals("24h · Rising", hn.text)
        assertEquals(2, hn.activeFilterCount)

        val trending = feedSummary(
            feedId = FeedId.GH_TRENDING,
            hours = 6,
            mode = Mode.HOT,
            filter = Filter.ALL,
            topic = "",
            lang = "Kotlin",
            spikesCreatedWithin = 24,
            spikesSource = SpikesSource.ALL,
            spikesView = SpikesView.STORIES,
        )
        assertEquals("Week", trending.text)
        assertEquals(1, trending.activeFilterCount)

        val shift = feedSummary(
            feedId = FeedId.TRENDSHIFT,
            hours = 24,
            mode = Mode.HOT,
            filter = Filter.ALL,
            topic = "",
            lang = "",
            spikesCreatedWithin = 24,
            spikesSource = SpikesSource.ALL,
            spikesView = SpikesView.STORIES,
        )
        assertEquals("Month", shift.text)
        assertEquals(0, shift.activeFilterCount)

        val spikes = feedSummary(
            feedId = FeedId.SPIKES,
            hours = 12,
            mode = Mode.RISING,
            filter = Filter.INTERESTS,
            topic = "",
            lang = "",
            spikesCreatedWithin = 12,
            spikesSource = SpikesSource.HN,
            spikesView = SpikesView.WORDS,
        )
        assertEquals("≤12h · Words", spikes.text)
        assertEquals(3, spikes.activeFilterCount)

        val world = feedSummary(
            feedId = FeedId.WORLD,
            hours = 6,
            mode = Mode.HOT,
            filter = Filter.ALL,
            topic = "",
            lang = "",
            spikesCreatedWithin = 24,
            spikesSource = SpikesSource.ALL,
            spikesView = SpikesView.STORIES,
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
    fun collapsedMoversPreviewAvoidsDbWhenMeasuredOnlyAndNoSpark() {
        val now = 1_700_010_000L
        val noSpark = story(id = "hn:10", title = "Fast SQLite", score = 200.0, heat = 80.0, t = now - 3600L)
        assertNull(
            collapsedMoversPreview(
                stories = listOf(noSpark),
                mode = Mode.RISING,
                nowSec = now,
                windowSec = 21_600L,
                allowEstimate = false,
            ),
        )

        val estimated = collapsedMoversPreview(
            stories = listOf(noSpark),
            mode = Mode.RISING,
            nowSec = now,
            windowSec = 21_600L,
            allowEstimate = true,
        )
        assertNotNull(estimated)
        assertEquals("Fast SQLite", estimated!!.title)
        assertTrue(estimated.delta >= 1.0)

        val withSpark = noSpark.copy(spark = listOf(10.0, 60.0, 200.0))
        val measured = collapsedMoversPreview(
            stories = listOf(withSpark),
            mode = Mode.RISING,
            nowSec = now,
            windowSec = 21_600L,
            allowEstimate = false,
        )
        assertNotNull(measured)
        assertEquals("Fast SQLite", measured!!.title)
        assertEquals(190.0, measured.delta, 0.01)
    }

    @Test
    fun canResetFiltersCoversEveryFeed() {
        assertFalse(canResetFilters(FeedId.WORLD, 6, Filter.ALL, "", "", 24, SpikesSource.ALL, SpikesView.STORIES))
        assertFalse(canResetFilters(FeedId.TRENDSHIFT, 1, Filter.ALL, "", "", 24, SpikesSource.ALL, SpikesView.STORIES))
        assertTrue(canResetFilters(FeedId.TRENDSHIFT, 24, Filter.ALL, "", "", 24, SpikesSource.ALL, SpikesView.STORIES))
        assertFalse(canResetFilters(FeedId.HN, 24, Filter.ALL, "", "", 24, SpikesSource.ALL, SpikesView.STORIES))
        assertTrue(canResetFilters(FeedId.HN, 24, Filter.UNREAD, "", "", 24, SpikesSource.ALL, SpikesView.STORIES))
        assertTrue(canResetFilters(FeedId.SPIKES, 6, Filter.ALL, "", "", 6, SpikesSource.ALL, SpikesView.STORIES))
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
    fun feedSummaryCoversGhNewAndSpikesSources() {
        val ghNew = feedSummary(
            feedId = FeedId.GH_NEW,
            hours = 12,
            mode = Mode.NEW,
            filter = Filter.ALL,
            topic = "",
            lang = "Rust",
            spikesCreatedWithin = 24,
            spikesSource = SpikesSource.ALL,
            spikesView = SpikesView.STORIES,
        )
        assertEquals("12h · New", ghNew.text)
        assertEquals(1, ghNew.activeFilterCount)

        val spikesDefault = feedSummary(
            feedId = FeedId.SPIKES,
            hours = 24,
            mode = Mode.RISING,
            filter = Filter.ALL,
            topic = "",
            lang = "",
            spikesCreatedWithin = 24,
            spikesSource = SpikesSource.ALL,
            spikesView = SpikesView.STORIES,
        )
        assertEquals("≤24h", spikesDefault.text)
        assertEquals(0, spikesDefault.activeFilterCount)

        val spikesTrending = feedSummary(
            feedId = FeedId.SPIKES,
            hours = 6,
            mode = Mode.RISING,
            filter = Filter.ALL,
            topic = "",
            lang = "",
            spikesCreatedWithin = 6,
            spikesSource = SpikesSource.TRENDING,
            spikesView = SpikesView.STORIES,
        )
        assertEquals("≤6h · Trending", spikesTrending.text)
        assertEquals(1, spikesTrending.activeFilterCount)
    }
}
