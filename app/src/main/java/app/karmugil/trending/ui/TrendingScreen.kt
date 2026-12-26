package app.karmugil.trending.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import app.karmugil.trending.ui.motion.DotRefreshIndicator
import app.karmugil.trending.TrendingUi
import app.karmugil.trending.data.SnapshotStore
import app.karmugil.trending.logic.ChartMethod
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.FeedSummary
import app.karmugil.trending.logic.FeedVisibility
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.GitHubSort
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.MoverSeries
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.SpikesWordTrend
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.TimedScore
import app.karmugil.trending.logic.feedSummary
import app.karmugil.trending.logic.isRepoRead
import app.karmugil.trending.logic.isRepoSaved
import app.karmugil.trending.logic.maxListGainForEstimates
import app.karmugil.trending.logic.mergeSamplesForStory
import app.karmugil.trending.logic.moversAxisSpec
import app.karmugil.trending.logic.readProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.karmugil.trending.ui.feed.CatchUpRow
import app.karmugil.trending.ui.feed.DotSkeletonCard
import app.karmugil.trending.ui.feed.EmptyFeedState
import app.karmugil.trending.ui.feed.ErrorState
import app.karmugil.trending.ui.feed.FeedStickyTabs
import app.karmugil.trending.ui.feed.FeedTopBar
import app.karmugil.trending.ui.feed.FilterContent
import app.karmugil.trending.ui.feed.FilterSheet
import app.karmugil.trending.ui.feed.FirstLoadScene
import app.karmugil.trending.ui.feed.PartialSourceNote
import app.karmugil.trending.ui.feed.PendingUpdatePill
import app.karmugil.trending.ui.feed.ScrollToTopButton
import app.karmugil.trending.ui.feed.SpikesWordRow
import app.karmugil.trending.ui.feed.SpikesWordsEmpty
import app.karmugil.trending.ui.feed.StackAdvisoryCard
import app.karmugil.trending.ui.feed.StoryCard
import app.karmugil.trending.ui.feed.StorySheet
import app.karmugil.trending.ui.feed.TroubleBanner
import app.karmugil.trending.ui.feed.agoPhrase
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything the feed screen can ask for. */
class TrendingActions(
    val onMode: (Mode) -> Unit,
    val onHours: (Int) -> Unit,
    val onRefresh: () -> Unit,
    val onQuery: (String) -> Unit,
    val onShowMore: () -> Unit,
    val onOpen: (url: String, id: String) -> Unit,
    val onShare: (Story) -> Unit,
    val onCopy: (Story) -> Unit,
    val onMarkSeen: (String) -> Unit,
    val onMarkUnseen: (String) -> Unit,
    val onClearSeen: () -> List<String>,
    val onRestoreSeen: (List<String>) -> Unit,
    val onSettings: () -> Unit,
    val onNotificationSettings: () -> Unit,
    val onFilter: (Filter) -> Unit,
    val onTopic: (String) -> Unit,
    val onLang: (String) -> Unit,
    val onClearNarrowing: () -> Unit,
    /** Switch top tab by [FeedId] (HN, GitHub, optional World). */
    val onFeed: (FeedId) -> Unit = {},
    /** HN Spikes sort: stories vs trending words. */
    val onSpikesView: (SpikesView) -> Unit = {},
    /** Pick a trending word: filter HN Spikes stories by it. */
    val onSpikesWord: (String) -> Unit = {},
    /** HN Spikes sort: created-within window (6 / 12 / 24 hours). */
    val onSpikesCreatedWithin: (Int) -> Unit = {},
    /** Unified GitHub tab: source filter (All / Trending / Trendshift / New). */
    val onGitHubSource: (GitHubSourceFilter) -> Unit = {},
    /** Unified GitHub tab: sort order (Best rank / Most stars / Newest). */
    val onGitHubSort: (GitHubSort) -> Unit = {},
    /** Dismiss the top-of-feed stack security advisory card. */
    val onDismissAdvisory: (String) -> Unit = {},
    /** Report whether the feed list is scrolled down so GitHub merges never jump mid-scroll. */
    val onScrolledDownChange: (Boolean) -> Unit = {},
    /** Apply a deferred GitHub source update on demand. */
    val onApplyPendingGitHubUpdate: () -> Unit = {},
    /** Returns true when the story is now saved. */
    val onToggleSaved: (Story) -> Boolean,
    val onSaved: () -> Unit,
    val onDiscussions: suspend (Story) -> List<Story>,
    /** Add a topic keyword to local Settings.interests. */
    val onAddInterest: (String) -> Unit = {},
    /** Remove a topic keyword from local Settings.interests. */
    val onRemoveInterest: (String) -> Unit = {},
    /** Mute a domain or keyword across feeds. */
    val onMute: (String) -> Unit = {},
    /** Undo a mute entry. */
    val onUnmute: (String) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrendingScreen(
    ui: TrendingUi,
    notifying: Boolean,
    chartStyle: ChartStyle = ChartStyle.DOTS,
    chartMethod: ChartMethod = ChartMethod.ESTIMATE,
    saved: Set<String>,
    savedRepoKeys: Set<String> = emptySet(),
    hasInterests: Boolean,
    interests: List<String> = emptyList(),
    /** Which top tabs Settings allows — Source seam visibility. */
    feedVisibility: FeedVisibility = FeedVisibility(),
    actions: TrendingActions,
    compactCards: Boolean = true,
    swipeActions: Boolean = true,
    showMovers: Boolean = false,
    onShowMovers: (Boolean) -> Unit = {},
    bottomBarPadding: Dp = 0.dp,
    scrollToTopSignal: Int = 0,
    showNavOverflow: Boolean = bottomBarPadding == 0.dp,
) {
    val colors = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val view = LocalView.current
    val buzz: () -> Unit = { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var searching by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var sheetStoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var sheetStoryFallback by remember { mutableStateOf<Story?>(null) }
    var focusStoryId by remember { mutableStateOf<String?>(null) }
    // HN defaults to Score (false); GitHub defaults to Change (true).
    var moversDeltaMode by rememberSaveable(ui.feedId) { mutableStateOf(ui.feedId.isGithub) }
    var moversExpanded by remember(showMovers) { mutableStateOf(showMovers) }
    var lastScrollSignal by rememberSaveable { mutableIntStateOf(scrollToTopSignal) }

    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal != lastScrollSignal) {
            lastScrollSignal = scrollToTopSignal
            val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            if (atTop) {
                actions.onRefresh()
            } else if (reduceMotion) {
                listState.scrollToItem(0)
            } else {
                listState.animateScrollToItem(0)
            }
        }
    }

    val scrolledDown by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex > 1 }
    }
    LaunchedEffect(scrolledDown) {
        actions.onScrolledDownChange(scrolledDown)
    }

    val seen = remember(ui.seen) { ui.seen.toHashSet() }
    val summary = remember(
        ui.feedId, ui.hours, ui.mode, ui.filter, ui.topic, ui.lang,
        ui.spikesCreatedWithin, ui.spikesView, ui.ghSource, ui.ghSort,
    ) {
        feedSummary(
            feedId = ui.feedId,
            hours = ui.hours,
            mode = ui.mode,
            filter = ui.filter,
            topic = ui.topic,
            lang = ui.lang,
            spikesCreatedWithin = ui.spikesCreatedWithin,
            spikesView = ui.spikesView,
            ghSource = ui.ghSource,
            ghSort = ui.ghSort,
        )
    }

    val closeSearch = {
        searching = false
        actions.onQuery("")
    }
    BackHandler(enabled = searching, onBack = closeSearch)

    val clearMarks = {
        buzz()
        val before = actions.onClearSeen()
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar("Cleared ${before.size} read marks", actionLabel = "Undo")
            if (result == SnackbarResult.ActionPerformed) actions.onRestoreSeen(before)
        }
        Unit
    }
    val toggleSaved = { story: Story ->
        buzz()
        val now = actions.onToggleSaved(story)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                if (now) "Saved for later" else "Removed from saved",
                actionLabel = if (now) "View" else "Undo",
            )
            if (result == SnackbarResult.ActionPerformed) {
                if (now) actions.onSaved() else actions.onToggleSaved(story)
            }
        }
        Unit
    }
    val swipeToggleSaved = { story: Story ->
        val now = actions.onToggleSaved(story)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                if (now) "Saved" else "Removed from saved",
                actionLabel = "Undo",
            )
            if (result == SnackbarResult.ActionPerformed) {
                actions.onToggleSaved(story)
            }
        }
        Unit
    }
    val toggleReadWithUndo = { story: Story ->
        val meta = ui.ghRepoMeta[story.id]
        val wasRead = isRepoRead(story, seen, meta?.aliasIds.orEmpty())
        if (wasRead) actions.onMarkUnseen(story.id) else actions.onMarkSeen(story.id)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                if (wasRead) "Marked unread" else "Marked read",
                actionLabel = "Undo",
            )
            if (result == SnackbarResult.ActionPerformed) {
                if (wasRead) actions.onMarkSeen(story.id) else actions.onMarkUnseen(story.id)
            }
        }
        Unit
    }
    val muteWithUndo = { entry: String ->
        actions.onMute(entry)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar("Muted $entry", actionLabel = "Undo")
            if (result == SnackbarResult.ActionPerformed) {
                actions.onUnmute(entry)
            }
        }
        Unit
    }
    val longPress = { story: Story ->
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        sheetStoryId = story.id
        sheetStoryFallback = story
    }
    val jumpToMover: (MoverSeries) -> Unit = { mover ->
        buzz()
        focusStoryId = mover.id
        scope.launch {
            delay(2200)
            if (focusStoryId == mover.id) focusStoryId = null
        }
    }
    val setMoversExpanded: (Boolean) -> Unit = { next ->
        buzz()
        moversExpanded = next
        onShowMovers(next)
    }

    LaunchedEffect(ui.feedId, ui.mode, ui.hours) {
        focusStoryId = null
    }
    LaunchedEffect(ui.feedId) {
        if (ui.world) {
            showFilters = false
            searching = false
        }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val effectiveBottomPadding = if (bottomBarPadding > 0.dp) bottomBarPadding else navBottom
    val showOverflow = showNavOverflow

    // Shared period span and timed snapshots for BOTH cards and the Top-5 overview.
    val periodSec = remember(ui.feedId, ui.mode, ui.hours, ui.spikesCreatedWithin) {
        moversAxisSpec(ui.feedId, ui.mode, ui.hours, ui.spikesCreatedWithin).windowSec
    }
    val context = LocalContext.current
    val visibleRowIds = remember(ui.feed?.shown, ui.ghRepoMeta) {
        val shown = ui.feed?.shown.orEmpty()
        buildList(shown.size * 2) {
            for (s in shown) {
                add(s.id)
                ui.ghRepoMeta[s.id]?.aliasIds?.let { addAll(it) }
            }
        }.distinct()
    }
    val samplesById by produceState(
        initialValue = emptyMap<String, List<TimedScore>>(),
        visibleRowIds,
        ui.nowSec / 60,
        periodSec,
        chartStyle,
    ) {
        if (chartStyle == ChartStyle.OFF || visibleRowIds.isEmpty()) {
            value = emptyMap()
            return@produceState
        }
        val since = (ui.nowSec - periodSec - 86_400L).coerceAtLeast(0L)
        value = withContext(Dispatchers.IO) {
            try {
                SnapshotStore.get(context).samplesForIds(visibleRowIds, since).mapValues { (_, samples) ->
                    samples.map { TimedScore(it.t, it.score) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }

    var isWideScreen by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize().background(colors.background)) {
        val wide = maxWidth >= 700.dp
        isWideScreen = wide
        LaunchedEffect(wide) {
            if (wide && showFilters) showFilters = false
        }
        val list = FeedListState(
            ui = ui,
            seen = seen,
            compactCards = compactCards,
            swipeActions = swipeActions,
            onOpen = { url, id -> buzz(); actions.onOpen(url, id) },
            onLongPress = longPress,
            onShowMore = { buzz(); actions.onShowMore() },
            onClearSearch = closeSearch,
            onRetry = { buzz(); actions.onRefresh() },
            saved = saved,
            savedRepoKeys = savedRepoKeys,
            chartStyle = chartStyle,
            chartMethod = chartMethod,
            onToggleSaved = toggleSaved,
            onSwipeSaved = swipeToggleSaved,
            onToggleRead = toggleReadWithUndo,
            buzz = buzz,
            actions = actions,
            focusStoryId = focusStoryId,
            onJumpToMover = jumpToMover,
            moversExpanded = moversExpanded,
            onMoversExpandedChange = setMoversExpanded,
            moversDeltaMode = moversDeltaMode,
            onMoversDeltaMode = { moversDeltaMode = it },
            periodSec = periodSec,
            samplesById = samplesById,
        )
        val header = FeedHeaderState(
            ui = ui,
            searching = searching,
            notifying = notifying,
            hasInterests = hasInterests,
            feedVisibility = feedVisibility,
            summary = summary,
            showOverflow = showOverflow,
            buzz = buzz,
            actions = actions,
            onSearch = { searching = true },
            onCloseSearch = closeSearch,
            onOpenFilters = { showFilters = true },
            onClearMarks = clearMarks,
        )
        if (wide) {
            WideFeedLayout(header, list, listState, effectiveBottomPadding)
        } else {
            NarrowFeedLayout(header, list, listState, effectiveBottomPadding)
        }
        ScrollToTopButton(
            listState = listState,
            bottomPadding = effectiveBottomPadding,
            wide = wide,
            modifier = Modifier.align(Alignment.BottomEnd),
        )
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = effectiveBottomPadding),
        )
    }

    // Switching feeds, sort or time window starts back at the top without wiping scroll state on tab return or rotation.
    val feedScrollKey = "${ui.feedId.name}:${ui.mode.name}:${ui.hours}:${ui.spikesView.name}:${ui.ghSource.name}:${ui.ghSort.name}"
    var lastFeedScrollKey by rememberSaveable { mutableStateOf(feedScrollKey) }
    LaunchedEffect(feedScrollKey) {
        if (feedScrollKey != lastFeedScrollKey) {
            lastFeedScrollKey = feedScrollKey
            if (listState.firstVisibleItemIndex > 3) listState.scrollToItem(0)
        }
    }

    if (showFilters && !isWideScreen && !ui.world) {
        FilterSheet(
            ui = ui,
            hasInterests = hasInterests,
            feedVisibility = feedVisibility,
            buzz = buzz,
            actions = actions,
            onClearMarks = clearMarks,
            onDismiss = { showFilters = false },
        )
    }

    val sheetStory = remember(sheetStoryId, ui.feed?.shown, sheetStoryFallback) {
        val id = sheetStoryId ?: return@remember null
        ui.feed?.shown?.firstOrNull { it.id == id } ?: sheetStoryFallback?.takeIf { it.id == id }
    }
    sheetStory?.let { story ->
        val sheetMeta = ui.ghRepoMeta[story.id]
        StorySheet(
            story = story,
            read = isRepoRead(story, seen, sheetMeta?.aliasIds.orEmpty()),
            saved = isRepoSaved(story, saved, savedRepoKeys, sheetMeta?.aliasIds.orEmpty()),
            nowSec = ui.nowSec,
            interests = interests,
            repoMeta = sheetMeta,
            loadThreads = actions.onDiscussions,
            onToggleSaved = {
                sheetStoryId = null
                toggleSaved(story)
            },
            onDismiss = { sheetStoryId = null },
            onOpen = { url ->
                sheetStoryId = null
                actions.onOpen(url, story.id)
            },
            onShare = {
                sheetStoryId = null
                actions.onShare(story)
            },
            onCopy = {
                sheetStoryId = null
                actions.onCopy(story)
            },
            onToggleRead = {
                sheetStoryId = null
                toggleReadWithUndo(story)
            },
            onAddInterest = { word ->
                actions.onAddInterest(word)
                sheetStoryId = null
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar("More like “$word”")
                }
            },
            onRemoveInterest = { word ->
                actions.onRemoveInterest(word)
                sheetStoryId = null
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar("Less like “$word”")
                }
            },
            onMute = { entry ->
                sheetStoryId = null
                muteWithUndo(entry)
            },
        )
    }
}

