package app.karmugil.trending.data

import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsMigrationTest {
    @Test
    fun migrateChartStyle_movesBarsToDotsOnceFromOlderSchemas() {
        assertEquals(ChartStyle.DOTS, SettingsStore.migrateChartStyle("bars", storedSchema = 0))
        assertEquals(ChartStyle.DOTS, SettingsStore.migrateChartStyle("bars", storedSchema = 1))
        assertEquals(ChartStyle.DOTS, SettingsStore.migrateChartStyle("bars", storedSchema = 2))
    }

    @Test
    fun migrateChartStyle_leavesLineAndOffAlone() {
        assertEquals(ChartStyle.LINE, SettingsStore.migrateChartStyle("line", storedSchema = 2))
        assertEquals(ChartStyle.OFF, SettingsStore.migrateChartStyle("off", storedSchema = 2))
        assertEquals(ChartStyle.DOTS, SettingsStore.migrateChartStyle("dots", storedSchema = 2))
        assertEquals(ChartStyle.DOTS, SettingsStore.migrateChartStyle(null, storedSchema = 0))
    }

    @Test
    fun migrateChartStyle_preservesBarsOnceSchemaMigrated() {
        assertEquals(ChartStyle.BARS, SettingsStore.migrateChartStyle("bars", storedSchema = 3))
        assertEquals(ChartStyle.BARS, SettingsStore.migrateChartStyle("bars", storedSchema = SettingsStore.SCHEMA))
        assertEquals(ChartStyle.LINE, SettingsStore.migrateChartStyle("line", storedSchema = SettingsStore.SCHEMA))
        assertEquals(ChartStyle.OFF, SettingsStore.migrateChartStyle("off", storedSchema = SettingsStore.SCHEMA))
        assertEquals(ChartStyle.DOTS, SettingsStore.migrateChartStyle("dots", storedSchema = SettingsStore.SCHEMA))
    }

    @Test
    fun migrateShowMovers_enablesOnceBeforeSchema4ThenPreservesUserChoice() {
        assertTrue(SettingsStore.migrateShowMovers(false, storedSchema = 0))
        assertTrue(SettingsStore.migrateShowMovers(false, storedSchema = 2))
        assertTrue(SettingsStore.migrateShowMovers(false, storedSchema = 3))
        assertTrue(SettingsStore.migrateShowMovers(null, storedSchema = 3))

        assertFalse(SettingsStore.migrateShowMovers(false, storedSchema = SettingsStore.SCHEMA))
        assertTrue(SettingsStore.migrateShowMovers(true, storedSchema = SettingsStore.SCHEMA))
        assertTrue(SettingsStore.migrateShowMovers(null, storedSchema = SettingsStore.SCHEMA))
    }

    @Test
    fun migrateNavTabKey_mapsRadarAndUnknownToFeed() {
        assertEquals("FEED", SettingsStore.migrateNavTabKey("RADAR"))
        assertEquals("FEED", SettingsStore.migrateNavTabKey("radar"))
        assertEquals("FEED", SettingsStore.migrateNavTabKey("FEED"))
        assertEquals("SAVED", SettingsStore.migrateNavTabKey("SAVED"))
        assertEquals("SETTINGS", SettingsStore.migrateNavTabKey("SETTINGS"))
        assertEquals("FEED", SettingsStore.migrateNavTabKey("UNKNOWN"))
        assertEquals("FEED", SettingsStore.migrateNavTabKey(null))
    }

    @Test
    fun migrateToTwoTabs_mapsEveryLegacyFeedFromCommits0ac68e7AndCbfe719() {
        // Test both schema 3 (commit 0ac68e7) and schema 4 (commit cbfe719) with all 5 legacy feeds on.
        for (schema in listOf(3, 4)) {
            // 1. HN stays HN with original mode.
            val hn = SettingsStore.migrateToTwoTabs(
                storedSchema = schema,
                world = false, spikes = false, trendshift = false,
                source = Source.HN, ghOfficial = false, mode = Mode.RISING,
                showTrending = true, showTrendshift = true, showNew = true, storedGhSource = null,
            )
            assertEquals(FeedId.HN, hn.feedId)
            assertEquals(Mode.RISING, hn.mode)
            assertEquals(GitHubSourceFilter.ALL, hn.ghSource)

            // 2. Spikes moves to HN with sort = SPIKES.
            val spikes = SettingsStore.migrateToTwoTabs(
                storedSchema = schema,
                world = false, spikes = true, trendshift = false,
                source = Source.HN, ghOfficial = false, mode = Mode.HOT,
                showTrending = true, showTrendshift = true, showNew = true, storedGhSource = null,
            )
            assertEquals(FeedId.HN, spikes.feedId)
            assertEquals(Mode.SPIKES, spikes.mode)

            // 3. Trending with all GitHub sources on -> GITHUB with Source = ALL.
            val trendingAll = SettingsStore.migrateToTwoTabs(
                storedSchema = schema,
                world = false, spikes = false, trendshift = false,
                source = Source.GH, ghOfficial = true, mode = Mode.HOT,
                showTrending = true, showTrendshift = true, showNew = true, storedGhSource = null,
            )
            assertEquals(FeedId.GITHUB, trendingAll.feedId)
            assertEquals(GitHubSourceFilter.ALL, trendingAll.ghSource)

            // 4. Shift with all GitHub sources on -> GITHUB with Source = ALL.
            val shiftAll = SettingsStore.migrateToTwoTabs(
                storedSchema = schema,
                world = false, spikes = false, trendshift = true,
                source = Source.HN, ghOfficial = false, mode = Mode.HOT,
                showTrending = true, showTrendshift = true, showNew = true, storedGhSource = null,
            )
            assertEquals(FeedId.GITHUB, shiftAll.feedId)
            assertEquals(GitHubSourceFilter.ALL, shiftAll.ghSource)

            // 5. New Repos with all GitHub sources on -> GITHUB with Source = ALL.
            val newAll = SettingsStore.migrateToTwoTabs(
                storedSchema = schema,
                world = false, spikes = false, trendshift = false,
                source = Source.GH, ghOfficial = false, mode = Mode.NEW,
                showTrending = true, showTrendshift = true, showNew = true, storedGhSource = null,
            )
            assertEquals(FeedId.GITHUB, newAll.feedId)
            assertEquals(GitHubSourceFilter.ALL, newAll.ghSource)

            // 6. World stays World.
            val world = SettingsStore.migrateToTwoTabs(
                storedSchema = schema,
                world = true, spikes = false, trendshift = false,
                source = Source.HN, ghOfficial = false, mode = Mode.HOT,
                showTrending = true, showTrendshift = true, showNew = true, storedGhSource = null,
            )
            assertEquals(FeedId.WORLD, world.feedId)
        }
    }

    @Test
    fun migrateToTwoTabs_setsMatchingSourceFilterOnlyWhenSingleGitHubSourceWasEnabled() {
        val onlyTrending = SettingsStore.migrateToTwoTabs(
            storedSchema = 4,
            world = false, spikes = false, trendshift = false,
            source = Source.GH, ghOfficial = true, mode = Mode.HOT,
            showTrending = true, showTrendshift = false, showNew = false, storedGhSource = null,
        )
        assertEquals(FeedId.GITHUB, onlyTrending.feedId)
        assertEquals(GitHubSourceFilter.TRENDING, onlyTrending.ghSource)

        val onlyShift = SettingsStore.migrateToTwoTabs(
            storedSchema = 4,
            world = false, spikes = false, trendshift = true,
            source = Source.HN, ghOfficial = false, mode = Mode.HOT,
            showTrending = false, showTrendshift = true, showNew = false, storedGhSource = null,
        )
        assertEquals(FeedId.GITHUB, onlyShift.feedId)
        assertEquals(GitHubSourceFilter.TRENDSHIFT, onlyShift.ghSource)

        val onlyNew = SettingsStore.migrateToTwoTabs(
            storedSchema = 3,
            world = false, spikes = false, trendshift = false,
            source = Source.GH, ghOfficial = false, mode = Mode.NEW,
            showTrending = false, showTrendshift = false, showNew = true, storedGhSource = null,
        )
        assertEquals(FeedId.GITHUB, onlyNew.feedId)
        assertEquals(GitHubSourceFilter.NEW, onlyNew.ghSource)
    }

    @Test
    fun migrateToTwoTabs_isNoOpOnceAtSchema5() {
        val alreadyMigrated = SettingsStore.migrateToTwoTabs(
            storedSchema = SettingsStore.SCHEMA,
            world = false, spikes = false, trendshift = false,
            source = Source.GH, ghOfficial = true, mode = Mode.HOT,
            showTrending = true, showTrendshift = true, showNew = true,
            storedGhSource = GitHubSourceFilter.NEW.key,
        )
        assertEquals(FeedId.GITHUB, alreadyMigrated.feedId)
        assertEquals(GitHubSourceFilter.NEW, alreadyMigrated.ghSource)
    }
}
