package app.karmugil.trending.data

import android.content.Context
import android.content.SharedPreferences
import app.karmugil.trending.logic.AlertConfig
import app.karmugil.trending.logic.ChartMethod
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.FeedCatalog
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.FeedVisibility
import app.karmugil.trending.logic.GitHubSort
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.MAX_MUTED
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.normalizeHours
import app.karmugil.trending.logic.normalizeMinForks
import app.karmugil.trending.logic.normalizeMute
import app.karmugil.trending.session.SeenMarks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    /** Dark with true-black surfaces for OLED screens. */
    BLACK("black");

    companion object {
        fun from(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: DARK
    }
}

data class Settings(
    val source: Source = Source.HN,
    val mode: Mode = Mode.HOT,
    val hours: Int = 6,
    val seen: List<String> = emptyList(),
    val themeMode: ThemeMode = ThemeMode.DARK,
    /** Index into ui.Palettes. 0 is the original amber. */
    val palette: Int = 0,
    /** Material You wallpaper colors on Android 12+. Overrides [palette] when on. */
    val dynamicColor: Boolean = true,
    val hideSpam: Boolean = true,
    /** Growth chart look on story cards. */
    val chartStyle: ChartStyle = ChartStyle.DOTS,
    /** Real history only, or real plus estimated charts. */
    val chartMethod: ChartMethod = ChartMethod.ESTIMATE,
    /** Open links in a Custom Tab over the app instead of the browser app. */
    val openInApp: Boolean = true,
    /** Master switch for background checks and notifications. */
    val notify: Boolean = false,
    val notifyBreaking: Boolean = true,
    val notifySecurity: Boolean = true,
    val interests: List<String> = emptyList(),
    /** 0 low, 1 normal, 2 high. */
    val sensitivity: Int = 1,
    /** Background check period. WorkManager's floor is 15. */
    val intervalMin: Int = 30,
    val notifyHn: Boolean = true,
    val notifyGh: Boolean = true,
    val stackDependencies: List<String> = emptyList(),
    val lastBriefingSeenSec: Long = 0L,
    /** Unix seconds when the user last left the feed / app (for "since last looked"). */
    val lastFeedVisitSec: Long = 0L,
    val ghOfficial: Boolean = false,
    /** Top feed tab was Spikes when the app last closed. */
    val spikes: Boolean = false,
    /**
     * Top feed tab was World when the app last closed.
     * Default false so brand-new installs land on HN (World tab is opt-in).
     */
    val world: Boolean = false,
    /** Top feed tab was Trendshift when the app last closed. */
    val trendshift: Boolean = false,
    /** Per-tab time window, list and filters (JSON), restored after a restart. */
    val tabs: String = "",
    /** First-run onboarding finished (or skipped). */
    val onboarded: Boolean = false,
    /** Show the World (Wikipedia) optional third tab. Default off. */
    val showWorld: Boolean = false,
    /** Show the Hacker News top tab. Default on. */
    val showHn: Boolean = true,
    /** GitHub source: Trending Search. Default on. */
    val showTrending: Boolean = true,
    /** GitHub source: Trendshift engagements. Default on. */
    val showTrendshift: Boolean = true,
    /** GitHub source: Newly created repos. Default on for new installs. */
    val showNew: Boolean = true,
    /** Active source filter on the unified GitHub tab. */
    val ghSource: GitHubSourceFilter = GitHubSourceFilter.ALL,
    /** Active sort on the unified GitHub tab. */
    val ghSort: GitHubSort = GitHubSort.RANKED,
    /** Hide GitHub repos with fewer forks than this. 0 is off. */
    val ghMinForks: Int = 0,
    /** Stack security advisories dismissed by the user. */
    val dismissedAdvisories: List<String> = emptyList(),
    /** Compact card layout in the feed. */
    val compactCards: Boolean = true,
    /** Keep dot animations still. */
    val reduceMotion: Boolean = false,
    /** Swipe actions on story cards. */
    val swipeActions: Boolean = true,
    /** Movers chart expanded in the feed. Open by default. */
    val showMovers: Boolean = true,
    /** Words or domains to hide across feeds, Radar, and alerts. */
    val muted: List<String> = emptyList(),
) {
    fun alertConfig(): AlertConfig = AlertConfig(
        breaking = notifyBreaking,
        security = notifySecurity,
        interests = interests,
        sensitivity = sensitivity,
        hn = notifyHn,
        gh = notifyGh,
    )

    /** Top-tab visibility clustered at the Source seam ([FeedCatalog]). */
    fun feedVisibility(): FeedVisibility = FeedCatalog.visibilityOf(
        showWorld = showWorld,
        showHn = showHn,
        showTrending = showTrending,
        showTrendshift = showTrendshift,
        showNew = showNew,
    )

    /** Last remembered top tab as a [FeedId]. */
    fun feedId(): FeedId = FeedId.fromPersisted(
        world = world,
        spikes = spikes,
        trendshift = trendshift,
        source = source,
        ghOfficial = ghOfficial,
    )

    /** True when [id] is enabled in Settings. */
    fun showsFeed(id: FeedId): Boolean = feedVisibility().isVisible(id)

    /** Apply a [FeedVisibility] snapshot to the persisted show* flags. */
    fun withVisibility(v: FeedVisibility): Settings = copy(
        showWorld = v.showWorld,
        showHn = v.showHn,
        showTrending = v.showTrending,
        showTrendshift = v.showTrendshift,
        showNew = v.showNew,
    )

    /** Toggle one top tab through the Source seam; keeps at least one on. */
    fun withFeedVisible(id: FeedId, on: Boolean): Settings =
        withVisibility(feedVisibility().withVisible(id, on).withAtLeastOne())

    /** At least one top tab stays on. */
    fun withAtLeastOneFeed(): Settings = withVisibility(feedVisibility().withAtLeastOne())

    /** Persist which top tab is active. */
    fun withFeedId(id: FeedId, hours: Int = this.hours, mode: Mode = this.mode): Settings = when (id) {
        FeedId.WORLD -> copy(world = true, spikes = false, trendshift = false)
        FeedId.HN -> copy(
            source = Source.HN,
            ghOfficial = false,
            hours = hours,
            mode = mode,
            spikes = false,
            world = false,
            trendshift = false,
        )
        FeedId.GITHUB -> copy(
            source = Source.GH,
            ghOfficial = true,
            hours = hours,
            mode = mode,
            spikes = false,
            world = false,
            trendshift = false,
        )
    }
}

