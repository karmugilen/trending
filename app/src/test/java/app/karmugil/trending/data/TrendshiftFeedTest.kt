package app.karmugil.trending.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendshiftFeedTest {
    @Test
    fun periodMapsHoursToUrls() {
        assertEquals("https://trendshift.io/", TrendshiftPeriod.DAILY.url)
        assertEquals("https://trendshift.io/weekly", TrendshiftPeriod.WEEKLY.url)
        assertEquals("https://trendshift.io/monthly", TrendshiftPeriod.MONTHLY.url)
        assertEquals(TrendshiftPeriod.DAILY, TrendshiftPeriod.fromHours(1))
        assertEquals(TrendshiftPeriod.WEEKLY, TrendshiftPeriod.fromHours(6))
        assertEquals(TrendshiftPeriod.MONTHLY, TrendshiftPeriod.fromHours(24))
        assertEquals(1, TrendshiftPeriod.normalizeHours(12)) // 12h falls back to daily
        assertEquals("ui:trendshift:1", TrendshiftFeedClient.cacheSlot(1))
        assertEquals("ui:trendshift:6", TrendshiftFeedClient.cacheSlot(6))
        assertEquals("ui:trendshift:24", TrendshiftFeedClient.cacheSlot(24))
    }

    @Test
    fun parseMonthlyFragmentExtractsRankedRepos() {
        val html = javaClass.classLoader!!
            .getResourceAsStream("trendshift-monthly-fragment.txt")!!
            .bufferedReader()
            .readText()
        val feed = TrendshiftFeedClient.parse(html, fetchedSec = 1_700_000_000L, hours = 24)
        assertEquals(25, feed.shown.size)
        assertEquals("pingdotgg/t3code", feed.shown.first().title)
        assertTrue(feed.shown.first().url.startsWith("https://github.com/pingdotgg/t3code"))
        assertTrue(feed.shown.first().extra > 40_000.0) // stars gained this month
        assertEquals(16_087.0, feed.shown.first().forks!!, 0.01)
        assertEquals("Nutlope/hallmark", feed.shown.last().title)
        assertNotNull(feed.notice)
        assertTrue(feed.notice!!.contains("Monthly"))
        assertTrue(feed.notice!!.contains("trendshift.io"))
    }

    @Test
    fun cacheRoundTrip() {
        val html = javaClass.classLoader!!
            .getResourceAsStream("trendshift-monthly-fragment.txt")!!
            .bufferedReader()
            .readText()
        val wrapped = TrendshiftFeedClient.wrapForCache(html, 42L, hours = 24)
        val restored = TrendshiftFeedClient.parseCached(wrapped, hours = 24)
        assertNotNull(restored)
        assertEquals(42L, restored!!.fetched)
        assertEquals(25, restored.shown.size)
        // Wrong period must not reuse the monthly cache.
        assertEquals(null, TrendshiftFeedClient.parseCached(wrapped, hours = 1))
    }

    @Test
    fun missingCreatedAtLeavesZeroInsteadOfFetchTime() {
        val html = """prefix \"initialData\":[{\"full_name\":\"org/no-date\",\"repository_stars\":1200,\"repository_stars_gained\":90}] suffix"""
        val feed = TrendshiftFeedClient.parse(html, fetchedSec = 1_700_000_000L, hours = 1)
        val repo = feed.shown.single()
        assertEquals(0L, repo.t)
        assertEquals(0L, repo.createdAt)
        assertEquals(90.0, repo.extra, 0.01)
        assertEquals(null, repo.forks)
    }
}
