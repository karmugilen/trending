package app.karmugil.trending.ui.feed

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.karmugil.trending.TrendingUi
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.FeedCatalog
import app.karmugil.trending.logic.FeedSummary
import app.karmugil.trending.logic.FeedVisibility
import app.karmugil.trending.logic.ReadProgress
import app.karmugil.trending.ui.AppIcons
import app.karmugil.trending.ui.DotLoadingLine
import app.karmugil.trending.ui.DotProgress
import app.karmugil.trending.ui.LocalReduceMotion
import app.karmugil.trending.ui.LocalTrendingAccents
import app.karmugil.trending.ui.TrendingActions
import app.karmugil.trending.ui.TrendingCorners
import app.karmugil.trending.ui.TrendingSpacing
import app.karmugil.trending.ui.motion.FlowingTabDotTrack
import app.karmugil.trending.ui.motion.HapticKind
import app.karmugil.trending.ui.motion.MotionDuration
import app.karmugil.trending.ui.motion.MotionSpecs
import app.karmugil.trending.ui.motion.TabSpan
import app.karmugil.trending.ui.motion.pressScale
import app.karmugil.trending.ui.motion.rememberHapticFeedback

/**
 * Slim top line: title and status on the left, Search and Filters on the right.
 * While [showOverflow] is true (bottomBarPadding == 0.dp), Saved, Alerts,
 * and Settings remain reachable in an overflow menu.
 */
@Composable
internal fun FeedTopBar(
    ui: TrendingUi,
    searching: Boolean,
    notifying: Boolean,
    activeFilterCount: Int,
    showOverflow: Boolean,
    showFilterButton: Boolean,
    buzz: () -> Unit,
    actions: TrendingActions,
    onSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onOpenFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalTrendingAccents.current
    val reduceMotion = LocalReduceMotion.current
    val performHaptic = rememberHapticFeedback()
    val feedAccent by animateColorAsState(
        targetValue = accents.forFeed(ui.feedId),
        animationSpec = MotionSpecs.tweenOrSnap(MotionDuration.Quick, reduceMotion),
        label = "topBarAccent",
    )

    if (searching) {
        FeedSearchBar(
            query = ui.query,
            accentColor = feedAccent,
            onQuery = actions.onQuery,
            onClose = onCloseSearch,
            modifier = modifier,
        )
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = TrendingSpacing.lg, end = 6.dp, top = 6.dp, bottom = TrendingSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.sm),
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .background(feedAccent, CircleShape),
                )
                Text(
                    "Trending",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                statusLine(ui),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!ui.world) {
                val searchInteraction = remember { MutableInteractionSource() }
                IconButton(
                    onClick = { performHaptic(HapticKind.TAP); onSearch() },
                    interactionSource = searchInteraction,
                    modifier = Modifier.pressScale(searchInteraction, pressedScale = 0.90f),
                ) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = "Search",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            if (showFilterButton && !ui.world) {
                val filterInteraction = remember { MutableInteractionSource() }
                val filterTint by animateColorAsState(
                    targetValue = if (activeFilterCount > 0) feedAccent else colors.onSurfaceVariant,
                    animationSpec = MotionSpecs.tweenOrSnap(MotionDuration.Quick, reduceMotion),
                    label = "filterTint",
                )
                Box(contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = { performHaptic(HapticKind.TAP); onOpenFilters() },
                        interactionSource = filterInteraction,
                        modifier = Modifier.pressScale(filterInteraction, pressedScale = 0.90f),
                    ) {
                        Icon(
                            AppIcons.Tune,
                            contentDescription = if (activeFilterCount > 0) {
                                "Filters, $activeFilterCount active"
                            } else {
                                "Filters"
                            },
                            tint = filterTint,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    if (activeFilterCount > 0) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(7.dp)
                                .background(feedAccent, CircleShape),
                        )
                    }
                }
            }
            if (showOverflow) {
                var menuOpen by remember { mutableStateOf(false) }
                val moreInteraction = remember { MutableInteractionSource() }
                Box {
                    IconButton(
                        onClick = { performHaptic(HapticKind.TAP); menuOpen = true },
                        interactionSource = moreInteraction,
                        modifier = Modifier.pressScale(moreInteraction, pressedScale = 0.90f),
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "More",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Saved") },
                            leadingIcon = { Icon(AppIcons.BookmarkBorder, contentDescription = null) },
                            onClick = { menuOpen = false; buzz(); actions.onSaved() },
                        )
                        DropdownMenuItem(
                            text = { Text(if (notifying) "Alerts (on)" else "Alerts") },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Notifications,
                                    contentDescription = null,
                                    tint = if (notifying) accents.active else colors.onSurfaceVariant,
                                )
                            },
                            onClick = { menuOpen = false; buzz(); actions.onNotificationSettings() },
                        )
                        DropdownMenuItem(
                            text = { Text("Settings") },
                            leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                            onClick = { menuOpen = false; buzz(); actions.onSettings() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedSearchBar(
    query: String,
    accentColor: Color,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    val backInteraction = remember { MutableInteractionSource() }
    val clearInteraction = remember { MutableInteractionSource() }

    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TrendingSpacing.md, vertical = 6.dp),
        shape = TrendingCorners.card,
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = TrendingSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onClose,
                interactionSource = backInteraction,
                modifier = Modifier.pressScale(backInteraction, pressedScale = 0.90f),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
            }
            TextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text("Search titles, sites, languages", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = accentColor,
                ),
            )
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQuery("") },
                    interactionSource = clearInteraction,
                    modifier = Modifier.pressScale(clearInteraction, pressedScale = 0.90f),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                }
            }
        }
    }
}

