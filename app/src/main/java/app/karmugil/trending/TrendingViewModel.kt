package app.karmugil.trending

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.FeedCache
import app.karmugil.trending.data.FeedClient
import app.karmugil.trending.data.Settings
import app.karmugil.trending.data.SettingsStore
import app.karmugil.trending.logic.BucketWindow
import app.karmugil.trending.logic.Feed
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.GitHubSort
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.MergedRepoMeta
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Slots
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.SpikesWordTrend
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.addMute
import app.karmugil.trending.logic.canonicalRepoKey
import app.karmugil.trending.logic.canonicalSeenToken
import app.karmugil.trending.logic.isMuted
import app.karmugil.trending.logic.removeMute
import app.karmugil.trending.notify.AlertCenter
import app.karmugil.trending.notify.BatteryGate
import app.karmugil.trending.session.DefaultInterestEdits
import app.karmugil.trending.session.DefaultSeenMarks
import app.karmugil.trending.session.FeedSession
import app.karmugil.trending.session.InterestEdits
import app.karmugil.trending.session.SeenMarks
import app.karmugil.trending.session.TabMemoryStore
import app.karmugil.trending.widget.BreakoutWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrendingUi(
    /** Primary on-screen feed identity at the Source seam ([app.karmugil.trending.logic.FeedCatalog]). */
    val feedId: FeedId,
    val mode: Mode,
    val hours: Int,
    val seen: List<String>,
    /** A download for what is on screen is running. */
    val loading: Boolean,
    val trouble: String?,
    val olderLoading: Boolean,
    /** Last good feed for this tab and window, kept on screen through refreshes and errors. */
    val feed: Feed?,
    val window: BucketWindow,
    val nowSec: Long,
    val query: String,
    val limit: Int,
    val filter: Filter = Filter.ALL,
    /** Topic chip in use, or empty. */
    val topic: String = "",
    /** GitHub language chip in use, or empty. */
    val lang: String = "",
    /** On HN Spikes sort: story list vs trending/repeated words. */
    val spikesView: SpikesView = SpikesView.STORIES,
    /** Ranked words with up/down moves for HN Spikes Words board. */
    val spikesWordTrends: List<SpikesWordTrend> = emptyList(),
    /** HN Spikes sort: keep posts created within this many hours (6 / 12 / 24). */
    val spikesCreatedWithin: Int = 24,
    /** Unified GitHub tab: source filter (All / Trending / Trendshift / New). */
    val ghSource: GitHubSourceFilter = GitHubSourceFilter.ALL,
    /** Unified GitHub tab: sort order (Best rank / Most stars / Newest). */
    val ghSort: GitHubSort = GitHubSort.RANKED,
    /** Unified GitHub tab: hide repos with fewer forks than this. 0 is off. */
    val ghMinForks: Int = 0,
    /** Per-repo merged metadata (sources, alias IDs, explicit period gain) on the GitHub tab. */
    val ghRepoMeta: Map<String, MergedRepoMeta> = emptyMap(),
    /** Calm note when one GitHub source failed while others loaded. */
    val ghPartialNote: String? = null,
    /** True when a slower GitHub source arrived while the user was scrolled down. */
    val ghPendingUpdate: Boolean = false,
    /** Session-stable previous visit timestamp for the "Since last looked" filter. */
    val sinceLastLookSec: Long = 0L,
    /** Count of unread stories newer than [sinceLastLookSec] in the current feed. */
    val sinceLastLookCount: Int = 0,
    /** Top unread security advisory affecting a package in Settings.stackDependencies, if any. */
    val stackAdvisory: Story? = null,
    /** Cached World feed when [feedId] is World; independent of Rust slots. */
    val worldFeed: app.karmugil.trending.data.WorldFeed? = null,
) {
    val world: Boolean get() = feedId.isWorld
    val github: Boolean get() = feedId.isGithub
    val spikes: Boolean get() = feedId.isHn && mode == Mode.SPIKES
    val source: Source get() = if (feedId.isGithub) Source.GH else Source.HN

    /** Anything beyond the plain list is narrowing it. */
    val narrowed: Boolean
        get() = filter != Filter.ALL ||
            topic.isNotEmpty() ||
            lang.isNotEmpty() ||
            (feedId.isGithub && (ghSource != GitHubSourceFilter.ALL || ghSort != GitHubSort.RANKED || ghMinForks > 0))
}

