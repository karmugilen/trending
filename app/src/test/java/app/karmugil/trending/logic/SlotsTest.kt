package app.karmugil.trending.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlotsTest {
    @Test
    fun keyFormat() {
        assertEquals("ui:hn", Slots.key(Source.HN, 24))
        assertEquals("ui:hn", Slots.key(Source.HN, 6))
        assertEquals("ui:hn", Slots.key(Source.HN, 1, official = true))
        assertEquals("ui:gh:6", Slots.key(Source.GH, 6))
        assertEquals("ui:gh:12", Slots.key(Source.GH, 12, official = false))
        assertEquals("ui:gh:off:24", Slots.key(Source.GH, 24, official = true))
        assertEquals("ui:gh:off:1", Slot(Source.GH, 1, official = true).key)
    }

    @Test
    fun watchKeys() {
        assertEquals("watch:hn", Slots.WATCH_HN)
        assertEquals("watch:gh", Slots.WATCH_GH)
        assertEquals("watch:ghsec", Slots.WATCH_GH_SECURITY)
        assertEquals("watch:ghint", Slots.WATCH_GH_INTERESTS)
    }

    @Test
    fun hnAlwaysFetchesADay() {
        for (h in listOf(1, 6, 12, 24)) {
            assertEquals(24, Slots.fetchHours(Source.HN, h))
            assertEquals(h, Slots.fetchHours(Source.GH, h))
        }
        assertEquals(24, Slot(Source.HN, 6).fetchHours)
    }

    @Test
    fun officialTrendingHasNo12hWindow() {
        assertEquals(listOf(1, 6, 24), Slots.OFFICIAL_WINDOWS)
        assertFalse(Slots.PREFETCH.any { it.official && it.hours == 12 })
        assertEquals(24, Slots.engagementLookbackHours(1))
        assertEquals(24 * 7, Slots.engagementLookbackHours(6))
        assertEquals(24 * 30, Slots.engagementLookbackHours(24))
        assertEquals("daily", Slots.officialSince(1))
        assertEquals("weekly", Slots.officialSince(6))
        assertEquals("monthly", Slots.officialSince(24))
    }

    @Test
    fun allUiSlotsAndPrefetch() {
        assertEquals(
            setOf(
                "ui:hn", "ui:gh:1", "ui:gh:6", "ui:gh:12", "ui:gh:24",
                "ui:gh:off:1", "ui:gh:off:6", "ui:gh:off:12", "ui:gh:off:24",
                "ui:world",
                "ui:trendshift",
                "ui:trendshift:1", "ui:trendshift:6", "ui:trendshift:24",
            ),
            Slots.ALL_UI,
        )
        assertEquals("ui:world", Slots.WORLD)
        assertEquals(
            listOf("ui:hn", "ui:gh:1", "ui:gh:6", "ui:gh:12", "ui:gh:24", "ui:gh:off:1", "ui:gh:off:6", "ui:gh:off:24"),
            Slots.PREFETCH.map { it.key },
        )
        assertTrue(Slots.PREFETCH.all { it.key in Slots.ALL_UI })
        assertTrue(Slots.WORLD in Slots.ALL_UI)
    }

    @Test
    fun previewKeysAreWiderWindows() {
        assertEquals(listOf("ui:gh:24", "ui:gh:12", "ui:gh:6"), Slots.previewKeys(1, false))
        assertEquals(listOf("ui:gh:24"), Slots.previewKeys(12, false))
        assertEquals(emptyList<String>(), Slots.previewKeys(24, true))
        assertEquals(listOf("ui:gh:off:24", "ui:gh:off:12"), Slots.previewKeys(6, true))
    }

    @Test
    fun spikesPlanCreated6() {
        val p = Slots.spikes(6)
        assertEquals(6, p.createdWithin)
        assertEquals(6, p.trendingHours)
        assertEquals(SlotRead(listOf("ui:hn"), 6), p.hn)
        assertEquals(SlotRead(listOf("ui:gh:off:6", "ui:gh:off:24"), 6), p.trending)
        assertEquals(SlotRead(listOf("ui:gh:6", "ui:gh:24", "ui:gh:12"), 6), p.newRepos)
        assertEquals(listOf("ui:hn", "ui:gh:off:6", "ui:gh:6"), p.fetches.map { it.key })
        assertEquals(listOf(24, 6, 6), p.fetches.map { it.fetchHours })
    }

    @Test
    fun spikesPlanCreated12() {
        val p = Slots.spikes(12)
        assertEquals(12, p.createdWithin)
        assertEquals(6, p.trendingHours)
        assertEquals(SlotRead(listOf("ui:hn"), 12), p.hn)
        assertEquals(SlotRead(listOf("ui:gh:off:6", "ui:gh:off:24"), 6), p.trending)
        assertEquals(SlotRead(listOf("ui:gh:12", "ui:gh:24"), 12), p.newRepos)
        assertEquals(listOf("ui:hn", "ui:gh:off:6", "ui:gh:12"), p.fetches.map { it.key })
    }

    @Test
    fun spikesPlanCreated24() {
        val p = Slots.spikes(24)
        assertEquals(24, p.createdWithin)
        assertEquals(24, p.trendingHours)
        assertEquals(SlotRead(listOf("ui:hn"), 24), p.hn)
        assertEquals(SlotRead(listOf("ui:gh:off:24", "ui:gh:off:24"), 24), p.trending)
        assertEquals(SlotRead(listOf("ui:gh:24"), 24), p.newRepos)
        assertEquals(listOf("ui:hn", "ui:gh:off:24", "ui:gh:24"), p.fetches.map { it.key })
    }

    @Test
    fun spikesCreatedWithinNormalizes() {
        assertEquals(24, Slots.spikesCreatedWithin(1))
        assertEquals(24, Slots.spikesCreatedWithin(48))
        assertEquals(12, Slots.spikesCreatedWithin(12))
        assertEquals(Slots.spikes(24), Slots.spikes(1))
    }

    @Test
    fun widgetLists() {
        assertEquals(
            listOf("ui:hn", "ui:gh:1", "ui:gh:6", "ui:gh:12", "ui:gh:24", "ui:gh:off:1", "ui:gh:off:6", "ui:gh:off:24"),
            Slots.WIDGET_RESTORE,
        )
        assertEquals(
            listOf(
                SlotRead(listOf("ui:hn"), 24),
                SlotRead(listOf("ui:gh:6"), 6),
                SlotRead(listOf("ui:gh:24"), 24),
                SlotRead(listOf("ui:gh:off:1"), 1),
                SlotRead(listOf("ui:gh:off:6"), 6),
                SlotRead(listOf("ui:gh:off:24"), 24),
            ),
            Slots.WIDGET_BREAKOUTS,
        )
        assertTrue(Slots.WIDGET_BREAKOUTS.flatMap { it.slots }.all { it in Slots.WIDGET_RESTORE })
    }
}
