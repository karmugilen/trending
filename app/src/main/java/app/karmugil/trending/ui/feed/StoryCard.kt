package app.karmugil.trending.ui.feed

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.karmugil.trending.TrendingUi
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.BadgeKind
import app.karmugil.trending.logic.ChartMethod
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.Flags
import app.karmugil.trending.logic.MergedRepoMeta
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.PeriodGainKind
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.StoryBadge
import app.karmugil.trending.logic.TimedScore
import app.karmugil.trending.logic.cardTitleMaxLines
import app.karmugil.trending.logic.computePeriodGain
import app.karmugil.trending.logic.formatForks
import app.karmugil.trending.logic.formatPoints
import app.karmugil.trending.logic.formatStars
import app.karmugil.trending.logic.isCriticalStory
import app.karmugil.trending.logic.repoDescriptionLine
import app.karmugil.trending.logic.repoDisplayCreatedAt
import app.karmugil.trending.logic.repoForks
import app.karmugil.trending.logic.spikeSourceLabelFor
import app.karmugil.trending.logic.storyBadges
import app.karmugil.trending.logic.willShowGrowthChart
import app.karmugil.trending.ui.AppIcons
import app.karmugil.trending.ui.LocalReduceMotion
import app.karmugil.trending.ui.StoryGrowthSpark
import app.karmugil.trending.ui.motion.pressScale
import app.karmugil.trending.ui.whyCaption
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

