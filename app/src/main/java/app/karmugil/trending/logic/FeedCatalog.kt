package app.karmugil.trending.logic

/**
 * Source seam: one feed-identity module for every top tab.
 *
 * Depth at this seam: identity, visibility, tab memory key, and refresh path.
 * Adapters today:
 * - [FeedId.WORLD] — Kotlin Wikipedia parse
 * - [FeedId.HN] / [FeedId.GH_TRENDING] / [FeedId.GH_NEW] — Rust slots (maps to [Source] HN|GH)
 * - [FeedId.TRENDSHIFT] — Kotlin Trendshift monthly engagements parse
 * - [FeedId.SPIKES] — merge adapter over existing slots
 *
 * Leverage: a new feed is one [FeedId] entry (+ its adapter), not five new
 * `show*` prefs and boolean branches across ViewModel and Screen. Locality: keep
 * catalog helpers here; Settings only persists visibility flags.
 */
enum class FeedId(val tabKey: String, val chipLabel: String) {
    WORLD("world", "World"),
    HN("hn", "HN"),
    GH_TRENDING("gh:trending", "Trending"),
    TRENDSHIFT("trendshift", "Shift"),
    GH_NEW("gh:new", "New"),
    SPIKES("spikes", "Spikes");

    val isWorld: Boolean get() = this == WORLD
    val isTrendshift: Boolean get() = this == TRENDSHIFT
    val isSpikes: Boolean get() = this == SPIKES

    /** How this feed refreshes at the seam. */
    val refresh: FeedRefresh
        get() = when (this) {
            WORLD -> FeedRefresh.WORLD
            TRENDSHIFT -> FeedRefresh.TRENDSHIFT
            SPIKES -> FeedRefresh.SPIKES
            HN, GH_TRENDING, GH_NEW -> FeedRefresh.SLOT
        }

    /**
     * Rust [Source] for single-slot feeds. Null for World / Trendshift (Kotlin)
     * and Spikes (merge).
     */
    val slotSource: Source?
        get() = when (this) {
            HN -> Source.HN
            GH_TRENDING, GH_NEW -> Source.GH
            WORLD, TRENDSHIFT, SPIKES -> null
        }

    /** Official GitHub Trending window when [slotSource] is GH. */
    val slotOfficial: Boolean get() = this == GH_TRENDING

    companion object {
        /** Rebuild identity from the legacy settings / UI overlays. */
        fun fromPersisted(
            world: Boolean,
            spikes: Boolean,
            trendshift: Boolean = false,
            source: Source,
            ghOfficial: Boolean,
        ): FeedId = when {
            spikes -> SPIKES
            trendshift -> TRENDSHIFT
            world -> WORLD
            source == Source.HN -> HN
            ghOfficial -> GH_TRENDING
            else -> GH_NEW
        }

        fun fromTabKey(key: String): FeedId? = entries.firstOrNull { it.tabKey == key }
    }
}

/** Refresh path at the Source seam (adapter kind). */
enum class FeedRefresh {
    /** Wikipedia featured feed — Kotlin adapter. */
    WORLD,
    /** Trendshift monthly engagements — Kotlin HTML parse. */
    TRENDSHIFT,
    /** Merged HN + Trending + New — Spikes adapter over Rust slots. */
    SPIKES,
    /** One Rust cache slot (HN or GH). */
    SLOT,
}

/**
 * Which top tabs Settings allows. Clustered here so ViewModel / Screen / onboarding
 * share one visibility interface instead of five parallel `show*` branches.
 */
data class FeedVisibility(
    val showWorld: Boolean = false,
    val showHn: Boolean = true,
    val showTrending: Boolean = true,
    val showTrendshift: Boolean = true,
    val showNew: Boolean = false,
    val showSpikes: Boolean = false,
) {
    fun isVisible(id: FeedId): Boolean = when (id) {
        FeedId.WORLD -> showWorld
        FeedId.HN -> showHn
        FeedId.GH_TRENDING -> showTrending
        FeedId.TRENDSHIFT -> showTrendshift
        FeedId.GH_NEW -> showNew
        FeedId.SPIKES -> showSpikes
    }

    fun withVisible(id: FeedId, on: Boolean): FeedVisibility = when (id) {
        FeedId.WORLD -> copy(showWorld = on)
        FeedId.HN -> copy(showHn = on)
        FeedId.GH_TRENDING -> copy(showTrending = on)
        FeedId.TRENDSHIFT -> copy(showTrendshift = on)
        FeedId.GH_NEW -> copy(showNew = on)
        FeedId.SPIKES -> copy(showSpikes = on)
    }

    fun anyVisible(): Boolean = FeedCatalog.ORDER.any { isVisible(it) }

    /** At least one tab stays on (HN if everything was turned off). */
    fun withAtLeastOne(): FeedVisibility =
        if (anyVisible()) this else copy(showHn = true)

    /** Snapshot of visibility flags in chip order (for distinctUntilChanged). */
    fun flagList(): List<Boolean> = FeedCatalog.ORDER.map { isVisible(it) }
}

/**
 * Catalog interface at the Source seam: chip order, visibility, and settings mapping.
 */
object FeedCatalog {
    /** Left-to-right chip order on the feed screen. */
    val ORDER: List<FeedId> = listOf(
        FeedId.WORLD,
        FeedId.HN,
        FeedId.GH_TRENDING,
        FeedId.TRENDSHIFT,
        FeedId.GH_NEW,
        FeedId.SPIKES,
    )

    fun visible(v: FeedVisibility): List<FeedId> = ORDER.filter { v.isVisible(it) }

    fun firstVisible(v: FeedVisibility): FeedId =
        visible(v).firstOrNull() ?: FeedId.HN

    /** Keep [preferred] when still enabled; otherwise the first visible tab. */
    fun resolveOrFallback(preferred: FeedId, v: FeedVisibility): FeedId =
        if (v.isVisible(preferred)) preferred else firstVisible(v)

    fun visibilityOf(
        showWorld: Boolean,
        showHn: Boolean,
        showTrending: Boolean,
        showTrendshift: Boolean = true,
        showNew: Boolean,
        showSpikes: Boolean,
    ): FeedVisibility = FeedVisibility(
        showWorld = showWorld,
        showHn = showHn,
        showTrending = showTrending,
        showTrendshift = showTrendshift,
        showNew = showNew,
        showSpikes = showSpikes,
    )
}