/**
 * Sticky second header line: plain scrollable text tabs with underline dots that flow
 * smoothly to the newly tapped tab in each feed's own accent colour, a trailing summary
 * pill that opens filters, and [DotLoadingLine].
 */
@Composable
internal fun FeedStickyTabs(
    ui: TrendingUi,
    feedVisibility: FeedVisibility,
    summary: FeedSummary,
    loading: Boolean,
    showSummaryPill: Boolean,
    @Suppress("UNUSED_PARAMETER") buzz: () -> Unit,
    actions: TrendingActions,
    onOpenFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalTrendingAccents.current
    val performHaptic = rememberHapticFeedback()
    val visibleFeeds = remember(feedVisibility) { FeedCatalog.visible(feedVisibility) }
    val selectedIndex = visibleFeeds.indexOf(ui.feedId).coerceAtLeast(0)
    val activeFeedAccent = accents.forFeed(ui.feedId)

    // Store measured horizontal bounds for each visible tab so dots flow cleanly between them.
    val tabSpans = remember(visibleFeeds) {
        mutableStateListOf<TabSpan?>().apply { repeat(visibleFeeds.size) { add(null) } }
    }

    Column(
        modifier
            .fillMaxWidth()
            .background(colors.background),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = TrendingSpacing.sm, end = TrendingSpacing.md, top = TrendingSpacing.xxs, bottom = TrendingSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.sm),
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
            ) {
                Column(Modifier.width(IntrinsicSize.Max)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.xxs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        visibleFeeds.forEachIndexed { index, id ->
                            val isSelected = ui.feedId == id
                            FeedTextTab(
                                label = id.chipLabel,
                                isSelected = isSelected,
                                accentColor = accents.forFeed(id),
                                onClick = {
                                    performHaptic(HapticKind.TAB_CHANGE)
                                    actions.onFeed(id)
                                },
                                modifier = Modifier.onPlaced { coords ->
                                    val left = coords.positionInParent().x
                                    val right = left + coords.size.width
                                    val span = TabSpan(left, right)
                                    if (index < tabSpans.size && tabSpans[index] != span) {
                                        tabSpans[index] = span
                                    }
                                },
                            )
                        }
                    }
                    FlowingTabDotTrack(
                        selectedIndex = selectedIndex,
                        spans = tabSpans.toList(),
                        color = activeFeedAccent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 2.dp),
                    )
                }
            }
            if (showSummaryPill && summary.text.isNotEmpty()) {
                ViewSummaryPill(
                    text = summary.text,
                    activeCount = summary.activeFilterCount,
                    accentColor = activeFeedAccent,
                    containerColor = accents.containerForFeed(ui.feedId),
                    onContainerColor = accents.onContainerForFeed(ui.feedId),
                    onClick = {
                        performHaptic(HapticKind.TAP)
                        onOpenFilters()
                    },
                )
            }
        }
        DotLoadingLine(active = loading, color = activeFeedAccent)
        HorizontalDivider(
            color = colors.outlineVariant.copy(alpha = 0.35f),
            thickness = 0.5.dp,
        )
    }
}

