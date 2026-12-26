package app.karmugil.trending.ui.feed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import app.karmugil.trending.logic.Source
import app.karmugil.trending.ui.AppIcons
import app.karmugil.trending.ui.DotLoadingLine
import app.karmugil.trending.ui.DotProgress
import app.karmugil.trending.ui.TrendingActions

/**
 * Slim top line: title and status on the left, Search and Filters on the right.
 * While [showOverflow] is true (bottomBarPadding == 0.dp), Radar, Saved, Alerts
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
    if (searching) {
        FeedSearchBar(
            query = ui.query,
            onQuery = actions.onQuery,
            onClose = onCloseSearch,
            modifier = modifier,
        )
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                "Trending",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                statusLine(ui),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!ui.world && !ui.feedId.isTrendshift) {
                IconButton(onClick = { buzz(); onSearch() }) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = "Search",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            if (showFilterButton && !ui.world) {
                Box(contentAlignment = Alignment.Center) {
                    IconButton(onClick = { buzz(); onOpenFilters() }) {
                        Icon(
                            AppIcons.Tune,
                            contentDescription = if (activeFilterCount > 0) {
                                "Filters, $activeFilterCount active"
                            } else {
                                "Filters"
                            },
                            tint = if (activeFilterCount > 0) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    if (activeFilterCount > 0) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(7.dp)
                                .background(colors.primary, CircleShape),
                        )
                    }
                }
            }
            if (showOverflow) {
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { buzz(); menuOpen = true }) {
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
                            text = { Text("Radar") },
                            leadingIcon = { Icon(AppIcons.Radar, contentDescription = null, tint = colors.primary) },
                            onClick = { menuOpen = false; buzz(); actions.onRadar() },
                        )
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
                                    tint = if (notifying) colors.primary else colors.onSurfaceVariant,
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
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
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
                placeholder = { Text("Search titles, sites, languages", maxLines = 1, overflow = TextOverflow.Ellipsis) },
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

/**
 * Sticky second header line: plain scrollable text tabs with a row of dots under
 * the selected tab, a trailing summary pill that opens filters, and [DotLoadingLine].
 */
@Composable
internal fun FeedStickyTabs(
    ui: TrendingUi,
    feedVisibility: FeedVisibility,
    summary: FeedSummary,
    loading: Boolean,
    showSummaryPill: Boolean,
    buzz: () -> Unit,
    actions: TrendingActions,
    onOpenFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val visibleFeeds = remember(feedVisibility) { FeedCatalog.visible(feedVisibility) }

    Column(
        modifier
            .fillMaxWidth()
            .background(colors.background.copy(alpha = 0.96f)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (id in visibleFeeds) {
                    val isSelected = ui.feedId == id
                    FeedTextTab(
                        label = id.chipLabel,
                        isSelected = isSelected,
                        onClick = {
                            buzz()
                            actions.onFeed(id)
                        },
                    )
                }
            }
            if (showSummaryPill && summary.text.isNotEmpty()) {
                ViewSummaryPill(
                    text = summary.text,
                    activeCount = summary.activeFilterCount,
                    onClick = {
                        buzz()
                        onOpenFilters()
                    },
                )
            }
        }
        DotLoadingLine(active = loading)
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
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dotColor = colors.primary
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = isSelected }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) colors.onBackground else colors.onSurfaceVariant,
            maxLines = 1,
        )
        Canvas(Modifier.width(22.dp).height(4.dp)) {
            if (!isSelected) return@Canvas
            val count = 5
            val step = size.width / count
            val cy = size.height / 2f
            for (i in 0 until count) {
                val centerBias = 1f - kotlin.math.abs(i - 2f) * 0.18f
                val r = 1.45.dp.toPx() * centerBias
                drawCircle(
                    color = dotColor.copy(alpha = 0.55f + 0.45f * centerBias),
                    radius = r,
                    center = Offset((i + 0.5f) * step, cy),
                )
            }
        }
    }
}

@Composable
private fun ViewSummaryPill(
    text: String,
    activeCount: Int,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val highlighted = activeCount > 0
    val description = if (highlighted) {
        "$text, $activeCount active ${if (activeCount == 1) "filter" else "filters"}, open filters"
    } else {
        "$text, open filters"
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (highlighted) colors.secondaryContainer else colors.surfaceContainerHigh,
        modifier = Modifier
            .widthIn(max = 180.dp)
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
                color = if (highlighted) colors.onSecondaryContainer else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (highlighted) {
                Box(
                    Modifier
                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                        .background(colors.primary, CircleShape)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$activeCount",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Slim single-line catch-up row at the top of the story list.
 * Uses [DotProgress] to reflect unread progress truthfully from [TrendingUi].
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
                Text(
                    "Clear",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onClearSearch)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
            progress.shown > 0 -> {
                DotProgress(
                    done = progress.read,
                    total = progress.shown,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${progress.read} of ${progress.shown} read",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
                if (ui.narrowed) {
                    Text(
                        "Show all",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onClearNarrowing)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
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
        ui.feedId.isTrendshift -> if (feed.total == 1L) "engagement" else "engagements"
        ui.spikes -> if (feed.matching == 1) "spike" else "spikes"
        ui.source == Source.HN -> if (feed.total == 1L) "story" else "stories"
        ui.ghOfficial -> "trending repos"
        else -> "new repos"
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
    if (ui != null && (ui.feedId.isTrendshift || (ui.source == Source.GH && ui.ghOfficial))) {
        return when (hours) {
            24 -> "this month"
            6 -> "this week"
            else -> "today"
        }
    }
    return if (hours == 1) "last hour" else "last $hours hours"
}