/**
 * Story card supporting both compact (default, ~76-96 dp) and comfortable layouts,
 * optional horizontal swipe actions (right = save/unsave, left = read/unread),
 * critical-only pulse respecting [LocalReduceMotion], aligned left edges, and
 * TalkBack custom accessibility actions.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun StoryCard(
    story: Story,
    index: Int,
    ui: TrendingUi,
    compact: Boolean,
    swipeActions: Boolean,
    chartStyle: ChartStyle,
    chartMethod: ChartMethod,
    maxListGain: Double = 0.0,
    repoMeta: MergedRepoMeta? = null,
    periodSec: Long = 86_400L,
    samples: List<TimedScore> = emptyList(),
    read: Boolean,
    saved: Boolean,
    highlight: Boolean = false,
    onOpen: (String, String) -> Unit,
    onLongPress: () -> Unit,
    onToggleSaved: () -> Unit,
    onSwipeSaved: () -> Unit,
    onToggleRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(highlight) {
        if (highlight) bringIntoView.bringIntoView()
    }

    val hn = remember(story.id, ui.feedId) {
        when {
            story.id.startsWith("ts:") || story.id.startsWith("gh:") -> false
            else -> ui.feedId.isHn
        }
    }
    val repoPeriodGain = remember(
        story.id, story.score, story.extra, story.createdAt,
        repoMeta, samples, ui.nowSec / 60, periodSec, hn,
    ) {
        if (!hn) computePeriodGain(story, periodSec, ui.nowSec, samples, repoMeta) else null
    }
    val starsGainedLabel = remember(repoPeriodGain) {
        val g = repoPeriodGain ?: return@remember null
        if (g.hasChart && g.kind != PeriodGainKind.AVERAGE_FROM_AGE) g.formatGainLabel().takeIf { it.isNotEmpty() } else null
    }
    val displayCreatedAt = remember(story.id, story.t, story.createdAt, repoMeta) {
        repoDisplayCreatedAt(story, repoMeta)
    }
    val ghSourceLabel = remember(repoMeta, hn) {
        if (!hn) repoMeta?.shortSourceLabel()?.takeIf { it.isNotEmpty() } else null
    }
    val ghFullSourceLabel = remember(repoMeta, hn) {
        if (!hn) repoMeta?.fullSourceLabel()?.takeIf { it.isNotEmpty() } else null
    }
    val spikeSourceLabel = remember(story.id, ui.spikes) {
        spikeSourceLabelFor(story, ui.spikes)
    }

    val isCritical = remember(story.affectsStack, story.flags, read) {
        !read && isCriticalStory(story)
    }
    val isBreakout = remember(story.flags, story.heat, isCritical, read) {
        !read && !isCritical && (story.has(Flags.BREAKOUT) || (story.has(Flags.RISING) && story.heat >= 40.0))
    }

    // Critical stories pulse about 3 times then stop so idle screens burn no frames.
    // Read the State only in drawBehind / graphicsLayer.
    val criticalPulse = remember(story.id) { Animatable(1f) }
    val criticalPulseState = remember(criticalPulse) {
        object : State<Float> {
            override val value: Float get() = criticalPulse.value
        }
    }
    LaunchedEffect(isCritical, reduceMotion, story.id) {
        if (!isCritical || reduceMotion) {
            criticalPulse.snapTo(1f)
            return@LaunchedEffect
        }
        repeat(3) {
            criticalPulse.animateTo(0.35f, tween(900))
            criticalPulse.animateTo(1f, tween(900))
        }
    }
    val pulseState: State<Float>? = if (isCritical && !reduceMotion) criticalPulseState else null

    val faded = colors.onSurfaceVariant.copy(alpha = if (read) 0.58f else 0.78f)
    val accent = when {
        read -> faded
        isCritical -> colors.error
        isBreakout -> colors.primary
        ui.mode == Mode.NEW -> colors.tertiary
        else -> colors.primary
    }
    val barBaseColor = when {
        read -> Color.Transparent
        isCritical -> colors.error
        isBreakout -> colors.primary
        else -> accent.copy(alpha = 0.85f)
    }
    val barWidth = if (isCritical) 4.dp else 3.dp
    val shape = RoundedCornerShape(14.dp)

    val chartShowsGain = remember(
        story.id, story.score, story.extra,
        story.meta, story.heat, story.flags, story.t, story.createdAt,
        chartStyle, chartMethod, ui.nowSec / 60, maxListGain, compact, repoMeta, periodSec, samples,
    ) {
        willShowGrowthChart(
            story = story,
            style = chartStyle,
            allowEstimate = chartMethod.allowEstimate,
            nowSec = ui.nowSec,
            maxListGain = maxListGain,
            compact = compact,
            repoMeta = repoMeta,
            periodSec = periodSec,
            samples = samples,
        )
    }

    val badges = remember(story.flags, story.affectsStack, story.crossSource, story.matched, story.tag, spikeSourceLabel, compact) {
        storyBadges(story = story, compact = compact, spikeSourceLabel = spikeSourceLabel)
    }

    val rankWidth = remember(density.fontScale) {
        (32f * density.fontScale.coerceIn(1f, 1.8f)).dp
    }

    // Swipe state: offset is read only inside graphicsLayer so dragging never recomposes card content.
    val offsetX = remember(story.id) { Animatable(0f) }
    LaunchedEffect(swipeActions) {
        if (!swipeActions && offsetX.value != 0f) offsetX.snapTo(0f)
    }
    val swipeDirection by remember(offsetX) {
        derivedStateOf {
            when {
                offsetX.value > 2f -> 1
                offsetX.value < -2f -> -1
                else -> 0
            }
        }
    }
    val latestSwipeRight by rememberUpdatedState(onSwipeSaved)
    val latestSwipeLeft by rememberUpdatedState(onToggleRead)
    val latestReduceMotion by rememberUpdatedState(reduceMotion)

    val thresholdPx = with(density) { 72.dp.toPx() }
    val maxDragPx = with(density) { 116.dp.toPx() }

    val swipeModifier = if (swipeActions) {
        Modifier.pointerInput(story.id, thresholdPx, maxDragPx) {
            val touchSlop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var totalDx = 0f
                var totalDy = 0f
                var lockedHorizontal = false
                var crossedThreshold = false
                var lastDamped = 0f

                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (lockedHorizontal) {
                                change.consume()
                                if (abs(lastDamped) >= thresholdPx) {
                                    if (lastDamped > 0f) latestSwipeRight() else latestSwipeLeft()
                                }
                            }
                            break
                        }
                        val delta = change.positionChange()
                        if (!lockedHorizontal) {
                            if (change.isConsumed) break
                            totalDx += delta.x
                            totalDy += delta.y
                            if (hypot(totalDx, totalDy) > touchSlop) {
                                // Require clearly horizontal motion so vertical scrolling never triggers swipes.
                                if (abs(totalDx) > abs(totalDy) * 1.5f) {
                                    lockedHorizontal = true
                                    change.consume()
                                    lastDamped = dampOffset(totalDx, thresholdPx, maxDragPx)
                                    scope.launch { offsetX.snapTo(lastDamped) }
                                } else {
                                    break
                                }
                            }
                        } else {
                            change.consume()
                            totalDx += delta.x
                            lastDamped = dampOffset(totalDx, thresholdPx, maxDragPx)
                            val nowCrossed = abs(lastDamped) >= thresholdPx
                            if (nowCrossed && !crossedThreshold) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            crossedThreshold = nowCrossed
                            scope.launch { offsetX.snapTo(lastDamped) }
                        }
                    }
                } finally {
                    if (lockedHorizontal) {
                        scope.launch {
                            if (latestReduceMotion) {
                                offsetX.snapTo(0f)
                            } else {
                                offsetX.animateTo(
                                    0f,
                                    spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        Modifier
    }

    val accessibilityActions = remember(story.id, story.talk, hn, saved, read) {
        buildList {
            add(CustomAccessibilityAction(if (saved) "Remove from saved" else "Save") { onToggleSaved(); true })
            add(CustomAccessibilityAction(if (read) "Mark unread" else "Mark read") { onToggleRead(); true })
            if (hn && story.talk.isNotEmpty()) {
                add(CustomAccessibilityAction("Open comments") { onOpen(story.talk, story.id); true })
            }
            add(CustomAccessibilityAction("More options") { onLongPress(); true })
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoView)
            .clip(shape)
            .then(swipeModifier)
            .semantics { customActions = accessibilityActions },
    ) {
        // Behind-card swipe backdrop, composed only while actively swiping.
        if (swipeDirection != 0) {
            val isRight = swipeDirection > 0
            val bgColor = if (isRight) {
                if (saved) colors.surfaceContainerHighest else colors.primaryContainer
            } else {
                colors.secondaryContainer
            }
            val fgColor = if (isRight) {
                if (saved) colors.onSurface else colors.onPrimaryContainer
            } else {
                colors.onSecondaryContainer
            }
            val icon = if (isRight) {
                if (saved) AppIcons.BookmarkBorder else AppIcons.Bookmark
            } else {
                if (read) AppIcons.Visibility else Icons.Filled.Check
            }
            val label = if (isRight) {
                if (saved) "Unsave" else "Save"
            } else {
                if (read) "Unread" else "Read"
            }
            Box(
                Modifier
                    .matchParentSize()
                    .background(bgColor, shape)
                    .padding(horizontal = 20.dp),
                contentAlignment = if (isRight) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isRight) {
                        Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(20.dp))
                        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = fgColor)
                    } else {
                        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = fgColor)
                        Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        val interactionSource = remember { MutableInteractionSource() }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(interactionSource, pressedScale = 0.98f)
                .graphicsLayer { translationX = offsetX.value },
            shape = shape,
            color = when {
                highlight -> colors.primaryContainer.copy(alpha = 0.42f)
                read -> colors.surfaceContainerLow
                isCritical -> colors.errorContainer.copy(alpha = 0.14f)
                else -> colors.surfaceContainer
            },
            border = when {
                highlight -> BorderStroke(2.dp, colors.primary.copy(alpha = 0.75f))
                isCritical -> BorderStroke(1.dp, colors.error.copy(alpha = 0.35f))
                else -> null
            },
            tonalElevation = if (highlight) 3.dp else if (read) 0.dp else if (isCritical) 2.dp else 1.dp,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .drawBehind {
                        if (barBaseColor != Color.Transparent) {
                            val alpha = pulseState?.value ?: 1f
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
                        onLongClickLabel = "More options",
                    )
                    .padding(
                        start = 10.dp + barWidth,
                        end = 12.dp,
                        top = if (compact) 8.dp else 12.dp,
                        bottom = if (compact) 8.dp else 12.dp,
                    ),
                verticalAlignment = Alignment.Top,
            ) {
                // Rank column: fixed scaled width ensures every element in the content column lines up on its left edge.
                Text(
                    "#${index + 1}",
                    modifier = Modifier.width(rankWidth).padding(top = 1.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                )

                // Main content column: title, meta, badges, blurb/why, stats, chart all share this exact left edge.
                if (compact) {
                    CompactCardBody(
                        story = story,
                        ui = ui,
                        hn = hn,
                        repoMeta = repoMeta,
                        periodSec = periodSec,
                        samples = samples,
                        displayCreatedAt = displayCreatedAt,
                        starsGainedLabel = starsGainedLabel,
                        ghSourceLabel = ghSourceLabel,
                        ghFullSourceLabel = ghFullSourceLabel,
                        spikeSourceLabel = spikeSourceLabel,
                        badges = badges,
                        pulseState = pulseState,
                        read = read,
                        saved = saved,
                        faded = faded,
                        accent = accent,
                        chartStyle = chartStyle,
                        chartMethod = chartMethod,
                        maxListGain = maxListGain,
                        chartShowsGain = chartShowsGain,
                        titleMaxLines = cardTitleMaxLines(density.fontScale),
                        onOpenComments = { onOpen(story.talk, story.id) },
                        onLongPress = onLongPress,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    ComfortableCardBody(
                        story = story,
                        ui = ui,
                        hn = hn,
                        repoMeta = repoMeta,
                        periodSec = periodSec,
                        samples = samples,
                        displayCreatedAt = displayCreatedAt,
                        starsGainedLabel = starsGainedLabel,
                        ghSourceLabel = ghSourceLabel,
                        ghFullSourceLabel = ghFullSourceLabel,
                        badges = badges,
                        pulseState = pulseState,
                        read = read,
                        saved = saved,
                        faded = faded,
                        accent = accent,
                        chartStyle = chartStyle,
                        chartMethod = chartMethod,
                        maxListGain = maxListGain,
                        chartShowsGain = chartShowsGain,
                        onOpenComments = { onOpen(story.talk, story.id) },
                        onLongPress = onLongPress,
                        onToggleSaved = onToggleSaved,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactCardBody(
    story: Story,
    ui: TrendingUi,
    hn: Boolean,
    repoMeta: MergedRepoMeta?,
    periodSec: Long,
    samples: List<TimedScore>,
    displayCreatedAt: Long?,
    starsGainedLabel: String?,
    ghSourceLabel: String?,
    ghFullSourceLabel: String?,
    spikeSourceLabel: String?,
    badges: List<StoryBadge>,
    pulseState: State<Float>?,
    read: Boolean,
    saved: Boolean,
    faded: Color,
    accent: Color,
    chartStyle: ChartStyle,
    chartMethod: ChartMethod,
    maxListGain: Double,
    chartShowsGain: Boolean,
    titleMaxLines: Int,
    onOpenComments: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val siteText = remember(story.domain, story.meta, hn, ghSourceLabel, spikeSourceLabel) {
        if (hn) {
            story.domain.ifEmpty { spikeSourceLabel ?: "HN" }
        } else {
            buildList {
                if (!ghSourceLabel.isNullOrEmpty()) add(ghSourceLabel)
                if (story.meta.isNotEmpty()) add(story.meta)
            }.joinToString(" · ").ifEmpty { "github.com" }
        }
    }
    val siteA11yText = remember(story.meta, hn, ghFullSourceLabel, siteText) {
        if (!hn && !ghFullSourceLabel.isNullOrEmpty() && ghFullSourceLabel != ghSourceLabel) {
            buildList {
                add(ghFullSourceLabel)
                if (story.meta.isNotEmpty()) add(story.meta)
            }.joinToString(", ")
        } else null
    }
    val statsText = remember(
        displayCreatedAt, story.score,
        hn, starsGainedLabel, chartShowsGain, ui.nowSec / 60,
    ) {
        buildList {
            if (displayCreatedAt != null && displayCreatedAt > 0L) add(shortAge(displayCreatedAt, ui.nowSec))
            if (hn) {
                add(formatPoints(story.score))
            } else {
                add("${TrendingCore.fmtCompact(story.score)}★")
                if (!chartShowsGain && !starsGainedLabel.isNullOrEmpty()) {
                    add(starsGainedLabel)
                }
            }
        }.joinToString(" · ")
    }
    val forks = remember(story.id, story.forks, story.extra, hn) { if (hn) null else repoForks(story) }
    val repoDesc = remember(story.blurb, hn) {
        if (!hn) repoDescriptionLine(story) else ""
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            story.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (read) FontWeight.Normal else FontWeight.SemiBold,
            color = if (read) faded else colors.onSurface,
            maxLines = titleMaxLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (repoDesc.isNotEmpty()) {
            Text(
                repoDesc,
                style = MaterialTheme.typography.bodySmall,
                color = if (read) faded else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val badge = if (!read) badges.firstOrNull() else null
        if (badge != null) {
            BadgePill(badge = badge, pulseState = pulseState)
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Site/language shortens first so age and points stay visible even at font scale 1.5.
            Row(
                modifier = Modifier.weight(1f, fill = false),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (siteText.isNotEmpty()) {
                    Text(
                        siteText,
                        style = MaterialTheme.typography.bodySmall,
                        color = faded,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .then(
                                if (siteA11yText != null) {
                                    Modifier.semantics { contentDescription = siteA11yText }
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
                if (statsText.isNotEmpty()) {
                    Text(
                        text = if (siteText.isNotEmpty()) " · $statsText" else statsText,
                        style = MaterialTheme.typography.bodySmall,
                        color = faded,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (forks != null) {
                val forksLabel = formatForks(forks)
                Row(
                    modifier = Modifier.clearAndSetSemantics { contentDescription = forksLabel },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(AppIcons.Fork, contentDescription = null, tint = faded, modifier = Modifier.size(12.dp))
                    Text(
                        TrendingCore.fmtCompact(forks),
                        style = MaterialTheme.typography.bodySmall,
                        color = faded,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (hn && story.talk.isNotEmpty()) {
                val comments = story.extra.toInt()
                val commentText = if (comments > 0) "$comments" else "0"
                CompactCommentAction(
                    text = commentText,
                    tint = faded,
                    contentDescription = if (comments == 1) "1 comment, open" else "$comments comments, open",
                    onClick = onOpenComments,
                    onLongPress = onLongPress,
                )
            }
            if (saved) {
                Icon(
                    AppIcons.Bookmark,
                    contentDescription = "Saved",
                    tint = if (read) faded else colors.primary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        if (chartStyle != ChartStyle.OFF) {
            StoryGrowthSpark(
                story = story,
                style = chartStyle,
                allowEstimate = chartMethod.allowEstimate,
                nowSec = ui.nowSec,
                hours = if (ui.spikes) ui.spikesCreatedWithin else ui.hours,
                clampToWindow = ui.spikes,
                color = if (read) faded else accent,
                trackColor = colors.onSurfaceVariant.copy(alpha = if (read) 0.10f else 0.14f),
                maxListGain = maxListGain,
                compact = true,
                repoMeta = repoMeta,
                periodSec = periodSec,
                samples = samples,
                read = read,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComfortableCardBody(
    story: Story,
    ui: TrendingUi,
    hn: Boolean,
    repoMeta: MergedRepoMeta?,
    periodSec: Long,
    samples: List<TimedScore>,
    displayCreatedAt: Long?,
    starsGainedLabel: String?,
    ghSourceLabel: String?,
    ghFullSourceLabel: String?,
    badges: List<StoryBadge>,
    pulseState: State<Float>?,
    read: Boolean,
    saved: Boolean,
    faded: Color,
    accent: Color,
    chartStyle: ChartStyle,
    chartMethod: ChartMethod,
    maxListGain: Double,
    chartShowsGain: Boolean,
    onOpenComments: () -> Unit,
    onLongPress: () -> Unit,
    onToggleSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val meta = remember(story.domain, story.meta, displayCreatedAt, hn, ghSourceLabel, ui.nowSec / 60) {
        buildList {
            if (hn) {
                if (story.domain.isNotEmpty()) add(story.domain) else add("Hacker News")
                if (story.meta.isNotEmpty()) add("by ${story.meta}")
            } else {
                if (!ghSourceLabel.isNullOrEmpty()) add(ghSourceLabel)
                if (story.meta.isNotEmpty()) add(story.meta)
            }
            if (displayCreatedAt != null && displayCreatedAt > 0L) add(agoPhrase(displayCreatedAt, ui.nowSec))
        }.joinToString(" · ")
    }
    val metaA11y = remember(story.meta, displayCreatedAt, hn, ghFullSourceLabel, ghSourceLabel, ui.nowSec / 60) {
        if (!hn && !ghFullSourceLabel.isNullOrEmpty() && ghFullSourceLabel != ghSourceLabel) {
            buildList {
                add(ghFullSourceLabel)
                if (story.meta.isNotEmpty()) add(story.meta)
                if (displayCreatedAt != null && displayCreatedAt > 0L) add(agoPhrase(displayCreatedAt, ui.nowSec))
            }.joinToString(", ")
        } else null
    }
    val forks = remember(story.id, story.forks, story.extra, hn) { if (hn) null else repoForks(story) }
    val saveScale by animateFloatAsState(
        targetValue = if (saved) 1.18f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "saveScale",
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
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
                modifier = if (metaA11y != null) {
                    Modifier.semantics { contentDescription = metaA11y }
                } else {
                    Modifier
                },
            )
        }
        if (badges.isNotEmpty() && !read) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (badge in badges) {
                    BadgePill(badge = badge, pulseState = pulseState)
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
                style = MaterialTheme.typography.bodyMedium,
                color = if (read) faded else colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatChip(
                icon = if (hn) AppIcons.ArrowUp else Icons.Filled.Star,
                text = if (hn) formatPoints(story.score) else formatStars(story.score),
                tint = accent,
            )
            if (hn && story.talk.isNotEmpty()) {
                val comments = story.extra.toInt()
                val label = if (comments > 0) "$comments ${if (comments == 1) "comment" else "comments"}" else "Discuss"
                CompactCommentAction(
                    text = label,
                    tint = if (read) faded else colors.onSurfaceVariant,
                    contentDescription = "Open comments, $label",
                    onClick = onOpenComments,
                    onLongPress = onLongPress,
                )
            } else if (!hn) {
                if (!chartShowsGain && !starsGainedLabel.isNullOrEmpty()) {
                    StatChip(
                        icon = AppIcons.TrendingUp,
                        text = starsGainedLabel,
                        tint = if (read) faded else colors.primary,
                    )
                }
                if (forks != null) {
                    StatChip(
                        icon = AppIcons.Fork,
                        text = formatForks(forks),
                        tint = faded,
                    )
                }
            }
            if (hn && story.heat >= 1 && (ui.mode == Mode.RISING || story.has(Flags.RISING))) {
                StatChip(
                    icon = AppIcons.TrendingUp,
                    text = "${TrendingCore.fmtCompact(story.heat)} pts/h",
                    tint = if (read) faded else colors.primary,
                )
            }
            Spacer(Modifier.weight(1f))
            if (read) {
                Text("Read", style = MaterialTheme.typography.labelSmall, color = faded, maxLines = 1)
            }
            IconButton(
                onClick = onToggleSaved,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    if (saved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                    contentDescription = if (saved) "Remove from saved" else "Save for later",
                    tint = if (saved) colors.primary else faded,
                    modifier = Modifier
                        .size(19.dp)
                        .graphicsLayer {
                            scaleX = saveScale
                            scaleY = saveScale
                        },
                )
            }
        }
        if (chartStyle != ChartStyle.OFF) {
            StoryGrowthSpark(
                story = story,
                style = chartStyle,
                allowEstimate = chartMethod.allowEstimate,
                nowSec = ui.nowSec,
                hours = if (ui.spikes) ui.spikesCreatedWithin else ui.hours,
                clampToWindow = ui.spikes,
                color = if (read) faded else accent,
                trackColor = colors.onSurfaceVariant.copy(alpha = if (read) 0.10f else 0.14f),
                maxListGain = maxListGain,
                compact = false,
                repoMeta = repoMeta,
                periodSec = periodSec,
                samples = samples,
                read = read,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
    }
}

/**
 * Tappable comments target whose interactive hit area is at least 48 x 48 dp
 * without inflating the card height. Only taps open comments; long press opens
 * the story sheet just like long-pressing anywhere else on the card.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CompactCommentAction(
    text: String,
    tint: Color,
    contentDescription: String,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val minTouchPx = with(density) { 48.dp.roundToPx() }
    val slotHeightPx = with(density) { 18.sp.roundToPx() }
    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val expanded = constraints.copy(
                    minWidth = minTouchPx.coerceAtMost(constraints.maxWidth),
                    minHeight = minTouchPx.coerceAtMost(constraints.maxHeight),
                )
                val placeable = measurable.measure(expanded)
                val reportedH = slotHeightPx.coerceAtMost(placeable.height).coerceAtLeast(1)
                layout(placeable.width, reportedH) {
                    placeable.placeRelative(0, (reportedH - placeable.height) / 2)
                }
            }
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(
                role = Role.Button,
                onClickLabel = "Open comments",
                onClick = onClick,
                onLongClick = onLongPress,
                onLongClickLabel = if (onLongPress != null) "More options" else null,
            )
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                AppIcons.Comment,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = tint,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StatChip(
    icon: ImageVector,
    text: String,
    tint: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
private fun BadgePill(
    badge: StoryBadge,
    pulseState: State<Float>?,
) {
    val colors = MaterialTheme.colorScheme
    val (bg, fg) = when (badge.kind) {
        BadgeKind.STACK_AFFECTED, BadgeKind.SECURITY -> colors.errorContainer to colors.onErrorContainer
        BadgeKind.BREAKOUT, BadgeKind.RISING -> colors.primaryContainer to colors.onPrimaryContainer
        BadgeKind.CROSS_SOURCE, BadgeKind.INTEREST -> colors.tertiaryContainer to colors.onTertiaryContainer
        BadgeKind.NEW_AND_TRENDING, BadgeKind.SPIKE_SOURCE -> colors.secondaryContainer to colors.onSecondaryContainer
        BadgeKind.SPAM -> colors.surfaceVariant to colors.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .background(bg, RoundedCornerShape(6.dp))
            .then(
                if (badge.kind == BadgeKind.NEW_AND_TRENDING) {
                    Modifier.border(0.75.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (badge.critical) {
            Box(
                Modifier
                    .size(5.dp)
                    .graphicsLayer { alpha = pulseState?.value ?: 1f }
                    .background(fg, CircleShape),
            )
        }
        Text(
            badge.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Smoothly damp swipe travel beyond [thresholdPx] up to [maxDragPx]. */
private fun dampOffset(raw: Float, thresholdPx: Float, maxDragPx: Float): Float {
    val mag = abs(raw)
    val clamped = if (mag <= thresholdPx) {
        mag
    } else {
        val extra = (mag - thresholdPx) * 0.35f
        (thresholdPx + extra).coerceAtMost(maxDragPx)
    }
    return clamped * sign(raw)
}
