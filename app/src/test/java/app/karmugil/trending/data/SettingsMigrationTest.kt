package app.karmugil.trending.data

import app.karmugil.trending.logic.ChartStyle
import org.junit.Assert.assertEquals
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
        assertEquals(ChartStyle.BARS, SettingsStore.migrateChartStyle("bars", storedSchema = SettingsStore.SCHEMA))
        assertEquals(ChartStyle.BARS, SettingsStore.migrateChartStyle("bars", storedSchema = SettingsStore.SCHEMA + 1))
        assertEquals(ChartStyle.LINE, SettingsStore.migrateChartStyle("line", storedSchema = SettingsStore.SCHEMA))
        assertEquals(ChartStyle.OFF, SettingsStore.migrateChartStyle("off", storedSchema = SettingsStore.SCHEMA))
        assertEquals(ChartStyle.DOTS, SettingsStore.migrateChartStyle("dots", storedSchema = SettingsStore.SCHEMA))
    }
}
