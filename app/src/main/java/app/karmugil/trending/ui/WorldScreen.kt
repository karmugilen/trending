package app.karmugil.trending.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.karmugil.trending.R
import app.karmugil.trending.TrendingUi
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.WorldMostReadItem
import app.karmugil.trending.data.WorldNewsItem
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.Story
import app.karmugil.trending.ui.feed.DotSkeletonCard

/** World tab body: In the news, Most read, attribution. */
fun LazyListScope.worldFeedList(
    ui: TrendingUi,
    pad: Modifier,
    chartStyle: ChartStyle,
    saved: Set<String>,
    onOpen: (url: String, id: String) -> Unit,
    onToggleSaved: (Story) -> Unit,
    onRetry: () -> Unit,
) {
    val feed = ui.worldFeed
    if (ui.trouble != null && feed != null) {
        item(key = "worldTrouble") {
            WorldTroubleBanner(
                "${ui.trouble} Showing results from ${agoPhrasePublic(feed.fetched, ui.nowSec)}.",
                onRetry = onRetry,
                modifier = pad.padding(top = 12.dp),
            )
        }
    }
    when {
        feed == null && ui.trouble != null -> item(key = "worldError") {
            WorldErrorCard(ui.trouble, onRetry = onRetry, modifier = pad)
        }
        feed == null -> items(5) { index ->
            DotSkeletonCard(seed = index, compact = false, modifier = pad.padding(bottom = 8.dp))
        }
        feed.isEmpty -> item(key = "worldEmpty") {
            EmptyWorld(pad)
        }
        else -> {
            if (feed.news.isNotEmpty()) {
                item(key = "worldNewsHead") {
                    SectionHead(
                        title = stringResource(R.string.world_in_the_news),
                        note = stringResource(R.string.world_in_the_news_note),
                        modifier = pad.padding(top = 14.dp, bottom = 6.dp),
                    )
                }
                itemsIndexed(feed.news.distinctBy { it.id }, key = { _, n -> n.id }) { _, item ->
                    WorldNewsCard(
                        item = item,
                        saved = item.id in saved,
                        onOpen = { onOpen(item.url, item.id) },
                        onToggleSaved = { onToggleSaved(item.toStory(ui.nowSec)) },
                        modifier = pad.padding(bottom = 8.dp),
                    )
                }
            }
            if (feed.mostRead.isNotEmpty()) {
                item(key = "worldReadHead") {
                    SectionHead(
                        title = stringResource(R.string.world_most_read),
                        note = stringResource(R.string.world_most_read_note),
                        modifier = pad.padding(top = 8.dp, bottom = 6.dp),
                    )
                }
                itemsIndexed(feed.mostRead.distinctBy { it.id }, key = { _, a -> a.id }) { index, item ->
                    WorldMostReadCard(
                        item = item,
                        rank = index + 1,
                        chartStyle = chartStyle,
                        saved = item.id in saved,
                        onOpen = { onOpen(item.url, item.id) },
                        onToggleSaved = { onToggleSaved(item.toStory(ui.nowSec)) },
                        modifier = pad.padding(bottom = 8.dp),
                    )
                }
            }
            item(key = "worldAttr") {
                Text(
                    stringResource(R.string.world_attribution),
                    modifier = pad.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionHead(title: String, note: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WorldNewsCard(
    item: WorldNewsItem,
    saved: Boolean,
    onOpen: () -> Unit,
    onToggleSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(R.string.world_news_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    item.headline,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            WorldSaveButton(saved = saved, onToggleSaved = onToggleSaved)
        }
    }
}

@Composable
private fun WorldMostReadCard(
    item: WorldMostReadItem,
    rank: Int,
    chartStyle: ChartStyle,
    saved: Boolean,
    onOpen: () -> Unit,
    onToggleSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val series = remember(item.id, item.viewHistory) { item.growthSeries() }
    val axis = remember(item.viewHistory.size) { worldSparkAxisLabels(item.viewHistory.size) }
    Surface(
        modifier = modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    "#$rank",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.description.isNotBlank()) {
                        Text(
                            item.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(
                                R.string.world_views,
                                TrendingCore.fmtCompact(item.views.toDouble()),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                        if (item.rising) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    AppIcons.TrendingUp,
                                    contentDescription = null,
                                    tint = colors.tertiary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    stringResource(R.string.world_rising),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.tertiary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }
                WorldSaveButton(saved = saved, onToggleSaved = onToggleSaved)
            }
            if (chartStyle != ChartStyle.OFF) {
                GrowthSparkChart(
                    series = series,
                    style = chartStyle,
                    unit = "views",
                    startLabel = axis.first,
                    midLabel = axis.second,
                    endLabel = axis.third,
                    color = colors.primary,
                    trackColor = colors.onSurfaceVariant.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun WorldSaveButton(saved: Boolean, onToggleSaved: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    IconButton(
        onClick = onToggleSaved,
        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
    ) {
        Icon(
            if (saved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
            contentDescription = if (saved) "Remove from saved" else "Save for later",
            tint = if (saved) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Time axis for Wikipedia daily view_history: oldest day → mid → yesterday. */
private fun worldSparkAxisLabels(days: Int): Triple<String, String, String> {
    if (days <= 1) return Triple("start", "", "now")
    val start = if (days >= 2) "${days - 1}d" else "start"
    val mid = when {
        days >= 5 -> "${(days - 1) / 2}d"
        days >= 3 -> "mid"
        else -> ""
    }
    return Triple(start, mid, "now")
}

@Composable
private fun EmptyWorld(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DotLandscape(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(16.dp)),
        )
        Text(
            stringResource(R.string.world_empty_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.world_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun WorldTroubleBanner(text: String, onRetry: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(16.dp),
            )
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurface)
            TextButton(
                onClick = onRetry,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Retry", color = colors.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun WorldErrorCard(message: String, onRetry: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.errorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = colors.onErrorContainer,
                    modifier = Modifier.size(18.dp),
                )
                Text(message, style = MaterialTheme.typography.bodyMedium, color = colors.onErrorContainer)
            }
        }
        Button(
            onClick = onRetry,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) { Text("Try again") }
    }
}

private fun agoPhrasePublic(t: Long, now: Long): String {
    val ago = TrendingCore.fmtAgo(t, now)
    return if (ago == "now") "just now" else "$ago ago"
}
