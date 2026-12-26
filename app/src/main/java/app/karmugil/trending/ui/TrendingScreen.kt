package app.karmugil.trending.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.karmugil.trending.TrendingUi
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.SnapshotStore
import app.karmugil.trending.logic.ChartMethod
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.Feed
import app.karmugil.trending.logic.FeedCatalog
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.FeedVisibility
import app.karmugil.trending.logic.GrowthSeries
import app.karmugil.trending.logic.growthSeries
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.Flags
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.MoverSeries
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.SpikesSource
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.SpikesWordTrend
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.TimedScore
import app.karmugil.trending.logic.Topic
import app.karmugil.trending.logic.buildMoversOverTime
import app.karmugil.trending.logic.interestKeywordFor
import app.karmugil.trending.logic.interestsContain
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything the feed screen can ask for. */
class TrendingActions(
    val onSource: (Source) -> Unit,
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
    val onRadar: () -> Unit,
    val onGhOfficial: (Boolean) -> Unit = {},
    /** Switch top tab by [FeedId] at the Source seam. */
    val onFeed: (FeedId) -> Unit = {},
    /** Spikes tab: stories vs trending words. */
    val onSpikesView: (SpikesView) -> Unit = {},
    /** Pick a trending word: filter spikes stories by it. */
    val onSpikesWord: (String) -> Unit = {},
    /** Spikes: created-within window (6 / 12 / 24 hours). */
    val onSpikesCreatedWithin: (Int) -> Unit = {},
    /** Spikes: All / HN / Trending / New. */
    val onSpikesSource: (SpikesSource) -> Unit = {},
    /** Returns true when the story is now saved. */
    val onToggleSaved: (Story) -> Boolean,
    val onSaved: () -> Unit,
    val onDiscussions: suspend (Story) -> List<Story>,
    /** Add a topic keyword to local Settings.interests. */
    val onAddInterest: (String) -> Unit = {},
    /** Remove a topic keyword from local Settings.interests. */
    val onRemoveInterest: (String) -> Unit = {},
)

private val Hours = listOf(1, 6, 12, 24)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrendingScreen(
    ui: TrendingUi,
    notifying: Boolean,
    chartStyle: ChartStyle = ChartStyle.BARS,
    chartMethod: ChartMethod = ChartMethod.ESTIMATE,
    saved: Set<String>,
    hasInterests: Boolean,
    interests: List<String> = emptyList(),
    /** Which top tabs Settings allows — Source seam visibility. */
    feedVisibility: FeedVisibility = FeedVisibility(),
    actions: TrendingActions,
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val buzz: () -> Unit = { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    var searching by rememberSaveable { mutableStateOf(false) }
    var showTopics by rememberSaveable { mutableStateOf(false) }
    var sheetFor by remember { mutableStateOf<Story?>(null) }
    var focusStoryId by remember { mutableStateOf<String?>(null) }
    val seen = remember(ui.seen) { ui.seen.toHashSet() }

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
    val longPress = { story: Story ->
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        sheetFor = story
    }
    // Absolute (#) matches the post card GrowthSpark cumulative curve by default.
    var moversDeltaMode by rememberSaveable { mutableStateOf(false) }
    val jumpToMover: (MoverSeries) -> Unit = { mover ->
        buzz()
        focusStoryId = mover.id
        scope.launch {
            delay(2200)
            if (focusStoryId == mover.id) focusStoryId = null
        }
    }

    // Clear highlight when the feed identity changes.
    LaunchedEffect(ui.feedId, ui.mode, ui.hours) {
        focusStoryId = null
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(colors.background)) {
        val wide = maxWidth >= 700.dp
        val list = ListContent(
            ui = ui,
            seen = seen,
            onOpen = { url, id -> buzz(); actions.onOpen(url, id) },
            onLongPress = longPress,
            onClearMarks = clearMarks,
            onShowMore = { buzz(); actions.onShowMore() },
            onClearSearch = closeSearch,
            onRetry = { buzz(); actions.onRefresh() },
            saved = saved,
            hasInterests = hasInterests,
            chartStyle = chartStyle,
            chartMethod = chartMethod,
            onToggleSaved = toggleSaved,
            buzz = buzz,
            actions = actions,
            focusStoryId = focusStoryId,
            onJumpToMover = jumpToMover,
            moversDeltaMode = moversDeltaMode,
            onMoversDeltaMode = { moversDeltaMode = it },
        )
        val header = HeaderContent(
            ui = ui,
            searching = searching,
            notifying = notifying,
            showTopics = showTopics,
            onToggleTopics = { showTopics = !showTopics },
            hasInterests = hasInterests,
            feedVisibility = feedVisibility,
            buzz = buzz,
            actions = actions,
            onSearch = { searching = true },
            onCloseSearch = closeSearch,
        )
        if (wide) {
            WideLayout(header, list, listState, ui)
        } else {
            NarrowLayout(header, list, listState, ui)
        }
        ScrollToTop(listState, Modifier.align(Alignment.BottomEnd), wide)
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars),
        )
    }

    // A new source, list or window starts at the top of its list.
    LaunchedEffect(ui.feedId, ui.mode, ui.hours, ui.spikesView) {
        if (listState.firstVisibleItemIndex > 3) listState.scrollToItem(0)
    }

    sheetFor?.let { story ->
        StorySheet(
            story = story,
            read = story.id in seen,
            saved = story.id in saved,
            nowSec = ui.nowSec,
            interests = interests,
            loadThreads = actions.onDiscussions,
            onToggleSaved = { sheetFor = null; toggleSaved(story) },
            onDismiss = { sheetFor = null },
            onOpen = { url -> sheetFor = null; actions.onOpen(url, story.id) },
            onShare = { sheetFor = null; actions.onShare(story) },
            onCopy = { sheetFor = null; actions.onCopy(story) },
            onToggleRead = {
                sheetFor = null
                if (story.id in seen) actions.onMarkUnseen(story.id) else actions.onMarkSeen(story.id)
            },
            onAddInterest = { word ->
                actions.onAddInterest(word)
                sheetFor = null
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar("More like “$word”")
                }
            },
            onRemoveInterest = { word ->
                actions.onRemoveInterest(word)
                sheetFor = null
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar("Less like “$word”")
                }
            },
        )
    }
}

/** The top bar and controls, shared by both layouts. */
private class HeaderContent(
    val ui: TrendingUi,
    val searching: Boolean,
    val notifying: Boolean,
    /** The topic chip row under the controls is open. */
    val showTopics: Boolean,
    val onToggleTopics: () -> Unit,
    val hasInterests: Boolean,
    val feedVisibility: FeedVisibility = FeedVisibility(),
    val buzz: () -> Unit,
    val actions: TrendingActions,
    val onSearch: () -> Unit,
    val onCloseSearch: () -> Unit,
)

