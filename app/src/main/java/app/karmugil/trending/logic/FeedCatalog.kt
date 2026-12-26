package app.karmugil.trending.logic

/**
 * Source seam: one feed-identity module for every top tab.
 *
 * Simplified 2+1 feed structure:
 * - [FeedId.HN] — Hacker News (sorts: Top, Rising, New, Spikes)
 * - [FeedId.GITHUB] — Unified GitHub feed merging Trending, Trendshift, and New repos
 * - [FeedId.WORLD] — Optional Wikipedia feed (off by default in Settings)
 */
enum class FeedId(val tabKey: String, val chipLabel: String) {
    HN("hn", "HN"),
    GITHUB("github", "GitHub"),
    WORLD("world", "World");

    val isWorld: Boolean get() = this == WORLD
    val isGithub: Boolean get() = this == GITHUB
    val isHn: Boolean get() = this == HN

    /** How this feed refreshes at the seam. */
    val refresh: FeedRefresh
        get() = when (this) {
            WORLD -> FeedRefresh.WORLD
            GITHUB -> FeedRefresh.GITHUB
            HN -> FeedRefresh.HN
        }

    /** Rust [Source] for single-slot feeds. */
    val slotSource: Source?
        get() = when (this) {
            HN -> Source.HN
            GITHUB -> Source.GH
            WORLD -> null
        }

    companion object {
        fun fromTabKey(key: String?): FeedId? =
            entries.firstOrNull { it.tabKey.equals(key, ignoreCase = true) }

        /**
         * Rebuild feed identity from persisted flags (handling both current
         * two-tab installs and older 5-tab installs).
         */
        fun fromPersisted(
            world: Boolean,
            spikes: Boolean = false,
            trendshift: Boolean = false,
            source: Source = Source.HN,
            ghOfficial: Boolean = false,
        ): FeedId = when {
            spikes -> HN
            trendshift -> GITHUB
            world -> WORLD
            source == Source.GH || ghOfficial -> GITHUB
            else -> HN
        }
    }
}

/** Refresh path at the Source seam (adapter kind). */
enum class FeedRefresh {
    /** Hacker News Rust slot (plus HN Spikes view when Mode.SPIKES is active). */
    HN,
    /** Unified GitHub merge over Trending Search, Trendshift, and New Repos. */
    GITHUB,
    /** Wikipedia featured feed — Kotlin adapter. */
    WORLD,
}

/**
 * Which top tabs Settings allows.
 * GitHub stays visible whenever at least one of its 3 sources (Trending, Trendshift, New) is on.
 */
data class FeedVisibility(
    val showHn: Boolean = true,
    val showTrending: Boolean = true,
    val showTrendshift: Boolean = true,
    val showNew: Boolean = true,
    val showWorld: Boolean = false,
) {
    val showGithub: Boolean get() = showTrending || showTrendshift || showNew

    fun isVisible(id: FeedId): Boolean = when (id) {
        FeedId.HN -> showHn
        FeedId.GITHUB -> showGithub
        FeedId.WORLD -> showWorld
    }

    fun withVisible(id: FeedId, on: Boolean): FeedVisibility = when (id) {
        FeedId.HN -> copy(showHn = on)
        FeedId.GITHUB -> if (on) {
            if (showGithub) this else copy(showTrending = true, showTrendshift = true)
        } else {
            copy(showTrending = false, showTrendshift = false, showNew = false)
        }
        FeedId.WORLD -> copy(showWorld = on)
    }

    fun anyVisible(): Boolean = FeedCatalog.ORDER.any { isVisible(it) }

    /** At least one tab stays on (HN if everything was turned off). */
    fun withAtLeastOne(): FeedVisibility =
        if (anyVisible()) this else copy(showHn = true)

    /** Snapshot of visibility flags (for distinctUntilChanged). */
    fun flagList(): List<Boolean> = listOf(showHn, showTrending, showTrendshift, showNew, showWorld)
}

/**
 * Catalog interface at the Source seam: chip order, visibility, and settings mapping.
 */
object FeedCatalog {
    /** Left-to-right tab order: HN, GitHub, and optional World when enabled. */
    val ORDER: List<FeedId> = listOf(
        FeedId.HN,
        FeedId.GITHUB,
        FeedId.WORLD,
    )

    fun visible(v: FeedVisibility): List<FeedId> = ORDER.filter { v.isVisible(it) }

    fun firstVisible(v: FeedVisibility): FeedId =
        visible(v).firstOrNull() ?: FeedId.HN

    /** Keep [preferred] when still enabled; otherwise the first visible tab. */
    fun resolveOrFallback(preferred: FeedId, v: FeedVisibility): FeedId =
        if (v.isVisible(preferred)) preferred else firstVisible(v)

    fun visibilityOf(
        showWorld: Boolean = false,
        showHn: Boolean = true,
        showTrending: Boolean = true,
        showTrendshift: Boolean = true,
        showNew: Boolean = true,
    ): FeedVisibility = FeedVisibility(
        showHn = showHn,
        showTrending = showTrending,
        showTrendshift = showTrendshift,
        showNew = showNew,
        showWorld = showWorld,
    )
}
