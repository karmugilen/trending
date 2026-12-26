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
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Slots
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.SpikesSource
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.SpikesWordTrend
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.Topic
import app.karmugil.trending.logic.filterFeed
import app.karmugil.trending.logic.filterWorldFeed
import app.karmugil.trending.logic.normalizeHours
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Feed session — depth for download, cache, prefetch, tab memory, and render
 * of the active Source at the [FeedCatalog] seam.
 *
 * The ViewModel is a thin Compose adapter over this module: lifecycle hooks
 * and StateFlow exposure stay there; behaviour lives here (deletion test).
 */
class FeedSession(
    private val settings: SettingsStore,
    private val client: FeedClient,
    private val cache: FeedCache,
    private val alerts: AlertCenter,
    private val scope: CoroutineScope,
    private val ui: MutableStateFlow<TrendingUi>,
    private val tabMemory: HashMap<String, TabMemory> = TabMemoryStore.read(settings.value.tabs),
    private val onAfterSlotDownload: (slot: String) -> Unit = {},
    private val onRequestBriefing: () -> Unit = {},
) {
    private var generation = 0
    private var loadJob: Job? = null
    private var loadingSlot: String? = null
    private var tickJob: Job? = null
    private var prefetchJob: Job? = null
    private val threads = HashMap<String, Pair<Long, List<Story>>>()
    @Volatile private var rawWorldFeed: WorldFeed? = null
    private val rawTrendshiftFeeds = ConcurrentHashMap<Int, Feed>()

    /** Last Spikes Words order (lowercase), used to show rank up/down between refreshes. */
    private var lastSpikesWordOrder: List<String> = emptyList()

    private data class RenderInputs(
        val hideSpam: Boolean,
        val interests: List<String>,
        val sensitivity: Int,
        val muted: List<String>,
    )

    fun bootstrap() {
        scope.launch {
            settings.flow
                .map { RenderInputs(it.hideSpam, it.interests, it.sensitivity, it.muted) }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    render()
                    if (ui.value.feedId.refresh == FeedRefresh.WORLD || ui.value.feedId.refresh == FeedRefresh.TRENDSHIFT) {
                        onRequestBriefing()
                    }
                }
        }
        scope.launch {
            settings.flow
                .map { s -> s.feedVisibility().flagList() }
                .distinctUntilChanged()
                .drop(1)
                .collect { ensureVisibleTab() }
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                cache.prune(Slots.ALL_UI)
                cache.restoreHistory()
                when (ui.value.feedId.refresh) {
                    FeedRefresh.WORLD -> restoreWorldCache()
                    FeedRefresh.TRENDSHIFT -> restoreTrendshiftCache()
                    else -> {
                        val cur = ui.value
                        cache.restore(Slots.key(cur.source, cur.hours, cur.ghOfficial))
                    }
                }
            }
            render(loading = needsNetwork(FRESH_SEC))
            withContext(Dispatchers.IO) {
                val tsSlots = TrendshiftFeedClient.allCacheSlots().toSet()
                Slots.ALL_UI.filter { it != Slots.WORLD && it !in tsSlots }
                    .forEach { cache.restore(it) }
                if (ui.value.feedId.refresh != FeedRefresh.WORLD) restoreWorldCache()
                if (ui.value.feedId.refresh != FeedRefresh.TRENDSHIFT) {
                    restoreTrendshiftCache(ui.value.hours)
                }
            }
            render()
            if (needsNetwork(FRESH_SEC)) refresh() else prefetch()
        }
    }

    fun restoreWorldCache() {
        val raw = cache.loadRaw(Slots.WORLD) ?: return
        val feed = WorldFeedClient.parseCached(raw) ?: return
        rawWorldFeed = feed
        ui.value = ui.value.copy(worldFeed = filterWorldFeed(feed, settings.value.muted))
    }

    fun restoreTrendshiftCache(hours: Int = ui.value.hours) {
        val periodHours = TrendshiftPeriod.normalizeHours(hours)
        val raw = cache.loadRaw(TrendshiftFeedClient.cacheSlot(periodHours)) ?: return
        val feed = TrendshiftFeedClient.parseCached(raw, periodHours) ?: return
        rawTrendshiftFeeds[periodHours] = feed
        if (ui.value.feedId.isTrendshift) {
            val filtered = filterFeed(feed, settings.value.muted, limit = feed.shown.size.coerceAtLeast(1))
            ui.value = ui.value.copy(feed = filtered, hours = periodHours)
        }
    }

    fun onStart() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                tick()
            }
        }
        if (needsNetwork(AUTO_REFRESH_SEC)) refresh()
    }

    fun onStop() {
        tickJob?.cancel()
        tickJob = null
        prefetchJob?.cancel()
    }

    fun selectSource(source: Source) {
        val id = when (source) {
            Source.HN -> FeedId.HN
            Source.GH -> if (ui.value.ghOfficial) FeedId.GH_TRENDING else FeedId.GH_NEW
        }
        selectFeed(id)
    }

    fun selectSpikes() = selectFeed(FeedId.SPIKES)
    fun selectWorld() = selectFeed(FeedId.WORLD)
    fun selectTrendshift() = selectFeed(FeedId.TRENDSHIFT)

    fun ensureVisibleTab(s: Settings = settings.value) {
        val cur = ui.value
        val next = FeedCatalog.resolveOrFallback(cur.feedId, s.feedVisibility())
        if (next == cur.feedId) return
        selectFeed(next)
    }

    /**
     * Switch the top feed tab by [FeedId] at the Source seam.
     * Remembers hours, mode, filters, topic, and language for each tab.
     */
    fun selectFeed(feedId: FeedId) {
        val cur = ui.value
        if (cur.feedId == feedId) return

        tabMemory[cur.feedId.tabKey] = snapshotTab(cur)
        saveTabs()

        val saved = tabMemory[feedId.tabKey]
        val spikes = feedId.isSpikes
        val world = feedId.isWorld
        val trendshift = feedId.isTrendshift
        val worldOnly = world
        val official = feedId.slotOfficial
        val spikesCreatedWithin = if (spikes) {
            Slots.spikesCreatedWithin(saved?.spikesCreatedWithin ?: cur.spikesCreatedWithin)
        } else {
            cur.spikesCreatedWithin
        }
        val hours = when {
            worldOnly -> cur.hours
            trendshift -> TrendshiftPeriod.normalizeHours(saved?.hours ?: TrendshiftPeriod.DAILY.hours)
            spikes -> spikesCreatedWithin
            else -> TabMemoryStore.normalizeTabHours(official, saved?.hours ?: cur.hours)
        }
        val mode = when {
            worldOnly || trendshift -> cur.mode
            spikes -> Mode.RISING
            else -> saved?.mode ?: cur.mode
        }
        val filter = when {
            worldOnly || trendshift -> Filter.ALL
            spikes -> saved?.filter ?: Filter.ALL
            else -> TabMemoryStore.normalizeTabFilter(official, saved?.filter ?: cur.filter)
        }
        val topic = if (worldOnly || trendshift) "" else saved?.topic.orEmpty()
        val lang = if (feedId.slotSource == Source.GH) saved?.lang.orEmpty() else ""
        val spikesView = if (spikes) saved?.spikesView ?: SpikesView.STORIES else SpikesView.STORIES
        val spikesSource = if (spikes) saved?.spikesSource ?: SpikesSource.ALL else SpikesSource.ALL

        settings.update { it.withFeedId(feedId, hours = hours, mode = mode) }
        ui.value = cur.copy(
            feedId = feedId,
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
            query = if (worldOnly || trendshift) "" else cur.query,
            feed = if (trendshift) null else cur.feed,
        )
        if (trendshift) restoreTrendshiftCache(hours)
        switched()
    }

    fun selectFeedTab(source: Source, ghOfficial: Boolean) {
        val id = when {
            source == Source.HN -> FeedId.HN
            ghOfficial -> FeedId.GH_TRENDING
            else -> FeedId.GH_NEW
        }
        selectFeed(id)
    }

    fun selectSpikesView(view: SpikesView) {
        if (!ui.value.spikes || view == ui.value.spikesView) return
        ui.value = ui.value.copy(spikesView = view)
        rememberCurrentTab()
    }

    fun selectSpikesCreatedWithin(hours: Int) {
        if (!ui.value.spikes) return
        val next = Slots.spikesCreatedWithin(hours)
        if (next == ui.value.spikesCreatedWithin) return
        lastSpikesWordOrder = emptyList()
        settings.update { it.copy(hours = next) }
        ui.value = ui.value.copy(
            spikesCreatedWithin = next,
            hours = next,
            trouble = null,
            olderLoading = false,
            limit = PAGE,
        )
        rememberCurrentTab()
        switched()
    }

    fun selectSpikesSource(source: SpikesSource) {
        if (!ui.value.spikes || source == ui.value.spikesSource) return
        ui.value = ui.value.copy(spikesSource = source, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    fun pickSpikesWord(word: String) {
        if (!ui.value.spikes || word.isEmpty()) return
        ui.value = ui.value.copy(topic = word, spikesView = SpikesView.STORIES, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    fun selectMode(mode: Mode) {
        if (mode == ui.value.mode) return
        settings.update { it.copy(mode = mode) }
        ui.value = ui.value.copy(mode = mode, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    fun selectHours(hours: Int) {
        if (hours != 1 && hours != 6 && hours != 12 && hours != 24) return
        val next = if (ui.value.feedId.isTrendshift) {
            TrendshiftPeriod.normalizeHours(hours)
        } else {
            normalizeHours(hours)
        }
        if (next == ui.value.hours) return
        settings.update { it.copy(hours = next) }
        if (ui.value.spikes) lastSpikesWordOrder = emptyList()
        ui.value = ui.value.copy(
            hours = next,
            trouble = null,
            olderLoading = false,
            limit = PAGE,
            feed = if (ui.value.feedId.isTrendshift) null else ui.value.feed,
        )
        if (ui.value.feedId.isTrendshift) restoreTrendshiftCache(next)
        rememberCurrentTab()
        switched()
    }

    fun selectGhOfficial(official: Boolean) {
        selectFeed(if (official) FeedId.GH_TRENDING else FeedId.GH_NEW)
    }

    fun setQuery(query: String) {
        if (query == ui.value.query) return
        ui.value = ui.value.copy(query = query, limit = PAGE)
        render()
    }

    fun selectFilter(filter: Filter) {
        if (filter == ui.value.filter) return
        ui.value = ui.value.copy(filter = filter, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    fun toggleTopic(word: String) {
        ui.value = ui.value.copy(topic = if (ui.value.topic == word) "" else word, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    fun toggleLang(name: String) {
        ui.value = ui.value.copy(lang = if (ui.value.lang == name) "" else name, limit = PAGE)
        rememberCurrentTab()
        render()
    }

    fun clearNarrowing() {
        ui.value = ui.value.copy(filter = Filter.ALL, topic = "", lang = "", limit = PAGE)
        rememberCurrentTab()
        render()
    }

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
        ui.value = ui.value.copy(limit = ui.value.limit + PAGE)
        render()
    }

    /** Apply a new seen list and re-render unread counts / filter. */
    fun applySeen(next: List<String>) {
        settings.update { it.copy(seen = next) }
        ui.value = ui.value.copy(seen = next)
        render()
    }

    fun refresh() = refresh(force = true)

    fun render(
        loading: Boolean = ui.value.loading,
        trouble: String? = ui.value.trouble,
        older: Boolean = ui.value.olderLoading,
    ) {
        val cur = ui.value
        val now = nowSec()
        val s = settings.value
        val muted = s.muted
        val seenSet = if (muted.isEmpty()) emptySet() else cur.seen.toHashSet()
        // When muting is active, ask core up to its cap so post-filtering still fills pages
        // and "Show more" counts reflect unmuted rows.
        val coreLimit = if (muted.isEmpty()) cur.limit else maxOf(cur.limit, CORE_MAX_SHOWN)
        val options = FeedOptions(
            hideSpam = s.hideSpam,
            interests = s.interests,
            sensitivity = s.sensitivity,
            query = cur.query,
            limit = coreLimit,
            topic = cur.topic,
            lang = cur.lang,
            only = cur.filter.flags,
            seen = cur.seen,
            unreadOnly = cur.filter == Filter.UNREAD,
        )
        val rawFeed = when (cur.feedId.refresh) {
            FeedRefresh.WORLD -> null
            FeedRefresh.TRENDSHIFT -> rawTrendshiftFeeds[TrendshiftPeriod.normalizeHours(cur.hours)] ?: cur.feed
            FeedRefresh.SPIKES -> spikesFeed(cur, now, options)
            FeedRefresh.SLOT -> TrendingCore.feed(
                Slots.key(cur.source, cur.hours, cur.ghOfficial),
                cur.mode,
                cur.hours,
                now,
                options,
            ) ?: previewFor(cur, now, options)
        }
        val feed = rawFeed?.let {
            val pageLimit = if (cur.feedId.refresh == FeedRefresh.TRENDSHIFT) {
                it.shown.size.coerceAtLeast(1)
            } else {
                cur.limit
            }
            filterFeed(it, muted, pageLimit, seenSet)
        }
        val worldFeed = rawWorldFeed?.let { filterWorldFeed(it, muted) }
            ?: cur.worldFeed?.let { filterWorldFeed(it, muted) }
        val wordTrends = if (cur.feedId.isSpikes) {
            rankSpikesWords(feed?.topics.orEmpty())
        } else {
            lastSpikesWordOrder = emptyList()
            emptyList()
        }
        ui.value = cur.copy(
            nowSec = now,
            window = TrendingCore.window(now, cur.hours),
            loading = loading,
            trouble = trouble,
            olderLoading = older,
            feed = feed,
            worldFeed = worldFeed,
            spikesWordTrends = wordTrends,
        )
        if (cur.feedId.refresh != FeedRefresh.WORLD && cur.feedId.refresh != FeedRefresh.TRENDSHIFT) {
            onRequestBriefing()
        }
    }

    // --- private orchestration ------------------------------------------------

    private fun refresh(force: Boolean) {
        val cur = ui.value
        when (cur.feedId.refresh) {
            FeedRefresh.WORLD -> {
                refreshWorld(force)
                return
            }
            FeedRefresh.TRENDSHIFT -> {
                refreshTrendshift(force)
                return
            }
            FeedRefresh.SPIKES -> {
                refreshSpikes(force)
                return
            }
            FeedRefresh.SLOT -> Unit
        }
        val source = cur.source
        val hours = cur.hours
        val slot = Slots.key(source, hours, cur.ghOfficial)
        if (!force && loadJob?.isActive == true && loadingSlot == slot) return
        loadJob?.cancel()
        val gen = ++generation
        loadingSlot = slot
        loadJob = scope.launch {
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

    private fun refreshTrendshift(force: Boolean) {
        val hours = TrendshiftPeriod.normalizeHours(ui.value.hours)
        val slot = TrendshiftFeedClient.cacheSlot(hours)
        if (!force && loadJob?.isActive == true && loadingSlot == slot) return
        val cached = rawTrendshiftFeeds[hours] ?: ui.value.feed
        val period = TrendshiftPeriod.fromHours(hours)
        if (!force &&
            ui.value.feedId.isTrendshift &&
            cached != null &&
            cached.notice?.contains(period.label, ignoreCase = true) == true &&
            nowSec() - cached.fetched <= FRESH_SEC
        ) {
            render(loading = false, trouble = null, older = false)
            return
        }
        loadJob?.cancel()
        val gen = ++generation
        loadingSlot = slot
        loadJob = scope.launch {
            render(loading = true, trouble = null, older = false)
            try {
                val now = nowSec()
                val raw = withContext(Dispatchers.IO) { TrendshiftFeedClient.fetchRaw(client, hours) }
                if (gen != generation) return@launch
                val feed = TrendshiftFeedClient.parse(raw, now, hours)
                withContext(Dispatchers.IO) {
                    cache.saveRaw(slot, TrendshiftFeedClient.wrapForCache(raw, now, hours))
                }
                if (gen != generation) return@launch
                rawTrendshiftFeeds[hours] = feed
                ui.value = ui.value.copy(hours = hours)
                render(loading = false, trouble = null, older = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                val msg = when {
                    e is HttpStatusException -> "Trendshift returned HTTP ${e.code}."
                    else -> e.message?.takeIf { it.isNotBlank() } ?: "Could not load Trendshift."
                }
                render(loading = false, trouble = msg, older = false)
            }
        }
    }

    private fun refreshWorld(force: Boolean) {
        if (!force && loadJob?.isActive == true && loadingSlot == Slots.WORLD) return
        val cached = rawWorldFeed ?: ui.value.worldFeed
        if (!force && cached != null && nowSec() - cached.fetched <= FRESH_SEC) {
            render(loading = false, trouble = null, older = false)
            return
        }
        loadJob?.cancel()
        val gen = ++generation
        loadingSlot = Slots.WORLD
        loadJob = scope.launch {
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
                rawWorldFeed = feed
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

    private fun refreshSpikes(force: Boolean) {
        val cur = ui.value
        val plan = Slots.spikes(cur.spikesCreatedWithin)
        if (!force && loadJob?.isActive == true && loadingSlot == "spikes") return
        loadJob?.cancel()
        val gen = ++generation
        loadingSlot = "spikes"
        loadJob = scope.launch {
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

    private fun switched() {
        val slot = Slots.key(ui.value.source, ui.value.hours, ui.value.ghOfficial)
        val busy = loadJob?.isActive == true && loadingSlot == slot
        render(loading = busy || needsNetwork(FRESH_SEC), trouble = null, older = false)
        if (needsNetwork(FRESH_SEC)) refresh(force = false)
    }

    private fun prefetch() {
        if (prefetchJob?.isActive == true) return
        prefetchJob = scope.launch {
            for ((source, hours, official) in Slots.PREFETCH) {
                val slot = Slots.key(source, hours, official)
                if (slot == loadingSlot && loadJob?.isActive == true) continue
                if (!slotNeedsNetwork(source, hours, PREFETCH_MAX_AGE_SEC, official)) continue
                try {
                    download(source, hours, official = official, onScreen = { false })
                    afterDownload(slot)
                    val cur = ui.value
                    if (cur.spikes || Slots.key(cur.source, cur.hours, cur.ghOfficial) == slot) render()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A Search 403 means the minute is spent. More GitHub calls only extend it.
                    if (source == Source.GH && e is HttpStatusException && (e.code == 403 || e.code == 429)) break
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
        // Today/Week/Month Trending chips map to day/week/month Search lookbacks.
        // Raw second math — do not use window_for (it only accepts 1/6/12/24h).
        val origin = if (source == Source.GH && official) {
            nowSec() - Slots.engagementLookbackHours(hours).toLong() * 3600L
        } else {
            TrendingCore.window(nowSec(), Slots.fetchHours(source, hours)).origin
        }
        if (source == Source.GH) {
            // Engagement-only Trending: never fetch frozen github.com/trending HTML.
            // Rising Search (recently pushed) fills the Trending slot; New Repos
            // companion is always warmed so core can merge breakouts on device.
            val url = if (official) {
                TrendingCore.ghUrl(GhQuery.RISING, origin)
            } else {
                TrendingCore.ghUrl(GhQuery.NEW_REPOS, origin)
            }
            val page = client.fetch(url)
            withContext(Dispatchers.Default) {
                TrendingCore.ingest(slot, Source.GH, origin, nowSec(), page, append = false)
            }
            if (official) {
                // Always keep the 24h New Repos slot warm for engagement merge.
                val newHours = 24
                val newSlot = Slots.key(Source.GH, newHours, official = false)
                val newOrigin = TrendingCore.window(nowSec(), newHours).origin
                try {
                    if (slotNeedsNetwork(Source.GH, newHours, FRESH_SEC, official = false)) {
                        val newUrl = TrendingCore.ghUrl(GhQuery.NEW_REPOS, newOrigin)
                        val newPage = client.fetch(newUrl)
                        withContext(Dispatchers.Default) {
                            TrendingCore.ingest(newSlot, Source.GH, newOrigin, nowSec(), newPage, append = false)
                        }
                        afterDownload(newSlot)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // New fill is best-effort; rising list still renders.
                }
            }
            return
        }
        val page0 = client.fetch(TrendingCore.hnUrl(origin))
        var chunk = withContext(Dispatchers.Default) {
            TrendingCore.ingest(slot, Source.HN, origin, nowSec(), page0, append = false)
        }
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
                break
            }
            chunk = withContext(Dispatchers.Default) {
                TrendingCore.ingest(slot, Source.HN, origin, nowSec(), page, append = true)
            }
            rounds++
            more = chunk.count >= HN_PAGE && chunk.oldest in (origin + 1) until before
            if (onScreen()) render(loading = false, trouble = null, older = more)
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
        return when (cur.feedId.refresh) {
            FeedRefresh.WORLD -> {
                val feed = cur.worldFeed ?: return true
                nowSec() - feed.fetched > maxAgeSec
            }
            FeedRefresh.TRENDSHIFT -> {
                val feed = cur.feed ?: return true
                nowSec() - feed.fetched > maxAgeSec
            }
            FeedRefresh.SPIKES -> Slots.spikes(cur.spikesCreatedWithin).fetches
                .any { slotNeedsNetwork(it.source, it.hours, maxAgeSec, official = it.official) }
            FeedRefresh.SLOT -> slotNeedsNetwork(cur.source, cur.hours, maxAgeSec, official = cur.ghOfficial)
        }
    }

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
            ui.value = ui.value.copy(nowSec = nowSec())
            return
        }
        if (needsNetwork(AUTO_REFRESH_SEC)) refresh(force = false) else render()
    }

    private fun troubleFor(source: Source, e: Exception): String {
        val status = e as? HttpStatusException
        val base = TrendingCore.troubleMessage(source, status?.code)
        val wait = status?.retryAfterSec
        val limited = status?.code == 403 || status?.code == 429
        if (wait != null && wait in 1..3600 && limited && "in a minute" in base) {
            val whenText = if (wait < 90) "$wait seconds" else "${(wait + 59) / 60} minutes"
            return base.replace("in a minute", "in $whenText")
        }
        return if (wait != null && wait in 1..3600 && "Try again" !in base) "$base Try again in ${wait}s." else base
    }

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
                else -> prev - rank
            }
            SpikesWordTrend(topic = topic, rank = rank, move = move)
        }
        lastSpikesWordOrder = topics.map { it.word.lowercase() }
        return trends
    }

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

    private fun previewFor(cur: TrendingUi, now: Long, options: FeedOptions): Feed? {
        if (cur.source != Source.GH) return null
        return Slots.previewKeys(cur.hours, cur.ghOfficial)
            .firstNotNullOfOrNull { TrendingCore.feed(it, cur.mode, cur.hours, now, options) }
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
        spikesSource = cur.spikesSource,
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

        /**
         * Cold-start UI from Settings + already-read tab memory (Source seam).
         * Pass [window] in unit tests to avoid loading the Rust native library.
         */
        fun coldStartUi(
            s: Settings,
            tabMemory: Map<String, TabMemory>,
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
            val spikes = feedId.isSpikes
            val world = feedId.isWorld
            val trendshift = feedId.isTrendshift
            val saved = tabMemory[feedId.tabKey]
            val hours = when {
                spikes -> Slots.spikesCreatedWithin(s.hours)
                trendshift -> TrendshiftPeriod.normalizeHours(
                    saved?.hours ?: if (s.trendshift) s.hours else TrendshiftPeriod.DAILY.hours,
                )
                else -> s.hours
            }
            val mode = if (spikes) Mode.RISING else s.mode
            val official = feedId.slotOfficial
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
                spikesCreatedWithin = if (spikes) hours else saved?.spikesCreatedWithin ?: 24,
                filter = if (spikes || world || trendshift) {
                    Filter.ALL
                } else {
                    TabMemoryStore.normalizeTabFilter(official, saved?.filter ?: Filter.ALL)
                },
                lang = if (feedId.slotSource == Source.GH) saved?.lang.orEmpty() else "",
                spikesView = if (spikes) saved?.spikesView ?: SpikesView.STORIES else SpikesView.STORIES,
                spikesSource = if (spikes) saved?.spikesSource ?: SpikesSource.ALL else SpikesSource.ALL,
            )
        }
    }
}
