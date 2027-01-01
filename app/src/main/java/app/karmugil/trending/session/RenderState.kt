package app.karmugil.trending.session

import app.karmugil.trending.TrendingUi
import app.karmugil.trending.data.Settings
import app.karmugil.trending.data.WorldFeed
import app.karmugil.trending.logic.BucketWindow
import app.karmugil.trending.logic.Feed
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.GitHubSort
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.MergedRepoMeta
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.SpikesWordTrend

/**
 * Snapshot of every ui/settings field that affects ranking. If any of these
 * change while a background rank runs, the result is discarded and re-run.
 */
data class RankInputs(
    val feedId: FeedId,
    val mode: Mode,
    val hours: Int,
    val seen: List<String>,
    val query: String,
    val limit: Int,
    val filter: Filter,
    val topic: String,
    val lang: String,
    val spikesView: SpikesView,
    val spikesCreatedWithin: Int,
    val ghSource: GitHubSourceFilter,
    val ghSort: GitHubSort,
    val ghMinForks: Int,
    val hideSpam: Boolean,
    val interests: List<String>,
    val sensitivity: Int,
    val muted: List<String>,
    val showTrending: Boolean,
    val showTrendshift: Boolean,
    val showNew: Boolean,
)

/** The last ranked list of a tab, with the inputs it was ranked for. */
data class RankedTab(
    val inputs: RankInputs,
    val feed: Feed,
    val ghRepoMeta: Map<String, MergedRepoMeta>,
)

/** What to keep of [ui]'s list when leaving its tab; null when there is nothing worth keeping. */
fun rankedTabOf(ui: TrendingUi, s: Settings): RankedTab? {
    if (ui.feedId.isWorld) return null
    return ui.feed?.let { RankedTab(captureRankInputs(ui, s), it, ui.ghRepoMeta) }
}

/**
 * First frame after a tab switch. [switched] already has the new tab's settings but
 * still carries the old tab's rows, which must never show under the new tab (HN points
 * would read as stars). Show the tab's own last list when it was ranked for the same
 * inputs, else loading cards until the ranking is ready. Read marks, paging and the
 * other tab's own controls may differ: they do not change which rows belong here.
 */
fun openTab(switched: TrendingUi, s: Settings, last: RankedTab?): TrendingUi {
    fun RankInputs.comparable() = copy(seen = emptyList(), limit = 0).let {
        if (it.feedId.isGithub) {
            it.copy(mode = Mode.HOT, spikesCreatedWithin = 0)
        } else {
            it.copy(ghSource = GitHubSourceFilter.ALL, ghSort = GitHubSort.RANKED, ghMinForks = 0)
        }
    }
    val usable = last?.takeIf { it.inputs.comparable() == captureRankInputs(switched, s).comparable() }
    val blank = if (switched.feedId.isWorld) switched.worldFeed == null else usable == null
    return switched.copy(
        feed = usable?.feed,
        ghRepoMeta = usable?.ghRepoMeta.orEmpty(),
        spikesWordTrends = emptyList(),
        loading = blank || switched.loading,
    )
}

/** How to patch [TrendingUi.trouble]: keep the latest value, or set explicitly (including null). */
sealed class TroublePatch {
    data object Keep : TroublePatch()
    data class Set(val value: String?) : TroublePatch()
}

/** Fields produced by ranking/merging — applied onto the latest [TrendingUi]. */
data class RankDerived(
    val nowSec: Long,
    val window: BucketWindow,
    /** Null keeps [TrendingUi.loading] from the latest state at apply time. */
    val loading: Boolean? = null,
    val trouble: TroublePatch = TroublePatch.Keep,
    /** Null keeps [TrendingUi.olderLoading] from the latest state at apply time. */
    val olderLoading: Boolean? = null,
    val feed: Feed?,
    val worldFeed: WorldFeed?,
    val ghRepoMeta: Map<String, MergedRepoMeta>,
    val ghPartialNote: String?,
    /** When true, clear [TrendingUi.ghPendingUpdate] (HN / World paths). */
    val clearGhPending: Boolean,
    val sinceLastLookCount: Int,
    val spikesWordTrends: List<SpikesWordTrend>,
    val normalizedHours: Int? = null,
    val effectiveGhSource: GitHubSourceFilter? = null,
)

fun captureRankInputs(ui: TrendingUi, s: Settings): RankInputs = RankInputs(
    feedId = ui.feedId,
    mode = ui.mode,
    hours = ui.hours,
    seen = ui.seen,
    query = ui.query,
    limit = ui.limit,
    filter = ui.filter,
    topic = ui.topic,
    lang = ui.lang,
    spikesView = ui.spikesView,
    spikesCreatedWithin = ui.spikesCreatedWithin,
    ghSource = ui.ghSource,
    ghSort = ui.ghSort,
    ghMinForks = ui.ghMinForks,
    hideSpam = s.hideSpam,
    interests = s.interests,
    sensitivity = s.sensitivity,
    muted = s.muted,
    showTrending = s.showTrending,
    showTrendshift = s.showTrendshift,
    showNew = s.showNew,
)

