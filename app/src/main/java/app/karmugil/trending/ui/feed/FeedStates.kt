package app.karmugil.trending.ui.feed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.karmugil.trending.TrendingUi
import app.karmugil.trending.logic.SpikesWordTrend
import app.karmugil.trending.logic.Story
import app.karmugil.trending.ui.AppIcons
import app.karmugil.trending.ui.DotLandscape
import app.karmugil.trending.ui.DotRadar
import app.karmugil.trending.ui.DotSkeleton
import app.karmugil.trending.ui.LocalReduceMotion
import kotlinx.coroutines.launch

/** Loading card placeholder backed by [DotSkeleton]. */
@Composable
internal fun DotSkeletonCard(
    seed: Int,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        DotSkeleton(
            seed = seed,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .height(if (compact) 74.dp else 104.dp),
        )
    }
}

/** Single unread security advisory card for a package in the user's stack. */
@Composable
internal fun StackAdvisoryCard(
    story: Story,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val pkg = story.affectsStack.trim()
    val header = if (pkg.isNotEmpty()) "Security advisory · $pkg" else "Security advisory"
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.errorContainer.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Shield,
                    contentDescription = null,
                    tint = colors.error,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = header,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = story.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Dismiss", color = colors.onSurfaceVariant)
                }
                Spacer(Modifier.width(4.dp))
                TextButton(
                    onClick = onOpen,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Open", color = colors.error, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Calm note when one GitHub source failed while others loaded cleanly. */
@Composable
internal fun PartialSourceNote(
    text: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(
                onClick = onRetry,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Retry", color = colors.primary, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Calm action strip when a slower GitHub source arrived while the user was scrolled down. */
@Composable
internal fun PendingUpdatePill(
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onApply,
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(12.dp),
        color = colors.secondaryContainer,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = AppIcons.Refresh,
                contentDescription = null,
                tint = colors.onSecondaryContainer,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "More GitHub repos loaded · Tap to update",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Calm offline/error banner shown above a cached list with an error-colored icon and Retry action. */
@Composable
internal fun TroubleBanner(
    text: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = onRetry) {
                Text("Retry", color = colors.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun NoticeBanner(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.secondaryContainer,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                AppIcons.TrendingUp,
                contentDescription = null,
                tint = colors.onSecondaryContainer,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSecondaryContainer,
            )
        }
    }
}

/** First-load error state with a quiet dot scene, strong error notice, and retry button. */
@Composable
internal fun ErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DotLandscape(Modifier.fillMaxWidth().height(116.dp))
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
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Button(onClick = onRetry) { Text("Try again") }
    }
}

/** First-load waiting state (before network response) with a scanning dot scene. */
@Composable
internal fun FirstLoadScene(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DotRadar(Modifier.size(120.dp))
        Text(
            "Checking what's trending",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Empty list state with a quiet dot horizon scene and short line of text. */
@Composable
internal fun EmptyFeedState(
    ui: TrendingUi,
    onClearSearch: () -> Unit,
    onClearNarrowing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DotLandscape(Modifier.fillMaxWidth().height(124.dp))
        when {
            ui.query.isNotBlank() -> {
                Text(
                    "No matches for “${ui.query.trim()}”",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = onClearSearch) { Text("Clear search") }
            }
            ui.narrowed -> {
                Text(
                    "Nothing matches these filters",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = onClearNarrowing) { Text("Reset filters") }
            }
            else -> {
                Text(
                    "All quiet in the ${lastPhrase(ui.hours, ui)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun SpikesWordsEmpty(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DotLandscape(Modifier.fillMaxWidth().height(120.dp))
        Text(
            "No repeated words in this window",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Spikes Words board row using only theme colors. */
@Composable
internal fun SpikesWordRow(
    trend: SpikesWordTrend,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val topic = trend.topic
    val colors = MaterialTheme.colorScheme
    val move = trend.move
    val moveColor = when {
        move == null -> colors.tertiary
        move > 0 -> colors.primary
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
                modifier = Modifier.widthIn(min = 32.dp),
                maxLines = 1,
            )
            Column(
                Modifier.widthIn(min = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when {
                    move == null -> {
                        Text(
                            "NEW",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = moveColor,
                            maxLines = 1,
                        )
                    }
                    move > 0 -> {
                        Icon(AppIcons.TrendingUp, contentDescription = "Up $move", tint = moveColor, modifier = Modifier.size(16.dp))
                        Text("+$move", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = moveColor, maxLines = 1)
                    }
                    move < 0 -> {
                        Icon(AppIcons.TrendingDown, contentDescription = "Down ${-move}", tint = moveColor, modifier = Modifier.size(16.dp))
                        Text("$move", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = moveColor, maxLines = 1)
                    }
                    else -> {
                        Text("—", style = MaterialTheme.typography.labelSmall, color = moveColor, maxLines = 1)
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
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
internal fun ScrollToTopButton(
    listState: LazyListState,
    bottomPadding: Dp,
    wide: Boolean,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val show by remember { derivedStateOf { listState.firstVisibleItemIndex > 6 } }
    AnimatedVisibility(
        visible = show,
        modifier = modifier.padding(end = if (wide) 24.dp else 16.dp, bottom = bottomPadding + 16.dp),
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
    ) {
        SmallFloatingActionButton(
            onClick = {
                scope.launch {
                    if (reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
                }
            },
        ) {
            Icon(AppIcons.ArrowUp, contentDescription = "Back to top")
        }
    }
}
