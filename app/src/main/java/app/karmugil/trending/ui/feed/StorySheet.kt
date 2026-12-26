package app.karmugil.trending.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import app.karmugil.trending.logic.MergedRepoMeta
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.formatPointsLong
import app.karmugil.trending.logic.interestKeywordFor
import app.karmugil.trending.logic.interestsContain
import app.karmugil.trending.logic.muteSuggestionsFor
import app.karmugil.trending.ui.AppIcons
import kotlinx.coroutines.CancellationException

/**
 * Long-press story action sheet: open, comments, save, share, copy, read/unread,
 * interest tuning, mute site/topic, and related HN discussions.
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
    val hn = story.id.startsWith("hn:")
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp)) {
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

            // FlowRow keeps action tiles legible at font scale 1.5 without clipping.
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SheetTile(AppIcons.OpenInNew, if (hn) "Article" else "Repo") { onOpen(story.url) }
                if (hn) SheetTile(AppIcons.Comment, "Comments") { onOpen(story.talk) }
                SheetTile(
                    if (saved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                    if (saved) "Saved" else "Save",
                    onToggleSaved,
                )
                SheetTile(Icons.Filled.Share, "Share", onShare)
                SheetTile(AppIcons.Copy, "Copy link", onCopy)
                SheetTile(AppIcons.Visibility, if (read) "Unread" else "Read", onToggleRead)
            }

            val itemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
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
                } else {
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

            if (mute.site != null || mute.topic != null) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.outlineVariant)
                mute.site?.let { site ->
                    ListItem(
                        headlineContent = { Text("Mute $site") },
                        supportingContent = { Text("Hide stories from this site") },
                        leadingContent = { Icon(AppIcons.Block, contentDescription = null) },
                        colors = itemColors,
                        modifier = Modifier
                            .clickable { onMute(site) }
                            .padding(horizontal = 8.dp),
                    )
                }
                mute.topic?.let { topic ->
                    ListItem(
                        headlineContent = { Text("Mute $topic") },
                        supportingContent = { Text("Hide stories about this") },
                        leadingContent = { Icon(AppIcons.Block, contentDescription = null) },
                        colors = itemColors,
                        modifier = Modifier
                            .clickable { onMute(topic) }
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
                                        formatPointsLong(thread.score),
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

@Composable
private fun SheetTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .widthIn(min = 60.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(44.dp).background(colors.secondaryContainer, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
