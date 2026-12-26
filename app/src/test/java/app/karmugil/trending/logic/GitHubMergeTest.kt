package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubMergeTest {
    private val now = 1_700_010_000L

    private fun repo(
        id: String,
        title: String,
        url: String = "https://github.com/$title",
        score: Double = 500.0,
        extra: Double = 0.0,
        meta: String = "Rust",
        blurb: String = "Fast tool",
        t: Long = now - 3_600L,
        flags: Int = 0,
        spark: List<Double> = emptyList(),
    ) = Story(
        id = id,
        title = title,
        url = url,
        talk = "",
        score = score,
        extra = extra,
        meta = meta,
        blurb = blurb,
        t = t,
        flags = flags,
        spark = spark,
    )

    private fun feedOf(vararg stories: Story, fetched: Long = now, notice: String? = null) = Feed(
        hotBars = emptyList(),
        newBars = emptyList(),
        shown = stories.toList(),
        peak = stories.maxOfOrNull { it.score } ?: 1.0,
        peakHeat = 1.0,
        total = stories.size.toLong(),
        fetched = fetched,
        stale = false,
        hidden = 0,
        matching = stories.size,
        derived = false,
        topics = emptyList(),
        langs = emptyList(),
        counts = Counts(),
        notice = notice,
    )

    @Test
    fun canonicalRepoKey_matchesCaseInsensitivelyAcrossUrlAndTitle() {
        assertEquals("owner/repo", canonicalRepoKey("https://github.com/Owner/Repo", "Owner/Repo"))
        assertEquals("owner/repo", canonicalRepoKey("https://www.github.com/OWNER/repo.git?tab=readme", "ignored"))
        assertEquals("owner/repo", canonicalRepoKey("https://example.com/blog", "Owner/Repo"))
        assertNull(canonicalRepoKey("https://news.ycombinator.com/item?id=1", "Show HN: Something cool"))
    }

    @Test
    fun mergeDeduplicatesByCaseInsensitiveOwnerRepoAndCombinesSourceLabels() {
        val trending = feedOf(
            repo(id = "gh:101", title = "Acme/Rocket", score = 1_200.0, spark = listOf(1000.0, 1100.0, 1200.0)),
            repo(id = "gh:102", title = "beta/only-trending", score = 800.0),
        )
        val trendshift = feedOf(
            repo(id = "ts:1:99", title = "acme/rocket", url = "https://github.com/acme/rocket", score = 1_250.0, extra = 340.0),
            repo(id = "ts:1:100", title = "gamma/only-shift", score = 4_000.0, extra = 900.0),
        )
        val newRepos = feedOf(
            repo(id = "gh:201", title = "ACME/ROCKET", url = "https://github.com/ACME/ROCKET", score = 1_180.0),
            repo(id = "gh:202", title = "delta/brand-new", score = 120.0, t = now - 600L),
        )

        val merged = mergeGitHubFeeds(
            trending = trending,
            trendshift = trendshift,
            newRepos = newRepos,
            nowSec = now,
        )
        assertNotNull(merged)
        val result = merged!!

        // 4 unique repos, not 6.
        assertEquals(4, result.feed.shown.size)
        val rocket = result.feed.shown.first()
        assertEquals("gh:101", rocket.id) // Keeps gh:* id & spark continuity
        assertEquals(listOf(1000.0, 1100.0, 1200.0), rocket.spark)
        assertEquals(1_250.0, rocket.score, 0.01)

        val rocketMeta = result.metaById[rocket.id]!!
        assertEquals("acme/rocket", rocketMeta.canonicalKey)
        assertEquals(
            listOf(GitHubSourceTag.TRENDING, GitHubSourceTag.TRENDSHIFT, GitHubSourceTag.NEW),
            rocketMeta.sources,
        )
        assertEquals("Trending · Trendshift · New", rocketMeta.sourceBadgeText())
        assertEquals(setOf("gh:101", "ts:1:99", "gh:201"), rocketMeta.aliasIds)
        assertEquals(340.0, rocketMeta.starsGained!!, 0.01)
    }

    @Test
    fun rankingUsesBestRankThenSourceCountThenStars_withoutMixingUnits() {
        // Rank 0 in Trending (100 forks in extra, 2k stars) vs Rank 0 in Trendshift (900 stars gained, 5k stars)
        // vs Rank 0 in both Trending & Trendshift (500 stars).
        val bothRank0 = repo(id = "gh:both", title = "a/both", score = 500.0, extra = 10.0)
        val bothTsRank0 = repo(id = "ts:1:both", title = "a/both", score = 500.0, extra = 50.0)
        val trendingRank1 = repo(id = "gh:t1", title = "b/trend", score = 9_000.0, extra = 5_000.0)
        val newRank0 = repo(id = "gh:n0", title = "c/new", score = 300.0, extra = 2.0, t = now - 100L)

        val merged = mergeGitHubFeeds(
            trending = feedOf(bothRank0, trendingRank1),
            trendshift = feedOf(bothTsRank0),
            newRepos = feedOf(newRank0),
            sort = GitHubSort.RANKED,
            nowSec = now,
        )!!

        // Rank 0 with 2 sources beats Rank 0 with 1 source, which beats Rank 1 even with 9k stars.
        assertEquals(listOf("gh:both", "gh:n0", "gh:t1"), merged.feed.shown.map { it.id })

        // Most stars sort orders strictly by total stars.
        val byStars = mergeGitHubFeeds(
            trending = feedOf(bothRank0, trendingRank1),
            trendshift = feedOf(bothTsRank0),
            newRepos = feedOf(newRank0),
            sort = GitHubSort.STARS,
            nowSec = now,
        )!!
        assertEquals(listOf("gh:t1", "gh:both", "gh:n0"), byStars.feed.shown.map { it.id })

        // Newest sort orders by creation timestamp.
        val byNewest = mergeGitHubFeeds(
            trending = feedOf(bothRank0, trendingRank1),
            trendshift = feedOf(bothTsRank0),
            newRepos = feedOf(newRank0),
            sort = GitHubSort.NEWEST,
            nowSec = now,
        )!!
        assertEquals("gh:n0", byNewest.feed.shown.first().id)
    }

    @Test
    fun sourceFilterAndPartialFailureNoteWorkCleanly() {
        val trending = feedOf(repo(id = "gh:1", title = "a/one", meta = "Kotlin"))
        val newRepos = feedOf(repo(id = "gh:2", title = "b/two", meta = "Rust"))

        val allWithFailure = mergeGitHubFeeds(
            trending = trending,
            trendshift = null,
            newRepos = newRepos,
            sourceFilter = GitHubSourceFilter.ALL,
            failedSources = listOf(GitHubSourceTag.TRENDSHIFT),
            nowSec = now,
        )!!
        assertEquals(2, allWithFailure.feed.shown.size)
        assertEquals("Couldn't load Trendshift · showing Trending & New.", allWithFailure.partialFailureNote)

        val onlyNew = mergeGitHubFeeds(
            trending = trending,
            trendshift = null,
            newRepos = newRepos,
            sourceFilter = GitHubSourceFilter.NEW,
            failedSources = listOf(GitHubSourceTag.TRENDSHIFT),
            nowSec = now,
        )!!
        assertEquals(listOf("gh:2"), onlyNew.feed.shown.map { it.id })
        // Trendshift failure is irrelevant when user explicitly filtered to New.
        assertNull(onlyNew.partialFailureNote)
    }

    @Test
    fun crossSourceReadAndSavedMatchAcrossDifferentSourceIds() {
        val fromTrending = repo(id = "gh:trending:owner_proj", title = "Owner/Proj", url = "https://github.com/Owner/Proj")
        val fromTrendshift = repo(id = "ts:1:42", title = "owner/proj", url = "https://github.com/owner/proj")

        // Marked read under canonical repo token or alias id.
        val seenViaCanonical = setOf(canonicalSeenToken("owner/proj"))
        assertTrue(isRepoRead(fromTrendshift, seenViaCanonical))
        assertTrue(isRepoRead(fromTrending, seenViaCanonical))

        val seenViaAlias = setOf("gh:trending:owner_proj")
        assertTrue(isRepoRead(fromTrendshift, seenViaAlias, aliasIds = setOf("gh:trending:owner_proj", "ts:1:42")))
        assertFalse(isRepoRead(fromTrendshift, setOf("gh:other")))

        // Saved under one source id counts as saved under another via canonicalRepoKey.
        val savedIds = setOf("gh:trending:owner_proj")
        val savedKeys = setOf("owner/proj")
        assertTrue(isRepoSaved(fromTrendshift, savedIds, savedKeys))
        assertFalse(isRepoSaved(repo(id = "ts:1:99", title = "other/repo"), savedIds, savedKeys))
    }

    @Test
    fun sinceLastLooked_countsAndFiltersUnreadNewerThanSessionAnchor() {
        val lastVisit = now - 7_200L
        val oldUnread = repo(id = "hn:old", title = "Old story", t = lastVisit - 600L)
        val newRead = repo(id = "hn:new-read", title = "New read", t = lastVisit + 600L)
        val newUnread1 = repo(id = "hn:new-1", title = "New unread 1", t = lastVisit + 1_200L)
        val newUnread2 = repo(id = "hn:new-2", title = "New unread 2", t = lastVisit + 2_400L)
        val seen = setOf("hn:new-read")
        val all = listOf(oldUnread, newRead, newUnread1, newUnread2)

        assertEquals(2, countSinceLastLooked(all, lastVisit, seen))
        assertEquals(
            listOf("hn:new-1", "hn:new-2"),
            filterSinceLastLooked(all, lastVisit, seen).map { it.id },
        )

        // Merged GitHub feed reports accurate sinceLastLookCount and applies Filter.SINCE_LAST_LOOK.
        val ghMerged = mergeGitHubFeeds(
            trending = feedOf(
                repo(id = "gh:old", title = "a/old", t = lastVisit - 100L),
                repo(id = "gh:fresh", title = "a/fresh", t = lastVisit + 500L),
            ),
            trendshift = null,
            newRepos = null,
            filter = Filter.SINCE_LAST_LOOK,
            seen = emptySet(),
            sinceLastLookSec = lastVisit,
            nowSec = now,
        )!!
        assertEquals(1, ghMerged.sinceLastLookCount)
        assertEquals(listOf("gh:fresh"), ghMerged.feed.shown.map { it.id })
    }
}
