package app.karmugil.trending.session

import app.karmugil.trending.data.Settings
import app.karmugil.trending.logic.BucketWindow
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.SpikesSource
import app.karmugil.trending.logic.SpikesView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabMemoryTest {
    @Test
    fun roundTripOmitsTopic() {
        val tabs = mapOf(
            FeedId.HN.tabKey to TabMemory(
                hours = 6,
                mode = Mode.HOT,
                filter = Filter.UNREAD,
                topic = "should-not-persist",
                lang = "",
            ),
            FeedId.SPIKES.tabKey to TabMemory(
                hours = 12,
                mode = Mode.RISING,
                filter = Filter.ALL,
                topic = "",
                lang = "",
                spikesView = SpikesView.WORDS,
                spikesCreatedWithin = 12,
                spikesSource = SpikesSource.HN,
            ),
        )
        val json = TabMemoryStore.write(tabs)
        val back = TabMemoryStore.read(json)
        assertEquals("", back[FeedId.HN.tabKey]!!.topic)
        assertEquals(Filter.UNREAD, back[FeedId.HN.tabKey]!!.filter)
        assertEquals(SpikesView.WORDS, back[FeedId.SPIKES.tabKey]!!.spikesView)
        assertEquals(12, back[FeedId.SPIKES.tabKey]!!.spikesCreatedWithin)
        assertEquals(SpikesSource.HN, back[FeedId.SPIKES.tabKey]!!.spikesSource)
    }

    @Test
    fun normalizeOfficialTabRules() {
        assertEquals(1, TabMemoryStore.normalizeTabHours(ghOfficial = true, hours = 12))
        assertEquals(6, TabMemoryStore.normalizeTabHours(ghOfficial = true, hours = 6))
        assertEquals(Filter.ALL, TabMemoryStore.normalizeTabFilter(true, Filter.SECURITY))
        assertEquals(Filter.ALL, TabMemoryStore.normalizeTabFilter(true, Filter.RISING))
        assertEquals(Filter.UNREAD, TabMemoryStore.normalizeTabFilter(true, Filter.UNREAD))
    }

    @Test
    fun coldStartRespectsVisibilityDefaults() {
        val s = Settings(
            source = Source.HN,
            showWorld = false,
            showHn = true,
            showTrending = true,
            showNew = false,
            showSpikes = false,
            world = true, // remembered World but hidden → fall back
            spikes = false,
        )
        val ui = FeedSession.coldStartUi(
            s,
            emptyMap(),
            nowSec = 1_700_000_000L,
            window = BucketWindow(hours = 6, step = 3600, bars = 6, origin = 1_700_000_000L - 6 * 3600),
        )
        assertEquals(FeedId.HN, ui.feedId)
        assertFalse(ui.world)
        assertTrue(ui.seen.isEmpty())
    }
}
