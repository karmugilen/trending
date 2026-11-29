package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedCatalogTest {
    @Test
    fun tabKeysMatchLegacyMemoryKeys() {
        assertEquals("world", FeedId.WORLD.tabKey)
        assertEquals("hn", FeedId.HN.tabKey)
        assertEquals("gh:trending", FeedId.GH_TRENDING.tabKey)
        assertEquals("trendshift", FeedId.TRENDSHIFT.tabKey)
        assertEquals("gh:new", FeedId.GH_NEW.tabKey)
        assertEquals("spikes", FeedId.SPIKES.tabKey)
    }

    @Test
    fun fromPersistedMapsOverlaysToIdentity() {
        assertEquals(
            FeedId.WORLD,
            FeedId.fromPersisted(world = true, spikes = false, source = Source.HN, ghOfficial = false),
        )
        assertEquals(
            FeedId.SPIKES,
            FeedId.fromPersisted(world = false, spikes = true, source = Source.GH, ghOfficial = true),
        )
        // Spikes wins over Trendshift / World.
        assertEquals(
            FeedId.SPIKES,
            FeedId.fromPersisted(
                world = true,
                spikes = true,
                trendshift = true,
                source = Source.HN,
                ghOfficial = false,
            ),
        )
        assertEquals(
            FeedId.TRENDSHIFT,
            FeedId.fromPersisted(
                world = false,
                spikes = false,
                trendshift = true,
                source = Source.HN,
                ghOfficial = false,
            ),
        )
        assertEquals(
            FeedId.HN,
            FeedId.fromPersisted(world = false, spikes = false, source = Source.HN, ghOfficial = false),
        )
        assertEquals(
            FeedId.GH_TRENDING,
            FeedId.fromPersisted(world = false, spikes = false, source = Source.GH, ghOfficial = true),
        )
        assertEquals(
            FeedId.GH_NEW,
            FeedId.fromPersisted(world = false, spikes = false, source = Source.GH, ghOfficial = false),
        )
    }

    @Test
    fun refreshPathsAndSlotMapping() {
        assertEquals(FeedRefresh.WORLD, FeedId.WORLD.refresh)
        assertEquals(FeedRefresh.TRENDSHIFT, FeedId.TRENDSHIFT.refresh)
        assertEquals(FeedRefresh.SPIKES, FeedId.SPIKES.refresh)
        assertEquals(FeedRefresh.SLOT, FeedId.HN.refresh)
        assertEquals(FeedRefresh.SLOT, FeedId.GH_TRENDING.refresh)
        assertEquals(FeedRefresh.SLOT, FeedId.GH_NEW.refresh)

        assertEquals(null, FeedId.WORLD.slotSource)
        assertEquals(null, FeedId.TRENDSHIFT.slotSource)
        assertEquals(null, FeedId.SPIKES.slotSource)
        assertEquals(Source.HN, FeedId.HN.slotSource)
        assertEquals(Source.GH, FeedId.GH_TRENDING.slotSource)
        assertEquals(Source.GH, FeedId.GH_NEW.slotSource)
        assertTrue(FeedId.GH_TRENDING.slotOfficial)
        assertFalse(FeedId.GH_NEW.slotOfficial)
        assertFalse(FeedId.HN.slotOfficial)
        assertFalse(FeedId.TRENDSHIFT.slotOfficial)
    }

    @Test
    fun visibilityHelpers() {
        val defaults = FeedVisibility()
        assertFalse(defaults.isVisible(FeedId.WORLD))
        assertTrue(defaults.isVisible(FeedId.HN))
        assertTrue(defaults.isVisible(FeedId.GH_TRENDING))
        assertTrue(defaults.isVisible(FeedId.TRENDSHIFT))
        assertFalse(defaults.isVisible(FeedId.GH_NEW))
        assertFalse(defaults.isVisible(FeedId.SPIKES))
        assertEquals(
            listOf(FeedId.HN, FeedId.GH_TRENDING, FeedId.TRENDSHIFT),
            FeedCatalog.visible(defaults),
        )
        assertEquals(FeedId.HN, FeedCatalog.firstVisible(defaults))

        val none = FeedVisibility(
            showWorld = false,
            showHn = false,
            showTrending = false,
            showTrendshift = false,
            showNew = false,
            showSpikes = false,
        )
        assertFalse(none.anyVisible())
        assertTrue(none.withAtLeastOne().isVisible(FeedId.HN))
        assertEquals(FeedId.HN, FeedCatalog.firstVisible(none.withAtLeastOne()))
    }

    @Test
    fun resolveOrFallbackSkipsHiddenPreferred() {
        val v = FeedVisibility(
            showWorld = true,
            showHn = false,
            showTrending = false,
            showTrendshift = false,
            showNew = false,
            showSpikes = true,
        )
        assertEquals(FeedId.WORLD, FeedCatalog.resolveOrFallback(FeedId.WORLD, v))
        assertEquals(FeedId.SPIKES, FeedCatalog.resolveOrFallback(FeedId.SPIKES, v))
        // HN hidden → first visible is World.
        assertEquals(FeedId.WORLD, FeedCatalog.resolveOrFallback(FeedId.HN, v))
        assertEquals(listOf(FeedId.WORLD, FeedId.SPIKES), FeedCatalog.visible(v))
    }

    @Test
    fun withVisibleTogglesOneFlag() {
        val v = FeedVisibility().withVisible(FeedId.WORLD, true).withVisible(FeedId.GH_NEW, true)
        assertTrue(v.showWorld)
        assertTrue(v.showNew)
        assertTrue(v.showHn)
        assertEquals(
            listOf(FeedId.WORLD, FeedId.HN, FeedId.GH_TRENDING, FeedId.TRENDSHIFT, FeedId.GH_NEW),
            FeedCatalog.visible(v),
        )
    }

    @Test
    fun chipOrderIsStable() {
        assertEquals(
            listOf(
                FeedId.WORLD,
                FeedId.HN,
                FeedId.GH_TRENDING,
                FeedId.TRENDSHIFT,
                FeedId.GH_NEW,
                FeedId.SPIKES,
            ),
            FeedCatalog.ORDER,
        )
        assertEquals(FeedCatalog.ORDER, FeedId.entries.toList())
    }

    @Test
    fun fromTabKeyRoundTrip() {
        for (id in FeedId.entries) {
            assertEquals(id, FeedId.fromTabKey(id.tabKey))
        }
        assertEquals(null, FeedId.fromTabKey("nope"))
    }
}