/**
 * Merge ranked output into [latest] without clobbering user-driven fields
 * (tab, sort, search, read marks, stack advisory, pending update flag).
 * Loading / trouble / olderLoading use keep-or-set so a bare [FeedSession.render]
 * cannot revive a spinner that [FeedSession] already cleared.
 */
fun applyRankDerived(latest: TrendingUi, derived: RankDerived): TrendingUi {
    var next = latest.copy(
        nowSec = derived.nowSec,
        window = derived.window,
        feed = derived.feed,
        worldFeed = derived.worldFeed,
        ghRepoMeta = derived.ghRepoMeta,
        ghPartialNote = derived.ghPartialNote,
        sinceLastLookCount = derived.sinceLastLookCount,
        spikesWordTrends = derived.spikesWordTrends,
    )
    if (derived.loading != null) {
        next = next.copy(loading = derived.loading)
    }
    if (derived.olderLoading != null) {
        next = next.copy(olderLoading = derived.olderLoading)
    }
    when (val patch = derived.trouble) {
        TroublePatch.Keep -> Unit
        is TroublePatch.Set -> next = next.copy(trouble = patch.value)
    }
    if (derived.clearGhPending) {
        next = next.copy(ghPendingUpdate = false)
    }
    if (derived.normalizedHours != null) {
        next = next.copy(hours = derived.normalizedHours)
    }
    if (derived.effectiveGhSource != null) {
        next = next.copy(ghSource = derived.effectiveGhSource)
    }
    return next
}

/** Immediate status flags written by renderNow before ranking starts. */
fun applyStatusFlags(
    latest: TrendingUi,
    loading: Boolean?,
    trouble: TroublePatch,
    older: Boolean?,
): TrendingUi {
    var next = latest
    if (loading != null) next = next.copy(loading = loading)
    if (older != null) next = next.copy(olderLoading = older)
    when (trouble) {
        TroublePatch.Keep -> Unit
        is TroublePatch.Set -> next = next.copy(trouble = trouble.value)
    }
    return next
}

/**
 * Explicit loading / trouble / older that must survive a discarded render
 * sequence. Null / [TroublePatch.Keep] means "no pending value for this field".
 */
data class PendingStatus(
    val loading: Boolean? = null,
    val trouble: TroublePatch = TroublePatch.Keep,
    val older: Boolean? = null,
) {
    fun isIdle(): Boolean =
        loading == null && trouble == TroublePatch.Keep && older == null
}

/** Call-site flags merged with [PendingStatus], plus the gate version observed. */
data class ResolvedStatus(
    val loading: Boolean?,
    val trouble: TroublePatch,
    val older: Boolean?,
    val version: Int,
)

/**
 * Guards unapplied explicit status across racing [FeedSession.render] /
 * [FeedSession] renderNow sequences.
 *
 * [submit] records the latest explicit triple. [resolve] lets a newer bare
 * render pick it up. [clearIfVersion] drops it only after that version has been
 * applied, or leaves it when a newer [submit] has already replaced it.
 */
class PendingStatusGate {
    private val lock = Any()
    private var pending = PendingStatus()
    private var version = 0

    /** Replace pending with an explicit renderNow status; returns the new version. */
    fun submit(loading: Boolean, trouble: String?, older: Boolean): Int = synchronized(lock) {
        pending = PendingStatus(
            loading = loading,
            trouble = TroublePatch.Set(trouble),
            older = older,
        )
        version += 1
        version
    }

    /**
     * Merge call-site flags with pending. Non-null loading/older and
     * [TroublePatch.Set] from the call site win; otherwise pending fills in.
     */
    fun resolve(
        loading: Boolean?,
        trouble: TroublePatch,
        older: Boolean?,
    ): ResolvedStatus = synchronized(lock) {
        ResolvedStatus(
            loading = loading ?: pending.loading,
            trouble = when (trouble) {
                is TroublePatch.Set -> trouble
                TroublePatch.Keep -> pending.trouble
            },
            older = older ?: pending.older,
            version = version,
        )
    }

    /** Clear pending only when it still matches [appliedVersion]. */
    fun clearIfVersion(appliedVersion: Int) = synchronized(lock) {
        if (version == appliedVersion) {
            pending = PendingStatus()
        }
    }

    fun peek(): PendingStatus = synchronized(lock) { pending }

    fun peekVersion(): Int = synchronized(lock) { version }
}