@Composable
private fun FeedTextTab(
    label: String,
    isSelected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val labelColor by animateColorAsState(
        targetValue = if (isSelected) accentColor else colors.onSurfaceVariant,
        animationSpec = MotionSpecs.tweenOrSnap(MotionDuration.Quick, reduceMotion),
        label = "feedTabColor",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(TrendingCorners.chip)
            .pressScale(interactionSource, pressedScale = 0.93f)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = accentColor),
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { selected = isSelected }
            .padding(horizontal = TrendingSpacing.md, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun ViewSummaryPill(
    text: String,
    activeCount: Int,
    accentColor: Color,
    containerColor: Color,
    onContainerColor: Color,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val highlighted = activeCount > 0
    val colorSpec = MotionSpecs.tweenOrSnap<Color>(MotionDuration.Quick, reduceMotion)

    val bg by animateColorAsState(
        targetValue = if (highlighted) containerColor else colors.surfaceContainerHigh,
        animationSpec = colorSpec,
        label = "pillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (highlighted) onContainerColor else colors.onSurfaceVariant,
        animationSpec = colorSpec,
        label = "pillFg",
    )
    val badgePop = remember { Animatable(1f) }
    LaunchedEffect(activeCount, reduceMotion) {
        if (reduceMotion || activeCount <= 0) {
            badgePop.snapTo(1f)
            return@LaunchedEffect
        }
        badgePop.snapTo(0.8f)
        badgePop.animateTo(1f, MotionSpecs.popSpring(reduceMotion = false))
    }

    val description = if (highlighted) {
        "$text, $activeCount active ${if (activeCount == 1) "filter" else "filters"}, open filters"
    } else {
        "$text, open filters"
    }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = TrendingCorners.pill,
        color = bg,
        border = if (highlighted) BorderStroke(0.85.dp, accentColor.copy(alpha = 0.48f)) else null,
        modifier = Modifier
            .widthIn(max = 184.dp)
            .pressScale(interactionSource, pressedScale = 0.94f)
            .semantics { contentDescription = description },
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (highlighted) {
                Box(
                    Modifier
                        .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                        .graphicsLayer {
                            val s = badgePop.value
                            scaleX = s
                            scaleY = s
                        }
                        .background(accentColor, CircleShape)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$activeCount",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (LocalTrendingAccents.current.isDark) Color(0xFF14100C) else Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Slim single-line catch-up row at the top of the story list.
 * Uses [DotProgress] to reflect unread progress truthfully from [TrendingUi],
 * tinted with the active feed's accent colour.
 */
@Composable
internal fun CatchUpRow(
    ui: TrendingUi,
    progress: ReadProgress,
    onClearSearch: () -> Unit,
    onClearNarrowing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalTrendingAccents.current
    val feedAccent = accents.forFeed(ui.feedId)
    val performHaptic = rememberHapticFeedback()
    val feed = ui.feed

    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when {
            ui.query.isNotBlank() && feed != null -> {
                Text(
                    "${feed.matching} ${if (feed.matching == 1) "match" else "matches"} for “${ui.query.trim()}”",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val clearInteraction = remember { MutableInteractionSource() }
                Text(
                    "Clear",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = feedAccent,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(TrendingCorners.small)
                        .pressScale(clearInteraction, pressedScale = 0.93f)
                        .clickable(
                            interactionSource = clearInteraction,
                            indication = ripple(color = feedAccent),
                            onClick = { performHaptic(HapticKind.TAP); onClearSearch() },
                        )
                        .padding(horizontal = 6.dp, vertical = TrendingSpacing.xs),
                )
            }
            progress.shown > 0 -> {
                DotProgress(
                    done = progress.read,
                    total = progress.shown,
                    color = feedAccent,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${progress.read} of ${progress.shown} read",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
                if (ui.narrowed) {
                    val showAllInteraction = remember { MutableInteractionSource() }
                    Text(
                        "Show all",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = feedAccent,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(TrendingCorners.small)
                            .pressScale(showAllInteraction, pressedScale = 0.93f)
                            .clickable(
                                interactionSource = showAllInteraction,
                                indication = ripple(color = feedAccent),
                                onClick = { performHaptic(HapticKind.TAP); onClearNarrowing() },
                            )
                            .padding(horizontal = 6.dp, vertical = TrendingSpacing.xs),
                    )
                }
            }
        }
    }
}

internal fun statusLine(ui: TrendingUi): String {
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
        ui.spikes -> if (feed.matching == 1) "spike" else "spikes"
        ui.github -> if (feed.total == 1L) "repo" else "repos"
        else -> if (feed.total == 1L) "story" else "stories"
    }
    val fresh = when {
        ui.loading -> "Updating…"
        ui.olderLoading -> "Loading older…"
        else -> "Updated ${agoPhrase(feed.fetched, ui.nowSec)}"
    }
    return "$count $what · $fresh"
}

/** "just now" or "5m ago". */
internal fun agoPhrase(t: Long, now: Long): String {
    val ago = TrendingCore.fmtAgo(t, now)
    return if (ago == "now") "just now" else "$ago ago"
}

/** Short age for compact cards: "now", "5m", "2h", "3d". */
internal fun shortAge(t: Long, now: Long): String = TrendingCore.fmtAgo(t, now)

/** "last hour", "last 6 hours" or "today", "this week", "this month". */
internal fun lastPhrase(hours: Int, ui: TrendingUi? = null): String {
    if (ui != null && ui.github) {
        return when (hours) {
            24 -> "this month"
            6 -> "this week"
            else -> "today"
        }
    }
    return if (hours == 1) "last hour" else "last $hours hours"
}
