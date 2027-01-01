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
    fun forksSurviveMergeEvenWhenExtraBecomesStarsGained() {
        val merged = mergeGitHubFeeds(
            trending = feedOf(
                repo(id = "gh:1", title = "a/both", extra = 40.0),
                repo(id = "gh:hn:b_viral", title = "b/viral", extra = 320.0),
            ),
            trendshift = feedOf(
                repo(id = "ts:1:1", title = "a/both", extra = 900.0).copy(forks = 42.0),
                repo(id = "ts:1:2", title = "c/shift", extra = 70.0).copy(forks = 7.0),
            ),
            newRepos = null,
            nowSec = now,
        )!!
        val byTitle = merged.feed.shown.associateBy { it.title }
        assertEquals(900.0, byTitle["a/both"]!!.extra, 0.01)
        assertEquals(42.0, repoForks(byTitle["a/both"]!!)!!, 0.01)
        assertEquals(7.0, repoForks(byTitle["c/shift"]!!)!!, 0.01)
        // HN-sourced rows hold points in extra, never forks.
        assertNull(repoForks(byTitle["b/viral"]!!))
    }

    @Test
    fun minForksHidesReposUnderTheLimitAndKeepsUnknownCounts() {
        fun titles(minForks: Int) = mergeGitHubFeeds(
            trending = feedOf(
                repo(id = "gh:1", title = "a/four", extra = 4.0, meta = "Zig"),
                repo(id = "gh:2", title = "a/five", extra = 5.0, meta = "Rust"),
                repo(id = "gh:3", title = "a/ten", extra = 10.0, meta = "Rust"),
                repo(id = "gh:hn:a_unknown", title = "a/unknown", extra = 3.0, meta = ""),
            ),
            trendshift = null,
            newRepos = null,
            minForks = minForks,
            nowSec = now,
        )!!.feed
        assertEquals(4, titles(0).shown.size)
        assertEquals(setOf("a/five", "a/ten", "a/unknown"), titles(5).shown.map { it.title }.toSet())
        assertEquals(setOf("a/ten", "a/unknown"), titles(10).shown.map { it.title }.toSet())
        assertEquals(2, titles(10).matching)
        // Language chips only offer what is still listed.
        assertEquals(listOf("Rust"), titles(5).langs.map { it.name })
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

    @Test
    fun repoDisplayCreatedAt_showsOnlyVerifiedCreationDateNeverPushOrFetchTime() {
        val created = now - 365L * 86_400L
        // Legacy gh:* with only pushed_at in `t` and createdAt == 0 -> hidden (null).
        val pushedOnly = repo(id = "gh:1", title = "org/old", t = now - 180L)
        assertNull(repoDisplayCreatedAt(pushedOnly))

        // Updated gh:* with real createdAt preserved separately from pushed_at -> returns createdAt.
        val withCreated = pushedOnly.copy(createdAt = created)
        assertEquals(created, repoDisplayCreatedAt(withCreated))

        // Trendshift with real repository_created_at -> returns it; without (t == 0) -> null.
        val tsWithCreated = repo(id = "ts:1:5", title = "org/ts", t = created).copy(createdAt = created)
        assertEquals(created, repoDisplayCreatedAt(tsWithCreated))
        val tsMissingCreated = repo(id = "ts:1:6", title = "org/ts-none", t = 0L)
        assertNull(repoDisplayCreatedAt(tsMissingCreated))

        // HN story still uses its post time `t`.
        val hn = repo(id = "hn:99", title = "Show HN", url = "https://example.com", t = now - 7_200L)
        assertEquals(now - 7_200L, repoDisplayCreatedAt(hn))
    }

    @Test
    fun resolveRepoGain_followsBestDataFirstAcrossAllFiveTiers() {
        val periodSec = 86_400L
        // Tier 1: real snapshots win over everything else.
        val t1 = repo(id = "gh:t1", title = "a/snap", score = 50_000.0, spark = listOf(49_800.0, 50_000.0))
        val r1 = resolveRepoGain(t1, nowSec = now, periodSec = periodSec)
        assertEquals(RepoGainSource.SNAPSHOTS, r1.source)
        assertEquals(200.0, r1.gain!!, 0.01)
        assertTrue(r1.measured)

        // Tier 2: reported period gain (Trendshift / merged card like anomalyco/bloodshot).
        val t2 = repo(id = "gh:t2", title = "anomalyco/bloodshot", score = 12_000.0)
        val t2Meta = MergedRepoMeta(
            canonicalKey = "anomalyco/bloodshot",
            sources = listOf(GitHubSourceTag.TRENDING, GitHubSourceTag.TRENDSHIFT),
            aliasIds = setOf("gh:t2", "ts:1:99"),
            bestRank = 0,
            starsGained = 2_400.0,
            fromTrendshift = true,
        )
        val r2 = resolveRepoGain(t2, t2Meta, nowSec = now, periodSec = periodSec)
        assertEquals(RepoGainSource.REPORTED_PERIOD, r2.source)
        assertEquals(2_400.0, r2.gain!!, 0.01)
        assertFalse(r2.measured)

        // Tier 3: repo genuinely created within the period -> total stars IS the period gain.
        val t3 = repo(id = "gh:t3", title = "a/fresh", score = 850.0, t = now - 600L).copy(createdAt = now - 10_800L)
        val r3 = resolveRepoGain(t3, nowSec = now, periodSec = periodSec)
        assertEquals(RepoGainSource.CREATED_IN_PERIOD, r3.source)
        assertEquals(850.0, r3.gain!!, 0.01)

        // Tier 4: older repo with real creation date -> average (stars / age * period), NEVER total stars!
        val t4 = repo(id = "gh:t4", title = "mega/ten-years", score = 500_000.0, t = now - 300L)
            .copy(createdAt = now - 1_000L * 86_400L)
        val r4 = resolveRepoGain(t4, nowSec = now, periodSec = periodSec)
        assertEquals(RepoGainSource.AVERAGE_FROM_AGE, r4.source)
        assertEquals(500.0, r4.gain!!, 0.1) // 500_000 / 1000 days = 500/day, NOT 500k!

        // Tier 5: no snapshots, no reported gain, no creation date -> NONE ("no history yet").
        val t5 = repo(id = "gh:t5", title = "old/nodate", score = 500_000.0, t = now - 300L)
        val r5 = resolveRepoGain(t5, nowSec = now, periodSec = periodSec)
        assertEquals(RepoGainSource.NONE, r5.source)
        assertNull(r5.gain)
        assertFalse(r5.hasChart)
    }

    @Test
    fun shortSourceLabel_shortensMultipleSourcesWhileKeepingFullLabel() {
        val one = MergedRepoMeta("a/b", listOf(GitHubSourceTag.TRENDING), setOf("gh:1"), 0)
        assertEquals("Trending", one.shortSourceLabel())
        assertEquals("Trending", one.fullSourceLabel())

        val two = MergedRepoMeta("a/b", listOf(GitHubSourceTag.TRENDING, GitHubSourceTag.TRENDSHIFT), setOf("gh:1", "ts:1:1"), 0)
        assertEquals("2 sources", two.shortSourceLabel())
        assertEquals("Trending · Trendshift", two.fullSourceLabel())

        val three = MergedRepoMeta(
            "a/b",
            listOf(GitHubSourceTag.TRENDING, GitHubSourceTag.TRENDSHIFT, GitHubSourceTag.NEW),
            setOf("gh:1", "ts:1:1", "gh:2"),
            0,
        )
        assertEquals("3 sources", three.shortSourceLabel())
        assertEquals("Trending · Trendshift · New", three.fullSourceLabel())
    }

    @Test
    fun realistic100RepoMergedFeed_classifiesEveryRepoAcrossGainTiers() {
        // Load all 25 real Trendshift repos from the saved test fixture.
        val html = javaClass.classLoader!!
            .getResourceAsStream("trendshift-monthly-fragment.txt")!!
            .bufferedReader()
            .readText()
        val tsFeed = app.karmugil.trending.data.TrendshiftFeedClient.parse(html, fetchedSec = now, hours = 24)
        val refNow = 1_796_083_200L // ~2026-12-01 (matches the 2026-11 fixture dates)
        val periodSec = 86_400L

        // 40 Trending Search repos: 5 overlap with Trendshift, 35 established with real createdAt.
        val trendingRepos = (0 until 40).map { i ->
            if (i < 5) {
                val ts = tsFeed.shown[i]
                repo(id = "gh:tr:$i", title = ts.title, score = ts.score, t = refNow - 600L).copy(createdAt = ts.createdAt)
            } else {
                val ageDays = 30L + i * 25L
                repo(id = "gh:tr:$i", title = "org/trending-$i", score = 5_000.0 + i * 1_200.0, t = refNow - 300L)
                    .copy(createdAt = refNow - ageDays * 86_400L)
            }
        }
        // 40 New Repos created within the last 24h (with real createdAt).
        val newRepos = (0 until 40).map { i ->
            repo(id = "gh:new:$i", title = "maker/fresh-$i", score = 25.0 + i * 15.0, t = refNow - 600L)
                .copy(createdAt = refNow - (i + 1) * 1_800L)
        }

        val merged = mergeGitHubFeeds(
            trending = feedOf(*trendingRepos.toTypedArray()),
            trendshift = tsFeed,
            newRepos = feedOf(*newRepos.toTypedArray()),
            nowSec = refNow,
            periodSec = periodSec,
            limit = 120,
        )!!

        // 40 + 25 + 40 - 5 overlaps = 100 unique repos.
        assertEquals(100, merged.feed.shown.size)
        val counts = merged.feed.shown.groupingBy { s ->
            resolveRepoGain(s, merged.metaById[s.id], refNow, periodSec).source
        }.eachCount()

        assertEquals(25, counts[RepoGainSource.REPORTED_PERIOD]) // all 25 Trendshift (including 5 merged with gh:*)
        assertEquals(40, counts[RepoGainSource.CREATED_IN_PERIOD]) // all 40 New Repos
        assertEquals(35, counts[RepoGainSource.AVERAGE_FROM_AGE]) // all 35 non-Trendshift Trending Search repos
        assertEquals(null, counts[RepoGainSource.NONE]) // 0 missing once created_at is preserved!
    }
}