private class FeedHeaderState(
    val ui: TrendingUi,
    val searching: Boolean,
    val notifying: Boolean,
    val hasInterests: Boolean,
    val feedVisibility: FeedVisibility,
    val summary: FeedSummary,
    val showOverflow: Boolean,
    val buzz: () -> Unit,
    val actions: TrendingActions,
    val onSearch: () -> Unit,
    val onCloseSearch: () -> Unit,
    val onOpenFilters: () -> Unit,
    val onClearMarks: () -> Unit,
)

private class FeedListState(
    val ui: TrendingUi,
    val seen: Set<String>,
    val compactCards: Boolean,
    val swipeActions: Boolean,
    val onOpen: (String, String) -> Unit,
    val onLongPress: (Story) -> Unit,
    val onShowMore: () -> Unit,
    val onClearSearch: () -> Unit,
    val onRetry: () -> Unit,
    val saved: Set<String>,
    val savedRepoKeys: Set<String>,
    val chartStyle: ChartStyle,
    val chartMethod: ChartMethod,
    val onToggleSaved: (Story) -> Unit,
    val onSwipeSaved: (Story) -> Unit,
    val onToggleRead: (Story) -> Unit,
    val buzz: () -> Unit,
    val actions: TrendingActions,
    val focusStoryId: String?,
    val onJumpToMover: (MoverSeries) -> Unit,
    val moversExpanded: Boolean,
    val onMoversExpandedChange: (Boolean) -> Unit,
    val moversDeltaMode: Boolean,
    val onMoversDeltaMode: (Boolean) -> Unit,
    val periodSec: Long,
    val samplesById: Map<String, List<TimedScore>>,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun NarrowFeedLayout(
    header: FeedHeaderState,
    list: FeedListState,
    listState: LazyListState,
    bottomPadding: Dp,
) {
    val ui = list.ui
    var isPulling by remember { mutableStateOf(false) }
    LaunchedEffect(ui.loading) {
        if (!ui.loading) isPulling = false
    }

    val scrollSignal = rememberFeedScrollSignal(listState)
    val ptrState = rememberPullToRefreshState()
    val refreshing = isPulling && ui.loading
    CompositionLocalProvider(LocalFeedScrollSignal provides scrollSignal.signal) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { isPulling = true; header.buzz(); header.actions.onRefresh() },
                state = ptrState,
                indicator = {
                    DotRefreshIndicator(
                        state = ptrState,
                        isRefreshing = refreshing,
                        color = LocalTrendingAccents.current.forFeed(ui.feedId),
                    )
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollSignal.connection),
                    contentPadding = PaddingValues(bottom = bottomPadding + 88.dp),
                ) {
                    item(key = "top") {
                        FeedTopBar(
                            ui = ui,
                            searching = header.searching,
                            notifying = header.notifying,
                            activeFilterCount = header.summary.activeFilterCount,
                            showOverflow = header.showOverflow,
                            showFilterButton = true,
                            buzz = header.buzz,
                            actions = header.actions,
                            onSearch = header.onSearch,
                            onCloseSearch = header.onCloseSearch,
                            onOpenFilters = header.onOpenFilters,
                        )
                    }
                    stickyHeader(key = "tabs") {
                        FeedStickyTabs(
                            ui = ui,
                            feedVisibility = header.feedVisibility,
                            summary = header.summary,
                            loading = ui.loading && !isPulling,
                            showSummaryPill = true,
                            buzz = header.buzz,
                            actions = header.actions,
                            onOpenFilters = header.onOpenFilters,
                        )
                    }
                    feedBodyItems(list, Modifier.padding(horizontal = 14.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WideFeedLayout(
    header: FeedHeaderState,
    list: FeedListState,
    listState: LazyListState,
    bottomPadding: Dp,
) {
    val ui = list.ui
    val horizontalSide = if (header.showOverflow) WindowInsetsSides.Horizontal else WindowInsetsSides.End
    val insets = WindowInsets.safeDrawing.only(horizontalSide + WindowInsetsSides.Top)
    var isPulling by remember { mutableStateOf(false) }
    LaunchedEffect(ui.loading) {
        if (!ui.loading) isPulling = false
    }

    Row(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
        LazyColumn(
            modifier = Modifier.width(360.dp).fillMaxHeight(),
            contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "top") {
                FeedTopBar(
                    ui = ui,
                    searching = header.searching,
                    notifying = header.notifying,
                    activeFilterCount = header.summary.activeFilterCount,
                    showOverflow = header.showOverflow,
                    showFilterButton = false,
                    buzz = header.buzz,
                    actions = header.actions,
                    onSearch = header.onSearch,
                    onCloseSearch = header.onCloseSearch,
                    onOpenFilters = header.onOpenFilters,
                )
            }
            item(key = "tabs") {
                FeedStickyTabs(
                    ui = ui,
                    feedVisibility = header.feedVisibility,
                    summary = header.summary,
                    loading = false,
                    showSummaryPill = false,
                    buzz = header.buzz,
                    actions = header.actions,
                    onOpenFilters = header.onOpenFilters,
                )
            }
            if (!ui.world) {
                item(key = "filters") {
                    FilterContent(
                        ui = ui,
                        hasInterests = header.hasInterests,
                        feedVisibility = header.feedVisibility,
                        buzz = header.buzz,
                        actions = header.actions,
                        onClearMarks = header.onClearMarks,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
        }
        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val scrollSignal = rememberFeedScrollSignal(listState)
        val ptrState = rememberPullToRefreshState()
        val refreshing = isPulling && ui.loading
        CompositionLocalProvider(LocalFeedScrollSignal provides scrollSignal.signal) {
            Column(Modifier.weight(1f)) {
                DotLoadingLine(active = ui.loading && !isPulling)
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = { isPulling = true; header.buzz(); header.actions.onRefresh() },
                    state = ptrState,
                    indicator = {
                        DotRefreshIndicator(
                            state = ptrState,
                            isRefreshing = refreshing,
                            color = LocalTrendingAccents.current.forFeed(ui.feedId),
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollSignal.connection),
                        contentPadding = PaddingValues(top = 6.dp, bottom = bottomPadding + 88.dp),
                    ) {
                        feedBodyItems(list, Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

/**
 * Stable scroll signal for charts: updates [FeedScrollSignal] without recomposing
 * cards. Fast fling is detected from fling velocity; cleared when scroll settles.
 */
@Composable
private fun rememberFeedScrollSignal(listState: LazyListState): FeedScrollSignalWithConnection {
    val signal = remember { FeedScrollSignal() }
    val density = LocalDensity.current
    val fastFlingPx = with(density) { FastFlingVelocityDpPerSec.dp.toPx() }
    val connection = remember(signal, fastFlingPx) {
        object : NestedScrollConnection {
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (abs(available.y) >= fastFlingPx) {
                    signal.isFastFling = true
                }
                return Velocity.Zero
            }
        }
    }
    LaunchedEffect(listState, signal) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            signal.isScrolling = scrolling
            if (!scrolling) signal.isFastFling = false
        }
    }
    return remember(signal, connection) {
        FeedScrollSignalWithConnection(signal = signal, connection = connection)
    }
}

@Stable
private class FeedScrollSignalWithConnection(
    val signal: FeedScrollSignal,
    val connection: NestedScrollConnection,
)

private fun LazyListScope.feedBodyItems(list: FeedListState, pad: Modifier) {
    val ui = list.ui
    when {
        ui.world -> worldFeedList(
            ui = ui,
            pad = pad,
            chartStyle = list.chartStyle,
            saved = list.saved,
            onOpen = { url, id -> list.onOpen(url, id) },
            onToggleSaved = list.onToggleSaved,
            onRetry = list.onRetry,
        )
        ui.spikes && ui.spikesView == SpikesView.WORDS -> spikesWordsList(list, pad)
        else -> storyList(list, pad)
    }
}

private fun LazyListScope.spikesWordsList(list: FeedListState, pad: Modifier) {
    val ui = list.ui
    val feed = ui.feed
    if (ui.trouble != null && feed != null) {
        item(key = "trouble") {
            TroubleBanner(
                "${ui.trouble} Cached ${agoPhrase(feed.fetched, ui.nowSec)}.",
                onRetry = list.onRetry,
                modifier = pad.padding(top = 8.dp),
            )
        }
    }
    item(key = "wordsHead") {
        Column(pad.padding(top = 10.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "Trending words",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                "↑ climbed · ↓ fell since last refresh",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    when {
        feed == null && ui.trouble != null -> item(key = "error") {
            ErrorState(ui.trouble, onRetry = list.onRetry, modifier = pad)
        }
        feed == null && !ui.loading -> item(key = "firstLoad") {
            FirstLoadScene(pad)
        }
        feed == null || ((feed.topics.isEmpty() && ui.spikesWordTrends.isEmpty()) && ui.loading) ->
            items(6, key = { "wskel:$it" }) { i ->
                DotSkeletonCard(seed = i, compact = true, modifier = pad.padding(bottom = 8.dp))
            }
        feed.topics.isEmpty() && ui.spikesWordTrends.isEmpty() -> item(key = "wordsEmpty") {
            SpikesWordsEmpty(pad)
        }
        else -> {
            val trends = ui.spikesWordTrends.ifEmpty {
                feed.topics.mapIndexed { i, topic ->
                    SpikesWordTrend(topic = topic, rank = i + 1, move = null)
                }
            }
            items(trends, key = { "word:${it.topic.word}" }) { trend ->
                SpikesWordRow(
                    trend = trend,
                    selected = ui.topic.equals(trend.topic.word, ignoreCase = true),
                    onClick = {
                        list.buzz()
                        list.actions.onSpikesWord(trend.topic.word)
                    },
                    modifier = pad.padding(bottom = 8.dp),
                )
            }
        }
    }
}

private fun LazyListScope.storyList(list: FeedListState, pad: Modifier) {
    val ui = list.ui
    val feed = ui.feed
    val advisory = ui.stackAdvisory
    if (advisory != null) {
        item(key = "stack_advisory") {
            StackAdvisoryCard(
                story = advisory,
                onOpen = { list.onOpen(advisory.url, advisory.id) },
                onDismiss = {
                    list.buzz()
                    list.actions.onDismissAdvisory(advisory.id)
                },
                modifier = pad.padding(top = 8.dp),
            )
        }
    }
    if (ui.trouble != null && feed != null) {
        item(key = "trouble") {
            TroubleBanner(
                "${ui.trouble} Cached ${agoPhrase(feed.fetched, ui.nowSec)}.",
                onRetry = list.onRetry,
                modifier = pad.padding(top = 8.dp),
            )
        }
    }
    val partialNote = ui.ghPartialNote
    if (ui.github && partialNote != null && feed != null) {
        item(key = "gh_partial") {
            PartialSourceNote(
                text = partialNote,
                onRetry = list.onRetry,
                modifier = pad.padding(top = 8.dp),
            )
        }
    }
    if (ui.github && ui.ghPendingUpdate) {
        item(key = "gh_pending") {
            PendingUpdatePill(
                onApply = {
                    list.buzz()
                    list.actions.onApplyPendingGitHubUpdate()
                },
                modifier = pad.padding(top = 8.dp),
            )
        }
    }
    when {
        feed == null && ui.trouble != null -> item(key = "error") {
            ErrorState(ui.trouble, onRetry = list.onRetry, modifier = pad)
        }
        feed == null && !ui.loading -> item(key = "firstLoad") {
            FirstLoadScene(pad)
        }
        feed == null || (feed.shown.isEmpty() && ui.loading) -> items(6, key = { "skel:$it" }) { i ->
            DotSkeletonCard(
                seed = i,
                compact = list.compactCards,
                modifier = pad.padding(top = if (i == 0) 8.dp else 0.dp, bottom = 8.dp),
            )
        }
        feed.shown.isEmpty() -> item(key = "empty") {
            EmptyFeedState(
                ui = ui,
                onClearSearch = list.onClearSearch,
                onClearNarrowing = list.actions.onClearNarrowing,
                modifier = pad,
            )
        }
        else -> {
            item(key = "catchup") {
                val aliasById = remember(ui.ghRepoMeta) {
                    ui.ghRepoMeta.mapValues { it.value.aliasIds }
                }
                val progress = remember(feed.shown, list.seen, aliasById) {
                    readProgress(feed.shown, list.seen, aliasById)
                }
                CatchUpRow(
                    ui = ui,
                    progress = progress,
                    onClearSearch = list.onClearSearch,
                    onClearNarrowing = {
                        list.buzz()
                        list.actions.onClearNarrowing()
                    },
                    modifier = pad.padding(top = 8.dp, bottom = 6.dp),
                )
            }
            // Single ordered list, period, and snapshot map shared by BOTH the Top-5 overview and every card below.
            val rows = feed.shown.distinctBy { it.id }
            val periodSec = list.periodSec
            if (list.chartStyle != ChartStyle.OFF) {
                item(key = "movers") {
                    MoversCollapsibleSection(
                        stories = rows,
                        feedId = ui.feedId,
                        mode = ui.mode,
                        nowSec = ui.nowSec,
                        hours = ui.hours,
                        spikesCreatedWithin = ui.spikesCreatedWithin,
                        chartStyle = list.chartStyle,
                        expanded = list.moversExpanded,
                        onExpandedChange = list.onMoversExpandedChange,
                        deltaMode = list.moversDeltaMode,
                        onDeltaModeChange = list.onMoversDeltaMode,
                        selectedId = list.focusStoryId,
                        onSelect = list.onJumpToMover,
                        repoMetaById = ui.ghRepoMeta,
                        samplesById = list.samplesById,
                        modifier = pad.padding(bottom = 8.dp),
                    )
                }
            }
            val maxListGain = maxListGainForEstimates(rows, ui.ghRepoMeta, ui.nowSec, periodSec, list.samplesById)
            itemsIndexed(
                items = rows,
                key = { _, story -> story.id },
                contentType = { _, _ -> if (list.compactCards) "story_compact" else "story_full" },
            ) { index, story ->
                val meta = ui.ghRepoMeta[story.id]
                val storySamples = mergeSamplesForStory(story.id, meta?.aliasIds.orEmpty(), list.samplesById)
                val reduceMotion = LocalReduceMotion.current
                val cardPad = pad.padding(bottom = if (list.compactCards) 6.dp else 8.dp)
                val cardMod = if (reduceMotion) {
                    cardPad
                } else {
                    cardPad.animateItem(
                        fadeInSpec = tween(220),
                        fadeOutSpec = tween(160),
                        placementSpec = spring(
                            stiffness = Spring.StiffnessMediumLow,
                            dampingRatio = Spring.DampingRatioNoBouncy,
                        ),
                    )
                }
                StoryCard(
                    story = story,
                    index = index,
                    ui = ui,
                    compact = list.compactCards,
                    swipeActions = list.swipeActions,
                    chartStyle = list.chartStyle,
                    chartMethod = list.chartMethod,
                    maxListGain = maxListGain,
                    repoMeta = meta,
                    periodSec = periodSec,
                    samples = storySamples,
                    read = isRepoRead(story, list.seen, meta?.aliasIds.orEmpty()),
                    saved = isRepoSaved(story, list.saved, list.savedRepoKeys, meta?.aliasIds.orEmpty()),
                    highlight = story.id == list.focusStoryId,
                    onOpen = list.onOpen,
                    onLongPress = { list.onLongPress(story) },
                    onToggleSaved = { list.onToggleSaved(story) },
                    onSwipeSaved = { list.onSwipeSaved(story) },
                    onToggleRead = { list.onToggleRead(story) },
                    modifier = cardMod,
                )
            }
            if (feed.matching > feed.shown.size) {
                item(key = "more") {
                    Box(pad.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        OutlinedButton(onClick = list.onShowMore) {
                            Text("Show more · ${feed.matching - feed.shown.size} left")
                        }
                    }
                }
            } else if (feed.shown.size >= 10) {
                item(key = "end") {
                    Text(
                        "All caught up",
                        modifier = pad.fillMaxWidth().padding(vertical = 14.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
