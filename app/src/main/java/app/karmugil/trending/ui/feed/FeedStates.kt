package app.karmugil.trending.ui.feed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import app.karmugil.trending.ui.LocalTrendingAccents
import app.karmugil.trending.ui.TrendingCorners
import app.karmugil.trending.ui.TrendingSpacing
import app.karmugil.trending.ui.motion.HapticKind
import app.karmugil.trending.ui.motion.MotionDuration
import app.karmugil.trending.ui.motion.pressScale
import app.karmugil.trending.ui.motion.rememberHapticFeedback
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
        shape = TrendingCorners.card,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        DotSkeleton(
            seed = seed,
            accentColor = LocalTrendingAccents.current.active,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TrendingSpacing.cardPaddingCompact, vertical = 6.dp)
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
    val performHaptic = rememberHapticFeedback()
    val dismissInteraction = remember { MutableInteractionSource() }
    val openInteraction = remember { MutableInteractionSource() }
    val pkg = story.affectsStack.trim()
    val header = if (pkg.isNotEmpty()) "Security advisory · $pkg" else "Security advisory"
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = TrendingCorners.card,
        color = colors.errorContainer.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(start = TrendingSpacing.md, end = TrendingSpacing.md, top = 10.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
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
                    onClick = { performHaptic(HapticKind.TAP); onDismiss() },
                    interactionSource = dismissInteraction,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .pressScale(dismissInteraction, pressedScale = 0.94f),
                ) {
                    Text("Dismiss", color = colors.onSurfaceVariant)
                }
                Spacer(Modifier.width(TrendingSpacing.xs))
                TextButton(
                    onClick = { performHaptic(HapticKind.TAP); onOpen() },
                    interactionSource = openInteraction,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .pressScale(openInteraction, pressedScale = 0.94f),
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
    val accents = LocalTrendingAccents.current
    val performHaptic = rememberHapticFeedback()
    val retryInteraction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = TrendingCorners.banner,
        color = colors.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(start = TrendingSpacing.md, end = TrendingSpacing.xs, top = TrendingSpacing.xxs, bottom = TrendingSpacing.xxs),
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
                onClick = { performHaptic(HapticKind.REFRESH); onRetry() },
                interactionSource = retryInteraction,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .pressScale(retryInteraction, pressedScale = 0.94f),
            ) {
                Text("Retry", color = accents.github, fontWeight = FontWeight.SemiBold)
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
    val accents = LocalTrendingAccents.current
    val performHaptic = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = { performHaptic(HapticKind.REFRESH); onApply() },
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .pressScale(interactionSource, pressedScale = 0.97f),
        shape = TrendingCorners.banner,
        color = accents.githubContainer,
        border = BorderStroke(0.85.dp, accents.github.copy(alpha = 0.42f)),
    ) {
        Row(
            Modifier.padding(horizontal = TrendingSpacing.md, vertical = TrendingSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = AppIcons.Refresh,
                contentDescription = null,
                tint = accents.onGithubContainer,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "More GitHub repos loaded · Tap to update",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accents.onGithubContainer,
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
    val accents = LocalTrendingAccents.current
    val performHaptic = rememberHapticFeedback()
    val retryInteraction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = TrendingCorners.banner,
        color = colors.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(start = TrendingSpacing.md, end = TrendingSpacing.xs, top = TrendingSpacing.xs, bottom = TrendingSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(TrendingSpacing.sm))
            Text(
                text,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(
                onClick = { performHaptic(HapticKind.REFRESH); onRetry() },
                interactionSource = retryInteraction,
                modifier = Modifier.pressScale(retryInteraction, pressedScale = 0.94f),
            ) {
                Text("Retry", color = accents.active, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun NoticeBanner(
    text: String,
    modifier: Modifier = Modifier,
) {
    val accents = LocalTrendingAccents.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = TrendingCorners.banner,
        color = accents.activeContainer,
    ) {
        Row(
            Modifier.padding(horizontal = TrendingSpacing.md, vertical = TrendingSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                AppIcons.TrendingUp,
                contentDescription = null,
                tint = accents.onActiveContainer,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(TrendingSpacing.sm))
            Text(
                text,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = accents.onActiveContainer,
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
    val performHaptic = rememberHapticFeedback()
    val retryInteraction = remember { MutableInteractionSource() }
    Column(
        modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TrendingSpacing.md),
    ) {
        DotLandscape(Modifier.fillMaxWidth().height(116.dp))
        Surface(
            shape = TrendingCorners.banner,
            color = colors.errorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = TrendingSpacing.md),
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
        Button(
            onClick = { performHaptic(HapticKind.REFRESH); onRetry() },
            interactionSource = retryInteraction,
            shape = TrendingCorners.chip,
            modifier = Modifier.pressScale(retryInteraction, pressedScale = 0.95f),
        ) {
            Text("Try again")
        }
    }
}

/** First-load waiting state (before network response) with a gentle ripple dot scene. */
@Composable
internal fun FirstLoadScene(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TrendingSpacing.md),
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

/** Empty list state with a quiet dot horizon scene (one-shot gentle ripple) and short text. */
@Composable
internal fun EmptyFeedState(
    ui: TrendingUi,
    onClearSearch: () -> Unit,
    onClearNarrowing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalTrendingAccents.current
    val feedAccent = accents.forFeed(ui.feedId)
    val performHaptic = rememberHapticFeedback()
    Column(
        modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DotLandscape(
            modifier = Modifier.fillMaxWidth().height(124.dp),
            accentColor = feedAccent,
        )
        when {
            ui.query.isNotBlank() -> {
                val clearInteraction = remember { MutableInteractionSource() }
                Text(
                    "No matches for “${ui.query.trim()}”",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )
                TextButton(
                    onClick = { performHaptic(HapticKind.TAP); onClearSearch() },
                    interactionSource = clearInteraction,
                    modifier = Modifier.pressScale(clearInteraction, pressedScale = 0.94f),
                ) {
                    Text("Clear search", color = feedAccent, fontWeight = FontWeight.SemiBold)
                }
            }
            ui.narrowed -> {
                val resetInteraction = remember { MutableInteractionSource() }
                Text(
                    "Nothing matches these filters",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )
                TextButton(
                    onClick = { performHaptic(HapticKind.TAP); onClearNarrowing() },
                    interactionSource = resetInteraction,
                    modifier = Modifier.pressScale(resetInteraction, pressedScale = 0.94f),
                ) {
                    Text("Reset filters", color = feedAccent, fontWeight = FontWeight.SemiBold)
                }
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
        DotLandscape(
            modifier = Modifier.fillMaxWidth().height(120.dp),
            accentColor = LocalTrendingAccents.current.hn,
        )
        Text(
            "No repeated words in this window",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Spikes Words board row with chromatic accents and 1-frame touch feedback. */
@Composable
internal fun SpikesWordRow(
    trend: SpikesWordTrend,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val topic = trend.topic
    val colors = MaterialTheme.colorScheme
    val accents = LocalTrendingAccents.current
    val performHaptic = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val move = trend.move
    val moveColor = when {
        move == null -> accents.badge
        move > 0 -> accents.positive
        move < 0 -> colors.error
        else -> colors.onSurfaceVariant
    }
    Surface(
        onClick = { performHaptic(HapticKind.TAP); onClick() },
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interactionSource, pressedScale = 0.975f),
        shape = TrendingCorners.card,
        color = if (selected) accents.hnContainer else colors.surfaceContainer,
        border = if (selected) BorderStroke(1.dp, accents.hn.copy(alpha = 0.55f)) else null,
        tonalElevation = if (selected) 0.dp else 1.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = TrendingSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "#${trend.rank}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (selected) accents.onHnContainer else accents.hn,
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
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xxs)) {
                Text(
                    topic.word,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) accents.onHnContainer else colors.onSurface,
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
                color = if (selected) accents.onHnContainer else accents.hn,
            )
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = accents.onHnContainer,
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
    val accents = LocalTrendingAccents.current
    val performHaptic = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }
    val show by remember { derivedStateOf { listState.firstVisibleItemIndex > 6 } }

    AnimatedVisibility(
        visible = show,
        modifier = modifier.padding(end = if (wide) TrendingSpacing.xxl else TrendingSpacing.lg, bottom = bottomPadding + TrendingSpacing.lg),
        enter = if (reduceMotion) EnterTransition.None else {
            fadeIn(tween(MotionDuration.Quick)) + scaleIn(tween(MotionDuration.Quick), initialScale = 0.85f)
        },
        exit = if (reduceMotion) ExitTransition.None else {
            fadeOut(tween(MotionDuration.Quick)) + scaleOut(tween(MotionDuration.Quick), targetScale = 0.85f)
        },
    ) {
        SmallFloatingActionButton(
            onClick = {
                performHaptic(HapticKind.TAP)
                scope.launch {
                    if (reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
                }
            },
            interactionSource = interactionSource,
            containerColor = accents.activeContainer,
            contentColor = accents.onActiveContainer,
            modifier = Modifier.pressScale(interactionSource, pressedScale = 0.90f),
        ) {
            Icon(AppIcons.ArrowUp, contentDescription = "Back to top")
        }
    }
}
