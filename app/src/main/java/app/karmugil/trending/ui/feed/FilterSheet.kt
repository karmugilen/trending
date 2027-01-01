package app.karmugil.trending.ui.feed

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.karmugil.trending.TrendingUi
import app.karmugil.trending.logic.FeedVisibility
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.GitHubSort
import app.karmugil.trending.logic.GitHubSourceFilter
import app.karmugil.trending.logic.Lang
import app.karmugil.trending.logic.MIN_FORK_CHOICES
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.Topic
import app.karmugil.trending.logic.canResetFilters
import app.karmugil.trending.ui.AppIcons
import app.karmugil.trending.ui.LocalTrendingAccents
import app.karmugil.trending.ui.TrendingActions
import app.karmugil.trending.ui.TrendingCorners
import app.karmugil.trending.ui.TrendingSpacing
import app.karmugil.trending.ui.motion.AnimatedFilterChip
import app.karmugil.trending.ui.motion.HapticKind
import app.karmugil.trending.ui.motion.pressScale
import app.karmugil.trending.ui.motion.rememberHapticFeedback
import app.karmugil.trending.ui.motion.rememberSheetStaggerProgress
import app.karmugil.trending.ui.motion.staggeredEntrance

/**
 * Modal bottom sheet holding every filter and view option for the active feed.
 * Opens with lightly staggered sections; changes apply immediately.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterSheet(
    ui: TrendingUi,
    hasInterests: Boolean,
    feedVisibility: FeedVisibility,
    @Suppress("UNUSED_PARAMETER") buzz: () -> Unit,
    actions: TrendingActions,
    onClearMarks: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = TrendingCorners.sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        FilterContent(
            ui = ui,
            hasInterests = hasInterests,
            feedVisibility = feedVisibility,
            buzz = buzz,
            actions = actions,
            onClearMarks = {
                onClearMarks()
                onDismiss()
            },
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TrendingSpacing.xl)
                .padding(bottom = TrendingSpacing.lg)
                .windowInsetsPadding(WindowInsets.navigationBars),
        )
    }
}

/**
 * Reusable filter panel body shared by [FilterSheet] on phones and the left pane on wide screens.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun FilterContent(
    ui: TrendingUi,
    hasInterests: Boolean,
    feedVisibility: FeedVisibility,
    @Suppress("UNUSED_PARAMETER") buzz: () -> Unit,
    actions: TrendingActions,
    onClearMarks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (ui.world) return
    val colors = MaterialTheme.colorScheme
    val accents = LocalTrendingAccents.current
    val feedAccent = accents.forFeed(ui.feedId)
    val feedContainer = accents.containerForFeed(ui.feedId)
    val onFeedContainer = accents.onContainerForFeed(ui.feedId)
    val performHaptic = rememberHapticFeedback()
    val stagger = rememberSheetStaggerProgress(key = ui.feedId)

    val isGithub = ui.github
    val isHnSpikes = ui.spikes
    val resetEnabled = canResetFilters(
        feedId = ui.feedId,
        hours = ui.hours,
        mode = ui.mode,
        filter = ui.filter,
        topic = ui.topic,
        lang = ui.lang,
        spikesCreatedWithin = ui.spikesCreatedWithin,
        spikesView = ui.spikesView,
        ghSource = ui.ghSource,
        ghSort = ui.ghSort,
        ghMinForks = ui.ghMinForks,
    )

    var sectionIndex = 0
    fun nextStagger(): Modifier = Modifier.staggeredEntrance(sectionIndex++, stagger)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().then(nextStagger()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "Filters",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
            if (resetEnabled) {
                val resetInteraction = remember { MutableInteractionSource() }
                TextButton(
                    onClick = {
                        performHaptic(HapticKind.TAP)
                        if (ui.narrowed) actions.onClearNarrowing()
                        if (isHnSpikes) {
                            if (ui.spikesView != SpikesView.STORIES) actions.onSpikesView(SpikesView.STORIES)
                            if (ui.spikesCreatedWithin != 24) actions.onSpikesCreatedWithin(24)
                        }
                    },
                    interactionSource = resetInteraction,
                    modifier = Modifier.pressScale(resetInteraction, pressedScale = 0.94f),
                ) {
                    Text("Reset", color = feedAccent, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (isGithub) {
            // 1. GitHub Source (All, Trending, Trendshift, New — respecting Settings toggles)
            val sourceChoices = buildList {
                add(GitHubSourceFilter.ALL)
                if (feedVisibility.showTrending) add(GitHubSourceFilter.TRENDING)
                if (feedVisibility.showTrendshift) add(GitHubSourceFilter.TRENDSHIFT)
                if (feedVisibility.showNew) add(GitHubSourceFilter.NEW)
            }
            if (sourceChoices.size > 2) {
                FilterSection("Source", modifier = nextStagger()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                        verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                    ) {
                        for (choice in sourceChoices) {
                            AnimatedFilterChip(
                                selected = ui.ghSource == choice,
                                onClick = { actions.onGitHubSource(choice) },
                                label = { Text(choice.label) },
                                selectedContainerColor = feedContainer,
                                selectedLabelColor = onFeedContainer,
                                selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                            )
                        }
                    }
                }
            }

            // 2. GitHub Period (Today / This week / This month)
            FilterSection("Period", modifier = nextStagger()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                    verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                ) {
                    for ((h, label) in listOf(1 to "Today", 6 to "This week", 24 to "This month")) {
                        AnimatedFilterChip(
                            selected = ui.hours == h,
                            onClick = { actions.onHours(h) },
                            label = { Text(label) },
                            selectedContainerColor = feedContainer,
                            selectedLabelColor = onFeedContainer,
                            selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                        )
                    }
                }
            }

            // 3. GitHub Sort (Best rank / Most stars / Newest)
            FilterSection("Sort by", modifier = nextStagger()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                    verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                ) {
                    for (sort in GitHubSort.entries) {
                        AnimatedFilterChip(
                            selected = ui.ghSort == sort,
                            onClick = { actions.onGitHubSort(sort) },
                            label = { Text(sort.label) },
                            selectedContainerColor = feedContainer,
                            selectedLabelColor = onFeedContainer,
                            selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                        )
                    }
                }
            }

            // 4. Hide repos with few forks
            FilterSection("Hide repos with few forks", modifier = nextStagger()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                    verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                ) {
                    for (min in MIN_FORK_CHOICES) {
                        AnimatedFilterChip(
                            selected = ui.ghMinForks == min,
                            onClick = { actions.onGitHubMinForks(min) },
                            label = { Text(if (min == 0) "Off" else "Under $min") },
                            selectedContainerColor = feedContainer,
                            selectedLabelColor = onFeedContainer,
                            selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                        )
                    }
                }
            }
        } else {
            // HN Sort (Top / Rising / New / Spikes)
            FilterSection("Sort by", modifier = nextStagger()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                    verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                ) {
                    for ((mode, label) in listOf(
                        Mode.HOT to "Top",
                        Mode.RISING to "Rising",
                        Mode.NEW to "New",
                        Mode.SPIKES to "Spikes",
                    )) {
                        val isSpikesChip = mode == Mode.SPIKES
                        AnimatedFilterChip(
                            selected = ui.mode == mode,
                            onClick = { actions.onMode(mode) },
                            label = { Text(label) },
                            selectedContainerColor = if (isSpikesChip) accents.badgeContainer else feedContainer,
                            selectedLabelColor = if (isSpikesChip) accents.onBadgeContainer else onFeedContainer,
                            selectedBorderColor = (if (isSpikesChip) accents.badge else feedAccent).copy(alpha = 0.55f),
                        )
                    }
                }
            }

            // HN Window or Spikes-only options
            if (isHnSpikes) {
                FilterSection("Created within", modifier = nextStagger()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                        verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                    ) {
                        for ((h, label) in listOf(6 to "≤6h", 12 to "≤12h", 24 to "≤24h")) {
                            AnimatedFilterChip(
                                selected = ui.spikesCreatedWithin == h,
                                onClick = { actions.onSpikesCreatedWithin(h) },
                                label = { Text(label) },
                                selectedContainerColor = feedContainer,
                                selectedLabelColor = onFeedContainer,
                                selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                            )
                        }
                    }
                }
                FilterSection("View", modifier = nextStagger()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                        verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                    ) {
                        for ((view, label) in listOf(SpikesView.STORIES to "Stories", SpikesView.WORDS to "Words")) {
                            AnimatedFilterChip(
                                selected = ui.spikesView == view,
                                onClick = { actions.onSpikesView(view) },
                                label = { Text(label) },
                                selectedContainerColor = accents.badgeContainer,
                                selectedLabelColor = accents.onBadgeContainer,
                                selectedBorderColor = accents.badge.copy(alpha = 0.55f),
                            )
                        }
                    }
                }
            } else {
                FilterSection("Time window", modifier = nextStagger()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                        verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                    ) {
                        for ((h, label) in listOf(1 to "1h", 6 to "6h", 12 to "12h", 24 to "24h")) {
                            AnimatedFilterChip(
                                selected = ui.hours == h,
                                onClick = { actions.onHours(h) },
                                label = { Text(label) },
                                selectedContainerColor = feedContainer,
                                selectedLabelColor = onFeedContainer,
                                selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                            )
                        }
                    }
                }
            }
        }

        // Show: Since last looked, For you, Unread
        val counts = ui.feed?.counts
        val showSinceLastLook = ui.sinceLastLookSec > 0L || ui.filter == Filter.SINCE_LAST_LOOK
        val showForYou = hasInterests || ui.filter == Filter.INTERESTS
        val showUnread = ui.seen.isNotEmpty() || ui.filter == Filter.UNREAD
        if (showSinceLastLook || showForYou || showUnread) {
            FilterSection("Show", modifier = nextStagger()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                    verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                ) {
                    if (showSinceLastLook) {
                        val sel = ui.filter == Filter.SINCE_LAST_LOOK
                        AnimatedFilterChip(
                            selected = sel,
                            onClick = {
                                actions.onFilter(if (sel) Filter.ALL else Filter.SINCE_LAST_LOOK)
                            },
                            label = { Text("Since last looked · ${ui.sinceLastLookCount}") },
                            showCheckWhenSelected = true,
                            selectedContainerColor = feedContainer,
                            selectedLabelColor = onFeedContainer,
                            selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                        )
                    }
                    if (showForYou) {
                        val sel = ui.filter == Filter.INTERESTS
                        AnimatedFilterChip(
                            selected = sel,
                            onClick = {
                                actions.onFilter(if (sel) Filter.ALL else Filter.INTERESTS)
                            },
                            label = { Text(if (counts != null) "For you · ${counts.interest}" else "For you") },
                            showCheckWhenSelected = true,
                            selectedContainerColor = feedContainer,
                            selectedLabelColor = onFeedContainer,
                            selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                        )
                    }
                    if (showUnread) {
                        val sel = ui.filter == Filter.UNREAD
                        AnimatedFilterChip(
                            selected = sel,
                            onClick = {
                                actions.onFilter(if (sel) Filter.ALL else Filter.UNREAD)
                            },
                            label = { Text(if (counts != null) "Unread · ${counts.unread}" else "Unread") },
                            showCheckWhenSelected = true,
                            selectedContainerColor = feedContainer,
                            selectedLabelColor = onFeedContainer,
                            selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                        )
                    }
                }
            }
        }

        // GitHub Language filter
        val rawLangs = ui.feed?.langs.orEmpty()
        val langAvailable = isGithub && (rawLangs.isNotEmpty() || ui.lang.isNotEmpty())
        if (langAvailable) {
            val langs = if (ui.lang.isEmpty() || rawLangs.any { it.name.equals(ui.lang, ignoreCase = true) }) {
                rawLangs
            } else {
                listOf(Lang(name = ui.lang, count = 0)) + rawLangs
            }
            FilterSection("Language", modifier = nextStagger()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                    verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                ) {
                    AnimatedFilterChip(
                        selected = ui.lang.isEmpty(),
                        onClick = {
                            if (ui.lang.isNotEmpty()) {
                                actions.onLang(ui.lang)
                            }
                        },
                        label = { Text("All") },
                        selectedContainerColor = feedContainer,
                        selectedLabelColor = onFeedContainer,
                        selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                    )
                    for (lang in langs) {
                        val sel = ui.lang.equals(lang.name, ignoreCase = true)
                        AnimatedFilterChip(
                            selected = sel,
                            onClick = { actions.onLang(lang.name) },
                            label = {
                                Text(if (lang.count > 0) "${lang.name} · ${lang.count}" else lang.name)
                            },
                            showCheckWhenSelected = true,
                            selectedContainerColor = feedContainer,
                            selectedLabelColor = onFeedContainer,
                            selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                        )
                    }
                }
            }
        }

        // HN Topics with counts
        val topicsAvailable = !isGithub && !(isHnSpikes && ui.spikesView == SpikesView.WORDS) &&
            (ui.feed?.topics?.isNotEmpty() == true || ui.topic.isNotEmpty())
        if (topicsAvailable) {
            val topics = ui.feed?.topics.orEmpty().let { list ->
                if (ui.topic.isEmpty() || list.any { it.word.equals(ui.topic, ignoreCase = true) }) list
                else listOf(Topic(word = ui.topic, count = 0, lift = 0.0, fresh = false)) + list
            }
            FilterSection("Topics", modifier = nextStagger()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.chipGap),
                    verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xs),
                ) {
                    for (topic in topics) {
                        val sel = ui.topic.equals(topic.word, ignoreCase = true)
                        val countColor = if (sel) onFeedContainer else feedAccent
                        AnimatedFilterChip(
                            selected = sel,
                            onClick = { actions.onTopic(topic.word) },
                            selectedContainerColor = feedContainer,
                            selectedLabelColor = onFeedContainer,
                            selectedBorderColor = feedAccent.copy(alpha = 0.55f),
                            label = {
                                Text(
                                    buildAnnotatedString {
                                        append(topic.word)
                                        if (topic.count > 0) {
                                            withStyle(SpanStyle(color = countColor, fontWeight = FontWeight.Bold)) {
                                                append(" · ${topic.count}")
                                            }
                                        }
                                    },
                                    maxLines = 1,
                                )
                            },
                            leadingIcon = when {
                                sel -> ({
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = onFeedContainer,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                                    )
                                })
                                topic.fresh -> ({
                                    Icon(
                                        AppIcons.TrendingUp,
                                        contentDescription = "Picking up fast",
                                        tint = accents.badge,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                                    )
                                })
                                else -> null
                            },
                        )
                    }
                }
            }
        }

        // Clear read marks
        if (ui.seen.isNotEmpty()) {
            Column(modifier = nextStagger(), verticalArrangement = Arrangement.spacedBy(TrendingSpacing.sm)) {
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "${ui.seen.size} read ${if (ui.seen.size == 1) "mark" else "marks"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    val clearInteraction = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = { performHaptic(HapticKind.TAP); onClearMarks() },
                        interactionSource = clearInteraction,
                        shape = TrendingCorners.chip,
                        modifier = Modifier.pressScale(clearInteraction, pressedScale = 0.95f),
                    ) {
                        Text("Clear read")
                    }
                }
            }
        }

        // Feed provenance note
        val feedNotice = ui.feed?.notice?.takeIf { it.isNotBlank() }
        if (feedNotice != null) {
            Column(modifier = nextStagger(), verticalArrangement = Arrangement.spacedBy(TrendingSpacing.sm)) {
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = feedNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(TrendingSpacing.xs))
    }
}

@Composable
private fun FilterSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}
