package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedCatalogTest {
    @Test
    fun tabKeysAndLabelsMatchTwoPlusOneStructure() {
        assertEquals("hn", FeedId.HN.tabKey)
        assertEquals("github", FeedId.GITHUB.tabKey)
        assertEquals("world", FeedId.WORLD.tabKey)
        assertEquals("HN", FeedId.HN.chipLabel)
        assertEquals("GitHub", FeedId.GITHUB.chipLabel)
        assertEquals("World", FeedId.WORLD.chipLabel)
    }

    @Test
    fun fromPersistedMapsLegacyAndCurrentFlagsToTwoTabs() {
        assertEquals(FeedId.WORLD, FeedId.fromPersisted(world = true))
        assertEquals(FeedId.HN, FeedId.fromPersisted(world = false, spikes = true, source = Source.GH, ghOfficial = true))
        assertEquals(FeedId.GITHUB, FeedId.fromPersisted(world = false, trendshift = true))
        assertEquals(FeedId.HN, FeedId.fromPersisted(world = false, source = Source.HN))
        assertEquals(FeedId.GITHUB, FeedId.fromPersisted(world = false, source = Source.GH, ghOfficial = true))
        assertEquals(FeedId.GITHUB, FeedId.fromPersisted(world = false, source = Source.GH, ghOfficial = false))
    }

    @Test
    fun refreshPathsAndSlotMapping() {
        assertEquals(FeedRefresh.HN, FeedId.HN.refresh)
        assertEquals(FeedRefresh.GITHUB, FeedId.GITHUB.refresh)
        assertEquals(FeedRefresh.WORLD, FeedId.WORLD.refresh)

        assertEquals(Source.HN, FeedId.HN.slotSource)
        assertEquals(Source.GH, FeedId.GITHUB.slotSource)
        assertEquals(null, FeedId.WORLD.slotSource)
    }

    @Test
    fun visibilityDefaultsAndGithubSourceGrouping() {
        val defaults = FeedVisibility()
        assertTrue(defaults.isVisible(FeedId.HN))
        assertTrue(defaults.isVisible(FeedId.GITHUB))
        assertFalse(defaults.isVisible(FeedId.WORLD))
        assertEquals(listOf(FeedId.HN, FeedId.GITHUB), FeedCatalog.visible(defaults))
        assertEquals(FeedId.HN, FeedCatalog.firstVisible(defaults))

        // GitHub stays visible when any one of its three sources is on.
        val onlyNew = FeedVisibility(showHn = true, showTrending = false, showTrendshift = false, showNew = true)
        assertTrue(onlyNew.isVisible(FeedId.GITHUB))

        val none = FeedVisibility(
            showHn = false,
            showTrending = false,
            showTrendshift = false,
            showNew = false,
            showWorld = false,
        )
        assertFalse(none.anyVisible())
        assertTrue(none.withAtLeastOne().isVisible(FeedId.HN))
    }

    @Test
    fun resolveOrFallbackSkipsHiddenPreferred() {
        val v = FeedVisibility(
            showHn = false,
            showTrending = false,
            showTrendshift = false,
            showNew = false,
            showWorld = true,
        )
        assertEquals(FeedId.WORLD, FeedCatalog.resolveOrFallback(FeedId.WORLD, v))
        assertEquals(FeedId.WORLD, FeedCatalog.resolveOrFallback(FeedId.HN, v))
        assertEquals(FeedId.WORLD, FeedCatalog.resolveOrFallback(FeedId.GITHUB, v))
        assertEquals(listOf(FeedId.WORLD), FeedCatalog.visible(v))
    }

    @Test
    fun chipOrderIsStable() {
        assertEquals(listOf(FeedId.HN, FeedId.GITHUB, FeedId.WORLD), FeedCatalog.ORDER)
        assertEquals(FeedCatalog.ORDER, FeedId.entries.toList())
    }

    @Test
    fun fromTabKeyRoundTrip() {
        for (id in FeedId.entries) {
            assertEquals(id, FeedId.fromTabKey(id.tabKey))
        }
        assertEquals(null, FeedId.fromTabKey("radar"))
    }
}
