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
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.SpikesSource
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.SpikesWordTrend
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.addMute
import app.karmugil.trending.logic.removeMute
import app.karmugil.trending.notify.AlertCenter
import app.karmugil.trending.session.BriefingGateway
import app.karmugil.trending.session.DefaultInterestEdits
import app.karmugil.trending.session.DefaultSeenMarks
import app.karmugil.trending.session.FeedSession
import app.karmugil.trending.session.InterestEdits
import app.karmugil.trending.session.RadarClockStore
import app.karmugil.trending.session.RadarClocks
import app.karmugil.trending.session.RadarSession
import app.karmugil.trending.session.SeenMarks
import app.karmugil.trending.session.TabMemoryStore
import app.karmugil.trending.widget.BreakoutWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    /** Last good feed for this source and window, kept on screen through refreshes and errors. */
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
    /** On Spikes: story list vs trending/repeated words. */
    val spikesView: SpikesView = SpikesView.STORIES,
    /** Ranked words with up/down moves for the Spikes Words board. */
    val spikesWordTrends: List<SpikesWordTrend> = emptyList(),
    /** Spikes only: keep posts created within this many hours (6 / 12 / 24). */
    val spikesCreatedWithin: Int = 24,
    /** Spikes only: All / HN / Trending / New. */
    val spikesSource: SpikesSource = SpikesSource.ALL,
    /** Cached World feed when [feedId] is World; independent of Rust slots. */
    val worldFeed: app.karmugil.trending.data.WorldFeed? = null,
) {
    /** Derived from [feedId] for Screen locality (avoid parallel boolean overlays). */
    val world: Boolean get() = feedId.isWorld
    val spikes: Boolean get() = feedId.isSpikes
    val source: Source get() = feedId.slotSource ?: Source.HN
    val ghOfficial: Boolean get() = feedId.slotOfficial

    /** Anything beyond the plain list is narrowing it. */
    val narrowed: Boolean get() = filter != Filter.ALL || topic.isNotEmpty() || lang.isNotEmpty()
}

/**
 * Thin Compose adapter over deep session modules:
 * [FeedSession], [RadarSession], [InterestEdits], [SeenMarks].
 *
 * Switching sources and windows never waits on the network — see [FeedSession].
 */
class TrendingViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = SettingsStore.get(app)
    private val client = FeedClient.shared
    private val cache = FeedCache(app)
    private val alerts = AlertCenter.get(app)

    private val seenMarks: SeenMarks = DefaultSeenMarks
    private val interestEdits: InterestEdits = DefaultInterestEdits

    private val tabMemory = TabMemoryStore.read(settings.value.tabs)
    private val _ui = MutableStateFlow(FeedSession.coldStartUi(settings.value, tabMemory))
    val ui: StateFlow<TrendingUi> = _ui.asStateFlow()

    private val _briefing = MutableStateFlow<app.karmugil.trending.logic.Briefing?>(null)
    val briefing: StateFlow<app.karmugil.trending.logic.Briefing?> = _briefing.asStateFlow()

    private val _briefingLoading = MutableStateFlow(false)
    val briefingLoading: StateFlow<Boolean> = _briefingLoading.asStateFlow()

    @Volatile private var lastBriefingLoadedSec: Long = 0L
    @Volatile private var lastBriefingKey: RadarClocks? = null
    private var briefingGeneration: Int = 0

    private val radarClocks = object : RadarClockStore {
        override fun read(): RadarClocks {
            val s = settings.value
            return RadarClocks(
                onboarded = s.onboarded,
                lastFeedVisitSec = s.lastFeedVisitSec,
                lastBriefingSeenSec = s.lastBriefingSeenSec,
                stackDependencies = s.stackDependencies,
                interests = s.interests,
                sensitivity = s.sensitivity,
                ghOfficial = s.ghOfficial,
                muted = s.muted,
            )
        }

        override fun writeFeedVisit(nowSec: Long) {
            settings.update { it.copy(lastFeedVisitSec = nowSec) }
        }

        override fun writeCaughtUp(nowSec: Long) {
            settings.update { it.copy(lastBriefingSeenSec = nowSec, lastFeedVisitSec = nowSec) }
        }
    }

    private val briefingGateway = BriefingGateway { sinceSec, nowSec, hnSlot, ghSlot, stack, interests, sensitivity ->
        TrendingCore.briefing(
            sinceSec = sinceSec,
            nowSec = nowSec,
            hnSlot = hnSlot,
            ghSlot = ghSlot,
            stackDependencies = stack,
            interests = interests,
            sensitivity = sensitivity,
        )
    }

    private val radar = RadarSession(
        gateway = briefingGateway,
        clocks = radarClocks,
    )

    private val feed = FeedSession(
        settings = settings,
        client = client,
        cache = cache,
        alerts = alerts,
        scope = viewModelScope,
        ui = _ui,
        tabMemory = tabMemory,
        onAfterSlotDownload = { _ ->
            try {
                BreakoutWidgetProvider.refreshAll(getApplication())
            } catch (_: Exception) {
                // Home-screen widget update is best-effort.
            }
        },
        onRequestBriefing = { loadBriefing() },
    )

    init {
        feed.bootstrap()
    }

    fun loadBriefing(overrideSinceSec: Long? = null) {
        val gen = ++briefingGeneration
        val key = radarClocks.read()
        _briefingLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = radar.load(overrideSinceSec)
                if (gen == briefingGeneration) {
                    _briefing.value = result
                    lastBriefingLoadedSec = System.currentTimeMillis() / 1000L
                    lastBriefingKey = key
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TrendingViewModel", "could not build the briefing", e)
            } finally {
                if (gen == briefingGeneration) {
                    _briefingLoading.value = false
                }
            }
        }
    }

    /** Load briefing if none is loaded yet, if it is stale, or if Radar inputs changed. */
    fun ensureBriefingFresh() {
        val now = System.currentTimeMillis() / 1000L
        val key = radarClocks.read()
        val stale = _briefing.value == null ||
            (now - lastBriefingLoadedSec) >= BRIEFING_STALE_SEC ||
            lastBriefingKey != key
        if (stale && !_briefingLoading.value) {
            loadBriefing()
        }
    }

    /** Re-sync ViewModel state after a backup restore updates SettingsStore. */
    fun onBackupRestored(restored: Settings) {
        feed.applySeen(restored.seen)
        feed.ensureVisibleTab(restored)
        loadBriefing()
    }

    fun markBriefingCaughtUp() {
        val plan = radar.planCaughtUp(_briefing.value)
        radar.applyCaughtUp(plan)
        if (plan.briefingIds.isNotEmpty()) {
            val next = seenMarks.mergeBriefingIds(_ui.value.seen, plan.briefingIds)
            feed.applySeen(next)
        }
        loadBriefing(overrideSinceSec = plan.nowSec)
    }

    /**
     * Load the briefing for launch and decide whether Radar should open first.
     * Call once per Activity instance after onboarding.
     */
    suspend fun offerRadarOnLaunch(): Boolean {
        return try {
            val (result, open) = withContext(Dispatchers.IO) { radar.offerOnLaunch() }
            if (result != null) _briefing.value = result
            open
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TrendingViewModel", "could not offer radar on launch", e)
            false
        }
    }

    /** Persist "last looked" when the user leaves the feed / app. */
    fun recordFeedVisit() = radar.recordFeedVisit()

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

    fun selectSource(source: Source) = feed.selectSource(source)
    fun selectSpikes() = feed.selectSpikes()
    fun selectWorld() = feed.selectWorld()
    fun ensureVisibleTab(s: Settings = settings.value) = feed.ensureVisibleTab(s)
    fun selectFeed(feedId: FeedId) = feed.selectFeed(feedId)
    fun selectFeedTab(source: Source, ghOfficial: Boolean) = feed.selectFeedTab(source, ghOfficial)
    fun selectSpikesView(view: SpikesView) = feed.selectSpikesView(view)
    fun selectSpikesCreatedWithin(hours: Int) = feed.selectSpikesCreatedWithin(hours)
    fun selectSpikesSource(source: SpikesSource) = feed.selectSpikesSource(source)
    fun pickSpikesWord(word: String) = feed.pickSpikesWord(word)
    fun selectMode(mode: Mode) = feed.selectMode(mode)
    fun selectHours(hours: Int) = feed.selectHours(hours)
    fun selectGhOfficial(official: Boolean) = feed.selectGhOfficial(official)
    fun setQuery(query: String) = feed.setQuery(query)
    fun selectFilter(filter: Filter) = feed.selectFilter(filter)
    fun toggleTopic(word: String) = feed.toggleTopic(word)
    fun toggleLang(name: String) = feed.toggleLang(name)
    fun clearNarrowing() = feed.clearNarrowing()

    suspend fun discussions(story: Story): List<Story> = feed.discussions(story)

    fun showMore() = feed.showMore()

    fun markSeen(id: String) {
        val next = seenMarks.markSeen(_ui.value.seen, id) ?: return
        feed.applySeen(next)
    }

    fun markUnseen(id: String) {
        feed.applySeen(seenMarks.markUnseen(_ui.value.seen, id))
    }

    /** Clears every mark and returns them, so the screen can offer undo. */
    fun clearSeen(): List<String> {
        val (before, next) = seenMarks.clear(_ui.value.seen)
        feed.applySeen(next)
        return before
    }

    fun restoreSeen(marks: List<String>) = feed.applySeen(seenMarks.restore(marks))

    fun refresh() = feed.refresh()

    private companion object {
        const val BRIEFING_STALE_SEC = 180L
    }
}
