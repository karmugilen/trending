package app.karmugil.trending

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.karmugil.trending.core.FeedOptions
import app.karmugil.trending.core.GhQuery
import app.karmugil.trending.core.SpikesInput
import app.karmugil.trending.core.SpikesRequest
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.FeedCache
import app.karmugil.trending.data.FeedClient
import app.karmugil.trending.data.HttpStatusException
import app.karmugil.trending.data.Settings
import app.karmugil.trending.data.SettingsStore
import app.karmugil.trending.data.WorldFeed
import app.karmugil.trending.data.WorldFeedClient
import app.karmugil.trending.logic.BucketWindow
import app.karmugil.trending.logic.Feed
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.Slots
import app.karmugil.trending.logic.SpikesSource
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.SpikesWordTrend
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.Topic
import app.karmugil.trending.logic.addInterest
import app.karmugil.trending.logic.briefingItemCount
import app.karmugil.trending.logic.briefingSinceSec
import app.karmugil.trending.logic.normalizeHours
import app.karmugil.trending.logic.removeInterest
import app.karmugil.trending.logic.shouldOpenRadarOnLaunch
import app.karmugil.trending.notify.AlertCenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

data class TrendingUi(
    val source: Source,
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
    val ghOfficial: Boolean = false,
    /** Merged HN + Trending + New Repos, ranked by recent spike strength. */
    val spikes: Boolean = false,
    /** On Spikes: story list vs trending/repeated words. */
    val spikesView: SpikesView = SpikesView.STORIES,
    /** Ranked words with up/down moves for the Spikes Words board. */
    val spikesWordTrends: List<SpikesWordTrend> = emptyList(),
    /** Spikes only: keep posts created within this many hours (6 / 12 / 24). */
    val spikesCreatedWithin: Int = 24,
    /** Spikes only: All / HN / Trending / New. */
    val spikesSource: SpikesSource = SpikesSource.ALL,
    /** Wikipedia World tab (In the news + Most read). */
    val world: Boolean = false,
    /** Cached World feed when [world] is on; independent of Rust slots. */
    val worldFeed: WorldFeed? = null,
) {
    /** Anything beyond the plain list is narrowing it. */
    val narrowed: Boolean get() = filter != Filter.ALL || topic.isNotEmpty() || lang.isNotEmpty()
}

/**
 * Switching sources and windows never waits on the network:
 * - Hacker News is one 24h download. Every shorter window is cut from it in Rust.
 * - GitHub's list is a top 40 per window, so each window has its own download.
 *   They are fetched in the background, and until one lands, a wider window
 *   stands in as a preview.
 * - Every slot is also on disk, so even a cold start switches instantly.
 */
class TrendingViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = SettingsStore.get(app)
    private val client = FeedClient.shared
    private val cache = FeedCache(app)
    private val alerts = AlertCenter.get(app)
    private var generation = 0
    private var loadJob: Job? = null
    private var loadingSlot: String? = null
    private var tickJob: Job? = null
    private var prefetchJob: Job? = null
    private val threads = HashMap<String, Pair<Long, List<Story>>>()

    /**
     * Per-tab time window, list and filters so switching Hacker News / Trending / New Repos / Spikes
     * restores them. Saved in settings, so they also survive an app restart.
     */
    private val tabMemory: HashMap<String, TabMemory> = readTabs(settings.value.tabs)

    private val _ui = MutableStateFlow(initial())
    val ui: StateFlow<TrendingUi> = _ui.asStateFlow()

    private val _briefing = MutableStateFlow<app.karmugil.trending.logic.Briefing?>(null)
    val briefing: StateFlow<app.karmugil.trending.logic.Briefing?> = _briefing.asStateFlow()

    /** Last Spikes Words order (lowercase), used to show rank up/down between refreshes. */
    private var lastSpikesWordOrder: List<String> = emptyList()

    fun loadBriefing(overrideSinceSec: Long? = null) {
        val s = settings.value
        val nowSec = System.currentTimeMillis() / 1000L
        val hnSlot = Slots.key(Source.HN, 24)
        val ghSlot = Slots.key(Source.GH, 24, s.ghOfficial)
        val since = overrideSinceSec ?: s.lastBriefingSeenSec
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = TrendingCore.briefing(
                    sinceSec = since,
                    nowSec = nowSec,
                    hnSlot = hnSlot,
                    ghSlot = ghSlot,
                    stackDependencies = s.stackDependencies,
                    interests = s.interests,
                    sensitivity = s.sensitivity,
                )
                _briefing.value = result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TrendingViewModel", "could not build the briefing", e)
            }
        }
    }

    fun markBriefingCaughtUp() {
        val nowSec = System.currentTimeMillis() / 1000L
        settings.update { it.copy(lastBriefingSeenSec = nowSec, lastFeedVisitSec = nowSec) }
        val briefingIds = _briefing.value?.let { b ->
            (b.affectsYou + b.brokeOut + b.crossSource + b.forYou).map { it.id }
        } ?: emptyList()
        if (briefingIds.isNotEmpty()) {
            val current = _ui.value.seen
            val next = (briefingIds + current).distinct().take(300)
            setSeen(next)
        }
        loadBriefing(overrideSinceSec = nowSec)
    }

    /**
     * Load the briefing for launch and decide whether Radar should open first.
     * Call once per Activity instance after onboarding.
     */
    suspend fun offerRadarOnLaunch(): Boolean {
        val s = settings.value
        if (!s.onboarded) return false
        val nowSec = System.currentTimeMillis() / 1000L
        val since = briefingSinceSec(s.lastFeedVisitSec, s.lastBriefingSeenSec)
        val hnSlot = Slots.key(Source.HN, 24)
        val ghSlot = Slots.key(Source.GH, 24, s.ghOfficial)
        return try {
            val result = withContext(Dispatchers.IO) {
                TrendingCore.briefing(
                    sinceSec = since,
                    nowSec = nowSec,
                    hnSlot = hnSlot,
                    ghSlot = ghSlot,
                    stackDependencies = s.stackDependencies,
                    interests = s.interests,
                    sensitivity = s.sensitivity,
                )
            }
            _briefing.value = result
            shouldOpenRadarOnLaunch(
                onboarded = s.onboarded,
                lastFeedVisitSec = s.lastFeedVisitSec,
                itemCount = briefingItemCount(result),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TrendingViewModel", "could not offer radar on launch", e)
            false
        }
    }

    /** Persist "last looked" when the user leaves the feed / app. */
    fun recordFeedVisit() {
        if (!settings.value.onboarded) return
        val nowSec = System.currentTimeMillis() / 1000L
        settings.update { it.copy(lastFeedVisitSec = nowSec) }
    }

    fun addInterestKeyword(word: String) {
        settings.update {
            it.copy(interests = addInterest(it.interests, word))
        }
    }

    fun removeInterestKeyword(word: String) {
        settings.update {
            it.copy(interests = removeInterest(it.interests, word))
        }
    }

    init {
        viewModelScope.launch {
            // Spam hiding, interests and sensitivity change the rows, not the data.
            settings.flow.map { Triple(it.hideSpam, it.interests, it.sensitivity) }
                .distinctUntilChanged().drop(1).collect { render() }
        }
        viewModelScope.launch {
            // If the user hides the current top tab in Settings, jump to the first enabled one.
            settings.flow
                .map { s -> listOf(s.showWorld, s.showHn, s.showTrending, s.showNew, s.showSpikes) }
                .distinctUntilChanged()
                .drop(1)
                .collect { ensureVisibleTab() }
        }
        viewModelScope.launch {
            // Current view first, so it draws as soon as possible.
            withContext(Dispatchers.IO) {
                cache.prune(Slots.ALL_UI)
                cache.restoreHistory()
                if (_ui.value.world) {
                    restoreWorldCache()
                } else {
                    cache.restore(Slots.key(_ui.value.source, _ui.value.hours, _ui.value.ghOfficial))
                }
            }
            render(loading = needsNetwork(FRESH_SEC))
            withContext(Dispatchers.IO) {
                Slots.ALL_UI.filter { it != Slots.WORLD }.forEach { cache.restore(it) }
                if (!_ui.value.world) restoreWorldCache()
            }
            render()
            if (needsNetwork(FRESH_SEC)) refresh() else prefetch()
        }
    }

    private fun restoreWorldCache() {
        val raw = cache.loadRaw(Slots.WORLD) ?: return
        val feed = WorldFeedClient.parseCached(raw) ?: return
        _ui.value = _ui.value.copy(worldFeed = feed)
    }

    /** Called while the screen is visible. Keeps ages fresh and the feed current. */
    fun onStart() {
        if (tickJob?.isActive == true) return
        tickJob = viewModelScope.launch {
            while (isActive) {
                delay(TICK_MS)
                tick()
            }
        }
        // Coming back to the app after a while refreshes old data.
        if (needsNetwork(AUTO_REFRESH_SEC)) refresh()
    }

    /** Called when the screen is hidden. No polling in the background; the worker does that. */
    fun onStop() {
        tickJob?.cancel()
        tickJob = null
        prefetchJob?.cancel()
        recordFeedVisit()
    }

    fun selectSource(source: Source) {
        selectFeedTab(source, source == Source.GH && _ui.value.ghOfficial)
    }

    /** Open the Spikes tab: all three feeds merged, ranked by recent spike. */
    fun selectSpikes() {
        selectFeedTab(Source.HN, ghOfficial = false, spikes = true, world = false)
    }

    /** Open the Wikipedia World tab (In the news + Most read). */
    fun selectWorld() {
        selectFeedTab(Source.HN, ghOfficial = false, spikes = false, world = true)
    }

    /** If the active top tab is hidden in Settings, open the first enabled tab. */
    fun ensureVisibleTab(s: Settings = settings.value) {
        val cur = _ui.value
        if (s.showsFeed(world = cur.world, spikes = cur.spikes, source = cur.source, ghOfficial = cur.ghOfficial)) {
            return
        }
        when {
            s.showWorld -> selectWorld()
            s.showHn -> selectFeedTab(Source.HN, ghOfficial = false, spikes = false, world = false)
            s.showTrending -> selectFeedTab(Source.GH, ghOfficial = true, spikes = false, world = false)
            s.showNew -> selectFeedTab(Source.GH, ghOfficial = false, spikes = false, world = false)
            s.showSpikes -> selectSpikes()
        }
    }

    /**
     * Switch the top feed tab (World / Hacker News / Trending / New Repos / Spikes).
     * Remembers hours, mode, filters, topic, and language for each tab
     * and restores them when you come back.
     */
    fun selectFeedTab(
        source: Source,
        ghOfficial: Boolean,
        spikes: Boolean = false,
        world: Boolean = false,
    ) {
        val official = !spikes && !world && source == Source.GH && ghOfficial
        val cur = _ui.value
        val fromKey = tabKey(cur.source, cur.ghOfficial, cur.spikes, cur.world)
        val toKey = tabKey(source, official, spikes, world)
        if (fromKey == toKey) return

        tabMemory[fromKey] = TabMemory(
            hours = cur.hours,
            mode = cur.mode,
            filter = cur.filter,
            topic = cur.topic,
            lang = cur.lang,
            spikesView = cur.spikesView,
            spikesCreatedWithin = cur.spikesCreatedWithin,
            spikesSource = cur.spikesSource,
        )
        saveTabs()

        val saved = tabMemory[toKey]
        val spikesCreatedWithin = if (spikes) {
            normalizeSpikesCreatedWithin(saved?.spikesCreatedWithin ?: cur.spikesCreatedWithin)
        } else {
            cur.spikesCreatedWithin
        }
        val hours = when {
            world -> cur.hours
            spikes -> spikesCreatedWithin
            else -> normalizeTabHours(official, saved?.hours ?: cur.hours)
        }
        val mode = when {
            world -> cur.mode
            spikes -> Mode.RISING
            else -> saved?.mode ?: cur.mode
        }
        val filter = when {
            world -> Filter.ALL
            spikes -> saved?.filter ?: Filter.ALL
            else -> normalizeTabFilter(official, saved?.filter ?: cur.filter)
        }
        val topic = if (world) "" else saved?.topic.orEmpty()
        val lang = if (!spikes && !world && source == Source.GH) saved?.lang.orEmpty() else ""
        val spikesView = if (spikes) saved?.spikesView ?: SpikesView.STORIES else SpikesView.STORIES
        val spikesSource = if (spikes) saved?.spikesSource ?: SpikesSource.ALL else SpikesSource.ALL

        when {
            world -> settings.update { it.copy(world = true, spikes = false) }
            spikes -> settings.update {
                it.copy(hours = hours, mode = Mode.RISING, spikes = true, world = false)
            }
            else -> settings.update {
                it.copy(
                    source = source,
                    ghOfficial = official,
                    hours = hours,
                    mode = mode,
                    spikes = false,
                    world = false,
                )
            }
        }
        _ui.value = cur.copy(
            source = if (spikes || world) cur.source else source,
            ghOfficial = if (spikes || world) cur.ghOfficial else official,
            spikes = spikes,
            world = world,
            hours = hours,
            mode = mode,
            filter = filter,
            topic = topic,
            lang = lang,
            spikesView = spikesView,
            spikesCreatedWithin = spikesCreatedWithin,
            spikesSource = spikesSource,
            trouble = null,
            olderLoading = false,
            limit = PAGE,
            query = if (world) "" else cur.query,
        )
        switched()
    }

    fun selectSpikesView(view: SpikesView) {
        if (!_ui.value.spikes || view == _ui.value.spikesView) return
        _ui.value = _ui.value.copy(spikesView = view)
        rememberCurrentTab()
    }

    /** Spikes: only posts created within the last 6 / 12 / 24 hours. */
    fun selectSpikesCreatedWithin(hours: Int) {
        if (!_ui.value.spikes) return
        val next = normalizeSpikesCreatedWithin(hours)
        if (next == _ui.value.spikesCreatedWithin) return
        lastSpikesWordOrder = emptyList()
        settings.update { it.copy(hours = next) }
        _ui.value = _ui.value.copy(
            spikesCreatedWithin = next,
            hours = next,
            trouble = null,
            olderLoading = false,
            limit = PAGE,
        )
        rememberCurrentTab()
        switched()
    }

    /** Spikes: All / HN / Trending / New source filter. */
    fun selectSpikesSource(source: SpikesSource) {
        if (!_ui.value.spikes || source == _ui.value.spikesSource) return
        _ui.value = _ui.value.copy(spikesSource = source, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    /** Filter spikes stories by [word] and show the story list. */
    fun pickSpikesWord(word: String) {
        if (!_ui.value.spikes || word.isEmpty()) return
        _ui.value = _ui.value.copy(topic = word, spikesView = SpikesView.STORIES, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    fun selectMode(mode: Mode) {
        if (mode == _ui.value.mode) return
        settings.update { it.copy(mode = mode) }
        _ui.value = _ui.value.copy(mode = mode, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    fun selectHours(hours: Int) {
        if (hours != 1 && hours != 6 && hours != 12 && hours != 24) return
        val next = normalizeHours(hours)
        if (next == _ui.value.hours) return
        settings.update { it.copy(hours = next) }
        // Word ranks are not comparable across windows.
        if (_ui.value.spikes) lastSpikesWordOrder = emptyList()
        _ui.value = _ui.value.copy(hours = next, trouble = null, olderLoading = false, limit = PAGE)
        rememberCurrentTab()
        switched()
    }

    fun selectGhOfficial(official: Boolean) {
        selectFeedTab(Source.GH, official)
    }

    fun setQuery(query: String) {
        if (query == _ui.value.query) return
        _ui.value = _ui.value.copy(query = query, limit = PAGE)
        render()
    }

    fun selectFilter(filter: Filter) {
        if (filter == _ui.value.filter) return
        _ui.value = _ui.value.copy(filter = filter, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    /** Tapping the chip in use clears it. */
    fun toggleTopic(word: String) {
        _ui.value = _ui.value.copy(topic = if (_ui.value.topic == word) "" else word, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    fun toggleLang(name: String) {
        _ui.value = _ui.value.copy(lang = if (_ui.value.lang == name) "" else name, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    fun clearNarrowing() {
        _ui.value = _ui.value.copy(filter = Filter.ALL, topic = "", lang = "", limit = PAGE)
        rememberCurrentTab()
        render()
    }

    /**
     * Hacker News threads about [story]'s link, best first. For a GitHub repo
     * that is every thread linking into it. Answers are kept for a while.
     */
    suspend fun discussions(story: Story): List<Story> {
        val now = nowSec()
        threads[story.id]?.let { (at, list) -> if (now - at < THREADS_TTL_SEC) return list }
        val list = withContext(Dispatchers.IO) {
            val body = client.fetch(TrendingCore.discussUrl(story.url))
            TrendingCore.discussions(body, story.id)
        }
        threads[story.id] = now to list
        return list
    }

    fun showMore() {
        _ui.value = _ui.value.copy(limit = _ui.value.limit + PAGE)
        render()
    }

    fun markSeen(id: String) {
        val current = _ui.value.seen
        if (id in current) return
        setSeen((listOf(id) + current).take(200))
    }

    fun markUnseen(id: String) {
        setSeen(_ui.value.seen - id)
    }

    /** Clears every mark and returns them, so the screen can offer undo. */
    fun clearSeen(): List<String> {
        val before = _ui.value.seen
        setSeen(emptyList())
        return before
    }

    fun restoreSeen(marks: List<String>) = setSeen(marks)

    private fun setSeen(next: List<String>) {
        settings.update { it.copy(seen = next) }
        _ui.value = _ui.value.copy(seen = next)
        // Unread counts and the unread filter follow the marks.
        render()
    }

    /** Download what is on screen again, keeping the current rows until the new ones land. */
    fun refresh() = refresh(force = true)

    private fun refresh(force: Boolean) {
        val cur = _ui.value
        if (cur.world) {
            refreshWorld(force)
            return
        }
        if (cur.spikes) {
            refreshSpikes(force)
            return
        }
        val source = cur.source
        val hours = cur.hours
        val slot = Slots.key(source, hours, cur.ghOfficial)
        // Hacker News windows share one download; let a running one finish.
        if (!force && loadJob?.isActive == true && loadingSlot == slot) return
        loadJob?.cancel()
        val gen = ++generation
        loadingSlot = slot
        loadJob = viewModelScope.launch {
            render(loading = true, trouble = null, older = false)
            try {
                download(source, hours) { gen == generation }
                if (gen != generation) return@launch
                render(loading = false, trouble = null, older = false)
                afterDownload(slot)
                prefetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                render(loading = false, trouble = troubleFor(source, e), older = false)
            }
        }
    }

    private fun refreshWorld(force: Boolean) {
        if (!force && loadJob?.isActive == true && loadingSlot == Slots.WORLD) return
        val cached = _ui.value.worldFeed
        if (!force && cached != null && nowSec() - cached.fetched <= FRESH_SEC) {
            render(loading = false, trouble = null, older = false)
            return
        }
        loadJob?.cancel()
        val gen = ++generation
        loadingSlot = Slots.WORLD
        loadJob = viewModelScope.launch {
            render(loading = true, trouble = null, older = false)
            try {
                val now = nowSec()
                val raw = withContext(Dispatchers.IO) { WorldFeedClient.fetchRaw(client, now) }
                if (gen != generation) return@launch
                val feed = WorldFeedClient.parse(raw, now)
                withContext(Dispatchers.IO) {
                    cache.saveRaw(Slots.WORLD, WorldFeedClient.wrapForCache(raw, now))
                }
                if (gen != generation) return@launch
                _ui.value = _ui.value.copy(worldFeed = feed)
                render(loading = false, trouble = null, older = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                val msg = when {
                    e is HttpStatusException -> "Wikipedia is unavailable (HTTP ${e.code})."
                    else -> "Could not reach Wikipedia. Check your connection."
                }
                render(loading = false, trouble = msg, older = false)
            }
        }
    }

    /** Pull HN + Official Trending + New Repos so the Spikes merge is complete. */
    private fun refreshSpikes(force: Boolean) {
        val cur = _ui.value
        val plan = Slots.spikes(cur.spikesCreatedWithin)
        if (!force && loadJob?.isActive == true && loadingSlot == "spikes") return
        loadJob?.cancel()
        val gen = ++generation
        loadingSlot = "spikes"
        loadJob = viewModelScope.launch {
            render(loading = true, trouble = null, older = false)
            var lastError: Exception? = null
            suspend fun one(source: Source, hours: Int, official: Boolean) {
                if (gen != generation) return
                val slot = Slots.key(source, hours, official)
                if (!force && !slotNeedsNetwork(source, hours, FRESH_SEC, official = official)) return
                try {
                    download(source, hours, official = official, onScreen = { gen == generation })
                    afterDownload(slot)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                }
            }
            try {
                for (slot in plan.fetches) one(slot.source, slot.hours, slot.official)
                if (gen != generation) return@launch
                render(loading = false, trouble = lastError?.let { troubleFor(Source.HN, it) }, older = false)
                prefetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                render(loading = false, trouble = troubleFor(Source.HN, e), older = false)
            }
        }
    }

    /** Show the new choice at once from memory, then top it up from the network if needed. */
    private fun switched() {
        val slot = Slots.key(_ui.value.source, _ui.value.hours, _ui.value.ghOfficial)
        val busy = loadJob?.isActive == true && loadingSlot == slot
        render(loading = busy || needsNetwork(FRESH_SEC), trouble = null, older = false)
        if (needsNetwork(FRESH_SEC)) refresh(force = false)
    }

    /**
     * Fill every other slot quietly, so the next switch is instant too. GitHub
     * search allows 10 requests a minute, so these are spaced out.
     */
    private fun prefetch() {
        if (prefetchJob?.isActive == true) return
        prefetchJob = viewModelScope.launch {
            for ((source, hours, official) in Slots.PREFETCH) {
                val slot = Slots.key(source, hours, official)
                if (slot == loadingSlot && loadJob?.isActive == true) continue
                if (!slotNeedsNetwork(source, hours, PREFETCH_MAX_AGE_SEC, official)) continue
                try {
                    download(source, hours, official = official, onScreen = { false })
                    afterDownload(slot)
                    val ui = _ui.value
                    if (ui.spikes || Slots.key(ui.source, ui.hours, ui.ghOfficial) == slot) render()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A background fill failing is fine; the user's own refresh will say why.
                }
                delay(PREFETCH_GAP_MS)
            }
        }
    }

    private suspend fun download(
        source: Source,
        hours: Int,
        official: Boolean = settings.value.ghOfficial,
        onScreen: () -> Boolean,
    ) {
        val slot = Slots.key(source, hours, official)
        val origin = TrendingCore.window(nowSec(), Slots.fetchHours(source, hours)).origin
        if (source == Source.GH) {
            val url = if (official) {
                "https://github.com/trending?since=${Slots.officialSince(hours)}"
            } else {
                TrendingCore.ghUrl(GhQuery.NEW_REPOS, origin)
            }
            val page = client.fetch(url)
            withContext(Dispatchers.Default) {
                TrendingCore.ingest(slot, Source.GH, origin, nowSec(), page, append = false)
            }
            return
        }
        val page0 = client.fetch(TrendingCore.hnUrl(origin))
        var chunk = withContext(Dispatchers.Default) {
            TrendingCore.ingest(slot, Source.HN, origin, nowSec(), page0, append = false)
        }
        // Algolia answers at most 1000 hits per query. A full page means older
        // stories are missing, so ask again for the ones before the oldest seen.
        var more = chunk.count >= HN_PAGE && chunk.oldest > origin
        if (onScreen()) render(loading = false, trouble = null, older = more)
        var rounds = 0
        while (more && rounds < HN_MAX_EXTRA_PAGES) {
            val before = chunk.oldest
            val page = try {
                client.fetch(TrendingCore.hnUrl(origin, before))
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                break // The newest rows are enough to draw.
            }
            chunk = withContext(Dispatchers.Default) {
                TrendingCore.ingest(slot, Source.HN, origin, nowSec(), page, append = true)
            }
            rounds++
            more = chunk.count >= HN_PAGE && chunk.oldest in (origin + 1) until before
            if (onScreen()) render(loading = false, trouble = null, older = more)
        }
    }

    /** Disk cache and alert check run outside the load job so a new refresh cannot cut them off. */
    private fun afterDownload(slot: String) {
        viewModelScope.launch(Dispatchers.IO) {
            cache.save(slot)
            cache.saveHistory()
            alerts.check(listOf(slot))
            try {
                app.karmugil.trending.widget.BreakoutWidgetProvider.refreshAll(getApplication())
            } catch (_: Exception) {
                // Home-screen widget update is best-effort.
            }
        }
    }

    private fun needsNetwork(maxAgeSec: Long): Boolean {
        val cur = _ui.value
        if (cur.world) {
            val feed = cur.worldFeed ?: return true
            return nowSec() - feed.fetched > maxAgeSec
        }
        if (cur.spikes) {
            return Slots.spikes(cur.spikesCreatedWithin).fetches
                .any { slotNeedsNetwork(it.source, it.hours, maxAgeSec, official = it.official) }
        }
        return slotNeedsNetwork(cur.source, cur.hours, maxAgeSec, official = cur.ghOfficial)
    }

    /** True when the slot is missing, from an older window, or older than [maxAgeSec]. */
    private fun slotNeedsNetwork(
        source: Source,
        hours: Int,
        maxAgeSec: Long,
        official: Boolean = settings.value.ghOfficial,
    ): Boolean {
        val info = TrendingCore.slotInfo(Slots.key(source, hours, official)) ?: return true
        val now = nowSec()
        return info.origin != TrendingCore.window(now, Slots.fetchHours(source, hours)).origin ||
            now - info.fetched > maxAgeSec
    }

    private fun tick() {
        if (loadJob?.isActive == true) {
            _ui.value = _ui.value.copy(nowSec = nowSec())
            return
        }
        if (needsNetwork(AUTO_REFRESH_SEC)) refresh(force = false) else render()
    }

    private fun troubleFor(source: Source, e: Exception): String {
        val base = TrendingCore.troubleMessage(source, (e as? HttpStatusException)?.code)
        val wait = (e as? HttpStatusException)?.retryAfterSec
        return if (wait != null && wait in 1..3600 && "Try again" !in base) "$base Try again in ${wait}s." else base
    }

    private fun render(
        loading: Boolean = _ui.value.loading,
        trouble: String? = _ui.value.trouble,
        older: Boolean = _ui.value.olderLoading,
    ) {
        val cur = _ui.value
        val now = nowSec()
        val s = settings.value
        val options = FeedOptions(
            hideSpam = s.hideSpam,
            interests = s.interests,
            sensitivity = s.sensitivity,
            query = cur.query,
            limit = cur.limit,
            topic = cur.topic,
            lang = cur.lang,
            only = cur.filter.flags,
            seen = cur.seen,
            unreadOnly = cur.filter == Filter.UNREAD,
        )
        val feed = when {
            cur.world -> null
            cur.spikes -> spikesFeed(cur, now, options)
            else -> TrendingCore.feed(Slots.key(cur.source, cur.hours, cur.ghOfficial), cur.mode, cur.hours, now, options)
                ?: previewFor(cur, now, options)
        }
        val wordTrends = if (cur.spikes) {
            rankSpikesWords(feed?.topics.orEmpty())
        } else {
            lastSpikesWordOrder = emptyList()
            emptyList()
        }
        _ui.value = cur.copy(
            nowSec = now,
            window = TrendingCore.window(now, cur.hours),
            loading = loading,
            trouble = trouble,
            olderLoading = older,
            feed = feed,
            spikesWordTrends = wordTrends,
        )
        if (!cur.world) loadBriefing()
    }

    /** Compare current topic order to the last snapshot and attach up/down moves. */
    private fun rankSpikesWords(topics: List<Topic>): List<SpikesWordTrend> {
        val previous = lastSpikesWordOrder
            .withIndex()
            .associate { (i, word) -> word to (i + 1) }
        val trends = topics.mapIndexed { i, topic ->
            val rank = i + 1
            val key = topic.word.lowercase()
            val prev = previous[key]
            val move = when {
                prev == null -> null
                else -> prev - rank // climbed if previous place was worse (higher number)
            }
            SpikesWordTrend(topic = topic, rank = rank, move = move)
        }
        lastSpikesWordOrder = topics.map { it.word.lowercase() }
        return trends
    }

    /**
     * Hacker News + Official Trending + New Repos, merged and ranked in the core.
     * A missing exact slot falls back to a wider download of the same feed.
     */
    private fun spikesFeed(cur: TrendingUi, now: Long, options: FeedOptions): Feed? {
        val plan = Slots.spikes(cur.spikesCreatedWithin)
        val request = SpikesRequest(
            hn = SpikesInput(plan.hn.slots, plan.hn.hours),
            trending = SpikesInput(plan.trending.slots, plan.trending.hours),
            newRepos = SpikesInput(plan.newRepos.slots, plan.newRepos.hours),
            createdWithin = plan.createdWithin,
            source = cur.spikesSource,
        )
        return TrendingCore.spikes(request, now, options)
    }

    /** A wider GitHub window cut down to this one, shown while the exact list loads. */
    private fun previewFor(cur: TrendingUi, now: Long, options: FeedOptions): Feed? {
        if (cur.source != Source.GH) return null
        return Slots.previewKeys(cur.hours, cur.ghOfficial)
            .firstNotNullOfOrNull { TrendingCore.feed(it, cur.mode, cur.hours, now, options) }
    }

    private fun initial(): TrendingUi {
        val now = nowSec()
        val s = settings.value
        // Spikes and World are mutually exclusive top tabs; World wins only when spikes is off.
        // Hidden tabs from Settings are skipped so cold start never lands on a disabled feed.
        var world = s.world && !s.spikes && s.showWorld
        var spikes = s.spikes && !world && s.showSpikes
        var source = s.source
        var ghOfficial = s.ghOfficial
        if (!s.showsFeed(world = world, spikes = spikes, source = source, ghOfficial = ghOfficial)) {
            when {
                s.showWorld -> {
                    world = true
                    spikes = false
                    source = Source.HN
                    ghOfficial = false
                }
                s.showHn -> {
                    world = false
                    spikes = false
                    source = Source.HN
                    ghOfficial = false
                }
                s.showTrending -> {
                    world = false
                    spikes = false
                    source = Source.GH
                    ghOfficial = true
                }
                s.showNew -> {
                    world = false
                    spikes = false
                    source = Source.GH
                    ghOfficial = false
                }
                s.showSpikes -> {
                    world = false
                    spikes = true
                    source = Source.HN
                    ghOfficial = false
                }
            }
        }
        val hours = if (spikes) normalizeSpikesCreatedWithin(s.hours) else s.hours
        val mode = if (spikes) Mode.RISING else s.mode
        val official = !spikes && !world && source == Source.GH && ghOfficial
        val saved = tabMemory[tabKey(source, ghOfficial, spikes, world)]
        return TrendingUi(
            source = source,
            mode = mode,
            hours = hours,
            seen = s.seen,
            loading = true,
            trouble = null,
            olderLoading = false,
            feed = null,
            window = TrendingCore.window(now, hours),
            nowSec = now,
            query = "",
            limit = PAGE,
            ghOfficial = ghOfficial,
            spikes = spikes,
            world = world,
            worldFeed = null,
            spikesCreatedWithin = if (spikes) hours else saved?.spikesCreatedWithin ?: 24,
            filter = if (spikes || world) Filter.ALL else normalizeTabFilter(official, saved?.filter ?: Filter.ALL),
            lang = if (!spikes && !world && source == Source.GH) saved?.lang.orEmpty() else "",
            spikesView = if (spikes) saved?.spikesView ?: SpikesView.STORIES else SpikesView.STORIES,
            spikesSource = if (spikes) saved?.spikesSource ?: SpikesSource.ALL else SpikesSource.ALL,
        )
    }

    private fun saveTabs() {
        val json = writeTabs(tabMemory)
        if (json != settings.value.tabs) settings.update { it.copy(tabs = json) }
    }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    private fun rememberCurrentTab() {
        val cur = _ui.value
        tabMemory[tabKey(cur.source, cur.ghOfficial, cur.spikes, cur.world)] = TabMemory(
            hours = cur.hours,
            mode = cur.mode,
            filter = cur.filter,
            topic = cur.topic,
            lang = cur.lang,
            spikesView = cur.spikesView,
            spikesCreatedWithin = cur.spikesCreatedWithin,
            spikesSource = cur.spikesSource,
        )
        saveTabs()
    }

    private companion object {
        const val TICK_MS = 30_000L
        /** Switching to a slot within this many seconds of its download reuses it as is. */
        const val FRESH_SEC = 3 * 60L
        /** While visible, refresh rows older than this. */
        const val AUTO_REFRESH_SEC = 5 * 60L
        /** Background fills skip slots younger than this. */
        const val PREFETCH_MAX_AGE_SEC = 10 * 60L
        const val PREFETCH_GAP_MS = 1_500L
        const val HN_PAGE = 1000
        const val HN_MAX_EXTRA_PAGES = 3
        const val PAGE = 30
        const val THREADS_TTL_SEC = 10 * 60L

        fun tabKey(
            source: Source,
            ghOfficial: Boolean,
            spikes: Boolean = false,
            world: Boolean = false,
        ): String = when {
            world -> "world"
            spikes -> "spikes"
            source == Source.HN -> "hn"
            ghOfficial -> "gh:trending"
            else -> "gh:new"
        }

        fun normalizeTabHours(ghOfficial: Boolean, hours: Int): Int {
            val normalized = normalizeHours(hours)
            return if (ghOfficial && normalized == 12) 1 else normalized
        }

        fun normalizeTabFilter(ghOfficial: Boolean, filter: Filter): Filter =
            if (ghOfficial && (filter == Filter.SECURITY || filter == Filter.RISING)) Filter.ALL
            else filter
    }
}

/** Saved controls for one feed tab. */
private data class TabMemory(
    val hours: Int,
    val mode: Mode,
    val filter: Filter,
    val topic: String,
    val lang: String,
    val spikesView: SpikesView = SpikesView.STORIES,
    val spikesCreatedWithin: Int = 24,
    val spikesSource: SpikesSource = SpikesSource.ALL,
)

private fun normalizeSpikesCreatedWithin(hours: Int): Int = Slots.spikesCreatedWithin(hours)

/** Topic is left out on purpose: topics change hour to hour, so an old one would hide everything. */
private fun writeTabs(tabs: Map<String, TabMemory>): String {
    val root = org.json.JSONObject()
    for ((key, t) in tabs) {
        root.put(
            key,
            org.json.JSONObject()
                .put("hours", t.hours)
                .put("mode", t.mode.key)
                .put("filter", t.filter.key)
                .put("lang", t.lang)
                .put("spikesView", t.spikesView.name)
                .put("spikesCreatedWithin", t.spikesCreatedWithin)
                .put("spikesSource", t.spikesSource.name),
        )
    }
    return root.toString()
}

private fun readTabs(json: String): HashMap<String, TabMemory> {
    val out = HashMap<String, TabMemory>()
    if (json.isBlank()) return out
    val root = runCatching { org.json.JSONObject(json) }.getOrNull() ?: return out
    for (key in root.keys()) {
        val o = root.optJSONObject(key) ?: continue
        out[key] = TabMemory(
            hours = normalizeHours(o.optInt("hours", 6)),
            mode = Mode.from(o.optString("mode")),
            filter = Filter.entries.firstOrNull { it.key == o.optString("filter") } ?: Filter.ALL,
            topic = "",
            lang = o.optString("lang"),
            spikesView = SpikesView.entries.firstOrNull { it.name == o.optString("spikesView") } ?: SpikesView.STORIES,
            spikesCreatedWithin = normalizeSpikesCreatedWithin(o.optInt("spikesCreatedWithin", 24)),
            spikesSource = SpikesSource.entries.firstOrNull { it.name == o.optString("spikesSource") } ?: SpikesSource.ALL,
        )
    }
    return out
}