/**
 * One process-wide store so the screen, settings, and the background worker
 * all see the same values. Read [flow]; write with [update].
 */
class SettingsStore private constructor(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("trending", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())

    val flow: StateFlow<Settings> = state.asStateFlow()
    val value: Settings get() = state.value

    fun update(transform: (Settings) -> Settings) {
        synchronized(this) {
            val prev = state.value
            val next = clean(transform(prev))
            if (next == prev) return
            state.value = next
            write(next, writeSeen = next.seen != prev.seen)
        }
    }

    private fun clean(s: Settings): Settings = s.copy(
        hours = normalizeHours(s.hours),
        seen = s.seen.take(MAX_SEEN),
        sensitivity = s.sensitivity.coerceIn(0, 2),
        intervalMin = s.intervalMin.coerceAtLeast(15),
        interests = s.interests.map { it.trim() }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }.take(MAX_INTERESTS),
        ghMinForks = normalizeMinForks(s.ghMinForks),
        muted = s.muted.mapNotNull(::normalizeMute).distinct().take(MAX_MUTED),
    ).withAtLeastOneFeed()

    private fun read(): Settings {
        val hasSchema = prefs.contains(KEY_SCHEMA)
        val storedSchema = prefs.getInt(KEY_SCHEMA, 0)
        val rawChartStyle = prefs.getString("chartStyle", null)
        val migratedChartStyle = migrateChartStyle(rawChartStyle, storedSchema)
        val rawShowMovers = if (prefs.contains("showMovers")) prefs.getBoolean("showMovers", true) else null
        val migratedShowMovers = migrateShowMovers(rawShowMovers, storedSchema)

        val rawSource = Source.from(prefs.getString(KEY_SRC, "hn"))
        val rawMode = Mode.from(prefs.getString(KEY_MODE, "hot"))
        val rawWorld = if (!hasSchema) false else prefs.getBoolean("world", false)
        val rawSpikes = prefs.getBoolean("spikes", false)
        val rawTrendshift = prefs.getBoolean("trendshift", false)
        val rawGhOfficial = prefs.getBoolean("ghOfficial", false)
        val rawShowTrending = prefs.getBoolean("showTrending", true)
        val rawShowTrendshift = prefs.getBoolean("showTrendshift", true)
        // Preserve false on upgrades from schema < 5; default true on brand-new installs.
        val defaultNew = !hasSchema || storedSchema >= SCHEMA_TWO_TABS
        val rawShowNew = prefs.getBoolean("showNew", defaultNew)
        val rawGhSource = prefs.getString("ghSource", null)
        val migratedFeed = migrateToTwoTabs(
            storedSchema = storedSchema,
            world = rawWorld,
            spikes = rawSpikes,
            trendshift = rawTrendshift,
            source = rawSource,
            ghOfficial = rawGhOfficial,
            mode = rawMode,
            showTrending = rawShowTrending,
            showTrendshift = rawShowTrendshift,
            showNew = rawShowNew,
            storedGhSource = rawGhSource,
        )

        val baseSettings = Settings(
            source = rawSource,
            mode = migratedFeed.mode,
            hours = prefs.getInt(KEY_WIN, 6),
            seen = strings(KEY_SEEN),
            themeMode = ThemeMode.from(prefs.getString("theme", null)),
            palette = prefs.getInt("palette", 0),
            dynamicColor = prefs.getBoolean("dynamic", true),
            hideSpam = prefs.getBoolean("hideSpam", true),
            chartStyle = migratedChartStyle,
            chartMethod = ChartMethod.from(prefs.getString("chartMethod", null)),
            openInApp = prefs.getBoolean("openInApp", true),
            notify = prefs.getBoolean("notify", false),
            notifyBreaking = prefs.getBoolean("notifyBreaking", true),
            notifySecurity = prefs.getBoolean("notifySecurity", true),
            interests = strings("interests"),
            sensitivity = prefs.getInt("sensitivity", 1),
            intervalMin = prefs.getInt("intervalMin", 30),
            notifyHn = prefs.getBoolean("notifyHn", true),
            notifyGh = prefs.getBoolean("notifyGh", true),
            stackDependencies = strings("stackDependencies"),
            lastBriefingSeenSec = prefs.getLong("lastBriefingSeenSec", 0L),
            lastFeedVisitSec = prefs.getLong("lastFeedVisitSec", 0L),
            ghOfficial = rawGhOfficial,
            spikes = false,
            world = rawWorld,
            trendshift = false,
            tabs = prefs.getString("tabs", "").orEmpty(),
            onboarded = when {
                prefs.contains("onboarded") -> prefs.getBoolean("onboarded", false)
                hasSchema -> true
                else -> false
            },
            showWorld = prefs.getBoolean("showWorld", false),
            showHn = prefs.getBoolean("showHn", true),
            showTrending = migratedFeed.showTrending,
            showTrendshift = migratedFeed.showTrendshift,
            showNew = migratedFeed.showNew,
            ghSource = migratedFeed.ghSource,
            ghSort = GitHubSort.from(prefs.getString("ghSort", null)),
            ghMinForks = prefs.getInt("ghMinForks", 0),
            dismissedAdvisories = strings("dismissedAdvisories"),
            compactCards = prefs.getBoolean("compactCards", true),
            reduceMotion = prefs.getBoolean("reduceMotion", false),
            swipeActions = prefs.getBoolean("swipeActions", true),
            showMovers = migratedShowMovers,
            muted = strings("muted"),
        ).withFeedId(migratedFeed.feedId, mode = migratedFeed.mode)

        val settings = clean(baseSettings)
        if ((hasSchema || rawChartStyle != null || rawShowMovers != null) && storedSchema < SCHEMA) {
            write(settings, writeSeen = false)
        }
        return settings
    }

    private fun write(s: Settings, writeSeen: Boolean) {
        val editor = prefs.edit()
            .putString(KEY_SRC, s.source.key)
            .putString(KEY_MODE, s.mode.key)
            .putInt(KEY_WIN, s.hours)
        if (writeSeen) editor.putString(KEY_SEEN, JSONArray(s.seen).toString())
        editor
            .putString("theme", s.themeMode.key)
            .putInt("palette", s.palette)
            .putBoolean("dynamic", s.dynamicColor)
            .putBoolean("hideSpam", s.hideSpam)
            .putString("chartStyle", s.chartStyle.key)
            .putString("chartMethod", s.chartMethod.key)
            .putInt(KEY_SCHEMA, SCHEMA)
            .remove("chartExpanded")
            .putBoolean("openInApp", s.openInApp)
            .putBoolean("notify", s.notify)
            .putBoolean("notifyBreaking", s.notifyBreaking)
            .putBoolean("notifySecurity", s.notifySecurity)
            .putString("interests", JSONArray(s.interests).toString())
            .putInt("sensitivity", s.sensitivity)
            .putInt("intervalMin", s.intervalMin)
            .putBoolean("notifyHn", s.notifyHn)
            .putBoolean("notifyGh", s.notifyGh)
            .putString("stackDependencies", JSONArray(s.stackDependencies).toString())
            .putLong("lastBriefingSeenSec", s.lastBriefingSeenSec)
            .putLong("lastFeedVisitSec", s.lastFeedVisitSec)
            .putBoolean("ghOfficial", s.ghOfficial)
            .putBoolean("spikes", s.spikes)
            .putBoolean("world", s.world)
            .putBoolean("trendshift", s.trendshift)
            .putString("tabs", s.tabs)
            .putBoolean("onboarded", s.onboarded)
            .remove("dailyBrief")
            .remove("dailyBriefHour")
            .remove("dailyBriefMinute")
            .putBoolean("showWorld", s.showWorld)
            .putBoolean("showHn", s.showHn)
            .putBoolean("showTrending", s.showTrending)
            .putBoolean("showTrendshift", s.showTrendshift)
            .putBoolean("showNew", s.showNew)
            .remove("showSpikes")
            .putString("ghSource", s.ghSource.key)
            .putString("ghSort", s.ghSort.key)
            .putInt("ghMinForks", s.ghMinForks)
            .putString("dismissedAdvisories", JSONArray(s.dismissedAdvisories.take(100)).toString())
            .putBoolean("compactCards", s.compactCards)
            .putBoolean("reduceMotion", s.reduceMotion)
            .putBoolean("swipeActions", s.swipeActions)
            .putBoolean("showMovers", s.showMovers)
            .putString("muted", JSONArray(s.muted).toString())
            .remove("ghEngagement")
            .apply()
    }

    private fun strings(key: String): List<String> {
        val raw = prefs.getString(key, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            List(array.length()) { array.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val KEY_SRC = "src"
        private const val KEY_MODE = "mode"
        private const val KEY_WIN = "win"
        private const val KEY_SEEN = "seen"
        private const val KEY_SCHEMA = "schema"
        internal const val SCHEMA = 5
        private const val SCHEMA_DOTS_DEFAULT = 3
        private const val SCHEMA_MOVERS_OPEN = 4
        private const val SCHEMA_TWO_TABS = 5
        private const val MAX_SEEN = SeenMarks.MAX_SEEN
        private const val MAX_INTERESTS = 12

        data class MigratedFeedPrefs(
            val feedId: FeedId,
            val mode: Mode,
            val ghSource: GitHubSourceFilter,
            val showTrending: Boolean,
            val showTrendshift: Boolean,
            val showNew: Boolean,
        )

        /**
         * One-time migration to the 2-tab feed model (HN + GitHub, optional World):
         * - Legacy Spikes tab -> HN with sort Spikes.
         * - Legacy Trending / Shift / New -> GitHub, setting the matching Source filter
         *   ONLY if the user had just that single GitHub source enabled.
         * - Legacy World -> World.
         * - Unknown -> HN.
         */
        internal fun migrateToTwoTabs(
            storedSchema: Int,
            world: Boolean,
            spikes: Boolean,
            trendshift: Boolean,
            source: Source,
            ghOfficial: Boolean,
            mode: Mode,
            showTrending: Boolean,
            showTrendshift: Boolean,
            showNew: Boolean,
            storedGhSource: String?,
        ): MigratedFeedPrefs {
            val existingSource = if (storedGhSource != null) GitHubSourceFilter.from(storedGhSource) else null
            if (storedSchema >= SCHEMA_TWO_TABS) {
                val id = FeedId.fromPersisted(
                    world = world,
                    spikes = false,
                    trendshift = false,
                    source = source,
                    ghOfficial = ghOfficial,
                )
                return MigratedFeedPrefs(
                    feedId = id,
                    mode = mode,
                    ghSource = existingSource ?: GitHubSourceFilter.ALL,
                    showTrending = showTrending,
                    showTrendshift = showTrendshift,
                    showNew = showNew,
                )
            }

            if (spikes) {
                return MigratedFeedPrefs(
                    feedId = FeedId.HN,
                    mode = Mode.SPIKES,
                    ghSource = existingSource ?: GitHubSourceFilter.ALL,
                    showTrending = showTrending,
                    showTrendshift = showTrendshift,
                    showNew = showNew,
                )
            }

            val wasGithub = trendshift || source == Source.GH || ghOfficial
            if (wasGithub) {
                val enabledCount = (if (showTrending) 1 else 0) +
                    (if (showTrendshift) 1 else 0) +
                    (if (showNew) 1 else 0)
                val inferredSource = when {
                    existingSource != null -> existingSource
                    enabledCount == 1 && showTrending -> GitHubSourceFilter.TRENDING
                    enabledCount == 1 && showTrendshift -> GitHubSourceFilter.TRENDSHIFT
                    enabledCount == 1 && showNew -> GitHubSourceFilter.NEW
                    else -> GitHubSourceFilter.ALL
                }
                return MigratedFeedPrefs(
                    feedId = FeedId.GITHUB,
                    mode = if (mode == Mode.SPIKES) Mode.HOT else mode,
                    ghSource = inferredSource,
                    showTrending = showTrending,
                    showTrendshift = showTrendshift,
                    showNew = showNew,
                )
            }

            val id = if (world) FeedId.WORLD else FeedId.HN
            return MigratedFeedPrefs(
                feedId = id,
                mode = mode,
                ghSource = existingSource ?: GitHubSourceFilter.ALL,
                showTrending = showTrending,
                showTrendshift = showTrendshift,
                showNew = showNew,
            )
        }

        /** Map legacy bottom-nav tab names (e.g. "RADAR" or unknown) safely onto active tabs. */
        internal fun migrateNavTabKey(savedTab: String?): String = when (savedTab?.uppercase()) {
            "SAVED" -> "SAVED"
            "SETTINGS" -> "SETTINGS"
            else -> "FEED" // FEED, legacy RADAR, or unknown -> FEED
        }

        /**
         * One-time move from BARS to DOTS when upgrading from schema < 3:
         * older installs wrote chartStyle="bars" even when never chosen.
         * Leaves LINE and OFF untouched, and preserves BARS once schema >= 3.
         */
        internal fun migrateChartStyle(storedKey: String?, storedSchema: Int): ChartStyle {
            val parsed = ChartStyle.from(storedKey)
            return if (storedSchema < SCHEMA_DOTS_DEFAULT && parsed == ChartStyle.BARS) {
                ChartStyle.DOTS
            } else {
                parsed
            }
        }

        /**
         * One-time migration on upgrading to schema 4: open Movers by default once,
         * then keep whatever the user chooses afterwards.
         */
        internal fun migrateShowMovers(storedValue: Boolean?, storedSchema: Int): Boolean =
            if (storedSchema < SCHEMA_MOVERS_OPEN) true else (storedValue ?: true)

        @Volatile private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore =
            instance ?: synchronized(this) {
                instance ?: SettingsStore(context).also { instance = it }
            }
    }
}
