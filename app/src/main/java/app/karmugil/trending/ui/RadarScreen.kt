package app.karmugil.trending.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.Briefing
import app.karmugil.trending.logic.Flags
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.briefingUniqueStories
import app.karmugil.trending.logic.cardTitleMaxLines
import app.karmugil.trending.logic.formatPoints
import app.karmugil.trending.logic.formatStars
import app.karmugil.trending.logic.radarHeadline
import app.karmugil.trending.ui.feed.CompactCommentAction

/** Daily "catch up" briefing page. */
@Composable
fun RadarScreen(
    briefing: Briefing?,
    loading: Boolean,
    nowSec: Long,
    seen: List<String> = emptyList(),
    bottomBarPadding: Dp = 0.dp,
    onOpen: (Story) -> Unit,
    onOpenThread: (Story) -> Unit,
    onToggleSave: (Story) -> Unit,
    isSaved: (String) -> Boolean,
    onMarkCaughtUp: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val effectiveBottom = if (bottomBarPadding > 0.dp) bottomBarPadding else navBottom
    val listState = rememberLazyListState()

    val seenSet = remember(seen) { seen.toHashSet() }
    val uniqueStories = remember(briefing) {
        if (briefing == null) emptyList() else briefingUniqueStories(briefing)
    }
    val totalCount = uniqueStories.size
    val readCount = remember(uniqueStories, seenSet) {
        uniqueStories.count { it.id in seenSet }
    }
    val headline = remember(briefing, totalCount, nowSec, loading) {
        when {
            briefing == null && loading -> "Checking radar…"
            briefing == null -> "Pull or tap refresh to load"
            else -> radarHeadline(totalCount, briefing.periodStart, nowSec)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter),
        ) {
            RadarDotHeader(
                headline = headline,
                loading = loading,
                canMarkAll = totalCount > 0,
                onMarkCaughtUp = onMarkCaughtUp,
                onRefresh = onRefresh,
            )

            if (briefing != null && totalCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DotProgress(
                        done = readCount,
                        total = totalCount,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "$readCount/$totalCount read",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = colors.outlineVariant.copy(alpha = 0.4f),
            )

            val listBottomPadding = effectiveBottom + 24.dp

            when {
                briefing == null && loading -> {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = listBottomPadding,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(4) { i ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceContainer,
                            ) {
                                DotSkeleton(
                                    seed = i + 3,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(92.dp)
                                        .padding(8.dp),
                                )
                            }
                        }
                    }
                }

                briefing == null || totalCount == 0 -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 24.dp,
                            bottom = listBottomPadding,
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        item(key = "empty") {
                            RadarEmptyState(
                                onRefresh = onRefresh,
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = listBottomPadding,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (briefing.affectsYou.isNotEmpty()) {
                            item(key = "hdr_affects") {
                                RadarSectionHeader(
                                    title = "AFFECTS YOUR STACK",
                                    dotColor = colors.error,
                                )
                            }
                            items(briefing.affectsYou, key = { "affects_${it.id}" }) { story ->
                                RadarStoryCard(
                                    story = story,
                                    nowSec = nowSec,
                                    read = story.id in seenSet,
                                    saved = isSaved(story.id),
                                    badge = if (story.affectsStack.isNotEmpty()) {
                                        "Affects ${story.affectsStack}"
                                    } else {
                                        "Affects stack"
                                    },
                                    badgeIsAlert = true,
                                    onOpen = onOpen,
                                    onOpenThread = onOpenThread,
                                    onToggleSave = onToggleSave,
                                )
                            }
                        }

                        if (briefing.brokeOut.isNotEmpty()) {
                            item(key = "hdr_broke") {
                                RadarSectionHeader(
                                    title = "BROKE OUT",
                                    dotColor = colors.primary,
                                )
                            }
                            items(briefing.brokeOut, key = { "broke_${it.id}" }) { story ->
                                RadarStoryCard(
                                    story = story,
                                    nowSec = nowSec,
                                    read = story.id in seenSet,
                                    saved = isSaved(story.id),
                                    badge = story.tag,
                                    badgeIsAlert = story.tag.isNotEmpty() || story.has(Flags.SECURITY),
                                    onOpen = onOpen,
                                    onOpenThread = onOpenThread,
                                    onToggleSave = onToggleSave,
                                )
                            }
                        }

                        if (briefing.crossSource.isNotEmpty()) {
                            item(key = "hdr_cross") {
                                RadarSectionHeader(
                                    title = "CROSS-SOURCE",
                                    dotColor = colors.tertiary,
                                )
                            }
                            items(briefing.crossSource, key = { "cross_${it.id}" }) { story ->
                                RadarStoryCard(
                                    story = story,
                                    nowSec = nowSec,
                                    read = story.id in seenSet,
                                    saved = isSaved(story.id),
                                    badge = story.tag.ifEmpty { "HN & GitHub" },
                                    badgeIsAlert = story.tag.isNotEmpty() || story.has(Flags.SECURITY),
                                    onOpen = onOpen,
                                    onOpenThread = onOpenThread,
                                    onToggleSave = onToggleSave,
                                )
                            }
                        }

                        if (briefing.forYou.isNotEmpty()) {
                            item(key = "hdr_for") {
                                RadarSectionHeader(
                                    title = "FOR YOU",
                                    dotColor = colors.secondary,
                                )
                            }
                            items(briefing.forYou, key = { "for_${it.id}" }) { story ->
                                RadarStoryCard(
                                    story = story,
                                    nowSec = nowSec,
                                    read = story.id in seenSet,
                                    saved = isSaved(story.id),
                                    badge = story.tag.ifEmpty { story.matched },
                                    badgeIsAlert = story.tag.isNotEmpty() || story.has(Flags.SECURITY),
                                    onOpen = onOpen,
                                    onOpenThread = onOpenThread,
                                    onToggleSave = onToggleSave,
                                )
                            }
                        }

                        item(key = "caught_up") {
                            CaughtUpCard(
                                reviewedCount = briefing.caughtUpCount.coerceAtLeast(totalCount),
                                allRead = readCount >= totalCount,
                                onMarkCaughtUp = onMarkCaughtUp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadarDotHeader(
    headline: String,
    loading: Boolean,
    canMarkAll: Boolean,
    onMarkCaughtUp: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        // Dedicated dot-radar strip above the text so the radar ring never touches text at any font scale.
        DotRadar(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            moving = loading,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Radar",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = headline,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.primary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (canMarkAll) {
                IconButton(
                    onClick = onMarkCaughtUp,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = NavIcons.DoneAll,
                        contentDescription = "Mark all as read",
                        tint = colors.onBackground,
                    )
                }
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh radar",
                    tint = colors.onBackground,
                )
            }
        }
    }
}

@Composable
private fun RadarSectionHeader(title: String, dotColor: Color) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RadarStoryCard(
    story: Story,
    nowSec: Long,
    read: Boolean,
    saved: Boolean,
    badge: String,
    badgeIsAlert: Boolean,
    onOpen: (Story) -> Unit,
    onOpenThread: (Story) -> Unit,
    onToggleSave: (Story) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    val isAlert = !read && badgeIsAlert
    val isGh = story.id.startsWith("gh:")
    val siteText = remember(story.id, story.domain, story.meta, isGh) {
        if (isGh) story.meta.ifEmpty { "github.com" } else story.domain
    }
    val statsText = remember(story.id, story.score, story.heat, story.t, nowSec / 60, isGh) {
        buildList {
            add(if (isGh) formatStars(story.score) else formatPoints(story.score))
            if (story.heat >= 10.0) add("+${story.heat.toInt()}/h")
            add(TrendingCore.fmtAgo(story.t, nowSec))
        }.joinToString(" · ")
    }
    val hasThread = story.talk.isNotEmpty() && story.talk != story.url && story.extra > 0
    val metaColor = colors.onSurfaceVariant.copy(alpha = if (read) 0.65f else 1f)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(story) },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                read -> colors.surfaceContainerLowest
                isAlert -> colors.errorContainer.copy(alpha = 0.16f)
                else -> colors.surfaceContainer
            },
        ),
        border = if (isAlert) BorderStroke(1.dp, colors.error.copy(alpha = 0.45f)) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (badge.isNotEmpty()) {
                    val container = when {
                        badgeIsAlert && !read -> colors.errorContainer
                        badgeIsAlert -> colors.errorContainer.copy(alpha = 0.45f)
                        !read -> colors.tertiaryContainer
                        else -> colors.tertiaryContainer.copy(alpha = 0.45f)
                    }
                    val content = when {
                        badgeIsAlert -> colors.onErrorContainer
                        else -> colors.onTertiaryContainer
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = container,
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = content.copy(alpha = if (read) 0.65f else 1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                Text(
                    text = story.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (read) FontWeight.Normal else FontWeight.SemiBold,
                    color = if (read) colors.onSurfaceVariant.copy(alpha = 0.72f) else colors.onSurface,
                    maxLines = cardTitleMaxLines(fontScale),
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (siteText.isNotEmpty()) {
                            Text(
                                text = siteText,
                                modifier = Modifier.weight(1f, fill = false),
                                style = MaterialTheme.typography.bodySmall,
                                color = metaColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = if (siteText.isNotEmpty()) " · $statsText" else statsText,
                            style = MaterialTheme.typography.bodySmall,
                            color = metaColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (hasThread) {
                        val count = story.extra.toInt()
                        CompactCommentAction(
                            text = "$count",
                            tint = metaColor,
                            contentDescription = if (count == 1) "1 comment, open discussion" else "$count comments, open discussion",
                            onClick = { onOpenThread(story) },
                        )
                    }
                }
            }
            IconButton(
                onClick = { onToggleSave(story) },
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = if (saved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                    contentDescription = if (saved) "Remove from saved" else "Save story",
                    tint = if (saved) colors.primary else colors.onSurfaceVariant.copy(alpha = if (read) 0.55f else 1f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun RadarEmptyState(
    onRefresh: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DotLandscape(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(16.dp)),
        )
        Text(
            text = "All caught up",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Nothing new since you last looked.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(
            onClick = onRefresh,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Refresh")
        }
    }
}

@Composable
private fun CaughtUpCard(
    reviewedCount: Int,
    allRead: Boolean,
    onMarkCaughtUp: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DotLandscape(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Text(
                text = if (allRead) "All caught up" else "Done with this briefing?",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "$reviewedCount ${if (reviewedCount == 1) "item" else "items"} in this catch-up.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onMarkCaughtUp,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(NavIcons.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Mark all as read")
            }
        }
    }
}
