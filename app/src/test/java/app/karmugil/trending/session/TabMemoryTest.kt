package app.karmugil.trending.session

import app.karmugil.trending.data.Settings
import app.karmugil.trending.logic.BucketWindow
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.GitHubSort
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.SpikesView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabMemoryTest {
    @Test
    fun roundTripOmitsTopicAndPreservesGitHubAndSpikesState() {
        val tabs = mapOf(
            FeedId.HN.tabKey to TabMemory(
                hours = 6,
                mode = Mode.SPIKES,
                filter = Filter.SINCE_LAST_LOOK,
                topic = "should-not-persist",
                lang = "",
                spikesView = SpikesView.WORDS,
                spikesCreatedWithin = 12,
            ),
            FeedId.GITHUB.tabKey to TabMemory(
                hours = 6,
                mode = Mode.HOT,
                filter = Filter.ALL,
                topic = "",
                lang = "Rust",
                ghSource = GitHubSourceFilter.TRENDSHIFT,
                ghSort = GitHubSort.STARS,
                ghMinForks = 10,
            ),
        )
        val json = TabMemoryStore.write(tabs)
        val back = TabMemoryStore.read(json)
        assertEquals("", back[FeedId.HN.tabKey]!!.topic)
        assertEquals(Mode.SPIKES, back[FeedId.HN.tabKey]!!.mode)
        assertEquals(Filter.SINCE_LAST_LOOK, back[FeedId.HN.tabKey]!!.filter)
        assertEquals(SpikesView.WORDS, back[FeedId.HN.tabKey]!!.spikesView)
        assertEquals(12, back[FeedId.HN.tabKey]!!.spikesCreatedWithin)

        assertEquals("Rust", back[FeedId.GITHUB.tabKey]!!.lang)
        assertEquals(GitHubSourceFilter.TRENDSHIFT, back[FeedId.GITHUB.tabKey]!!.ghSource)
        assertEquals(GitHubSort.STARS, back[FeedId.GITHUB.tabKey]!!.ghSort)
        assertEquals(10, back[FeedId.GITHUB.tabKey]!!.ghMinForks)
        assertEquals(0, TabMemoryStore.read("""{"t":{"ghMinForks":7}}""")["t"]!!.ghMinForks)
    }

    @Test
    fun normalizeGithubTabRules() {
        assertEquals(1, TabMemoryStore.normalizeTabHours(isGithub = true, hours = 12))
        assertEquals(6, TabMemoryStore.normalizeTabHours(isGithub = true, hours = 6))
        assertEquals(Filter.ALL, TabMemoryStore.normalizeTabFilter(true, Filter.SECURITY))
        assertEquals(Filter.ALL, TabMemoryStore.normalizeTabFilter(true, Filter.RISING))
        assertEquals(Filter.SINCE_LAST_LOOK, TabMemoryStore.normalizeTabFilter(true, Filter.SINCE_LAST_LOOK))
        assertEquals(Filter.UNREAD, TabMemoryStore.normalizeTabFilter(true, Filter.UNREAD))
    }

    @Test
    fun coldStartRespectsVisibilityAndSessionLastVisit() {
        val s = Settings(
            source = Source.HN,
            showWorld = false,
            showHn = true,
            showTrending = true,
            showTrendshift = true,
            showNew = false,
            world = true, // remembered World but hidden → fall back to HN
            lastFeedVisitSec = 1_699_990_000L,
        )
        val ui = FeedSession.coldStartUi(
            s,
            emptyMap(),
            sinceLastLookSec = s.lastFeedVisitSec,
            nowSec = 1_700_000_000L,
            window = BucketWindow(hours = 6, step = 3600, bars = 6, origin = 1_700_000_000L - 6 * 3600),
        )
        assertEquals(FeedId.HN, ui.feedId)
        assertFalse(ui.world)
        assertTrue(ui.seen.isEmpty())
        assertEquals(1_699_990_000L, ui.sinceLastLookSec)
    }
}
