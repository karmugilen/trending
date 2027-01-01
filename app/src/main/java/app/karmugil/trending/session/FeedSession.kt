package app.karmugil.trending.session

import app.karmugil.trending.TrendingUi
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
import app.karmugil.trending.data.TrendshiftFeedClient
import app.karmugil.trending.data.TrendshiftPeriod
import app.karmugil.trending.data.WorldFeed
import app.karmugil.trending.data.WorldFeedClient
import app.karmugil.trending.logic.BucketWindow
import app.karmugil.trending.logic.Feed
import app.karmugil.trending.logic.FeedCatalog
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.FeedRefresh
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.GitHubSort
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.GitHubSourceTag
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Slots
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.SpikesSource
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.SpikesWordTrend
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.Topic
import app.karmugil.trending.logic.countSinceLastLooked
import app.karmugil.trending.logic.filterFeed
import app.karmugil.trending.logic.filterSinceLastLooked
import app.karmugil.trending.logic.filterWorldFeed
import app.karmugil.trending.logic.mergeGitHubFeeds
import app.karmugil.trending.logic.normalizeHours
import app.karmugil.trending.logic.normalizeMinForks
import app.karmugil.trending.logic.plainTroubleMessage
import app.karmugil.trending.notify.AlertCenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Feed session — depth for download, cache, prefetch, tab memory, and render
 * across the 2+1 feed structure:
 * - [FeedId.HN] (sorts Top / Rising / New / Spikes)
 * - [FeedId.GITHUB] (non-blocking merge of Trending, Trendshift, and New repos)
 * - [FeedId.WORLD] (optional Wikipedia feed)
 */
