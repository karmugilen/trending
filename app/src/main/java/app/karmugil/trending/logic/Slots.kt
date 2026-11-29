package app.karmugil.trending.logic

/**
 * One Rust-core cache slot the app downloads into: a feed tab plus a window.
 * [key] is the string the core indexes rows by; [fetchHours] is the window
 * that is actually downloaded (Hacker News always pulls a full day).
 */
data class Slot(val source: Source, val hours: Int, val official: Boolean = false) {
    val key: String get() = Slots.key(source, hours, official)
    val fetchHours: Int get() = Slots.fetchHours(source, hours)
}

/** Slots read together for one part of a merge, cut to [hours]. First slot found wins. */
data class SlotRead(val slots: List<String>, val hours: Int)

/** Everything Spikes needs: which slots to download and which to read for each part. */
data class SpikesPlan(
    val createdWithin: Int,
    /** Official Trending window Spikes reads (monthly for 24h, weekly otherwise). */
    val trendingHours: Int,
    val hn: SlotRead,
    val trending: SlotRead,
    val newRepos: SlotRead,
    /** Downloads that make the merge complete, in fetch order. */
    val fetches: List<Slot>,
)

/**
 * The catalogue of cache slot keys. Every "ui:*" and "watch:*" string lives
 * here so the ViewModel, widget and background worker agree on one protocol.
 */
object Slots {
    /** Hacker News is one 24h download; shorter windows are cut from it. */
    const val HN_FETCH_HOURS = 24

    /** New Repos (GitHub search) has its own download per window. */
    val NEW_REPO_WINDOWS: List<Int> = listOf(1, 6, 12, 24)

    /** Official GitHub Trending: 1 = Today, 6 = This week, 24 = This month. No 12h window. */
    val OFFICIAL_WINDOWS: List<Int> = listOf(1, 6, 24)

    /** Background-notification slots, kept apart from the on-screen ones. */
    const val WATCH_HN = "watch:hn"
    const val WATCH_GH = "watch:gh"
    const val WATCH_GH_SECURITY = "watch:ghsec"
    const val WATCH_GH_INTERESTS = "watch:ghint"

    /** Wikipedia featured feed for the World tab (Kotlin-only; not a Rust slot). */
    const val WORLD = "ui:world"

    fun key(source: Source, hours: Int, official: Boolean = false): String =
        if (source == Source.HN) "ui:hn"
        else if (official) "ui:gh:off:$hours"
        else "ui:gh:$hours"

    fun fetchHours(source: Source, hours: Int): Int =
        if (source == Source.HN) HN_FETCH_HOURS else hours

    /**
     * Lookback hours for engagement Trending Search (Today / This week / This month).
     * Replaces the old github.com/trending `?since=` daily|weekly|monthly mapping.
     */
    fun engagementLookbackHours(hours: Int): Int = when (hours) {
        24 -> 24 * 30 // ~month
        6 -> 24 * 7   // ~week
        else -> 24    // day
    }

    /** Legacy helper kept for tests; HTML trending is no longer fetched. */
    fun officialSince(hours: Int): String = when (hours) {
        24 -> "monthly"
        6 -> "weekly"
        else -> "daily"
    }

    /**
     * Every on-screen slot that may sit on disk; anything else is pruned.
     * "ui:gh:off:12" is kept so an older cache entry is not treated as foreign.
     */
    val ALL_UI: Set<String> = setOf(
        "ui:hn", "ui:gh:1", "ui:gh:6", "ui:gh:12", "ui:gh:24",
        "ui:gh:off:1", "ui:gh:off:6", "ui:gh:off:12", "ui:gh:off:24",
        WORLD,
        "ui:trendshift", // legacy single-slot cache
        "ui:trendshift:1", "ui:trendshift:6", "ui:trendshift:24",
    )

    /** Background fill order: HN, then every New Repos window, then every official window. */
    val PREFETCH: List<Slot> = buildList {
        add(Slot(Source.HN, HN_FETCH_HOURS))
        NEW_REPO_WINDOWS.forEach { add(Slot(Source.GH, it, official = false)) }
        OFFICIAL_WINDOWS.forEach { add(Slot(Source.GH, it, official = true)) }
    }

    /** Wider GitHub slots that can stand in, cut down, while [hours] loads. */
    fun previewKeys(hours: Int, official: Boolean): List<String> =
        listOf(24, 12, 6).filter { it > hours }.map { key(Source.GH, it, official) }

    /** Spikes keeps posts created within 6, 12 or 24 hours; anything else is 24. */
    fun spikesCreatedWithin(hours: Int): Int =
        if (hours == 6 || hours == 12 || hours == 24) hours else 24

    fun spikesTrendingHours(createdWithin: Int): Int = if (createdWithin == 24) 24 else 6

    fun spikes(createdWithin: Int): SpikesPlan {
        val created = spikesCreatedWithin(createdWithin)
        val trendingHours = spikesTrendingHours(created)
        return SpikesPlan(
            createdWithin = created,
            trendingHours = trendingHours,
            hn = SlotRead(listOf(key(Source.HN, HN_FETCH_HOURS)), created),
            trending = SlotRead(
                listOf(key(Source.GH, trendingHours, true), key(Source.GH, 24, true)),
                trendingHours,
            ),
            newRepos = SlotRead(
                (listOf(created) + listOf(24, 12, 6).filter { it > created }).map { key(Source.GH, it, false) },
                created,
            ),
            fetches = listOf(
                Slot(Source.HN, HN_FETCH_HOURS),
                Slot(Source.GH, trendingHours, official = true),
                Slot(Source.GH, created, official = false),
            ),
        )
    }

    /** Slots the home-screen widget restores from disk before ranking. */
    val WIDGET_RESTORE: List<String> = listOf(
        "ui:hn",
        "ui:gh:1", "ui:gh:6", "ui:gh:12", "ui:gh:24",
        "ui:gh:off:1", "ui:gh:off:6", "ui:gh:off:24",
    )

    /** Inputs the widget ranks breakouts over, one slot each. */
    val WIDGET_BREAKOUTS: List<SlotRead> = listOf(
        Slot(Source.HN, HN_FETCH_HOURS),
        Slot(Source.GH, 6),
        Slot(Source.GH, 24),
        Slot(Source.GH, 1, official = true),
        Slot(Source.GH, 6, official = true),
        Slot(Source.GH, 24, official = true),
    ).map { SlotRead(listOf(it.key), it.hours) }
}
