@file:OptIn(ExperimentalMaterial3Api::class)
package app.karmugil.trending.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.Saved
import app.karmugil.trending.logic.Flags
import app.karmugil.trending.logic.SavedFilter
import app.karmugil.trending.logic.SavedSort
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.cardTitleMaxLines
import app.karmugil.trending.logic.filterAndSortSaved
import app.karmugil.trending.logic.formatPoints
import app.karmugil.trending.logic.formatStars
import app.karmugil.trending.logic.isRepoRead
import kotlinx.coroutines.launch

// Private until Agent M lands shared accent/motion helpers — easy to swap at merge.
private val SavedCardShape = RoundedCornerShape(14.dp)
private val ChartAccentTeal = Color(0xFF00897B)
private val ChartAccentBlue = Color(0xFF1E88E5)
private const val SavedAnimMs = 220

@Composable
private fun Modifier.savedPressScale(pressed: Boolean): Modifier {
    val reduce = LocalReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (!reduce && pressed) 0.985f else 1f,
        animationSpec = tween(if (reduce) 0 else 120),
        label = "savedPress",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
private fun Modifier.savedChipScale(selected: Boolean): Modifier {
    val reduce = LocalReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (!reduce && selected) 1.05f else 1f,
        animationSpec = tween(if (reduce) 0 else SavedAnimMs, easing = FastOutSlowInEasing),
        label = "savedChip",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
private fun savedFadeInSpec() = tween<Float>(if (LocalReduceMotion.current) 0 else SavedAnimMs)

@Composable
private fun savedFadeOutSpec() = tween<Float>(if (LocalReduceMotion.current) 0 else 160)

@Composable
private fun savedPlacementSpec() = if (LocalReduceMotion.current) {
    tween<IntOffset>(0)
} else {
    spring<IntOffset>(
        stiffness = Spring.StiffnessMediumLow,
        dampingRatio = Spring.DampingRatioNoBouncy,
    )
}

/** Reading list of saved stories with search, sort, filters, and swipe-to-remove. */
@Composable
fun SavedScreen(
    saved: List<Saved>,
    seen: List<String>,
    swipeActions: Boolean,
    nowSec: Long,
    bottomBarPadding: Dp = 0.dp,
    onOpen: (Story) -> Unit,
    onOpenThread: (Story) -> Unit,
    onShare: (Story) -> Unit,
    onRemove: (Story) -> Unit,
    onRestore: (List<Saved>) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val effectiveBottom = if (bottomBarPadding > 0.dp) bottomBarPadding else navBottom
    val latestSaved by rememberUpdatedState(saved)

    var query by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf(SavedFilter.ALL.name) }
    var sortName by rememberSaveable { mutableStateOf(SavedSort.NEWEST.name) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    val filter = remember(filterName) {
        SavedFilter.entries.firstOrNull { it.name == filterName } ?: SavedFilter.ALL
    }
    val sort = remember(sortName) {
        SavedSort.entries.firstOrNull { it.name == sortName } ?: SavedSort.NEWEST
    }
    val seenSet = remember(seen) { seen.toHashSet() }
    val visible = remember(saved, query, filter, sort, seenSet) {
        filterAndSortSaved(saved, query, filter, sort, seenSet)
    }

    fun removeWithUndo(item: Saved) {
        val before = latestSaved
        onRemove(item.story)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar("Removed from saved", actionLabel = "Undo")
            if (result == SnackbarResult.ActionPerformed) onRestore(before)
        }
    }

    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = effectiveBottom + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "header", contentType = "header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Saved",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val countText = when {
                                saved.isEmpty() -> "0 saved"
                                query.isNotBlank() || filter != SavedFilter.ALL ->
                                    "${visible.size} of ${saved.size} · ${sort.label}"
                                saved.size == 1 -> "1 story · ${sort.label}"
                                else -> "${saved.size} stories · ${sort.label}"
                            }
                            Text(
                                text = countText,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (saved.isNotEmpty()) {
                            Box {
                                IconButton(
                                    onClick = { sortMenuOpen = true },
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Icon(
                                        imageVector = NavIcons.Sort,
                                        contentDescription = "Sort saved stories",
                                        tint = colors.onBackground,
                                    )
                                }
                                DropdownMenu(
                                    expanded = sortMenuOpen,
                                    onDismissRequest = { sortMenuOpen = false },
                                ) {
                                    for (option in SavedSort.entries) {
                                        val selected = option == sort
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = option.label,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                )
                                            },
                                            trailingIcon = if (selected) {
                                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                            } else null,
                                            onClick = {
                                                sortName = option.name
                                                sortMenuOpen = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (saved.isNotEmpty()) {
                    item(key = "controls", contentType = "controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = "Search saved stories" },
                                placeholder = { Text("Search saved") },
                                singleLine = true,
                                shape = SavedCardShape,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = null,
                                        tint = colors.onSurfaceVariant,
                                    )
                                },
                                trailingIcon = if (query.isNotEmpty()) {
                                    {
                                        IconButton(
                                            onClick = { query = "" },
                                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                        ) {
                                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                        }
                                    }
                                } else null,
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                items(
                                    items = SavedFilter.entries,
                                    key = { it.name },
                                    contentType = { "filter_chip" },
                                ) { option ->
                                    val selected = option == filter
                                    FilterChip(
                                        selected = selected,
                                        onClick = { filterName = option.name },
                                        modifier = Modifier.savedChipScale(selected),
                                        label = { Text(option.label, maxLines = 1) },
                                    )
                                }
                            }
                        }
                    }
                }

                when {
                    saved.isEmpty() -> {
                        item(key = "empty", contentType = "empty") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                // DotLandscape stops when this item leaves composition (off-screen / gone).
                                DotLandscape(
                                    moving = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(150.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .semantics { contentDescription = "Calm dots while nothing is saved" },
                                )
                                Text(
                                    text = "Nothing saved yet",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onBackground,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = "Tap the bookmark on any story to keep it here.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }

                    visible.isEmpty() -> {
                        item(key = "no_matches", contentType = "empty") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "No matching stories",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onBackground,
                                )
                                TextButton(
                                    onClick = {
                                        query = ""
                                        filterName = SavedFilter.ALL.name
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text("Clear filters")
                                }
                            }
                        }
                    }

                    else -> {
                        items(
                            items = visible,
                            key = { it.story.id },
                            contentType = { "saved_card" },
                        ) { item ->
                            val read = isRepoRead(item.story, seenSet)
                            if (swipeActions) {
                                val currentItem by rememberUpdatedState(item)
                                val dismissState = rememberSwipeToDismissBoxState(
                                    confirmValueChange = { value ->
                                        if (value == SwipeToDismissBoxValue.EndToStart) {
                                            removeWithUndo(currentItem)
                                            true
                                        } else {
                                            false
                                        }
                                    },
                                )
                                LaunchedEffect(item.story.id, dismissState.currentValue) {
                                    if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
                                        dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                                    }
                                }
                                SwipeToDismissBox(
                                    state = dismissState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem(
                                            fadeInSpec = savedFadeInSpec(),
                                            fadeOutSpec = savedFadeOutSpec(),
                                            placementSpec = savedPlacementSpec(),
                                        ),
                                    enableDismissFromStartToEnd = false,
                                    enableDismissFromEndToStart = true,
                                    backgroundContent = {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(SavedCardShape)
                                                .background(colors.errorContainer)
                                                .padding(horizontal = 20.dp)
                                                .semantics { contentDescription = "Remove from saved" },
                                            contentAlignment = Alignment.CenterEnd,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = "Remove",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.onErrorContainer,
                                                )
                                                Icon(
                                                    imageVector = Icons.Filled.Delete,
                                                    contentDescription = null,
                                                    tint = colors.onErrorContainer,
                                                )
                                            }
                                        }
                                    },
                                ) {
                                    SavedCard(
                                        item = item,
                                        read = read,
                                        nowSec = nowSec,
                                        onOpen = { onOpen(item.story) },
                                        onOpenThread = { onOpenThread(item.story) },
                                        onShare = { onShare(item.story) },
                                        onRemove = { removeWithUndo(item) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            } else {
                                SavedCard(
                                    item = item,
                                    read = read,
                                    nowSec = nowSec,
                                    onOpen = { onOpen(item.story) },
                                    onOpenThread = { onOpenThread(item.story) },
                                    onShare = { onShare(item.story) },
                                    onRemove = { removeWithUndo(item) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem(
                                            fadeInSpec = savedFadeInSpec(),
                                            fadeOutSpec = savedFadeOutSpec(),
                                            placementSpec = savedPlacementSpec(),
                                        ),
                                )
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = effectiveBottom + 8.dp),
            )
        }
    }
}

@Composable
private fun SavedCard(
    item: Saved,
    read: Boolean,
    nowSec: Long,
    onOpen: () -> Unit,
    onOpenThread: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    val story = item.story
    val hn = story.id.startsWith("hn:")
    val gh = story.id.startsWith("gh:") || story.id.startsWith("ts:")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val siteText = remember(item.story.id, story.domain, story.meta, hn, gh) {
        buildList {
            add(
                when {
                    hn -> story.domain.ifEmpty { "Hacker News" }
                    gh -> "GitHub"
                    else -> story.domain.ifEmpty { "World" }
                },
            )
            if (gh && story.meta.isNotEmpty()) add(story.meta)
            if (story.has(Flags.SECURITY) && story.tag.isNotEmpty()) add(story.tag)
        }.joinToString(" · ")
    }
    val savedTimeText = remember(item.savedAt, nowSec / 60) {
        "saved ${savedAgo(item.savedAt, nowSec)}"
    }
    val sourceTint = when {
        read -> colors.onSurfaceVariant.copy(alpha = 0.55f)
        hn -> ChartAccentBlue
        gh -> ChartAccentTeal
        else -> colors.primary
    }

    Surface(
        modifier = modifier
            .savedPressScale(pressed)
            .semantics {
                contentDescription = buildString {
                    append(story.title)
                    append(". ")
                    append(siteText)
                    if (read) append(". Read")
                    append(". Saved for later")
                }
            },
        shape = SavedCardShape,
        color = if (read) colors.surfaceContainerLowest else colors.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onOpen,
                )
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = story.title,
                modifier = Modifier.padding(end = 8.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (read) FontWeight.Normal else FontWeight.SemiBold,
                color = if (read) colors.onSurfaceVariant.copy(alpha = 0.72f) else colors.onSurface,
                maxLines = cardTitleMaxLines(fontScale),
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = siteText,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = if (read) 0.65f else 1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = " · $savedTimeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = if (read) 0.65f else 1f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val metric = when {
                    hn -> formatPoints(story.score)
                    gh -> formatStars(story.score)
                    story.score > 0 -> "${TrendingCore.fmtCompact(story.score)} views"
                    else -> ""
                }
                if (metric.isNotEmpty()) {
                    Text(
                        text = metric,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (read) colors.onSurfaceVariant.copy(alpha = 0.65f) else sourceTint,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (hn && story.talk.isNotEmpty() && story.talk != story.url) {
                    IconButton(
                        onClick = onOpenThread,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Comment,
                            contentDescription = "Open discussion",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share story",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Bookmark,
                        contentDescription = "Remove from saved",
                        tint = ChartAccentTeal,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private fun savedAgo(t: Long, now: Long): String {
    if (t <= 0) return "a while ago"
    val ago = TrendingCore.fmtAgo(t, now)
    return if (ago == "now") "just now" else "$ago ago"
}