class FeedSession(
    private val settings: SettingsStore,
    private val client: FeedClient,
    private val cache: FeedCache,
    private val alerts: AlertCenter,
    private val scope: CoroutineScope,
    private val ui: MutableStateFlow<TrendingUi>,
    private val tabMemory: HashMap<String, TabMemory> = TabMemoryStore.read(settings.value.tabs),
    private val sinceLastLookSec: Long = settings.value.lastFeedVisitSec,
    private val onAfterSlotDownload: (slot: String) -> Unit = {},
    private val onCheckStackAdvisory: () -> Unit = {},
    private val isBatteryLow: () -> Boolean = { false },
) {
    private var generation = 0
    private var loadJob: Job? = null
    private var loadingSlot: String? = null
    private var tickJob: Job? = null
    private var prefetchJob: Job? = null
    private var warmJob: Job? = null
    private var renderJob: Job? = null
    private val renderSeq = AtomicInteger(0)
    private val renderMutex = Mutex()
    private val pendingStatus = PendingStatusGate()

    /** Each tab's last list, so switching back paints at once. Main thread only. */
    private val lastLists = HashMap<FeedId, RankedTab>()
    private val threads = object : LinkedHashMap<String, Pair<Long, List<Story>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<Story>>>?): Boolean =
            size > THREADS_MAX
    }
    @Volatile private var rawWorldFeed: WorldFeed? = null
    private val rawTrendshiftFeeds = ConcurrentHashMap<Int, Feed>()
    private val ghFailedSources = ConcurrentHashMap.newKeySet<GitHubSourceTag>()
    @Volatile private var listScrolledDown: Boolean = false
    @Volatile private var firstFrameDone: Boolean = false

    /** Last HN Spikes Words order (lowercase), used to show rank up/down between refreshes. */
    private var lastSpikesWordOrder: List<String> = emptyList()

    private data class SettingsBits(
        val hideSpam: Boolean,
        val interests: List<String>,
        val sensitivity: Int,
        val muted: List<String>,
        val showTrending: Boolean,
        val showTrendshift: Boolean,
        val showNew: Boolean,
    )

    fun bootstrap() {
        scope.launch {
            settings.flow
                .map {
                    SettingsBits(
                        hideSpam = it.hideSpam,
                        interests = it.interests,
                        sensitivity = it.sensitivity,
                        muted = it.muted,
                        showTrending = it.showTrending,
                        showTrendshift = it.showTrendshift,
                        showNew = it.showNew,
                    )
                }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    reconcileGitHubSourceFilter()
                    render()
                    if (ui.value.feedId == FeedId.GITHUB && needsNetwork(FRESH_SEC)) {
                        refresh(force = false)
                    }
                    onCheckStackAdvisory()
                }
        }
        scope.launch {
            settings.flow
                .map { it.stackDependencies to it.dismissedAdvisories }
                .distinctUntilChanged()
                .drop(1)
                .collect { onCheckStackAdvisory() }
        }
        scope.launch {
            settings.flow
                .map { s -> s.feedVisibility().flagList() }
                .distinctUntilChanged()
                .drop(1)
                .collect { ensureVisibleTab() }
        }
        scope.launch {
            // Phase 1: restore only the visible tab so the first frame can paint from cache.
            withContext(Dispatchers.IO) {
                when (ui.value.feedId.refresh) {
                    FeedRefresh.WORLD -> restoreWorldCache()
                    FeedRefresh.GITHUB -> restoreGitHubCache(ui.value.hours)
                    FeedRefresh.HN -> cache.restore(Slots.key(Source.HN, Slots.HN_FETCH_HOURS))
                }
            }
            renderNow(loading = needsNetwork(FRESH_SEC), trouble = null, older = false)
            firstFrameDone = true
            // Let Compose draw cached stories before history, alerts, network, or other tabs.
            yield()
            delay(1)

            withContext(Dispatchers.IO) {
                cache.restoreHistory()
                cache.prune(Slots.ALL_UI)
            }
            onCheckStackAdvisory()
            if (needsNetwork(FRESH_SEC)) refresh(force = false) else prefetch()
            scheduleWarmHiddenTabs()
        }
    }

    private fun restoreWorldCache() {
        val raw = cache.loadRaw(Slots.WORLD) ?: return
        val feed = WorldFeedClient.parseCached(raw) ?: return
        rawWorldFeed = feed
    }

    private fun restoreTrendshiftCache(hours: Int) {
        val periodHours = TrendshiftPeriod.normalizeHours(hours)
        val raw = cache.loadRaw(TrendshiftFeedClient.cacheSlot(periodHours)) ?: return
        val feed = TrendshiftFeedClient.parseCached(raw, periodHours) ?: return
        rawTrendshiftFeeds[periodHours] = feed
    }

    private fun restoreGitHubCache(hours: Int) {
        val periodHours = TrendshiftPeriod.normalizeHours(hours)
        cache.restore(Slots.key(Source.GH, periodHours, official = true))
        cache.restore(Slots.key(Source.GH, GH_NEW_REPOS_HOURS, official = false))
        restoreTrendshiftCache(periodHours)
    }

    fun onStart() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                tick()
            }
        }
        // Network waits for the cached first frame from bootstrap.
        if (firstFrameDone && needsNetwork(AUTO_REFRESH_SEC)) refresh(force = false)
    }

    fun onStop() {
        tickJob?.cancel()
        tickJob = null
        prefetchJob?.cancel()
        warmJob?.cancel()
        scope.launch(Dispatchers.IO) {
            cache.saveHistory(force = true)
        }
    }

    /** Drop discussion and HTTP conditional caches under memory pressure. */
    fun trimMemory() {
        synchronized(threads) { threads.clear() }
        lastLists.clear()
        client.trimMemory()
        // Keep the on-screen period; drop other Trendshift windows.
        val keepHours = TrendshiftPeriod.normalizeHours(ui.value.hours)
        val stale = rawTrendshiftFeeds.keys.filter { it != keepHours }
        stale.forEach { rawTrendshiftFeeds.remove(it) }
        if (ui.value.feedId.refresh != FeedRefresh.WORLD) {
            rawWorldFeed = null
        }
    }

    fun ensureVisibleTab(s: Settings = settings.value) {
        val cur = ui.value
        val next = FeedCatalog.resolveOrFallback(cur.feedId, s.feedVisibility())
        if (next != cur.feedId) {
            selectFeed(next)
        } else {
            reconcileGitHubSourceFilter(s)
        }
    }

    private fun reconcileGitHubSourceFilter(s: Settings = settings.value) {
        val cur = ui.value
        val nextSource = effectiveGitHubSource(cur.ghSource, s)
        if (nextSource != cur.ghSource) {
            settings.update { it.copy(ghSource = nextSource) }
            ui.update { it.copy(ghSource = nextSource) }
        }
    }

    /** Switch top feed tab (HN, GitHub, or optional World), remembering per-tab state. */
    fun selectFeed(feedId: FeedId) {
        val cur = ui.value
        if (cur.feedId == feedId) return

        tabMemory[cur.feedId.tabKey] = snapshotTab(cur)
        saveTabs()

        val s = settings.value
        rankedTabOf(cur, s)?.let { lastLists[cur.feedId] = it }
        val saved = tabMemory[feedId.tabKey]
        val isWorld = feedId.isWorld
        val isGithub = feedId.isGithub
        val hours = when {
            isWorld -> cur.hours
            isGithub -> TrendshiftPeriod.normalizeHours(saved?.hours ?: TrendshiftPeriod.DAILY.hours)
            else -> TabMemoryStore.normalizeTabHours(false, saved?.hours ?: cur.hours)
        }
        val mode = when {
            isWorld || isGithub -> cur.mode
            else -> saved?.mode ?: cur.mode
        }
        val filter = when {
            isWorld -> Filter.ALL
            else -> TabMemoryStore.normalizeTabFilter(isGithub, saved?.filter ?: Filter.ALL)
        }
        val topic = if (isWorld || isGithub) "" else saved?.topic.orEmpty()
        val lang = if (isGithub) saved?.lang.orEmpty() else ""
        val spikesView = if (feedId.isHn && mode == Mode.SPIKES) {
            saved?.spikesView ?: SpikesView.STORIES
        } else {
            SpikesView.STORIES
        }
        val spikesCreatedWithin = Slots.spikesCreatedWithin(saved?.spikesCreatedWithin ?: cur.spikesCreatedWithin)
        val ghSource = if (isGithub) effectiveGitHubSource(saved?.ghSource ?: s.ghSource, s) else cur.ghSource
        val ghSort = if (isGithub) saved?.ghSort ?: s.ghSort else cur.ghSort
        val ghMinForks = if (isGithub) saved?.ghMinForks ?: s.ghMinForks else cur.ghMinForks

        ghFailedSources.clear()
        listScrolledDown = false
        settings.update {
            it.withFeedId(feedId, hours = hours, mode = mode)
                .copy(ghSource = ghSource, ghSort = ghSort, ghMinForks = ghMinForks)
        }
        val opened = settings.value
        ui.update {
            val switched = it.copy(
                feedId = feedId,
                hours = hours,
                mode = mode,
                filter = filter,
                topic = topic,
                lang = lang,
                spikesView = spikesView,
                spikesCreatedWithin = spikesCreatedWithin,
                ghSource = ghSource,
                ghSort = ghSort,
                ghMinForks = ghMinForks,
                ghPendingUpdate = false,
                ghPartialNote = null,
                trouble = null,
                olderLoading = false,
                limit = PAGE,
                query = if (isWorld) "" else it.query,
            )
            openTab(switched, opened, lastLists[feedId])
        }
        switched()
    }

    fun selectMode(mode: Mode) {
        val cur = ui.value
        if (!cur.feedId.isHn || mode == cur.mode) return
        if (mode != Mode.SPIKES) lastSpikesWordOrder = emptyList()
        settings.update { it.copy(mode = mode) }
        ui.update {
            it.copy(
                mode = mode,
                spikesView = if (mode == Mode.SPIKES) it.spikesView else SpikesView.STORIES,
                limit = PAGE,
            )
        }
        rememberCurrentTab()
        render()
    }

    fun selectSpikesView(view: SpikesView) {
        if (!ui.value.spikes || view == ui.value.spikesView) return
        ui.update { it.copy(spikesView = view) }
        rememberCurrentTab()
    }

    fun selectSpikesCreatedWithin(hours: Int) {
        if (!ui.value.spikes) return
        val next = Slots.spikesCreatedWithin(hours)
        if (next == ui.value.spikesCreatedWithin) return
        lastSpikesWordOrder = emptyList()
        ui.update {
            it.copy(
                spikesCreatedWithin = next,
                limit = PAGE,
            )
        }
        rememberCurrentTab()
        render()
    }

    fun pickSpikesWord(word: String) {
        if (!ui.value.spikes || word.isEmpty()) return
        ui.update { it.copy(topic = word, spikesView = SpikesView.STORIES, limit = PAGE) }
        rememberCurrentTab()
        render()
    }

    fun selectHours(hours: Int) {
        if (hours != 1 && hours != 6 && hours != 12 && hours != 24) return
        val cur = ui.value
        val next = if (cur.feedId.isGithub) {
            TrendshiftPeriod.normalizeHours(hours)
        } else {
            normalizeHours(hours)
        }
        if (next == cur.hours) return
        ghFailedSources.clear()
        settings.update { it.copy(hours = next) }
        ui.update {
            it.copy(
                hours = next,
                trouble = null,
                olderLoading = false,
                ghPendingUpdate = false,
                ghPartialNote = null,
                limit = PAGE,
            )
        }
        rememberCurrentTab()
        switched()
    }

    fun selectGitHubSource(source: GitHubSourceFilter) {
        val cur = ui.value
        if (!cur.feedId.isGithub) return
        val next = effectiveGitHubSource(source, settings.value)
        if (next == cur.ghSource) return
        settings.update { it.copy(ghSource = next) }
        ui.update { it.copy(ghSource = next, ghPendingUpdate = false, limit = PAGE) }
        rememberCurrentTab()
        render()
        if (needsNetwork(FRESH_SEC)) refresh(force = false)
    }

    fun selectGitHubSort(sort: GitHubSort) {
        val cur = ui.value
        if (!cur.feedId.isGithub || sort == cur.ghSort) return
        settings.update { it.copy(ghSort = sort) }
        ui.update { it.copy(ghSort = sort, ghPendingUpdate = false, limit = PAGE) }
        rememberCurrentTab()
        render()
    }

    fun selectGitHubMinForks(minForks: Int) {
        val cur = ui.value
        val next = normalizeMinForks(minForks)
        if (!cur.feedId.isGithub || next == cur.ghMinForks) return
        settings.update { it.copy(ghMinForks = next) }
        ui.update { it.copy(ghMinForks = next, ghPendingUpdate = false, limit = PAGE) }
        rememberCurrentTab()
        render()
    }

    fun setListScrolledDown(scrolledDown: Boolean) {
        val wasScrolledDown = listScrolledDown
        listScrolledDown = scrolledDown
        if (wasScrolledDown && !scrolledDown && ui.value.ghPendingUpdate) {
            applyPendingGitHubUpdate()
        }
    }

    fun applyPendingGitHubUpdate() {
        if (!ui.value.ghPendingUpdate) return
        ui.update { it.copy(ghPendingUpdate = false) }
        render()
    }

    fun setQuery(query: String) {
        if (query == ui.value.query) return
        ui.update { it.copy(query = query, limit = PAGE) }
        render()
    }

    fun selectFilter(filter: Filter) {
        val cur = ui.value
        val normalized = TabMemoryStore.normalizeTabFilter(cur.feedId.isGithub, filter)
        if (normalized == cur.filter) return
        ui.update { it.copy(filter = normalized, limit = PAGE) }
        rememberCurrentTab()
        render()
    }

    fun toggleTopic(word: String) {
        ui.update { it.copy(topic = if (it.topic == word) "" else word, limit = PAGE) }
        rememberCurrentTab()
        render()
    }

    fun toggleLang(name: String) {
        ui.update { it.copy(lang = if (it.lang == name) "" else name, limit = PAGE) }
        rememberCurrentTab()
        render()
    }

    fun clearNarrowing() {
        val cur = ui.value
        val resetGhSource = if (cur.feedId.isGithub) GitHubSourceFilter.ALL else cur.ghSource
        val resetGhSort = if (cur.feedId.isGithub) GitHubSort.RANKED else cur.ghSort
        val resetGhMinForks = if (cur.feedId.isGithub) 0 else cur.ghMinForks
        if (cur.feedId.isGithub) {
            settings.update { it.copy(ghSource = resetGhSource, ghSort = resetGhSort, ghMinForks = resetGhMinForks) }
        }
        ui.update {
            it.copy(
                filter = Filter.ALL,
                topic = "",
                lang = "",
                ghSource = resetGhSource,
                ghSort = resetGhSort,
                ghMinForks = resetGhMinForks,
                limit = PAGE,
            )
        }
        rememberCurrentTab()
        render()
    }

    suspend fun discussions(story: Story): List<Story> {
        val now = nowSec()
        synchronized(threads) {
            threads[story.id]?.let { (at, list) -> if (now - at < THREADS_TTL_SEC) return list }
        }
        val list = withContext(Dispatchers.IO) {
            val body = client.fetch(TrendingCore.discussUrl(story.url))
            TrendingCore.discussions(body, story.id)
        }
        synchronized(threads) { threads[story.id] = now to list }
        return list
    }

    fun showMore() {
        ui.update { it.copy(limit = it.limit + PAGE) }
        render()
    }

    /** Apply a new seen list and re-render unread counts / filters. */
    fun applySeen(next: List<String>) {
        settings.update { it.copy(seen = next) }
        ui.update { it.copy(seen = next) }
        render()
    }

    fun refresh() = refresh(force = true)

    /**
     * Schedule a ranked/merged snapshot on [Dispatchers.Default].
     * Picks up any unapplied explicit status from [pendingStatus] so a user tap
     * after a discarded renderNow(loading=false) still clears the spinner.
     */
    fun render() {
        val seq = renderSeq.incrementAndGet()
        renderJob?.cancel()
        renderJob = scope.launch(Dispatchers.Default) {
            if (seq != renderSeq.get()) return@launch
            renderLocked(
                loading = null,
                trouble = TroublePatch.Keep,
                older = null,
                seq = seq,
            )
        }
    }

    /** Rank only; leave status flags alone unless [pendingStatus] still holds some. */
    private suspend fun renderNow() {
        val seq = renderSeq.incrementAndGet()
        withContext(Dispatchers.Default) {
            renderLocked(
                loading = null,
                trouble = TroublePatch.Keep,
                older = null,
                seq = seq,
            )
        }
    }

    /**
     * Raise loading / older immediately so the spinner appears at once, then rank.
     * Clearing loading (false) is applied only with the ranked result so a first-load
     * empty or error frame cannot flash between the status clear and the first list.
     * Explicit status is also stored in [pendingStatus] so a newer bare [render]
     * still applies it when this sequence is discarded.
     */
    private suspend fun renderNow(loading: Boolean, trouble: String?, older: Boolean) {
        val seq = renderSeq.incrementAndGet()
        val patch = TroublePatch.Set(trouble)
        pendingStatus.submit(loading, trouble, older)
        if (loading || older) {
            ui.update {
                applyStatusFlags(
                    latest = it,
                    loading = if (loading) true else null,
                    trouble = patch,
                    older = if (older) true else null,
                )
            }
        }
        withContext(Dispatchers.Default) {
            renderLocked(
                loading = loading,
                trouble = patch,
                older = older,
                seq = seq,
            )
        }
    }

    private suspend fun renderLocked(
        loading: Boolean?,
        trouble: TroublePatch,
        older: Boolean?,
        seq: Int,
    ) {
        renderMutex.withLock {
            while (seq == renderSeq.get()) {
                val resolved = pendingStatus.resolve(loading, trouble, older)
                val cur = ui.value
                val s = settings.value
                val inputs = captureRankInputs(cur, s)
                val derived = buildDerived(
                    cur,
                    s,
                    resolved.loading,
                    resolved.trouble,
                    resolved.older,
                )
                var discarded = false
                ui.update { latest ->
                    if (seq != renderSeq.get()) {
                        discarded = true
                        latest
                    } else if (captureRankInputs(latest, settings.value) != inputs) {
                        discarded = true
                        latest
                    } else {
                        applyRankDerived(latest, derived)
                    }
                }
                if (!discarded) {
                    pendingStatus.clearIfVersion(resolved.version)
                    return
                }
                // Inputs moved under us — rank again against the latest state.
            }
        }
    }

    private fun buildDerived(
        cur: TrendingUi,
        s: Settings,
        loading: Boolean?,
        trouble: TroublePatch,
        older: Boolean?,
    ): RankDerived {
        val now = nowSec()
        val muted = s.muted
        val seenSet = cur.seen.toHashSet()

        return when (cur.feedId.refresh) {
            FeedRefresh.WORLD -> {
                val worldFeed = rawWorldFeed?.let { filterWorldFeed(it, muted) }
                    ?: cur.worldFeed?.let { filterWorldFeed(it, muted) }
                RankDerived(
                    nowSec = now,
                    window = TrendingCore.window(now, cur.hours),
                    loading = loading,
                    trouble = trouble,
                    olderLoading = older,
                    feed = cur.feed,
                    worldFeed = worldFeed,
                    ghRepoMeta = emptyMap(),
                    ghPartialNote = null,
                    clearGhPending = true,
                    sinceLastLookCount = 0,
                    spikesWordTrends = emptyList(),
                )
            }

            FeedRefresh.GITHUB -> {
                val periodHours = TrendshiftPeriod.normalizeHours(cur.hours)
                val ghOpts = FeedOptions(
                    hideSpam = s.hideSpam,
                    interests = s.interests,
                    sensitivity = s.sensitivity,
                    query = "",
                    limit = CORE_MAX_SHOWN,
                    topic = "",
                    lang = "",
                    only = 0,
                    seen = cur.seen,
                    unreadOnly = false,
                )
                val trendingFeed = if (s.showTrending) {
                    TrendingCore.feed(
                        Slots.key(Source.GH, periodHours, official = true),
                        Mode.HOT,
                        periodHours,
                        now,
                        ghOpts,
                    ) ?: previewGitHubTrending(periodHours, now, ghOpts)
                } else null
                val trendshiftFeed = if (s.showTrendshift) rawTrendshiftFeeds[periodHours] else null
                val newFeed = if (s.showNew) {
                    TrendingCore.feed(
                        Slots.key(Source.GH, GH_NEW_REPOS_HOURS, official = false),
                        Mode.HOT,
                        GH_NEW_REPOS_HOURS,
                        now,
                        ghOpts,
                    )
                } else null

                val sourceFilter = effectiveGitHubSource(cur.ghSource, s)
                val periodSec = Slots.engagementLookbackHours(periodHours).toLong() * 3600L
                val merged = mergeGitHubFeeds(
                    trending = trendingFeed,
                    trendshift = trendshiftFeed,
                    newRepos = newFeed,
                    sourceFilter = sourceFilter,
                    sort = cur.ghSort,
                    lang = cur.lang,
                    query = cur.query,
                    filter = cur.filter,
                    seen = seenSet,
                    sinceLastLookSec = sinceLastLookSec,
                    muted = muted,
                    minForks = cur.ghMinForks,
                    failedSources = ghFailedSources.toList(),
                    nowSec = now,
                    periodSec = periodSec,
                    limit = cur.limit,
                )
                RankDerived(
                    nowSec = now,
                    window = TrendingCore.window(now, periodHours),
                    loading = loading,
                    trouble = trouble,
                    olderLoading = older,
                    feed = merged?.feed,
                    worldFeed = cur.worldFeed,
                    ghRepoMeta = merged?.metaById.orEmpty(),
                    ghPartialNote = merged?.partialFailureNote,
                    clearGhPending = false,
                    sinceLastLookCount = merged?.sinceLastLookCount ?: 0,
                    spikesWordTrends = emptyList(),
                    normalizedHours = periodHours,
                    effectiveGhSource = sourceFilter,
                )
            }

            FeedRefresh.HN -> {
                val needFullScan = muted.isNotEmpty() || cur.filter == Filter.SINCE_LAST_LOOK || sinceLastLookSec > 0L
                val coreLimit = if (needFullScan) maxOf(cur.limit, CORE_MAX_SHOWN) else cur.limit
                val options = FeedOptions(
                    hideSpam = s.hideSpam,
                    interests = s.interests,
                    sensitivity = s.sensitivity,
                    query = cur.query,
                    limit = coreLimit,
                    topic = cur.topic,
                    lang = "",
                    only = cur.filter.flags,
                    seen = cur.seen,
                    unreadOnly = cur.filter == Filter.UNREAD,
                )
                val rawFeed = if (cur.mode == Mode.SPIKES) {
                    hnSpikesFeed(cur, now, options)
                } else {
                    TrendingCore.feed(
                        Slots.key(Source.HN, cur.hours),
                        cur.mode,
                        cur.hours,
                        now,
                        options,
                    )
                }

                // Compute "Since last looked" count on the un-filtered (by Show) story set
                // so the chip badge stays consistent regardless of which Show filter is active.
                val baseForCount = if (sinceLastLookSec > 0L) {
                    if (cur.filter == Filter.ALL || cur.filter == Filter.SINCE_LAST_LOOK) {
                        rawFeed
                    } else {
                        val baseOpts = options.copy(only = 0, unreadOnly = false, limit = CORE_MAX_SHOWN)
                        if (cur.mode == Mode.SPIKES) {
                            hnSpikesFeed(cur, now, baseOpts)
                        } else {
                            TrendingCore.feed(Slots.key(Source.HN, cur.hours), cur.mode, cur.hours, now, baseOpts)
                        }
                    }
                } else null
                val mutedBase = baseForCount?.let { filterFeed(it, muted, CORE_MAX_SHOWN, seenSet) }
                val sinceCount = if (mutedBase != null && sinceLastLookSec > 0L) {
                    countSinceLastLooked(mutedBase.shown, sinceLastLookSec, seenSet)
                } else 0

                val filtered = rawFeed?.let { rf ->
                    if (cur.filter == Filter.SINCE_LAST_LOOK) {
                        val afterMute = filterFeed(rf, muted, CORE_MAX_SHOWN, seenSet)
                        val onlyNew = filterSinceLastLooked(afterMute.shown, sinceLastLookSec, seenSet)
                        afterMute.copy(
                            shown = onlyNew.take(cur.limit),
                            matching = onlyNew.size,
                        )
                    } else {
                        filterFeed(rf, muted, cur.limit, seenSet)
                    }
                }

                val wordTrends = if (cur.mode == Mode.SPIKES) {
                    rankSpikesWords(filtered?.topics.orEmpty())
                } else {
                    lastSpikesWordOrder = emptyList()
                    emptyList()
                }
                RankDerived(
                    nowSec = now,
                    window = TrendingCore.window(now, cur.hours),
                    loading = loading,
                    trouble = trouble,
                    olderLoading = older,
                    feed = filtered,
                    worldFeed = cur.worldFeed,
                    ghRepoMeta = emptyMap(),
                    ghPartialNote = null,
                    clearGhPending = true,
                    sinceLastLookCount = sinceCount,
                    spikesWordTrends = wordTrends,
                )
            }
        }
    }

    // --- private orchestration ------------------------------------------------

    private fun refresh(force: Boolean) {
        when (ui.value.feedId.refresh) {
            FeedRefresh.WORLD -> refreshWorld(force)
            FeedRefresh.GITHUB -> refreshGitHub(force)
            FeedRefresh.HN -> refreshHn(force)
        }
    }

    private fun refreshHn(force: Boolean) {
        val cur = ui.value
        val slot = Slots.key(Source.HN, cur.hours)
        if (!force && loadJob?.isActive == true && loadingSlot == slot) return
        loadJob?.cancel()
        val gen = ++generation
        loadingSlot = slot
        loadJob = scope.launch {
            renderNow(loading = true, trouble = null, older = false)
            try {
                downloadHn { gen == generation }
                if (gen != generation) return@launch
                renderNow(loading = false, trouble = null, older = false)
                afterDownload(slot)
                if (firstFrameDone) prefetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                renderNow(loading = false, trouble = troubleFor(Source.HN, e), older = false)
            }
        }
    }

    /**
     * Non-blocking parallel refresh across enabled GitHub sources (Trending, Trendshift, New).
     * Each source renders immediately as it arrives unless the user is scrolled down with
     * cards already on screen — in which case [TrendingUi.ghPendingUpdate] is raised so the
     * list never jumps mid-scroll.
     */
    private fun refreshGitHub(force: Boolean) {
        val cur = ui.value
        val s = settings.value
        val periodHours = TrendshiftPeriod.normalizeHours(cur.hours)
        val slotTag = "gh:$periodHours"
        if (!force && loadJob?.isActive == true && loadingSlot == slotTag) return

        val sourceFilter = effectiveGitHubSource(cur.ghSource, s)
        val wantTrending = s.showTrending &&
            (sourceFilter == GitHubSourceFilter.ALL || sourceFilter == GitHubSourceFilter.TRENDING)
        val wantTrendshift = s.showTrendshift &&
            (sourceFilter == GitHubSourceFilter.ALL || sourceFilter == GitHubSourceFilter.TRENDSHIFT)
        val wantNew = s.showNew &&
            (sourceFilter == GitHubSourceFilter.ALL || sourceFilter == GitHubSourceFilter.NEW)

        val needTrending = wantTrending && (force || slotNeedsNetwork(Source.GH, periodHours, FRESH_SEC, official = true))
        val needTrendshift = wantTrendshift && (force || trendshiftNeedsNetwork(periodHours, FRESH_SEC))
        val needNew = wantNew && (force || slotNeedsNetwork(Source.GH, GH_NEW_REPOS_HOURS, FRESH_SEC, official = false))

        if (!needTrending && !needTrendshift && !needNew) {
            scope.launch { renderNow(loading = false, trouble = null, older = false) }
            return
        }

        loadJob?.cancel()
        val gen = ++generation
        loadingSlot = slotTag
        if (force) {
            ghFailedSources.clear()
            ui.update { it.copy(ghPendingUpdate = false) }
        } else {
            if (needTrending) ghFailedSources.remove(GitHubSourceTag.TRENDING)
            if (needTrendshift) ghFailedSources.remove(GitHubSourceTag.TRENDSHIFT)
            if (needNew) ghFailedSources.remove(GitHubSourceTag.NEW)
        }

        loadJob = scope.launch {
            renderNow(loading = true, trouble = null, older = false)
            val tasks = mutableListOf<suspend () -> Unit>()
            val errors = ConcurrentHashMap<GitHubSourceTag, String>()

            if (needTrending) {
                tasks.add {
                    val slot = Slots.key(Source.GH, periodHours, official = true)
                    try {
                        downloadGitHub(periodHours, official = true)
                        ghFailedSources.remove(GitHubSourceTag.TRENDING)
                        afterDownload(slot)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ghFailedSources.add(GitHubSourceTag.TRENDING)
                        errors[GitHubSourceTag.TRENDING] = troubleFor(Source.GH, e)
                    }
                }
            }
            if (needTrendshift) {
                tasks.add {
                    val slot = TrendshiftFeedClient.cacheSlot(periodHours)
                    try {
                        val now = nowSec()
                        val raw = withContext(Dispatchers.IO) { TrendshiftFeedClient.fetchRaw(client, periodHours) }
                        val feed = TrendshiftFeedClient.parse(raw, now, periodHours)
                        withContext(Dispatchers.IO) {
                            cache.saveRaw(slot, TrendshiftFeedClient.wrapForCache(raw, now, periodHours))
                        }
                        rawTrendshiftFeeds[periodHours] = feed
                        ghFailedSources.remove(GitHubSourceTag.TRENDSHIFT)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ghFailedSources.add(GitHubSourceTag.TRENDSHIFT)
                        val status = e as? HttpStatusException
                        errors[GitHubSourceTag.TRENDSHIFT] =
                            plainTroubleMessage("Trendshift", status?.code, status?.retryAfterSec)
                    }
                }
            }
            if (needNew) {
                tasks.add {
                    val slot = Slots.key(Source.GH, GH_NEW_REPOS_HOURS, official = false)
                    try {
                        downloadGitHub(GH_NEW_REPOS_HOURS, official = false)
                        ghFailedSources.remove(GitHubSourceTag.NEW)
                        afterDownload(slot)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ghFailedSources.add(GitHubSourceTag.NEW)
                        errors[GitHubSourceTag.NEW] = troubleFor(Source.GH, e)
                    }
                }
            }

            val remaining = AtomicInteger(tasks.size)
            val jobs = tasks.map { block ->
                launch child@{
                    block()
                    val left = remaining.decrementAndGet()
                    if (gen != generation) return@child
                    val stillLoading = left > 0
                    val hasShown = !ui.value.feed?.shown.isNullOrEmpty()
                    if (!force && listScrolledDown && hasShown) {
                        ui.update { it.copy(loading = stillLoading, ghPendingUpdate = true) }
                    } else {
                        renderNow(loading = stillLoading, trouble = null, older = false)
                    }
                }
            }
            jobs.joinAll()
            if (gen != generation) return@launch

            val hasShown = !ui.value.feed?.shown.isNullOrEmpty()
            val allFailed = errors.size == tasks.size && !hasShown
            if (allFailed) {
                val msg = errors.values.firstOrNull() ?: plainTroubleMessage("GitHub", null, null)
                renderNow(loading = false, trouble = msg, older = false)
            } else if (!force && listScrolledDown && hasShown && ui.value.ghPendingUpdate) {
                ui.update { it.copy(loading = false) }
            } else {
                renderNow(loading = false, trouble = null, older = false)
                if (firstFrameDone) prefetch()
            }
        }
    }

    private fun refreshWorld(force: Boolean) {
        if (!force && loadJob?.isActive == true && loadingSlot == Slots.WORLD) return
        val cached = rawWorldFeed ?: ui.value.worldFeed
        if (!force && cached != null && nowSec() - cached.fetched <= FRESH_SEC) {
            scope.launch { renderNow(loading = false, trouble = null, older = false) }
            return
        }
        loadJob?.cancel()
        val gen = ++generation
        loadingSlot = Slots.WORLD
        loadJob = scope.launch {
            renderNow(loading = true, trouble = null, older = false)
            try {
                val now = nowSec()
                val raw = withContext(Dispatchers.IO) { WorldFeedClient.fetchRaw(client, now) }
                if (gen != generation) return@launch
                val feed = WorldFeedClient.parse(raw, now)
                withContext(Dispatchers.IO) {
                    cache.saveRaw(Slots.WORLD, WorldFeedClient.wrapForCache(raw, now))
                }
                if (gen != generation) return@launch
                rawWorldFeed = feed
                renderNow(loading = false, trouble = null, older = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                val status = e as? HttpStatusException
                val msg = plainTroubleMessage("Wikipedia", status?.code, status?.retryAfterSec)
                renderNow(loading = false, trouble = msg, older = false)
            }
        }
    }

    private fun switched() {
        val cur = ui.value
        val activeSlot = when (cur.feedId.refresh) {
            FeedRefresh.WORLD -> Slots.WORLD
            FeedRefresh.GITHUB -> "gh:${TrendshiftPeriod.normalizeHours(cur.hours)}"
            FeedRefresh.HN -> Slots.key(Source.HN, cur.hours)
        }
        val busy = loadJob?.isActive == true && loadingSlot == activeSlot
        val stale = needsNetwork(FRESH_SEC)
        // Restore only the tab the user just opened (not every other window).
        scope.launch {
            withContext(Dispatchers.IO) {
                when (ui.value.feedId.refresh) {
                    FeedRefresh.WORLD -> restoreWorldCache()
                    FeedRefresh.GITHUB -> restoreGitHubCache(ui.value.hours)
                    FeedRefresh.HN -> cache.restore(Slots.key(Source.HN, Slots.HN_FETCH_HOURS))
                }
            }
            renderNow(loading = busy || stale, trouble = null, older = false)
            if (stale) refresh(force = false)
            scheduleWarmHiddenTabs()
        }
    }

    /**
     * After the visible tab has been idle briefly, restore the other tab's
     * disk cache (and refresh if stale) at low priority so the first switch
     * feels instant. Skipped when the battery is low.
     */
    private fun scheduleWarmHiddenTabs() {
        warmJob?.cancel()
        warmJob = scope.launch {
            delay(WARM_IDLE_MS)
            if (!isActive || !firstFrameDone) return@launch
            if (isBatteryLow()) return@launch
            warmHiddenTabs()
        }
    }

    private suspend fun warmHiddenTabs() {
        val s = settings.value
        val visible = ui.value.feedId
        withContext(Dispatchers.IO) {
            if (visible != FeedId.HN && s.showHn) {
                cache.restore(Slots.key(Source.HN, Slots.HN_FETCH_HOURS))
            }
            if (visible != FeedId.GITHUB && (s.showTrending || s.showTrendshift || s.showNew)) {
                val hours = TrendshiftPeriod.normalizeHours(
                    tabMemory[FeedId.GITHUB.tabKey]?.hours ?: TrendshiftPeriod.DAILY.hours,
                )
                restoreGitHubCache(hours)
            }
            if (visible != FeedId.WORLD && s.showWorld) {
                restoreWorldCache()
            }
        }
        if (isBatteryLow()) return
        // Quiet network warm-up for the hidden primary tab when its cache is stale.
        try {
            when {
                visible != FeedId.HN && s.showHn &&
                    slotNeedsNetwork(Source.HN, Slots.HN_FETCH_HOURS, PREFETCH_MAX_AGE_SEC) -> {
                    downloadHn { false }
                    afterDownload(Slots.key(Source.HN, Slots.HN_FETCH_HOURS))
                }
                visible != FeedId.GITHUB && s.showTrending -> {
                    val hours = TrendshiftPeriod.normalizeHours(
                        tabMemory[FeedId.GITHUB.tabKey]?.hours ?: TrendshiftPeriod.DAILY.hours,
                    )
                    if (slotNeedsNetwork(Source.GH, hours, PREFETCH_MAX_AGE_SEC, official = true)) {
                        downloadGitHub(hours, official = true)
                        afterDownload(Slots.key(Source.GH, hours, official = true))
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Warm-up is best-effort.
        }
    }

    private fun prefetch() {
        if (!firstFrameDone) return
        if (prefetchJob?.isActive == true) return
        prefetchJob = scope.launch {
            val s = settings.value
            val feedId = ui.value.feedId
            // Only warm the visible feed family — do not parse the hidden tab here.
            val plan = buildList {
                when (feedId.refresh) {
                    FeedRefresh.HN -> {
                        if (s.showHn) add(Slots.PREFETCH.first())
                    }
                    FeedRefresh.GITHUB -> {
                        if (s.showTrending) {
                            // Current period first; skip every other official window until opened.
                            val hours = TrendshiftPeriod.normalizeHours(ui.value.hours)
                            add(app.karmugil.trending.logic.Slot(Source.GH, hours, official = true))
                        }
                        if (s.showNew) {
                            add(app.karmugil.trending.logic.Slot(Source.GH, GH_NEW_REPOS_HOURS, official = false))
                        }
                    }
                    FeedRefresh.WORLD -> Unit
                }
            }
            for (slotObj in plan) {
                val slot = slotObj.key
                if (slot == loadingSlot && loadJob?.isActive == true) continue
                if (!slotNeedsNetwork(slotObj.source, slotObj.hours, PREFETCH_MAX_AGE_SEC, slotObj.official)) continue
                try {
                    if (slotObj.source == Source.HN) {
                        downloadHn { false }
                    } else {
                        downloadGitHub(slotObj.hours, official = slotObj.official)
                    }
                    afterDownload(slot)
                    val cur = ui.value
                    if (cur.feedId == FeedId.HN && slotObj.source == Source.HN) {
                        renderNow()
                    } else if (cur.feedId == FeedId.GITHUB && slotObj.source == Source.GH) {
                        if (listScrolledDown && !cur.feed?.shown.isNullOrEmpty()) {
                            ui.update { it.copy(ghPendingUpdate = true) }
                        } else {
                            renderNow()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (slotObj.source == Source.GH && e is HttpStatusException && (e.code == 403 || e.code == 429)) break
                }
                delay(PREFETCH_GAP_MS)
            }
            scheduleWarmHiddenTabs()
        }
    }

    private suspend fun downloadGitHub(hours: Int, official: Boolean) {
        val slot = Slots.key(Source.GH, hours, official)
        val origin = if (official) {
            nowSec() - Slots.engagementLookbackHours(hours).toLong() * 3600L
        } else {
            TrendingCore.window(nowSec(), hours).origin
        }
        val url = if (official) {
            TrendingCore.ghUrl(GhQuery.RISING, origin)
        } else {
            TrendingCore.ghUrl(GhQuery.NEW_REPOS, origin)
        }
        val page = client.fetch(url)
        withContext(Dispatchers.Default) {
            TrendingCore.ingest(slot, Source.GH, origin, nowSec(), page, append = false)
        }
    }

    private suspend fun downloadHn(onScreen: () -> Boolean) {
        val slot = Slots.key(Source.HN, Slots.HN_FETCH_HOURS)
        val origin = TrendingCore.window(nowSec(), Slots.HN_FETCH_HOURS).origin
        val page0 = client.fetch(TrendingCore.hnUrl(origin))
        var chunk = withContext(Dispatchers.Default) {
            TrendingCore.ingest(slot, Source.HN, origin, nowSec(), page0, append = false)
        }
        var more = chunk.count >= HN_PAGE && chunk.oldest > origin
        if (onScreen()) renderNow(loading = false, trouble = null, older = more)
        var rounds = 0
        while (more && rounds < HN_MAX_EXTRA_PAGES) {
            val before = chunk.oldest
            val page = try {
                client.fetch(TrendingCore.hnUrl(origin, before))
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                break
            }
            chunk = withContext(Dispatchers.Default) {
                TrendingCore.ingest(slot, Source.HN, origin, nowSec(), page, append = true)
            }
            rounds++
            more = chunk.count >= HN_PAGE && chunk.oldest in (origin + 1) until before
            if (onScreen()) renderNow(loading = false, trouble = null, older = more)
        }
    }

    private fun afterDownload(slot: String) {
        scope.launch(Dispatchers.IO) {
            cache.save(slot)
            cache.saveHistory()
            alerts.check(listOf(slot))
            onAfterSlotDownload(slot)
        }
    }

    private fun needsNetwork(maxAgeSec: Long): Boolean {
        val cur = ui.value
        val s = settings.value
        return when (cur.feedId.refresh) {
            FeedRefresh.WORLD -> {
                val feed = rawWorldFeed ?: cur.worldFeed ?: return true
                nowSec() - feed.fetched > maxAgeSec
            }
            FeedRefresh.GITHUB -> {
                val periodHours = TrendshiftPeriod.normalizeHours(cur.hours)
                val sf = effectiveGitHubSource(cur.ghSource, s)
                val needTrending = s.showTrending &&
                    (sf == GitHubSourceFilter.ALL || sf == GitHubSourceFilter.TRENDING) &&
                    slotNeedsNetwork(Source.GH, periodHours, maxAgeSec, official = true)
                val needTrendshift = s.showTrendshift &&
                    (sf == GitHubSourceFilter.ALL || sf == GitHubSourceFilter.TRENDSHIFT) &&
                    trendshiftNeedsNetwork(periodHours, maxAgeSec)
                val needNew = s.showNew &&
                    (sf == GitHubSourceFilter.ALL || sf == GitHubSourceFilter.NEW) &&
                    slotNeedsNetwork(Source.GH, GH_NEW_REPOS_HOURS, maxAgeSec, official = false)
                needTrending || needTrendshift || needNew
            }
            FeedRefresh.HN -> slotNeedsNetwork(Source.HN, cur.hours, maxAgeSec, official = false)
        }
    }

    private fun trendshiftNeedsNetwork(periodHours: Int, maxAgeSec: Long): Boolean {
        val cached = rawTrendshiftFeeds[periodHours] ?: return true
        return nowSec() - cached.fetched > maxAgeSec
    }

    private fun slotNeedsNetwork(
        source: Source,
        hours: Int,
        maxAgeSec: Long,
        official: Boolean = false,
    ): Boolean {
        val info = TrendingCore.slotInfo(Slots.key(source, hours, official)) ?: return true
        val now = nowSec()
        if (source == Source.GH && official) {
            return now - info.fetched > maxAgeSec
        }
        return info.origin != TrendingCore.window(now, Slots.fetchHours(source, hours)).origin ||
            now - info.fetched > maxAgeSec
    }

    private fun tick() {
        // Only bump the clock for relative ages while idle — full ranking belongs
        // on data changes, not every 30s while the screen is still.
        ui.update { it.copy(nowSec = nowSec()) }
        if (loadJob?.isActive == true) return
        if (needsNetwork(AUTO_REFRESH_SEC)) refresh(force = false)
    }

    private fun troubleFor(source: Source, e: Exception): String {
        val status = e as? HttpStatusException
        val name = if (source == Source.HN) "Hacker News" else "GitHub"
        return plainTroubleMessage(name, status?.code, status?.retryAfterSec)
    }

    private fun rankSpikesWords(topics: List<Topic>): List<SpikesWordTrend> {
        val previous = lastSpikesWordOrder
            .withIndex()
            .associate { (i, word) -> word to (i + 1) }
        val trends = topics.mapIndexed { i, topic ->
            val rank = i + 1
            val key = topic.word.lowercase()
            val prev = previous[key]
            val move = if (prev == null) null else prev - rank
            SpikesWordTrend(topic = topic, rank = rank, move = move)
        }
        lastSpikesWordOrder = topics.map { it.word.lowercase() }
        return trends
    }

    private fun hnSpikesFeed(cur: TrendingUi, now: Long, options: FeedOptions): Feed? {
        val plan = Slots.spikes(cur.spikesCreatedWithin)
        val request = SpikesRequest(
            hn = SpikesInput(plan.hn.slots, plan.hn.hours),
            trending = SpikesInput(emptyList(), plan.trending.hours),
            newRepos = SpikesInput(emptyList(), plan.newRepos.hours),
            createdWithin = plan.createdWithin,
            source = SpikesSource.HN,
        )
        return TrendingCore.spikes(request, now, options)
    }

    private fun previewGitHubTrending(periodHours: Int, now: Long, options: FeedOptions): Feed? =
        Slots.previewKeys(periodHours, official = true)
            .firstNotNullOfOrNull { TrendingCore.feed(it, Mode.HOT, periodHours, now, options) }

    private fun effectiveGitHubSource(requested: GitHubSourceFilter, s: Settings): GitHubSourceFilter = when (requested) {
        GitHubSourceFilter.TRENDING -> if (s.showTrending) requested else GitHubSourceFilter.ALL
        GitHubSourceFilter.TRENDSHIFT -> if (s.showTrendshift) requested else GitHubSourceFilter.ALL
        GitHubSourceFilter.NEW -> if (s.showNew) requested else GitHubSourceFilter.ALL
        GitHubSourceFilter.ALL -> GitHubSourceFilter.ALL
    }

    private fun saveTabs() {
        val json = TabMemoryStore.write(tabMemory)
        if (json != settings.value.tabs) settings.update { it.copy(tabs = json) }
    }

    private fun rememberCurrentTab() {
        tabMemory[ui.value.feedId.tabKey] = snapshotTab(ui.value)
        saveTabs()
    }

    private fun snapshotTab(cur: TrendingUi) = TabMemory(
        hours = cur.hours,
        mode = cur.mode,
        filter = cur.filter,
        topic = cur.topic,
        lang = cur.lang,
        spikesView = cur.spikesView,
        spikesCreatedWithin = cur.spikesCreatedWithin,
        ghSource = cur.ghSource,
        ghSort = cur.ghSort,
        ghMinForks = cur.ghMinForks,
    )

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    companion object {
        const val TICK_MS = 30_000L
        const val FRESH_SEC = 3 * 60L
        const val AUTO_REFRESH_SEC = 5 * 60L
        const val PREFETCH_MAX_AGE_SEC = 10 * 60L
        const val PREFETCH_GAP_MS = 1_500L
        const val HN_PAGE = 1000
        const val HN_MAX_EXTRA_PAGES = 3
        const val PAGE = 30
        /** Mirrors SHOWN_MAX in core/src/lib.rs. */
        const val CORE_MAX_SHOWN = 300
        const val THREADS_TTL_SEC = 10 * 60L
        const val THREADS_MAX = 24
        const val GH_NEW_REPOS_HOURS = 24
        /** Idle time before restoring the hidden tab's disk cache. */
        const val WARM_IDLE_MS = 2_000L

        /**
         * Cold-start UI from Settings + already-read tab memory (Source seam).
         * Pass [window] in unit tests to avoid loading the Rust native library.
         */
        fun coldStartUi(
            s: Settings,
            tabMemory: Map<String, TabMemory>,
            sinceLastLookSec: Long = s.lastFeedVisitSec,
            nowSec: Long = System.currentTimeMillis() / 1000L,
            window: BucketWindow? = null,
        ): TrendingUi {
            val preferred = FeedId.fromPersisted(
                world = s.world,
                spikes = s.spikes,
                trendshift = s.trendshift,
                source = s.source,
                ghOfficial = s.ghOfficial,
            )
            val feedId = FeedCatalog.resolveOrFallback(preferred, s.feedVisibility())
            val isWorld = feedId.isWorld
            val isGithub = feedId.isGithub
            val saved = tabMemory[feedId.tabKey]
            val hours = when {
                isGithub -> TrendshiftPeriod.normalizeHours(saved?.hours ?: TrendshiftPeriod.DAILY.hours)
                else -> normalizeHours(saved?.hours ?: s.hours)
            }
            val mode = if (feedId.isHn) saved?.mode ?: s.mode else s.mode
            val ghSource = saved?.ghSource ?: s.ghSource
            val ghSort = saved?.ghSort ?: s.ghSort
            val ghMinForks = saved?.ghMinForks ?: s.ghMinForks
            val spikesCreatedWithin = Slots.spikesCreatedWithin(saved?.spikesCreatedWithin ?: 24)
            return TrendingUi(
                feedId = feedId,
                mode = mode,
                hours = hours,
                seen = s.seen,
                loading = true,
                trouble = null,
                olderLoading = false,
                feed = null,
                window = window ?: TrendingCore.window(nowSec, hours),
                nowSec = nowSec,
                query = "",
                limit = PAGE,
                worldFeed = null,
                spikesCreatedWithin = spikesCreatedWithin,
                filter = if (isWorld) {
                    Filter.ALL
                } else {
                    TabMemoryStore.normalizeTabFilter(isGithub, saved?.filter ?: Filter.ALL)
                },
                lang = if (isGithub) saved?.lang.orEmpty() else "",
                spikesView = if (feedId.isHn && mode == Mode.SPIKES) {
                    saved?.spikesView ?: SpikesView.STORIES
                } else {
                    SpikesView.STORIES
                },
                ghSource = ghSource,
                ghSort = ghSort,
                ghMinForks = ghMinForks,
                sinceLastLookSec = sinceLastLookSec,
            )
        }
    }
}
