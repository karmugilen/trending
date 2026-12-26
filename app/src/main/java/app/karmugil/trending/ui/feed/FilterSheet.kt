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
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.Filter
import app.karmugil.trending.logic.Lang
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.Source
import app.karmugil.trending.logic.SpikesSource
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
    buzz: () -> Unit,
    actions: TrendingActions,
    onClearMarks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (ui.world) return
    val colors = MaterialTheme.colorScheme
    val isOfficial = ui.feedId == FeedId.GH_TRENDING
    val isShift = ui.feedId.isTrendshift
    val resetEnabled = canResetFilters(
        feedId = ui.feedId,
        hours = ui.hours,
        filter = ui.filter,
        topic = ui.topic,
        lang = ui.lang,
        spikesCreatedWithin = ui.spikesCreatedWithin,
        spikesSource = ui.spikesSource,
        spikesView = ui.spikesView,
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
                        if (isShift) {
                            actions.onHours(1)
                        } else {
                            if (ui.narrowed) actions.onClearNarrowing()
                            if (ui.spikes) {
                                if (ui.spikesSource != SpikesSource.ALL) actions.onSpikesSource(SpikesSource.ALL)
                                if (ui.spikesView != SpikesView.STORIES) actions.onSpikesView(SpikesView.STORIES)
                                if (ui.spikesCreatedWithin != 24) actions.onSpikesCreatedWithin(24)
                            }
                        }
                    },
                ) {
                    Text("Reset")
                }
            }
        }

        // 1. Time window / period / created-within
        val windowLabel = when {
            ui.spikes -> "Created within"
            isShift || isOfficial -> "Period"
            else -> "Time window"
        }
        val periods = when {
            ui.spikes -> listOf(6 to "≤6h", 12 to "≤12h", 24 to "≤24h")
            isShift || isOfficial -> listOf(1 to "Today", 6 to "This week", 24 to "This month")
            else -> listOf(1 to "1h", 6 to "6h", 12 to "12h", 24 to "24h")
        }
        FilterSection(windowLabel) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for ((h, label) in periods) {
                    val sel = if (ui.spikes) ui.spikesCreatedWithin == h else ui.hours == h
                    FilterChip(
                        selected = sel,
                        onClick = {
                            buzz()
                            if (ui.spikes) actions.onSpikesCreatedWithin(h) else actions.onHours(h)
                        },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primaryContainer,
                            selectedLabelColor = colors.onPrimaryContainer,
                        ),
                    )
                }
            }
        }

        // 2. Sort / Mode (HN and GitHub New Repos)
        if (!isShift && !isOfficial && !ui.spikes) {
            FilterSection("Sort by") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for ((mode, label) in listOf(Mode.HOT to "Top", Mode.RISING to "Rising", Mode.NEW to "New")) {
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
        }

        // 3. Spikes Source and View
        if (ui.spikes) {
            FilterSection("Source") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for ((source, label) in listOf(
                        SpikesSource.ALL to "All",
                        SpikesSource.HN to "HN",
                        SpikesSource.TRENDING to "Trending",
                        SpikesSource.NEW to "New",
                    )) {
                        val sel = ui.spikesSource == source
                        FilterChip(
                            selected = sel,
                            onClick = { buzz(); actions.onSpikesSource(source) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.secondaryContainer,
                                selectedLabelColor = colors.onSecondaryContainer,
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
                    for ((view, label) in listOf(SpikesView.STORIES to "Spikes", SpikesView.WORDS to "Words")) {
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
        }

        // 4. Quick filters: For you & Unread
        val counts = ui.feed?.counts
        val showForYou = !isShift && (hasInterests || ui.filter == Filter.INTERESTS)
        val showUnread = !isShift && (ui.seen.isNotEmpty() || ui.filter == Filter.UNREAD)
        if (showForYou || showUnread) {
            FilterSection("Show") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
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

        // 5. GitHub Language filter
        val rawLangs = ui.feed?.langs.orEmpty()
        val langAvailable = !isShift && !ui.spikes && ui.source == Source.GH && (rawLangs.isNotEmpty() || ui.lang.isNotEmpty())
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

        // 6. Topics with counts
        val topicsAvailable = !isShift && !(ui.spikes && ui.spikesView == SpikesView.WORDS) &&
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

        // 7. Clear read marks (moved from list header into filter sheet)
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

        // 8. Feed provenance note (moved from list banner to keep feed clean)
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
