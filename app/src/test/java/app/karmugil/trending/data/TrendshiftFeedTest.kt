package app.karmugil.trending.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendshiftFeedTest {
    @Test
    fun parseMonthlyFragmentExtractsRankedRepos() {
        val html = javaClass.classLoader!!
            .getResourceAsStream("trendshift-monthly-fragment.txt")!!
            .bufferedReader()
            .readText()
        val feed = TrendshiftFeedClient.parse(html, fetchedSec = 1_700_000_000L)
        assertEquals(25, feed.shown.size)
        assertEquals("pingdotgg/t3code", feed.shown.first().title)
        assertTrue(feed.shown.first().url.startsWith("https://github.com/pingdotgg/t3code"))
        assertTrue(feed.shown.first().extra > 40_000.0) // stars gained this month
        assertEquals("Nutlope/hallmark", feed.shown.last().title)
        assertNotNull(feed.notice)
        assertTrue(feed.notice!!.contains("trendshift.io"))
    }

    @Test
    fun cacheRoundTrip() {
        val html = javaClass.classLoader!!
            .getResourceAsStream("trendshift-monthly-fragment.txt")!!
            .bufferedReader()
            .readText()
        val wrapped = TrendshiftFeedClient.wrapForCache(html, 42L)
        val restored = TrendshiftFeedClient.parseCached(wrapped)
        assertNotNull(restored)
        assertEquals(42L, restored!!.fetched)
        assertEquals(25, restored.shown.size)
    }
}