/**
 * Thin Compose adapter over [FeedSession], [InterestEdits], and [SeenMarks].
 * Keeps [sessionLastVisitSec] stable for the entire session so "Since last looked"
 * does not reset the moment the app opens.
 */
class TrendingViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = SettingsStore.get(app)
    private val client = FeedClient.shared
    private val cache = FeedCache(app)
    private val alerts = AlertCenter.get(app)

    private val seenMarks: SeenMarks = DefaultSeenMarks
    private val interestEdits: InterestEdits = DefaultInterestEdits

    /** Frozen previous-visit timestamp for this session; updated in Settings only onStop(). */
    private val sessionLastVisitSec: Long = settings.value.lastFeedVisitSec

    private val tabMemory = TabMemoryStore.read(settings.value.tabs)
    private val _ui = MutableStateFlow(
        FeedSession.coldStartUi(
            s = settings.value,
            tabMemory = tabMemory,
            sinceLastLookSec = sessionLastVisitSec,
        ),
    )
    val ui: StateFlow<TrendingUi> = _ui.asStateFlow()

    private val feed = FeedSession(
        settings = settings,
        client = client,
        cache = cache,
        alerts = alerts,
        scope = viewModelScope,
        ui = _ui,
        tabMemory = tabMemory,
        sinceLastLookSec = sessionLastVisitSec,
        onAfterSlotDownload = { _ ->
            try {
                BreakoutWidgetProvider.refreshAll(getApplication())
            } catch (_: Exception) {
                // Home-screen widget update is best-effort.
            }
            refreshStackAdvisory()
        },
        onCheckStackAdvisory = { refreshStackAdvisory() },
        isBatteryLow = { BatteryGate.isLow(getApplication()) },
    )

    init {
        (app as? TrendingApp)?.attachViewModel(this)
        feed.bootstrap()
    }

    override fun onCleared() {
        (getApplication() as? TrendingApp)?.detachViewModel(this)
        super.onCleared()
    }

    /** Drop discussion / HTTP caches under memory pressure. */
    fun trimMemory() = feed.trimMemory()

    /** Check cached HN + GH slots for an unread security advisory affecting user's stack packages. */
    fun refreshStackAdvisory() {
        val s = settings.value
        if (s.stackDependencies.isEmpty()) {
            if (_ui.value.stackAdvisory != null) {
                _ui.update { it.copy(stackAdvisory = null) }
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val now = System.currentTimeMillis() / 1000L
                val briefing = TrendingCore.briefing(
                    sinceSec = 0L,
                    nowSec = now,
                    hnSlot = Slots.key(Source.HN, 24),
                    ghSlot = Slots.key(Source.GH, 24, official = true),
                    stackDependencies = s.stackDependencies,
                    interests = s.interests,
                    sensitivity = s.sensitivity,
                )
                val seenSet = _ui.value.seen.toHashSet()
                val dismissedSet = s.dismissedAdvisories.toHashSet()
                val top = briefing.affectsYou.firstOrNull { story ->
                    story.id !in seenSet &&
                        story.id !in dismissedSet &&
                        !isMuted(story, s.muted)
                }
                _ui.update { it.copy(stackAdvisory = top) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TrendingViewModel", "could not check stack advisories", e)
            }
        }
    }

    fun dismissStackAdvisory(storyId: String) {
        if (storyId.isBlank()) return
        settings.update { s ->
            if (storyId in s.dismissedAdvisories) s
            else s.copy(dismissedAdvisories = (listOf(storyId) + s.dismissedAdvisories).take(100))
        }
        markSeen(storyId)
        if (_ui.value.stackAdvisory?.id == storyId) {
            _ui.update { it.copy(stackAdvisory = null) }
        }
        refreshStackAdvisory()
    }

    /** Persist "last looked" when the user leaves the app (does not alter current session's anchor). */
    fun recordFeedVisit() {
        val s = settings.value
        if (!s.onboarded) return
        settings.update { it.copy(lastFeedVisitSec = System.currentTimeMillis() / 1000L) }
    }

    fun onBackupRestored(restored: Settings) {
        feed.applySeen(restored.seen)
        feed.ensureVisibleTab(restored)
        refreshStackAdvisory()
    }

    fun addInterestKeyword(word: String) {
        settings.update { it.copy(interests = interestEdits.add(it.interests, word)) }
    }

    fun removeInterestKeyword(word: String) {
        settings.update { it.copy(interests = interestEdits.remove(it.interests, word)) }
    }

    fun mute(entry: String) {
        settings.update { it.copy(muted = addMute(it.muted, entry)) }
    }

    fun unmute(entry: String) {
        settings.update { it.copy(muted = removeMute(it.muted, entry)) }
    }

    fun onStart() = feed.onStart()

    fun onStop() {
        feed.onStop()
        recordFeedVisit()
    }

    fun ensureVisibleTab(s: Settings = settings.value) = feed.ensureVisibleTab(s)
    fun selectFeed(feedId: FeedId) = feed.selectFeed(feedId)
    fun selectMode(mode: Mode) = feed.selectMode(mode)
    fun selectHours(hours: Int) = feed.selectHours(hours)
    fun selectSpikesView(view: SpikesView) = feed.selectSpikesView(view)
    fun selectSpikesCreatedWithin(hours: Int) = feed.selectSpikesCreatedWithin(hours)
    fun pickSpikesWord(word: String) = feed.pickSpikesWord(word)
    fun selectGitHubSource(source: GitHubSourceFilter) = feed.selectGitHubSource(source)
    fun selectGitHubSort(sort: GitHubSort) = feed.selectGitHubSort(sort)
    fun selectGitHubMinForks(minForks: Int) = feed.selectGitHubMinForks(minForks)
    fun setFeedScrolledDown(scrolledDown: Boolean) = feed.setListScrolledDown(scrolledDown)
    fun applyPendingGitHubUpdate() = feed.applyPendingGitHubUpdate()
    fun setQuery(query: String) = feed.setQuery(query)
    fun selectFilter(filter: Filter) = feed.selectFilter(filter)
    fun toggleTopic(word: String) = feed.toggleTopic(word)
    fun toggleLang(name: String) = feed.toggleLang(name)
    fun clearNarrowing() = feed.clearNarrowing()

    suspend fun discussions(story: Story): List<Story> = feed.discussions(story)

    fun showMore() = feed.showMore()

    /**
     * Mark [id] as read. For GitHub repos, also records merged alias ids and the
     * canonical `repo:owner/name` token so the repo stays read across every source.
     */
    fun markSeen(id: String) {
        val cur = _ui.value
        val tokens = tokensForStoryId(cur, id)
        var next = cur.seen
        var changed = false
        for (token in tokens) {
            val updated = seenMarks.markSeen(next, token)
            if (updated != null) {
                next = updated
                changed = true
            }
        }
        if (changed) {
            feed.applySeen(next)
            if (cur.stackAdvisory?.id == id) {
                _ui.update { it.copy(stackAdvisory = null) }
                refreshStackAdvisory()
            }
        }
    }

    fun markUnseen(id: String) {
        val cur = _ui.value
        val tokens = tokensForStoryId(cur, id)
        var next = cur.seen
        for (token in tokens) {
            next = seenMarks.markUnseen(next, token)
        }
        feed.applySeen(next)
    }

    private fun tokensForStoryId(cur: TrendingUi, id: String): List<String> {
        val out = LinkedHashSet<String>()
        out.add(id)
        val meta = cur.ghRepoMeta[id]
        if (meta != null) {
            out.addAll(meta.aliasIds)
            out.add(canonicalSeenToken(meta.canonicalKey))
        } else {
            val story = cur.feed?.shown?.firstOrNull { it.id == id }
            if (story != null) {
                canonicalRepoKey(story)?.let { out.add(canonicalSeenToken(it)) }
            }
        }
        return out.toList()
    }

    /** Clears every mark and returns them, so the screen can offer undo. */
    fun clearSeen(): List<String> {
        val (before, next) = seenMarks.clear(_ui.value.seen)
        feed.applySeen(next)
        return before
    }

    fun restoreSeen(marks: List<String>) = feed.applySeen(seenMarks.restore(marks))

    fun refresh() = feed.refresh()
}