/** The story list, shared by both layouts. */
private class ListContent(
    val ui: TrendingUi,
    val seen: Set<String>,
    val onOpen: (String, String) -> Unit,
    val onLongPress: (Story) -> Unit,
    val onClearMarks: () -> Unit,
    val onShowMore: () -> Unit,
    val onClearSearch: () -> Unit,
    val onRetry: () -> Unit,
    val saved: Set<String>,
    val hasInterests: Boolean,
    val chartStyle: ChartStyle,
    val chartMethod: ChartMethod,
    val onToggleSaved: (Story) -> Unit,
    val buzz: () -> Unit,
    val actions: TrendingActions,
    /** Story id highlighted from the top-movers chart; null when idle. */
    val focusStoryId: String? = null,
    val onJumpToMover: (MoverSeries) -> Unit = {},
    val moversDeltaMode: Boolean = true,
    val onMoversDeltaMode: (Boolean) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun NarrowLayout(header: HeaderContent, list: ListContent, listState: LazyListState, ui: TrendingUi) {
    val colors = MaterialTheme.colorScheme
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var isPulling by remember { mutableStateOf(false) }
    LaunchedEffect(ui.loading) {
        if (!ui.loading) isPulling = false
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        PullToRefreshBox(
            isRefreshing = isPulling && ui.loading,
            onRefresh = { isPulling = true; header.buzz(); header.actions.onRefresh() },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottom + 88.dp),
            ) {
                item(key = "top") { TopBar(header) }
                // Source, list and window stay on screen while scrolling with translucent backdrop.
                stickyHeader(key = "controls") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(colors.background.copy(alpha = 0.94f))
                    ) {
                        Controls(header, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        LoadingLine(ui.loading && !isPulling)
                        HorizontalDivider(
                            color = colors.outlineVariant.copy(alpha = 0.35f),
                            thickness = 0.5.dp,
                        )
                    }
                }
                when {
                    ui.world -> worldFeedList(
                        ui = ui,
                        pad = Modifier.padding(horizontal = 16.dp),
                        chartStyle = list.chartStyle,
                        saved = list.saved,
                        onOpen = { url, id -> list.onOpen(url, id) },
                        onToggleSaved = list.onToggleSaved,
                        onRetry = list.onRetry,
                    )
                    ui.spikes && ui.spikesView == SpikesView.WORDS ->
                        spikesWordsList(list, Modifier.padding(horizontal = 16.dp))
                    else -> storyList(list, Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WideLayout(header: HeaderContent, list: ListContent, listState: LazyListState, ui: TrendingUi) {
    val insets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var isPulling by remember { mutableStateOf(false) }
    LaunchedEffect(ui.loading) {
        if (!ui.loading) isPulling = false
    }

    Row(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
        LazyColumn(
            modifier = Modifier.width(380.dp).fillMaxHeight(),
            contentPadding = PaddingValues(bottom = bottom + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "top") { TopBar(header) }
            item(key = "controls") { Controls(header, Modifier.padding(horizontal = 16.dp)) }
        }
        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.weight(1f)) {
            LoadingLine(ui.loading && !isPulling)
            PullToRefreshBox(
                isRefreshing = isPulling && ui.loading,
                onRefresh = { isPulling = true; header.buzz(); header.actions.onRefresh() },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = bottom + 88.dp),
                ) {
                    when {
                        ui.world -> worldFeedList(
                            ui = ui,
                            pad = Modifier.padding(horizontal = 16.dp),
                            chartStyle = list.chartStyle,
                            saved = list.saved,
                            onOpen = { url, id -> list.onOpen(url, id) },
                            onToggleSaved = list.onToggleSaved,
                            onRetry = list.onRetry,
                        )
                        ui.spikes && ui.spikesView == SpikesView.WORDS ->
                            spikesWordsList(list, Modifier.padding(horizontal = 16.dp))
                        else -> storyList(list, Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingLine(loading: Boolean) {
    Box(Modifier.fillMaxWidth().height(2.dp)) {
        AnimatedVisibility(
            visible = loading,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(300)),
        ) {
            LinearProgressIndicator(Modifier.fillMaxSize(), trackColor = Color.Transparent)
        }
    }
}

@Composable
private fun TopBar(header: HeaderContent) {
    val ui = header.ui
    val colors = MaterialTheme.colorScheme
    if (header.searching) {
        SearchBar(query = ui.query, onQuery = header.actions.onQuery, onClose = header.onCloseSearch)
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "Trending",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground,
            )
            Text(
                statusLine(ui),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Surface(
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 1.dp,
            color = colors.surfaceContainer,
        ) {
            Row(
                Modifier.padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { header.buzz(); header.actions.onRadar() }, modifier = Modifier.size(36.dp)) {
                    Icon(AppIcons.Radar, contentDescription = "Radar", tint = colors.primary, modifier = Modifier.size(19.dp))
                }
                if (!ui.world && !ui.feedId.isTrendshift) {
                    IconButton(onClick = { header.buzz(); header.onSearch() }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Search, contentDescription = "Search", tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                    }
                }
                // Pull down to refresh; the bar under the controls shows a download.
                IconButton(onClick = { header.buzz(); header.actions.onSaved() }, modifier = Modifier.size(36.dp)) {
                    Icon(AppIcons.BookmarkBorder, contentDescription = "Saved stories", tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { header.buzz(); header.actions.onNotificationSettings() }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Filled.Notifications,
                        contentDescription = if (header.notifying) "Alerts are on" else "Alerts are off",
                        tint = if (header.notifying) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(19.dp),
                    )
                }
                IconButton(onClick = { header.buzz(); header.actions.onSettings() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = colors.onSurfaceVariant, modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
            }
            TextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text("Search titles, sites, languages") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Controls(header: HeaderContent, modifier: Modifier = Modifier) {
    val ui = header.ui
    val colors = MaterialTheme.colorScheme
    val isOfficial = ui.feedId == FeedId.GH_TRENDING

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 1.dp,
        color = colors.surfaceContainer,
    ) {
        Column(
            Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Row 1: Primary feed tabs from FeedCatalog (one adapter identity each).
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (id in FeedCatalog.visible(header.feedVisibility)) {
                    val selected = ui.feedId == id
                    FilterChip(
                        selected = selected,
                        onClick = {
                            header.buzz()
                            header.actions.onFeed(id)
                        },
                        label = {
                            Text(
                                id.chipLabel,
                                maxLines = 1,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primaryContainer,
                            selectedLabelColor = colors.onPrimaryContainer,
                        ),
                    )
                }
            }

            if (ui.world) return@Column

            // Shift: only Daily / Weekly / Monthly (Trendshift period pages).
            if (ui.feedId.isTrendshift) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for ((h, label) in listOf(1 to "Today", 6 to "This Week", 24 to "This Month")) {
                        val sel = ui.hours == h
                        FilterChip(
                            selected = sel,
                            onClick = {
                                header.buzz()
                                header.actions.onHours(h)
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primaryContainer,
                                selectedLabelColor = colors.onPrimaryContainer,
                            ),
                        )
                    }
                }
                return@Column
            }

            // Row 2: Minimalist horizontal strip for Time, Mode, and Filters
            val periods = when {
                ui.spikes -> listOf(6 to "≤6h", 12 to "≤12h", 24 to "≤24h")
                isOfficial -> listOf(1 to "Today", 6 to "This Week", 24 to "This Month")
                else -> listOf(1 to "1h", 6 to "6h", 12 to "12h", 24 to "24h")
            }
            val counts = ui.feed?.counts

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Time period pills (on Spikes: created-within)
                if (ui.spikes) {
                    Text(
                        "Created",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.75f),
                    )
                }
                for ((h, label) in periods) {
                    val sel = if (ui.spikes) ui.spikesCreatedWithin == h else ui.hours == h
                    FilterChip(
                        selected = sel,
                        onClick = {
                            header.buzz()
                            if (ui.spikes) header.actions.onSpikesCreatedWithin(h)
                            else header.actions.onHours(h)
                        },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primaryContainer,
                            selectedLabelColor = colors.onPrimaryContainer,
                        ),
                    )
                }

                // Spikes: Source + Stories/Words live under one "More filters" overflow chip.
                if (ui.spikes) {
                    VerticalDivider(
                        Modifier.height(18.dp).padding(horizontal = 2.dp),
                        color = colors.outlineVariant.copy(alpha = 0.5f),
                    )
                    Box {
                        var open by remember { mutableStateOf(false) }
                        val sourceLabel = when (ui.spikesSource) {
                            SpikesSource.ALL -> null
                            SpikesSource.HN -> "HN"
                            SpikesSource.TRENDING -> "Trending"
                            SpikesSource.NEW -> "New"
                        }
                        val viewLabel = if (ui.spikesView == SpikesView.WORDS) "Words" else null
                        val extras = listOfNotNull(sourceLabel, viewLabel)
                        val chipLabel = if (extras.isEmpty()) "More filters" else extras.joinToString(" · ")
                        FilterChip(
                            selected = open || extras.isNotEmpty(),
                            onClick = { header.buzz(); open = true },
                            label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                            trailingIcon = {
                                Icon(
                                    Icons.Filled.ArrowDropDown,
                                    contentDescription = "More filters",
                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.tertiaryContainer,
                                selectedLabelColor = colors.onTertiaryContainer,
                            ),
                        )
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            Text(
                                "Source",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                            for ((source, label) in listOf(
                                SpikesSource.ALL to "All",
                                SpikesSource.HN to "HN",
                                SpikesSource.TRENDING to "Trending",
                                SpikesSource.NEW to "New",
                            )) {
                                val sel = ui.spikesSource == source
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        open = false
                                        header.buzz()
                                        header.actions.onSpikesSource(source)
                                    },
                                    trailingIcon = if (sel) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                                )
                            }
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            Text(
                                "View",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                            for ((view, label) in listOf(SpikesView.STORIES to "Spikes", SpikesView.WORDS to "Words")) {
                                val sel = ui.spikesView == view
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        open = false
                                        header.buzz()
                                        header.actions.onSpikesView(view)
                                    },
                                    trailingIcon = if (sel) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                                )
                            }
                        }
                    }
                }

                // Modes (hidden on Official Trending and Spikes — Spikes is always spike-ranked)
                AnimatedVisibility(
                    visible = !isOfficial && !ui.spikes,
                    enter = fadeIn(tween(200)) + expandHorizontally(),
                    exit = fadeOut(tween(150)) + shrinkHorizontally(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        VerticalDivider(
                            Modifier.height(18.dp).padding(horizontal = 2.dp),
                            color = colors.outlineVariant.copy(alpha = 0.5f),
                        )
                        val modes = listOf(Mode.HOT to "Top", Mode.RISING to "Rising", Mode.NEW to "New")
                        for ((m, label) in modes) {
                            val sel = ui.mode == m
                            FilterChip(
                                selected = sel,
                                onClick = { header.buzz(); header.actions.onMode(m) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.secondaryContainer,
                                    selectedLabelColor = colors.onSecondaryContainer,
                                ),
                            )
                        }
                    }
                }

                // Topics and Language replace the old cards above the list.
                val topicsAvailable = !(ui.spikes && ui.spikesView == SpikesView.WORDS) &&
                    (ui.feed?.topics?.isNotEmpty() == true || ui.topic.isNotEmpty())
                val langs = ui.feed?.langs.orEmpty()
                val langAvailable = !ui.spikes && ui.source == Source.GH && (langs.isNotEmpty() || ui.lang.isNotEmpty())
                if (topicsAvailable || langAvailable) {
                    VerticalDivider(
                        Modifier.height(18.dp).padding(horizontal = 2.dp),
                        color = colors.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                if (topicsAvailable) {
                    FilterChip(
                        selected = ui.topic.isNotEmpty() || header.showTopics,
                        onClick = { header.buzz(); header.onToggleTopics() },
                        label = {
                            Text(
                                if (ui.topic.isNotEmpty()) "Topic: ${ui.topic}" else "Topics",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                            )
                        },
                        trailingIcon = {
                            Icon(
                                Icons.Filled.KeyboardArrowDown,
                                contentDescription = if (header.showTopics) "Hide topics" else "Show topics",
                                modifier = Modifier.size(FilterChipDefaults.IconSize).rotate(if (header.showTopics) 180f else 0f),
                            )
                        },
                    )
                }
                if (langAvailable) {
                    Box {
                        var open by remember { mutableStateOf(false) }
                        FilterChip(
                            selected = ui.lang.isNotEmpty(),
                            onClick = { header.buzz(); open = true },
                            label = { Text(ui.lang.ifEmpty { "Language" }, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                            trailingIcon = {
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                            },
                        )
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            DropdownMenuItem(
                                text = { Text("All languages") },
                                onClick = { open = false; if (ui.lang.isNotEmpty()) header.actions.onLang(ui.lang) },
                                trailingIcon = if (ui.lang.isEmpty()) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                            )
                            for (lang in langs) {
                                val sel = ui.lang.equals(lang.name, ignoreCase = true)
                                DropdownMenuItem(
                                    text = { Text("${lang.name}  ·  ${lang.count}") },
                                    onClick = { open = false; header.buzz(); header.actions.onLang(lang.name) },
                                    trailingIcon = if (sel) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                                )
                            }
                        }
                    }
                }

                // Unread & Interests filter chips
                if (ui.seen.isNotEmpty() || header.hasInterests) {
                    VerticalDivider(
                        Modifier.height(18.dp).padding(horizontal = 2.dp),
                        color = colors.outlineVariant.copy(alpha = 0.5f),
                    )
                    if (header.hasInterests || ui.filter == Filter.INTERESTS) {
                        val sel = ui.filter == Filter.INTERESTS
                        FilterChip(
                            selected = sel,
                            onClick = { header.buzz(); header.actions.onFilter(if (sel) Filter.ALL else Filter.INTERESTS) },
                            label = { Text(if (counts?.interest != null) "For you ${counts.interest}" else "For you", style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                    if (ui.seen.isNotEmpty() || ui.filter == Filter.UNREAD) {
                        val sel = ui.filter == Filter.UNREAD
                        FilterChip(
                            selected = sel,
                            onClick = { header.buzz(); header.actions.onFilter(if (sel) Filter.ALL else Filter.UNREAD) },
                            label = { Text(if (counts?.unread != null) "Unread ${counts.unread}" else "Unread", style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }

            // Topic chips open under the strip only when asked for.
            val topics = ui.feed?.topics.orEmpty().let { list ->
                if (ui.topic.isEmpty() || list.any { it.word.equals(ui.topic, ignoreCase = true) }) list
                else listOf(Topic(word = ui.topic, count = 0, lift = 0.0, fresh = false)) + list
            }
            AnimatedVisibility(
                visible = header.showTopics && topics.isNotEmpty() && !(ui.spikes && ui.spikesView == SpikesView.WORDS),
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(150)),
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(topics, key = { it.word }) { topic ->
                        TopicChip(
                            label = topic.word,
                            count = topic.count,
                            fresh = topic.fresh,
                            selected = ui.topic.equals(topic.word, ignoreCase = true),
                            onClick = { header.buzz(); header.actions.onTopic(topic.word) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopicChip(label: String, count: Int, fresh: Boolean, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val countColor = if (selected) colors.onSecondaryContainer else colors.primary
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                buildAnnotatedString {
                    append(label)
                    // Always show how many posts mention this topic.
                    if (count > 0) {
                        withStyle(
                            SpanStyle(
                                color = countColor,
                                fontWeight = FontWeight.Bold,
                            ),
                        ) {
                            append(" · $count")
                        }
                    }
                },
                maxLines = 1,
            )
        },
        leadingIcon = when {
            selected -> ({ Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) })
            fresh -> ({ Icon(AppIcons.TrendingUp, contentDescription = "Picking up fast", tint = colors.tertiary, modifier = Modifier.size(FilterChipDefaults.IconSize)) })
            else -> null
        },
    )
}

private fun LazyListScope.spikesWordsList(list: ListContent, pad: Modifier) {
    val ui = list.ui
    val feed = ui.feed
    if (ui.trouble != null && feed != null) {
        item(key = "trouble") {
            TroubleBanner(
                "${ui.trouble} Showing results from ${agoPhrase(feed.fetched, ui.nowSec)}.",
                onRetry = list.onRetry,
                modifier = pad.padding(top = 12.dp),
            )
        }
    }
    item(key = "wordsHead") {
        Column(pad.padding(top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
            ErrorCard(ui.trouble, onRetry = list.onRetry, modifier = pad)
        }
        feed == null -> items(6) { SkeletonCard(pad.padding(bottom = 10.dp)) }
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

@Composable
private fun SpikesWordRow(
    trend: SpikesWordTrend,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val topic = trend.topic
    val colors = MaterialTheme.colorScheme
    val move = trend.move
    val moveColor = when {
        move == null -> colors.onSurfaceVariant
        move > 0 -> Color(0xFF2E7D32)
        move < 0 -> colors.error
        else -> colors.onSurfaceVariant
    }
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.secondaryContainer else colors.surfaceContainer,
        tonalElevation = if (selected) 0.dp else 1.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "#${trend.rank}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (selected) colors.onSecondaryContainer else colors.primary,
                modifier = Modifier.width(36.dp),
            )
            Column(
                Modifier.width(52.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                when {
                    move == null -> {
                        Text(
                            "NEW",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.tertiary,
                        )
                    }
                    move > 0 -> {
                        Icon(AppIcons.TrendingUp, contentDescription = "Up $move", tint = moveColor, modifier = Modifier.size(16.dp))
                        Text("+$move", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = moveColor)
                    }
                    move < 0 -> {
                        Icon(AppIcons.TrendingDown, contentDescription = "Down ${-move}", tint = moveColor, modifier = Modifier.size(16.dp))
                        Text("$move", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = moveColor)
                    }
                    else -> {
                        Text("—", style = MaterialTheme.typography.labelSmall, color = moveColor)
                        Text("same", style = MaterialTheme.typography.labelSmall, color = moveColor)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    topic.word,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val detail = buildList {
                    add(if (topic.count == 1) "1 post" else "${topic.count} posts")
                    if (topic.lift > 0.0) add("${topic.lift}×")
                    if (topic.fresh) add("rising")
                }.joinToString(" · ")
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            WordSpark(
                count = topic.count,
                lift = topic.lift,
                fresh = topic.fresh,
                color = if (selected) colors.onSecondaryContainer else colors.primary,
            )
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = colors.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** Tiny decorative spark from post count / lift / fresh — no extra feed data needed. */
@Composable
private fun WordSpark(
    count: Int,
    lift: Double,
    fresh: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier
            .size(width = 40.dp, height = 20.dp)
            .semantics { contentDescription = "word trend spark" },
    ) {
        val n = 7
        val endH = (count.coerceIn(1, 24) / 24f).coerceIn(0.35f, 1f)
        val liftBoost = (lift / 12.0).toFloat().coerceIn(0f, 0.35f)
        val gap = 1.8.dp.toPx()
        val barW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(1.6.dp.toPx())
        for (i in 0 until n) {
            val t = i / (n - 1f)
            val rise = 0.22f + t * (endH - 0.22f)
            val wave = if (fresh) {
                0.14f * kotlin.math.sin(i * 1.8f + 0.4f)
            } else {
                0.06f * kotlin.math.sin(i * 1.2f)
            }
            val h = (rise + wave + if (i >= n - 2) liftBoost else 0f).coerceIn(0.12f, 1f)
            val barH = size.height * h
            val left = i * (barW + gap)
            drawRoundRect(
                color = color.copy(alpha = 0.30f + 0.55f * h),
                topLeft = Offset(left, size.height - barH),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
            )
        }
    }
}

@Composable
private fun SpikesWordsEmpty(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "No repeated words in this window. Try ≤24h or All sources.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Top movers score-over-time overview. Uses SnapshotStore when samples exist;
 * otherwise falls back to spark synthesis inside [buildMoversOverTime].
 */
@Composable
private fun MoversOverTimeSection(
    stories: List<Story>,
    mode: Mode,
    nowSec: Long,
    hours: Int,
    deltaMode: Boolean,
    onDeltaModeChange: (Boolean) -> Unit,
    allowEstimate: Boolean,
    selectedId: String?,
    onSelect: (MoverSeries) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val windowSec = when {
        hours in 1..168 -> hours * 3600L
        else -> 24L * 3600L
    }
    // Snapshot reads used to run on the UI thread inside composition. A locked
    // or large database then froze or killed the app while a refresh was writing.
    val samplesById by produceState(
        initialValue = emptyMap<String, List<TimedScore>>(),
        stories,
        nowSec / 60,
        windowSec,
    ) {
        val since = nowSec - windowSec
        val ids = stories.map { it.id }
        value = withContext(Dispatchers.IO) {
            try {
                SnapshotStore.get(context).samplesForIds(ids, since).mapValues { (_, samples) ->
                    samples.map { TimedScore(it.t, it.score) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }
    val chart = remember(stories, samplesById, nowSec / 60, windowSec, deltaMode, allowEstimate, mode) {
        buildMoversOverTime(
            stories = stories,
            samplesById = samplesById,
            nowSec = nowSec,
            windowSec = windowSec,
            plotLimit = 5,
            deltaMode = deltaMode,
            allowEstimate = allowEstimate,
            mode = mode,
        )
    }
    if (chart.series.isEmpty()) return
    MoversChart(
        chart = chart,
        selectedId = selectedId,
        onSelect = onSelect,
        deltaMode = deltaMode,
        onDeltaModeChange = onDeltaModeChange,
        modifier = modifier,
    )
}

private fun LazyListScope.storyList(list: ListContent, pad: Modifier) {
    val ui = list.ui
    val feed = ui.feed
    if (ui.trouble != null && feed != null) {
        item(key = "trouble") {
            TroubleBanner(
                "${ui.trouble} Showing results from ${agoPhrase(feed.fetched, ui.nowSec)}.",
                onRetry = list.onRetry,
                modifier = pad.padding(top = 12.dp),
            )
        }
    }
    if (feed?.notice != null) {
        item(key = "notice") {
            NoticeBanner(feed.notice, modifier = pad.padding(top = 12.dp))
        }
    }
    item(key = "listHead") { ListHeader(list, pad.padding(top = 16.dp, bottom = 8.dp)) }
    when {
        feed == null && ui.trouble != null -> item(key = "error") {
            ErrorCard(ui.trouble, onRetry = list.onRetry, modifier = pad)
        }
        feed == null -> items(6) { SkeletonCard(pad.padding(bottom = 10.dp)) }
        feed.shown.isEmpty() -> item(key = "empty") {
            EmptyState(ui, onClearSearch = list.onClearSearch, onClearNarrowing = list.actions.onClearNarrowing, modifier = pad)
        }
        else -> {
            if (list.chartStyle != ChartStyle.OFF) {
                item(key = "movers") {
                    MoversOverTimeSection(
                        stories = feed.shown,
                        mode = ui.mode,
                        nowSec = ui.nowSec,
                        hours = ui.hours,
                        deltaMode = list.moversDeltaMode,
                        onDeltaModeChange = list.onMoversDeltaMode,
                        allowEstimate = list.chartMethod.allowEstimate,
                        selectedId = list.focusStoryId,
                        onSelect = list.onJumpToMover,
                        modifier = pad.padding(bottom = 12.dp),
                    )
                }
            }
            // Duplicate story ids crash LazyColumn ("Key was already used").
            val rows = feed.shown.distinctBy { it.id }
            itemsIndexed(
                items = rows,
                key = { _, story -> story.id },
                contentType = { _, _ -> "story" },
            ) { index, story ->
                StoryCard(
                    story = story,
                    index = index,
                    ui = ui,
                    chartStyle = list.chartStyle,
                    chartMethod = list.chartMethod,
                    read = story.id in list.seen,
                    saved = story.id in list.saved,
                    highlight = story.id == list.focusStoryId,
                    onOpen = list.onOpen,
                    onLongPress = { list.onLongPress(story) },
                    onToggleSaved = { list.onToggleSaved(story) },
                    modifier = pad.padding(bottom = 10.dp).animateItem(
                        fadeInSpec = tween(280),
                        fadeOutSpec = tween(180),
                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioLowBouncy),
                    ),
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
                        "You're all caught up",
                        modifier = pad.fillMaxWidth().padding(vertical = 16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun ListHeader(list: ListContent, modifier: Modifier) {
    val ui = list.ui
    val feed = ui.feed
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                listTitle(ui),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
            )
            Text(listNoteFor(ui, feed), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        AnimatedVisibility(
            visible = ui.narrowed || ui.seen.isNotEmpty(),
            enter = fadeIn(tween(200)) + scaleIn(),
            exit = fadeOut(tween(150)) + scaleOut(),
        ) {
            when {
                ui.narrowed -> TextButton(onClick = { list.buzz(); list.actions.onClearNarrowing() }) { Text("Show all") }
                ui.seen.isNotEmpty() -> TextButton(onClick = list.onClearMarks) { Text("Clear read") }
            }
        }
    }
}

private fun listNoteFor(ui: TrendingUi, feed: Feed?): String {
    val narrowing = buildList {
        if (ui.topic.isNotEmpty()) add("about “${ui.topic}”")
        if (ui.lang.isNotEmpty()) add("in ${ui.lang}")
    }
    return when {
        ui.query.isNotBlank() && feed != null ->
            "${feed.matching} ${if (feed.matching == 1) "match" else "matches"} for “${ui.query.trim()}”"
        feed != null && (narrowing.isNotEmpty() || ui.filter != Filter.ALL) -> {
            val noun = if (ui.source == Source.HN) {
                if (feed.matching == 1) "story" else "stories"
            } else {
                if (feed.matching == 1) "repo" else "repos"
            }
            (listOf("${feed.matching} $noun") + narrowing).joinToString(" ")
        }
        feed != null && feed.derived && ui.source == Source.GH && ui.loading ->
            "Preview from a wider window · loading the exact list"
        ui.olderLoading -> "${listNote(ui)} · loading older stories"
        feed != null && feed.hidden > 0 ->
            "${listNote(ui)} · ${feed.hidden} spam ${if (feed.hidden == 1) "repo" else "repos"} hidden"
        else -> listNote(ui)
    }
}



private data class StoryTag(
    val label: String,
    val bg: Color,
    val fg: Color,
    val isCritical: Boolean = false,
    val isWarning: Boolean = false,
    val isSpecial: Boolean = false,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StoryCard(
    story: Story,
    index: Int,
    ui: TrendingUi,
    chartStyle: ChartStyle,
    chartMethod: ChartMethod,
    read: Boolean,
    saved: Boolean,
    highlight: Boolean = false,
    onOpen: (String, String) -> Unit,
    onLongPress: () -> Unit,
    onToggleSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(highlight) {
        if (highlight) bringIntoView.bringIntoView()
    }
    val hn = when {
        ui.spikes -> !story.id.startsWith("gh:")
        else -> ui.source == Source.HN
    }
    val isOfficialStory = story.id.startsWith("gh:trending:") ||
        (!ui.spikes && ui.source == Source.GH && ui.ghOfficial)
    val spikeSourceLabel = when {
        !ui.spikes -> null
        isOfficialStory -> "Trending"
        story.id.startsWith("gh:") -> "New"
        else -> "HN"
    }
    val faded = colors.onSurfaceVariant.copy(alpha = 0.7f)

    val isStackAffected = story.affectsStack.isNotEmpty() || story.has(Flags.STACK_AFFECTED)
    val isSecurity = story.has(Flags.SECURITY)
    val isCritical = !read && (isStackAffected || isSecurity)
    val isBreakout = !read && !isCritical && (story.has(Flags.BREAKOUT) || (story.has(Flags.RISING) && story.heat >= 40.0))

    // Animation state read is deferred to graphicsLayer so scrolling never recomposes StoryCard
    val pulseTransition = if (isCritical || isBreakout) {
        val critTransition = rememberInfiniteTransition(label = "critTransition")
        critTransition.animateFloat(
            initialValue = if (isCritical) 0.35f else 0.60f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(if (isCritical) 850 else 1300), RepeatMode.Reverse),
            label = "critAlpha",
        )
    } else null

    val accent = when {
        read -> faded
        isCritical -> colors.error
        isBreakout -> colors.primary
        ui.mode == Mode.NEW -> colors.tertiary
        else -> colors.primary
    }
    val shape = RoundedCornerShape(16.dp)
    val meta = remember(story.domain, story.meta, story.t, ui.nowSec / 60) {
        buildList {
            if (hn) {
                if (story.domain.isNotEmpty()) add(story.domain) else add("Hacker News")
                if (story.meta.isNotEmpty()) add("by ${story.meta}")
            } else if (story.meta.isNotEmpty()) {
                add(story.meta)
            }
            if (story.t > 0) add(agoPhrase(story.t, ui.nowSec))
        }.joinToString(" · ")
    }
    val saveScale by animateFloatAsState(
        targetValue = if (saved) 1.22f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "saveScale",
    )

    val barBaseColor = when {
        read -> Color.Transparent
        isCritical -> colors.error
        isBreakout -> colors.primary
        else -> accent.copy(alpha = 0.85f)
    }
    val barWidth = if (isCritical) 4.dp else 3.dp

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "cardPressScale",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoView)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        shape = shape,
        color = when {
            highlight -> colors.primaryContainer.copy(alpha = 0.42f)
            isPressed -> colors.surfaceContainerHigh
            read -> colors.surfaceContainerLow
            isCritical -> colors.errorContainer.copy(alpha = 0.14f)
            else -> colors.surfaceContainer
        },
        border = when {
            highlight -> BorderStroke(2.dp, colors.primary.copy(alpha = 0.75f))
            isPressed -> BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f))
            isCritical -> BorderStroke(1.dp, colors.error.copy(alpha = 0.35f))
            else -> null
        },
        tonalElevation = if (highlight) 3.dp else if (isPressed) 4.dp else if (read) 0.dp else if (isCritical) 2.dp else 1.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .drawBehind {
                    if (barBaseColor != Color.Transparent) {
                        val alpha = pulseTransition?.value ?: 1f
                        drawRect(
                            color = barBaseColor.copy(alpha = barBaseColor.alpha * alpha),
                            topLeft = Offset.Zero,
                            size = Size(barWidth.toPx(), size.height),
                        )
                    }
                }
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = colors.primary),
                    onClick = { onOpen(story.url, story.id) },
                    onLongClick = onLongPress,
                    onLongClickLabel = "More actions",
                ),
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 12.dp + barWidth, end = 14.dp, top = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        "#${index + 1}",
                        modifier = Modifier.width(34.dp).padding(top = 1.dp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            story.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (read) FontWeight.Normal else FontWeight.SemiBold,
                            color = if (read) faded else colors.onSurface,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (meta.isNotEmpty()) {
                            Text(
                                meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = faded,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                val tags = remember(story.flags, story.affectsStack, story.crossSource, story.matched, story.tag, spikeSourceLabel) {
                    buildList {
                        if (spikeSourceLabel != null) {
                            add(StoryTag(spikeSourceLabel, colors.secondaryContainer, colors.onSecondaryContainer))
                        }
                        if (isStackAffected) {
                            add(StoryTag("In your stack: ${story.affectsStack.ifEmpty { "dependency" }}", colors.errorContainer, colors.onErrorContainer, isCritical = true))
                        }
                        if (story.crossSource || story.has(Flags.CROSS_SOURCE)) {
                            add(StoryTag("HN + GitHub", colors.tertiaryContainer, colors.onTertiaryContainer))
                        }
                        if (story.has(Flags.NEW_AND_TRENDING)) {
                            add(StoryTag("New & Trending", colors.secondaryContainer, colors.onSecondaryContainer, isSpecial = true))
                        }
                        if (story.has(Flags.BREAKOUT)) {
                            add(StoryTag("Breakout", colors.primaryContainer, colors.onPrimaryContainer, isWarning = true))
                        }
                        if (isSecurity) {
                            add(StoryTag(story.tag.ifEmpty { "Security" }.replaceFirstChar { it.uppercase() }, colors.errorContainer, colors.onErrorContainer, isCritical = true))
                        }
                        if (story.has(Flags.RISING)) {
                            add(StoryTag("Rising fast", colors.primaryContainer, colors.onPrimaryContainer, isWarning = story.heat >= 40.0))
                        }
                        if (story.has(Flags.INTEREST)) add(StoryTag(story.matched, colors.tertiaryContainer, colors.onTertiaryContainer))
                        if (story.has(Flags.SPAM)) add(StoryTag("Likely spam", colors.surfaceVariant, colors.onSurfaceVariant))
                    }
                }
                if (tags.isNotEmpty() && !read) {
                    Row(Modifier.padding(start = 26.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (tag in tags) {
                            Tag(
                                label = tag.label,
                                bg = tag.bg,
                                fg = tag.fg,
                                isPulsing = tag.isCritical || tag.isWarning,
                                pulseState = pulseTransition,
                                isSpecial = tag.isSpecial,
                            )
                        }
                    }
                }
                val why = whyCaption(
                    story = story,
                    nowSec = ui.nowSec,
                    hours = if (ui.spikes) ui.spikesCreatedWithin else ui.hours,
                    spikes = ui.spikes,
                )
                if (why.isNotEmpty() && !read) {
                    Text(
                        why,
                        modifier = Modifier.padding(start = 26.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary.copy(alpha = 0.9f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (story.blurb.isNotEmpty()) {
                    Text(
                        story.blurb,
                        modifier = Modifier.padding(start = 26.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (read) faded else colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    Modifier.padding(start = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Stat(
                        icon = if (hn) AppIcons.ArrowUp else Icons.Filled.Star,
                        text = "${TrendingCore.fmtCompact(story.score)} ${if (hn) "pts" else "stars"}",
                        label = if (hn) "points" else "stars",
                        tint = accent,
                    )
                    if (hn) {
                        val comments = story.extra.toInt()
                        Stat(
                            icon = AppIcons.Comment,
                            text = if (comments > 0) "$comments ${if (comments == 1) "comment" else "comments"}" else "Discuss",
                            label = "comments",
                            tint = if (read) faded else colors.onSurfaceVariant,
                            onClick = { onOpen(story.talk, story.id) },
                        )
                    } else if (story.extra > 0) {
                        if (isOfficialStory) {
                            // On Spikes, ui.hours is created-within (6/12/24), not the official
                            // daily/weekly/monthly slot. Map the slot actually fetched, or stay neutral.
                            val periodLabel = when {
                                ui.spikes -> when (ui.spikesCreatedWithin) {
                                    24 -> "this month" // Spikes merge uses monthly official slot
                                    else -> "this week" // ≤6h / ≤12h use weekly official slot
                                }
                                ui.hours == 24 -> "this month"
                                ui.hours == 6 -> "this week"
                                else -> "today"
                            }
                            Stat(
                                icon = AppIcons.TrendingUp,
                                text = "+${TrendingCore.fmtCompact(story.extra)}",
                                label = "stars $periodLabel",
                                tint = if (read) faded else colors.primary,
                            )
                        } else {
                            Text(
                                "${TrendingCore.fmtCompact(story.extra)} ${if (story.extra == 1.0) "fork" else "forks"}",
                                modifier = Modifier.padding(horizontal = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = faded,
                            )
                        }
                    }
                    if (story.heat >= 1 && (ui.mode == Mode.RISING || story.has(Flags.RISING))) {
                        Stat(
                            icon = AppIcons.TrendingUp,
                            text = "${TrendingCore.fmtCompact(story.heat)}/h",
                            label = if (hn) "points per hour" else "stars per hour",
                            tint = if (read) faded else colors.primary,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (read) {
                        Text("Read", style = MaterialTheme.typography.labelSmall, color = faded)
                    }
                    IconButton(onClick = onToggleSaved, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (saved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                            contentDescription = if (saved) "Remove from saved" else "Save for later",
                            tint = if (saved) colors.primary else faded,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer {
                                    scaleX = saveScale
                                    scaleY = saveScale
                                },
                        )
                    }
                }
                if (chartStyle != ChartStyle.OFF) GrowthSpark(
                    story = story,
                    style = chartStyle,
                    allowEstimate = chartMethod.allowEstimate,
                    nowSec = ui.nowSec,
                    hours = if (ui.spikes) ui.spikesCreatedWithin else ui.hours,
                    clampToWindow = ui.spikes,
                    color = if (read) faded else accent,
                    trackColor = colors.onSurfaceVariant.copy(alpha = if (read) 0.10f else 0.14f),
                    modifier = Modifier
                        .padding(start = 26.dp, top = 4.dp)
                        .fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Stat(icon: ImageVector, text: String, label: String, tint: Color, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = "Open $label", onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(15.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = tint)
    }
}

/**
 * Compact score-over-time chart under each post.
 * Bars = gain per step (spikes light up). Line = cumulative count.
 */
@Composable
private fun GrowthSpark(
    story: Story,
    style: ChartStyle,
    allowEstimate: Boolean,
    nowSec: Long,
    hours: Int,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    /** When true (Spikes), axis labels stay inside the ≤6h/≤12h/≤24h window. */
    clampToWindow: Boolean = false,
) {
    val series = remember(
        story.id, story.spark, story.sparkline, story.score, story.extra,
        story.meta, story.heat, story.flags, story.t, nowSec / 60, hours, clampToWindow, allowEstimate,
    ) {
        // Spikes: real history when available; otherwise estimate if score/heat is meaningful.
        growthSeries(story, nowSec, allowEstimate)
    }
    val unit = when {
        story.id.startsWith("gh:trending:") -> "stars"
        story.id.startsWith("gh:") -> "stars"
        else -> "points"
    }
    val startLabel = remember(story.id, story.t, hours, clampToWindow, nowSec / 60) {
        sparkTimeStartLabel(story, hours, nowSec, clampToWindow)
    }
    val midLabel = remember(story.id, story.t, hours, clampToWindow, nowSec / 60) {
        sparkTimeMidLabel(story, hours, nowSec, clampToWindow)
    }
    GrowthSparkChart(
        series = series,
        style = style,
        unit = unit,
        startLabel = startLabel,
        midLabel = midLabel,
        endLabel = "now",
        color = color,
        trackColor = trackColor,
        modifier = modifier,
    )
}

/**
 * Shared growth chart used by HN/GitHub story cards and World Most-read.
 * Bars = per-step rates (spikes light up). Line = cumulative series.
 */
@Composable
internal fun GrowthSparkChart(
    series: GrowthSeries,
    style: ChartStyle,
    unit: String,
    startLabel: String,
    midLabel: String,
    endLabel: String,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    if (series.cumulative.size < 2 || series.rates.size < 2) return
    // Flat / empty / +0 growth is noise — never show it.
    if (!series.delta.isFinite() || series.delta < 1f) return
    if (style == ChartStyle.DOTS) {
        DotGrowthChart(
            series = series,
            unit = unit,
            startLabel = startLabel,
            midLabel = midLabel,
            endLabel = endLabel,
            color = color,
            modifier = modifier,
        )
        return
    }
    val deltaText = remember(series.delta, series.cumulative.lastOrNull()) {
        val d = series.delta
        when {
            d >= 1f -> "+${TrendingCore.fmtCompact(d.toDouble())}"
            d > 0f -> "+${"%.1f".format(d)}"
            else -> "+${TrendingCore.fmtCompact(series.cumulative.last().toDouble())}"
        }
    }
    val spikeColor = MaterialTheme.colorScheme.error
    val axisColor = color.copy(alpha = 0.55f)

    Column(
        modifier.semantics {
            contentDescription = "$unit growth chart, $deltaText, ${series.spikeCount} spikes, $startLabel to $endLabel"
        },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Canvas(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(trackColor),
            ) {
                val cumulative = series.cumulative
                val rates = series.rates
                val spikes = series.spikeMask
                val n = cumulative.size
                val padX = 6.dp.toPx()
                val padTop = 5.dp.toPx()
                val padBottom = 4.dp.toPx()
                val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
                // NaN scores used to reach Canvas and crash the process
                // (Float.coerceAtLeast does not replace NaN).
                fun finiteAtLeast(v: Float, floor: Float): Float {
                    val safe = if (v.isFinite()) v else floor
                    return if (safe < floor) floor else safe
                }
                val maxCum = finiteAtLeast(cumulative.maxOrNull() ?: 1f, 1f)
                val maxRate = finiteAtLeast(rates.maxOrNull() ?: 1f, 1f)
                val gap = (chartW / n) * 0.22f
                val barW = ((chartW / n) - gap).coerceAtLeast(1.8.dp.toPx())
                val stepX = chartW / (n - 1).coerceAtLeast(1)

                fun yOf(v: Float, max: Float): Float {
                    val frac = (if (v.isFinite()) v else 0f) / max
                    val clamped = if (frac.isFinite()) frac.coerceIn(0f, 1f) else 0f
                    return padTop + chartH * (1f - clamped)
                }
                fun yCum(v: Float): Float = yOf(v, maxCum)
                fun yRate(v: Float): Float = yOf(v, maxRate)

                for (frac in listOf(0.25f, 0.5f, 0.75f)) {
                    val y = padTop + chartH * (1f - frac)
                    drawLine(
                        color = color.copy(alpha = 0.10f),
                        start = Offset(padX, y),
                        end = Offset(size.width - padX, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                // Rate bars — spikes get a hotter fill
                if (style == ChartStyle.BARS) rates.forEachIndexed { i, rate ->
                    if (!rate.isFinite()) return@forEachIndexed
                    val xCenter = padX + i * stepX
                    val top = yRate(rate)
                    if (!xCenter.isFinite() || !top.isFinite()) return@forEachIndexed
                    val barH = (size.height - padBottom - top).coerceAtLeast(1.dp.toPx())
                    val left = xCenter - barW / 2f
                    val isSpike = spikes.getOrElse(i) { false }
                    val fill = if (isSpike) spikeColor.copy(alpha = 0.78f) else color.copy(alpha = 0.28f + 0.35f * (rate / maxRate))
                    drawRoundRect(
                        color = fill,
                        topLeft = Offset(left, top),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                    )
                }

                // Cumulative line + soft fill
                val line = Path().apply {
                    cumulative.forEachIndexed { i, v ->
                        val x = padX + i * stepX
                        val y = yCum(v)
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                }
                val fill = Path().apply {
                    addPath(line)
                    lineTo(padX + (n - 1) * stepX, size.height - padBottom)
                    lineTo(padX, size.height - padBottom)
                    close()
                }
                drawPath(
                    fill,
                    brush = Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = 0.20f), color.copy(alpha = 0.02f)),
                        startY = padTop,
                        endY = size.height,
                    ),
                )
                drawPath(
                    line,
                    color = color.copy(alpha = 0.95f),
                    style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )

                cumulative.forEachIndexed { i, v ->
                    val x = padX + i * stepX
                    val y = yCum(v)
                    val isSpike = spikes.getOrElse(i) { false }
                    val r = when {
                        i == n - 1 -> 2.8.dp.toPx()
                        isSpike -> 2.4.dp.toPx()
                        else -> 1.3.dp.toPx()
                    }
                    drawCircle(
                        color = if (isSpike) spikeColor else color.copy(alpha = if (i == n - 1) 1f else 0.55f),
                        radius = r,
                        center = Offset(x, y),
                    )
                }
            }

            Column(
                Modifier.widthIn(min = 42.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    deltaText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = color,
                    maxLines = 1,
                )
                when {
                    !series.measured && series.spikeCount > 0 -> Text(
                        "est. · ${series.spikeCount} spike${if (series.spikeCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = color.copy(alpha = 0.55f),
                        maxLines = 1,
                    )
                    series.spikeCount > 0 -> Text(
                        "${series.spikeCount} spike${if (series.spikeCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = spikeColor.copy(alpha = 0.9f),
                        maxLines = 1,
                    )
                    !series.measured -> Text(
                        "est.",
                        style = MaterialTheme.typography.labelSmall,
                        color = color.copy(alpha = 0.45f),
                        maxLines = 1,
                    )
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(end = 50.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(startLabel, style = MaterialTheme.typography.labelSmall, color = axisColor, maxLines = 1)
            if (midLabel.isNotEmpty()) {
                Text(midLabel, style = MaterialTheme.typography.labelSmall, color = axisColor.copy(alpha = 0.75f), maxLines = 1)
            }
            Text(endLabel, style = MaterialTheme.typography.labelSmall, color = axisColor, maxLines = 1)
        }
    }
}

/** Left-edge time under a growth chart. */
private fun sparkTimeStartLabel(
    story: Story,
    hours: Int,
    nowSec: Long,
    clampToWindow: Boolean,
): String {
    if (clampToWindow) {
        // Spikes ≤6h / ≤12h / ≤24h — axis matches the filter, not full post age.
        return when (hours) {
            6 -> "6h"
            12 -> "12h"
            24 -> "24h"
            else -> "${hours}h"
        }
    }
    if (story.id.startsWith("gh:trending:")) {
        return when (hours) {
            24 -> "month"
            6 -> "week"
            else -> "today"
        }
    }
    if (story.t > 0L) {
        return agoPhrase(story.t, nowSec).replace(" ago", "")
    }
    return "start"
}

/** Optional mid-axis mark under a growth chart. */
private fun sparkTimeMidLabel(
    story: Story,
    hours: Int,
    nowSec: Long,
    clampToWindow: Boolean,
): String {
    if (clampToWindow) {
        return when (hours) {
            6 -> "3h"
            12 -> "6h"
            24 -> "12h"
            else -> ""
        }
    }
    if (story.id.startsWith("gh:trending:")) {
        return when (hours) {
            24 -> "~2w"
            6 -> "~3d"
            else -> "~12h"
        }
    }
    if (story.t <= 0L) return ""
    val mid = story.t + ((nowSec - story.t) / 2).coerceAtLeast(0L)
    if (mid <= story.t || mid >= nowSec) return ""
    return agoPhrase(mid, nowSec).replace(" ago", "")
}

@Composable
private fun Tag(
    label: String,
    bg: Color,
    fg: Color,
    isPulsing: Boolean = false,
    pulseState: State<Float>? = null,
    isSpecial: Boolean = false,
) {
    Row(
        modifier = Modifier
            .background(bg, RoundedCornerShape(6.dp))
            .then(
                if (isSpecial) Modifier.border(0.75.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                else Modifier
            )
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (isPulsing && pulseState != null) {
            Box(
                Modifier
                    .size(6.dp)
                    .graphicsLayer { alpha = pulseState.value }
                    .background(fg, CircleShape)
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun SkeletonCard(modifier: Modifier) {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.35f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "pulse",
    )
    val block = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f)
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(14.dp).alpha(pulse), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth(0.9f).height(14.dp).background(block, RoundedCornerShape(4.dp)))
            Box(Modifier.fillMaxWidth(0.6f).height(14.dp).background(block, RoundedCornerShape(4.dp)))
            Box(Modifier.fillMaxWidth(0.4f).height(10.dp).background(block, RoundedCornerShape(4.dp)))
        }
    }
}

@Composable
private fun TroubleBanner(text: String, onRetry: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = colors.errorContainer) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.onErrorContainer, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onErrorContainer)
            TextButton(onClick = onRetry) { Text("Retry", color = colors.onErrorContainer, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun NoticeBanner(text: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = colors.secondaryContainer) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                AppIcons.TrendingUp,
                contentDescription = null,
                tint = colors.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSecondaryContainer)
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.error, modifier = Modifier.size(36.dp))
        Text(message, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface, textAlign = TextAlign.Center)
        Button(onClick = onRetry) { Text("Try again") }
    }
}

@Composable
private fun EmptyState(ui: TrendingUi, onClearSearch: () -> Unit, onClearNarrowing: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (ui.query.isNotBlank()) {
            Text("No matches for “${ui.query.trim()}”", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            Text("Try another word, or a wider time window.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            TextButton(onClick = onClearSearch) { Text("Clear search") }
        } else if (ui.narrowed) {
            Text("Nothing matches these filters", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            Text(
                "Try another topic or bar, or a wider time window.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = onClearNarrowing) { Text("Show all") }
        } else {
            Text("All quiet", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            Text(
                "Nothing new in the ${lastPhrase(ui.hours, ui)} yet. Try a wider window.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ScrollToTop(listState: LazyListState, modifier: Modifier, wide: Boolean) {
    val scope = rememberCoroutineScope()
    val show by remember { derivedStateOf { listState.firstVisibleItemIndex > 6 } }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    AnimatedVisibility(
        visible = show,
        modifier = modifier.padding(end = if (wide) 24.dp else 16.dp, bottom = bottom + 16.dp),
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
    ) {
        SmallFloatingActionButton(onClick = { scope.launch { listState.animateScrollToItem(0) } }) {
            Icon(AppIcons.ArrowUp, contentDescription = "Back to top")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StorySheet(
    story: Story,
    read: Boolean,
    saved: Boolean,
    nowSec: Long,
    interests: List<String> = emptyList(),
    loadThreads: suspend (Story) -> List<Story>,
    onToggleSaved: () -> Unit,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onToggleRead: () -> Unit,
    onAddInterest: (String) -> Unit = {},
    onRemoveInterest: (String) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val hn = story.id.startsWith("hn:")
    // Ask HN and other text posts link to their own thread; there is nothing else to find.
    val searchable = story.url.isNotEmpty() && (!hn || story.url != story.talk)
    val keyword = remember(story.id, story.title, story.meta, story.matched) { interestKeywordFor(story) }
    val following = keyword != null && interestsContain(interests, keyword)
    var threads by remember(story.id) { mutableStateOf<List<Story>?>(null) }
    var failed by remember(story.id) { mutableStateOf(false) }
    if (searchable) {
        LaunchedEffect(story.id) {
            try {
                threads = loadThreads(story)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp)) {
                Text(story.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3)
                val where = if (hn) story.domain.ifEmpty { "news.ycombinator.com" } else "github.com"
                Text(where, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (!hn && story.blurb.isNotEmpty()) {
                    Text(
                        story.blurb,
                        modifier = Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.outlineVariant)
            val itemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                SheetTile(AppIcons.OpenInNew, if (hn) "Article" else "Repo", Modifier.weight(1f)) { onOpen(story.url) }
                if (hn) SheetTile(AppIcons.Comment, "Comments", Modifier.weight(1f)) { onOpen(story.talk) }
                SheetTile(
                    if (saved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                    if (saved) "Saved" else "Save",
                    Modifier.weight(1f),
                    onToggleSaved,
                )
                SheetTile(Icons.Filled.Share, "Share", Modifier.weight(1f), onShare)
                SheetTile(AppIcons.Copy, "Copy link", Modifier.weight(1f), onCopy)
                SheetTile(AppIcons.Visibility, if (read) "Unread" else "Read", Modifier.weight(1f), onToggleRead)
            }
            if (keyword != null) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.outlineVariant)
                if (!following) {
                    ListItem(
                        headlineContent = { Text("More like “$keyword”") },
                        supportingContent = { Text("Add to your interests") },
                        leadingContent = { Icon(AppIcons.TrendingUp, contentDescription = null) },
                        colors = itemColors,
                        modifier = Modifier
                            .clickable { onAddInterest(keyword) }
                            .padding(horizontal = 8.dp),
                    )
                }
                if (following) {
                    ListItem(
                        headlineContent = { Text("Less like “$keyword”") },
                        supportingContent = { Text("Remove from your interests") },
                        leadingContent = { Icon(AppIcons.TrendingDown, contentDescription = null) },
                        colors = itemColors,
                        modifier = Modifier
                            .clickable { onRemoveInterest(keyword) }
                            .padding(horizontal = 8.dp),
                    )
                }
            }
            if (searchable) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.outlineVariant)
                Text(
                    if (hn) "Also discussed on Hacker News" else "Discussed on Hacker News",
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.primary,
                )
                val list = threads
                when {
                    failed -> SheetNote("Couldn't look up discussions. Check your connection.")
                    list == null -> Row(
                        Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Looking for threads…", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    list.isEmpty() -> SheetNote(if (hn) "No other threads link here." else "No threads link to this repo yet.")
                    else -> for (thread in list) {
                        ListItem(
                            headlineContent = { Text(thread.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Text(
                                    listOf(
                                        "${TrendingCore.fmtCompact(thread.score)} ${if (thread.score == 1.0) "point" else "points"}",
                                        "${TrendingCore.fmtCompact(thread.extra)} ${if (thread.extra == 1.0) "comment" else "comments"}",
                                        agoPhrase(thread.t, nowSec),
                                    ).joinToString(" · "),
                                )
                            },
                            leadingContent = { Icon(AppIcons.Comment, contentDescription = null) },
                            colors = itemColors,
                            modifier = Modifier.clickable { onOpen(thread.talk) }.padding(horizontal = 8.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp).windowInsetsPadding(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun SheetNote(text: String) {
    Text(
        text,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** One of the round action buttons across the top of the story sheet. */
@Composable
private fun SheetTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(44.dp).background(colors.secondaryContainer, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun sourceName(source: Source) = if (source == Source.HN) "Hacker News" else "GitHub"

private fun modeName(mode: Mode) = when (mode) {
    Mode.HOT -> "Top"
    Mode.RISING -> "Rising"
    Mode.NEW -> "New"
}

private fun listTitle(ui: TrendingUi): String {
    if (ui.world) return "Around the world"
    if (ui.feedId.isTrendshift) {
        return when (ui.hours) {
            24 -> "Trendshift · Monthly"
            6 -> "Trendshift · Weekly"
            else -> "Trendshift · Daily"
        }
    }
    if (ui.spikes) return "Recent high spikes"
    if (!ui.spikes && ui.source == Source.GH && ui.ghOfficial) {
        return "Engagement Trending"
    }
    val hn = ui.source == Source.HN
    return when (ui.mode) {
        Mode.HOT -> if (hn) "Top stories" else "Top new repos"
        Mode.RISING -> if (hn) "Rising now" else "Rising repos"
        Mode.NEW -> if (hn) "Newest stories" else "Newest repos"
    }
}

private fun listNote(ui: TrendingUi): String {
    if (ui.feedId.isTrendshift) {
        val window = when (ui.hours) {
            24 -> "this month"
            6 -> "this week"
            else -> "today"
        }
        return "Gained stars $window from trendshift.io · opens on GitHub"
    }
    if (ui.spikes) {
        val age = "created ≤${ui.spikesCreatedWithin}h"
        val src = when (ui.spikesSource) {
            SpikesSource.ALL -> "all sources"
            SpikesSource.HN -> "Hacker News"
            SpikesSource.TRENDING -> "GitHub Trending"
            SpikesSource.NEW -> "New Repos"
        }
        return "$age · $src · ranked by spike"
    }
    if (ui.source == Source.GH && ui.ghOfficial) {
        val window = lastPhrase(ui.hours, ui)
        return "Rising Search + New + HN, ranked by engagement · $window"
    }
    val hn = ui.source == Source.HN
    val window = lastPhrase(ui.hours)
    return when (ui.mode) {
        Mode.HOT -> if (hn) "Most points in the $window" else "Most stars among repos created in the $window"
        Mode.RISING -> if (hn) "Most points per hour since posting" else "Most stars per hour since creation"
        Mode.NEW -> if (hn) "Latest first, from the $window" else "Latest of the most-starred new repos"
    }
}

/** "last hour", "last 6 hours" or "today", "this week", "this month". */
private fun lastPhrase(hours: Int, ui: TrendingUi? = null): String {
    if (ui != null && ui.source == Source.GH && ui.ghOfficial) {
        return when (hours) {
            24 -> "this month"
            6 -> "this week"
            else -> "today"
        }
    }
    return if (hours == 1) "last hour" else "last $hours hours"
}

private fun statusLine(ui: TrendingUi): String {
    if (ui.world) {
        val feed = ui.worldFeed
        if (feed == null) return if (ui.trouble != null) "Offline" else "Loading…"
        val n = feed.news.size + feed.mostRead.size
        val fresh = if (ui.loading) "Updating…" else "Updated ${agoPhrase(feed.fetched, ui.nowSec)}"
        return "$n from Wikipedia · $fresh"
    }
    val feed = ui.feed
    if (feed == null) return if (ui.trouble != null) "Offline" else "Loading…"
    val count = TrendingCore.fmtCompact(feed.total.toDouble())
    val what = when {
        ui.feedId.isTrendshift -> if (feed.total == 1L) "engagement" else "engagements"
        ui.spikes -> if (feed.matching == 1) "spike" else "spikes"
        ui.source == Source.HN -> if (feed.total == 1L) "story" else "stories"
        ui.ghOfficial -> "trending repos"
        else -> "new repos"
    }
    val fresh = if (ui.loading) "Updating…" else "Updated ${agoPhrase(feed.fetched, ui.nowSec)}"
    return "$count $what · $fresh"
}

/** "just now" or "5m ago". */
private fun agoPhrase(t: Long, now: Long): String {
    val ago = TrendingCore.fmtAgo(t, now)
    return if (ago == "now") "just now" else "$ago ago"
}
