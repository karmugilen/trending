package app.karmugil.trending.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.MergedRepoMeta
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.formatPointsLong
import app.karmugil.trending.logic.interestKeywordFor
import app.karmugil.trending.logic.interestsContain
import app.karmugil.trending.logic.muteSuggestionsFor
import app.karmugil.trending.ui.AppIcons
import app.karmugil.trending.ui.LocalTrendingAccents
import app.karmugil.trending.ui.TrendingCorners
import app.karmugil.trending.ui.TrendingSpacing
import app.karmugil.trending.ui.motion.DotRefreshRing
import app.karmugil.trending.ui.motion.HapticKind
import app.karmugil.trending.ui.motion.pressScale
import app.karmugil.trending.ui.motion.rememberHapticFeedback
import app.karmugil.trending.ui.motion.rememberSheetStaggerProgress
import app.karmugil.trending.ui.motion.staggeredEntrance
import kotlinx.coroutines.CancellationException

/**
 * Long-press story action sheet: open, comments, save, share, copy, read/unread,
 * interest tuning, mute site/topic, and related HN discussions.
 * Sections stagger in smoothly on open with immediate touch feedback and light haptics.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun StorySheet(
    story: Story,
    read: Boolean,
    saved: Boolean,
    nowSec: Long,
    interests: List<String> = emptyList(),
    repoMeta: MergedRepoMeta? = null,
    loadThreads: suspend (Story) -> List<Story>,
    onToggleSaved: () -> Unit,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onToggleRead: () -> Unit,
    onAddInterest: (String) -> Unit = {},
    onRemoveInterest: (String) -> Unit = {},
    onMute: (String) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalTrendingAccents.current
    val performHaptic = rememberHapticFeedback()
    val hn = story.id.startsWith("hn:")
    val feedId = if (hn) FeedId.HN else FeedId.GITHUB
    val feedAccent = accents.forFeed(feedId)
    val feedContainer = accents.containerForFeed(feedId)
    val onFeedContainer = accents.onContainerForFeed(feedId)

    val searchable = story.url.isNotEmpty() && (!hn || story.url != story.talk)
    val keyword = remember(story.id, story.title, story.meta, story.matched) { interestKeywordFor(story) }
    val following = keyword != null && interestsContain(interests, keyword)
    val mute = remember(story.id, story.domain, story.url, story.title, story.meta, story.matched) {
        muteSuggestionsFor(story)
    }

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

    val stagger = rememberSheetStaggerProgress(key = story.id)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = TrendingCorners.sheet,
        containerColor = colors.surfaceContainerLow,
    ) {
        var sectionIndex = 0
        fun nextStagger(): Modifier = Modifier.staggeredEntrance(sectionIndex++, stagger)

        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(
                Modifier
                    .then(nextStagger())
                    .padding(horizontal = TrendingSpacing.xxl)
                    .padding(bottom = TrendingSpacing.sm),
            ) {
                Text(
                    story.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val where = if (hn) {
                    story.domain.ifEmpty { "news.ycombinator.com" }
                } else {
                    val sources = repoMeta?.fullSourceLabel().orEmpty()
                    if (sources.isNotEmpty()) "github.com · $sources" else "github.com"
                }
                Text(where, style = MaterialTheme.typography.bodySmall, color = feedAccent)
                if (!hn && story.blurb.isNotEmpty()) {
                    Text(
                        story.blurb,
                        modifier = Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = TrendingSpacing.sm), color = colors.outlineVariant.copy(alpha = 0.55f))

            // FlowRow keeps action tiles legible at font scale 1.5 without clipping.
            FlowRow(
                Modifier
                    .fillMaxWidth()
                    .then(nextStagger())
                    .padding(horizontal = TrendingSpacing.md),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
            ) {
                SheetTile(
                    icon = AppIcons.OpenInNew,
                    label = if (hn) "Article" else "Repo",
                    accentColor = feedAccent,
                    onClick = { performHaptic(HapticKind.TAP); onOpen(story.url) },
                )
                if (hn) {
                    SheetTile(
                        icon = AppIcons.Comment,
                        label = "Comments",
                        accentColor = feedAccent,
                        onClick = { performHaptic(HapticKind.TAP); onOpen(story.talk) },
                    )
                }
                SheetTile(
                    icon = if (saved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                    label = if (saved) "Saved" else "Save",
                    accentColor = feedAccent,
                    highlighted = saved,
                    highlightContainer = feedContainer,
                    highlightContent = onFeedContainer,
                    onClick = { performHaptic(HapticKind.SAVE); onToggleSaved() },
                )
                SheetTile(
                    icon = Icons.Filled.Share,
                    label = "Share",
                    accentColor = feedAccent,
                    onClick = { performHaptic(HapticKind.TAP); onShare() },
                )
                SheetTile(
                    icon = AppIcons.Copy,
                    label = "Copy link",
                    accentColor = feedAccent,
                    onClick = { performHaptic(HapticKind.TAP); onCopy() },
                )
                SheetTile(
                    icon = AppIcons.Visibility,
                    label = if (read) "Unread" else "Read",
                    accentColor = feedAccent,
                    onClick = { performHaptic(HapticKind.TOGGLE); onToggleRead() },
                )
            }

            val itemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
            if (keyword != null) {
                Column(Modifier.then(nextStagger())) {
                    HorizontalDivider(Modifier.padding(vertical = TrendingSpacing.sm), color = colors.outlineVariant.copy(alpha = 0.55f))
                    val interestInteraction = remember { MutableInteractionSource() }
                    if (!following) {
                        ListItem(
                            headlineContent = { Text("More like “$keyword”") },
                            supportingContent = { Text("Add to your interests") },
                            leadingContent = { Icon(AppIcons.TrendingUp, contentDescription = null, tint = accents.positive) },
                            colors = itemColors,
                            modifier = Modifier
                                .padding(horizontal = TrendingSpacing.sm)
                                .clip(TrendingCorners.card)
                                .pressScale(interestInteraction, pressedScale = 0.98f)
                                .clickable(
                                    interactionSource = interestInteraction,
                                    indication = ripple(color = accents.positive),
                                ) {
                                    performHaptic(HapticKind.SAVE)
                                    onAddInterest(keyword)
                                },
                        )
                    } else {
                        ListItem(
                            headlineContent = { Text("Less like “$keyword”") },
                            supportingContent = { Text("Remove from your interests") },
                            leadingContent = { Icon(AppIcons.TrendingDown, contentDescription = null, tint = colors.onSurfaceVariant) },
                            colors = itemColors,
                            modifier = Modifier
                                .padding(horizontal = TrendingSpacing.sm)
                                .clip(TrendingCorners.card)
                                .pressScale(interestInteraction, pressedScale = 0.98f)
                                .clickable(
                                    interactionSource = interestInteraction,
                                    indication = ripple(),
                                ) {
                                    performHaptic(HapticKind.TOGGLE)
                                    onRemoveInterest(keyword)
                                },
                        )
                    }
                }
            }

            if (mute.site != null || mute.topic != null) {
                Column(Modifier.then(nextStagger())) {
                    HorizontalDivider(Modifier.padding(vertical = TrendingSpacing.sm), color = colors.outlineVariant.copy(alpha = 0.55f))
                    mute.site?.let { site ->
                        val muteSiteInteraction = remember { MutableInteractionSource() }
                        ListItem(
                            headlineContent = { Text("Mute $site") },
                            supportingContent = { Text("Hide stories from this site") },
                            leadingContent = { Icon(AppIcons.Block, contentDescription = null, tint = colors.onSurfaceVariant) },
                            colors = itemColors,
                            modifier = Modifier
                                .padding(horizontal = TrendingSpacing.sm)
                                .clip(TrendingCorners.card)
                                .pressScale(muteSiteInteraction, pressedScale = 0.98f)
                                .clickable(
                                    interactionSource = muteSiteInteraction,
                                    indication = ripple(),
                                ) {
                                    performHaptic(HapticKind.MUTE)
                                    onMute(site)
                                },
                        )
                    }
                    mute.topic?.let { topic ->
                        val muteTopicInteraction = remember { MutableInteractionSource() }
                        ListItem(
                            headlineContent = { Text("Mute $topic") },
                            supportingContent = { Text("Hide stories about this") },
                            leadingContent = { Icon(AppIcons.Block, contentDescription = null, tint = colors.onSurfaceVariant) },
                            colors = itemColors,
                            modifier = Modifier
                                .padding(horizontal = TrendingSpacing.sm)
                                .clip(TrendingCorners.card)
                                .pressScale(muteTopicInteraction, pressedScale = 0.98f)
                                .clickable(
                                    interactionSource = muteTopicInteraction,
                                    indication = ripple(),
                                ) {
                                    performHaptic(HapticKind.MUTE)
                                    onMute(topic)
                                },
                        )
                    }
                }
            }

            if (searchable) {
                Column(Modifier.then(nextStagger())) {
                    HorizontalDivider(Modifier.padding(vertical = TrendingSpacing.sm), color = colors.outlineVariant.copy(alpha = 0.55f))
                    Text(
                        if (hn) "Also discussed on Hacker News" else "Discussed on Hacker News",
                        modifier = Modifier.padding(horizontal = TrendingSpacing.xxl, vertical = TrendingSpacing.xs),
                        style = MaterialTheme.typography.titleSmall,
                        color = accents.hn,
                    )
                    val list = threads
                    when {
                        failed -> SheetNote("Couldn't look up discussions. Check your connection.")
                        list == null -> Row(
                            Modifier.padding(horizontal = TrendingSpacing.xxl, vertical = TrendingSpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DotRefreshRing(
                                pullFraction = { 1f },
                                isRefreshing = true,
                                color = accents.hn,
                                dotCount = 6,
                                dotRadius = 1.6.dp,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(TrendingSpacing.md))
                            Text("Looking for threads…", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        list.isEmpty() -> SheetNote(if (hn) "No other threads link here." else "No threads link to this repo yet.")
                        else -> for (thread in list) {
                            val threadInteraction = remember(thread.id) { MutableInteractionSource() }
                            ListItem(
                                headlineContent = { Text(thread.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text(
                                        listOf(
                                            formatPointsLong(thread.score),
                                            "${TrendingCore.fmtCompact(thread.extra)} ${if (thread.extra == 1.0) "comment" else "comments"}",
                                            agoPhrase(thread.t, nowSec),
                                        ).joinToString(" · "),
                                    )
                                },
                                leadingContent = { Icon(AppIcons.Comment, contentDescription = null, tint = accents.hn) },
                                colors = itemColors,
                                modifier = Modifier
                                    .padding(horizontal = TrendingSpacing.sm)
                                    .clip(TrendingCorners.card)
                                    .pressScale(threadInteraction, pressedScale = 0.98f)
                                    .clickable(
                                        interactionSource = threadInteraction,
                                        indication = ripple(color = accents.hn),
                                    ) {
                                        performHaptic(HapticKind.TAP)
                                        onOpen(thread.talk)
                                    },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(TrendingSpacing.lg).windowInsetsPadding(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun SheetNote(text: String) {
    Text(
        text,
        modifier = Modifier.padding(horizontal = TrendingSpacing.xxl, vertical = TrendingSpacing.md),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SheetTile(
    icon: ImageVector,
    label: String,
    accentColor: Color,
    highlighted: Boolean = false,
    highlightContainer: Color = MaterialTheme.colorScheme.secondaryContainer,
    highlightContent: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val boxColor = if (highlighted) highlightContainer else colors.surfaceContainerHigh
    val iconTint = if (highlighted) highlightContent else colors.onSurface

    Column(
        Modifier
            .widthIn(min = 60.dp)
            .clip(TrendingCorners.card)
            .pressScale(interactionSource, pressedScale = 0.92f)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = accentColor),
                onClick = onClick,
            )
            .padding(horizontal = 6.dp, vertical = TrendingSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(44.dp).background(boxColor, TrendingCorners.card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = if (highlighted) accentColor else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
