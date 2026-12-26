package app.karmugil.trending.ui.feed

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
import androidx.compose.material3.FilterChip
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
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.SpikesView
import app.karmugil.trending.logic.Topic
import app.karmugil.trending.logic.canResetFilters
import app.karmugil.trending.ui.AppIcons
import app.karmugil.trending.ui.TrendingActions

/**
 * Modal bottom sheet holding every filter and view option for the active feed.
 * Changes apply immediately; Reset clears active narrowing/overrides.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterSheet(
    ui: TrendingUi,
    hasInterests: Boolean,
    feedVisibility: FeedVisibility,
    buzz: () -> Unit,
    actions: TrendingActions,
    onClearMarks: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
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
    buzz: () -> Unit,
    actions: TrendingActions,
    onClearMarks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (ui.world) return
    val colors = MaterialTheme.colorScheme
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
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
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
                TextButton(
                    onClick = {
                        buzz()
                        if (ui.narrowed) actions.onClearNarrowing()
                        if (isHnSpikes) {
                            if (ui.spikesView != SpikesView.STORIES) actions.onSpikesView(SpikesView.STORIES)
                            if (ui.spikesCreatedWithin != 24) actions.onSpikesCreatedWithin(24)
                        }
                    },
                ) {
                    Text("Reset")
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
                FilterSection("Source") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (choice in sourceChoices) {
                            val sel = ui.ghSource == choice
                            FilterChip(
                                selected = sel,
                                onClick = { buzz(); actions.onGitHubSource(choice) },
                                label = { Text(choice.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.secondaryContainer,
                                    selectedLabelColor = colors.onSecondaryContainer,
                                ),
                            )
                        }
                    }
                }
            }

            // 2. GitHub Period (Today / This week / This month)
            FilterSection("Period") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for ((h, label) in listOf(1 to "Today", 6 to "This week", 24 to "This month")) {
                        val sel = ui.hours == h
                        FilterChip(
                            selected = sel,
                            onClick = { buzz(); actions.onHours(h) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primaryContainer,
                                selectedLabelColor = colors.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }

            // 3. GitHub Sort (Best rank / Most stars / Newest)
            FilterSection("Sort by") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (sort in GitHubSort.entries) {
                        val sel = ui.ghSort == sort
                        FilterChip(
                            selected = sel,
                            onClick = { buzz(); actions.onGitHubSort(sort) },
                            label = { Text(sort.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.secondaryContainer,
                                selectedLabelColor = colors.onSecondaryContainer,
                            ),
                        )
                    }
                }
            }
        } else {
            // HN Sort (Top / Rising / New / Spikes)
            FilterSection("Sort by") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for ((mode, label) in listOf(
                        Mode.HOT to "Top",
                        Mode.RISING to "Rising",
                        Mode.NEW to "New",
                        Mode.SPIKES to "Spikes",
                    )) {
                        val sel = ui.mode == mode
                        FilterChip(
                            selected = sel,
                            onClick = { buzz(); actions.onMode(mode) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.secondaryContainer,
                                selectedLabelColor = colors.onSecondaryContainer,
                            ),
                        )
                    }
                }
            }

            // HN Window or Spikes-only options
            if (isHnSpikes) {
                FilterSection("Created within") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for ((h, label) in listOf(6 to "≤6h", 12 to "≤12h", 24 to "≤24h")) {
                            val sel = ui.spikesCreatedWithin == h
                            FilterChip(
                                selected = sel,
                                onClick = { buzz(); actions.onSpikesCreatedWithin(h) },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primaryContainer,
                                    selectedLabelColor = colors.onPrimaryContainer,
                                ),
                            )
                        }
                    }
                }
                FilterSection("View") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for ((view, label) in listOf(SpikesView.STORIES to "Stories", SpikesView.WORDS to "Words")) {
                            val sel = ui.spikesView == view
                            FilterChip(
                                selected = sel,
                                onClick = { buzz(); actions.onSpikesView(view) },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.tertiaryContainer,
                                    selectedLabelColor = colors.onTertiaryContainer,
                                ),
                            )
                        }
                    }
                }
            } else {
                FilterSection("Time window") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for ((h, label) in listOf(1 to "1h", 6 to "6h", 12 to "12h", 24 to "24h")) {
                            val sel = ui.hours == h
                            FilterChip(
                                selected = sel,
                                onClick = { buzz(); actions.onHours(h) },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primaryContainer,
                                    selectedLabelColor = colors.onPrimaryContainer,
                                ),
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
            FilterSection("Show") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (showSinceLastLook) {
                        val sel = ui.filter == Filter.SINCE_LAST_LOOK
                        FilterChip(
                            selected = sel,
                            onClick = {
                                buzz()
                                actions.onFilter(if (sel) Filter.ALL else Filter.SINCE_LAST_LOOK)
                            },
                            label = {
                                Text("Since last looked · ${ui.sinceLastLookCount}")
                            },
                            leadingIcon = if (sel) ({
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                            }) else null,
                        )
                    }
                    if (showForYou) {
                        val sel = ui.filter == Filter.INTERESTS
                        FilterChip(
                            selected = sel,
                            onClick = {
                                buzz()
                                actions.onFilter(if (sel) Filter.ALL else Filter.INTERESTS)
                            },
                            label = {
                                Text(if (counts != null) "For you · ${counts.interest}" else "For you")
                            },
                            leadingIcon = if (sel) ({
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                            }) else null,
                        )
                    }
                    if (showUnread) {
                        val sel = ui.filter == Filter.UNREAD
                        FilterChip(
                            selected = sel,
                            onClick = {
                                buzz()
                                actions.onFilter(if (sel) Filter.ALL else Filter.UNREAD)
                            },
                            label = {
                                Text(if (counts != null) "Unread · ${counts.unread}" else "Unread")
                            },
                            leadingIcon = if (sel) ({
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                            }) else null,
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
            FilterSection("Language") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = ui.lang.isEmpty(),
                        onClick = {
                            if (ui.lang.isNotEmpty()) {
                                buzz()
                                actions.onLang(ui.lang)
                            }
                        },
                        label = { Text("All") },
                    )
                    for (lang in langs) {
                        val sel = ui.lang.equals(lang.name, ignoreCase = true)
                        FilterChip(
                            selected = sel,
                            onClick = { buzz(); actions.onLang(lang.name) },
                            label = {
                                Text(if (lang.count > 0) "${lang.name} · ${lang.count}" else lang.name)
                            },
                            leadingIcon = if (sel) ({
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                            }) else null,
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
            FilterSection("Topics") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (topic in topics) {
                        val sel = ui.topic.equals(topic.word, ignoreCase = true)
                        val countColor = if (sel) colors.onSecondaryContainer else colors.primary
                        FilterChip(
                            selected = sel,
                            onClick = { buzz(); actions.onTopic(topic.word) },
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
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                                })
                                topic.fresh -> ({
                                    Icon(
                                        AppIcons.TrendingUp,
                                        contentDescription = "Picking up fast",
                                        tint = colors.tertiary,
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
                OutlinedButton(onClick = onClearMarks) {
                    Text("Clear read")
                }
            }
        }

        // Feed provenance note
        val feedNotice = ui.feed?.notice?.takeIf { it.isNotBlank() }
        if (feedNotice != null) {
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
            Text(
                text = feedNotice,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun FilterSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}
