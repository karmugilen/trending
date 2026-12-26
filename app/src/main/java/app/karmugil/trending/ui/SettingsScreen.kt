@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package app.karmugil.trending.ui

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.karmugil.trending.R
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.Settings
import app.karmugil.trending.data.ThemeMode
import app.karmugil.trending.logic.ChartMethod
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.MAX_MUTED
import app.karmugil.trending.logic.addMute
import app.karmugil.trending.logic.normalizeMute
import app.karmugil.trending.logic.removeMute

// Private until Agent M lands shared accent/motion helpers — easy to swap at merge.
private val SectionCardShape = RoundedCornerShape(16.dp)
private val PageRowCorner = RoundedCornerShape(12.dp)
private val ChartAccentTeal = Color(0xFF00897B)
private val ChartAccentBlue = Color(0xFF1E88E5)
private const val PageAnimMs = 220

@Composable
private fun pageEnter() = if (LocalReduceMotion.current) {
    fadeIn(tween(0))
} else {
    fadeIn(tween(PageAnimMs, easing = FastOutSlowInEasing)) +
        expandVertically(tween(PageAnimMs, easing = FastOutSlowInEasing))
}

@Composable
private fun pageExit() = if (LocalReduceMotion.current) {
    fadeOut(tween(0))
} else {
    fadeOut(tween(160)) + shrinkVertically(tween(160))
}

/** Press scale read in graphicsLayer so the row content is not recomposed per frame. */
@Composable
private fun Modifier.pagePressGlow(pressed: Boolean): Modifier {
    val reduce = LocalReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (!reduce && pressed) 0.985f else 1f,
        animationSpec = tween(if (reduce) 0 else 120),
        label = "settingsPress",
    )
    val lift by animateFloatAsState(
        targetValue = if (!reduce && pressed) 0.92f else 1f,
        animationSpec = tween(if (reduce) 0 else 120),
        label = "settingsLift",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = lift
    }
}

@Composable
private fun Modifier.chipSelectScale(selected: Boolean): Modifier {
    val reduce = LocalReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (!reduce && selected) 1.04f else 1f,
        animationSpec = tween(if (reduce) 0 else PageAnimMs),
        label = "chipSelect",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun SettingsScreen(
    settings: Settings,
    notificationsAllowed: Boolean,
    bottomBarPadding: Dp = 0.dp,
    alertsScrollSignal: Int = 0,
    backupBusy: Boolean = false,
    backupMessage: String? = null,
    backupIsError: Boolean = false,
    onChange: ((Settings) -> Settings) -> Unit,
    onRequestNotifications: () -> Unit,
    onTestNotification: () -> Unit,
    onCheckNow: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val reduceMotion = LocalReduceMotion.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val effectiveBottom = if (bottomBarPadding > 0.dp) bottomBarPadding else navBottom
    var lastAlertsSignal by rememberSaveable { mutableIntStateOf(0) }

    // Opened from the alerts bell: jump straight to Alerts (0=Header, 1=Look, 2=Feed, 3=Alerts)
    // once per signal so returning to Settings or rotating preserves the user's scroll position.
    LaunchedEffect(alertsScrollSignal) {
        if (alertsScrollSignal > lastAlertsSignal) {
            lastAlertsSignal = alertsScrollSignal
            if (reduceMotion) {
                listState.scrollToItem(3)
            } else {
                listState.animateScrollToItem(3)
            }
        }
    }
    var showGithubSources by rememberSaveable { mutableStateOf(false) }
    var showInterestsMutes by rememberSaveable { mutableStateOf(false) }
    var showAlertTuning by rememberSaveable { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = effectiveBottom + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item(key = "header", contentType = "header") {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                // 1. Look
                item(key = "look", contentType = "section") {
                    SettingsCategoryCard(title = "Look") {
                        SettingItemContainer(
                            icon = AppIcons.ColorLens,
                            title = "Theme",
                        ) {
                            val modes = ThemeMode.entries
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                modes.forEachIndexed { index, mode ->
                                    val selected = settings.themeMode == mode
                                    val label = when (mode) {
                                        ThemeMode.SYSTEM -> "Auto"
                                        ThemeMode.LIGHT -> "Light"
                                        ThemeMode.DARK -> "Dark"
                                        ThemeMode.BLACK -> "Black"
                                    }
                                    SegmentedButton(
                                        selected = selected,
                                        onClick = { onChange { it.copy(themeMode = mode) } },
                                        shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                                        icon = {},
                                    ) {
                                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            SettingDivider()
                            SettingSwitchItem(
                                icon = AppIcons.Palette,
                                title = "Wallpaper colors",
                                subtitle = "Use Material You colors",
                                checked = settings.dynamicColor,
                                onCheckedChange = { checked -> onChange { it.copy(dynamicColor = checked) } },
                            )
                        }

                        SettingDivider()
                        SettingItemContainer(
                            icon = AppIcons.Palette,
                            title = "Accent color",
                            subtitle = if (settings.dynamicColor) {
                                "Turn off wallpaper colors to choose"
                            } else {
                                Palettes.getOrNull(settings.palette)?.name?.replaceFirstChar { it.uppercase() }
                            },
                            enabled = !settings.dynamicColor,
                        ) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (settings.dynamicColor) 0.38f else 1f),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Palettes.forEachIndexed { index, option ->
                                    val selected = !settings.dynamicColor && settings.palette == index
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .semantics {
                                                this.selected = selected
                                                this.contentDescription = "${option.name} accent"
                                            }
                                            .clickable(enabled = !settings.dynamicColor) {
                                                onChange { it.copy(palette = index, dynamicColor = false) }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(option.seed)
                                                .border(
                                                    width = if (selected) 2.5.dp else 1.dp,
                                                    color = if (selected) {
                                                        colors.onSurface
                                                    } else {
                                                        colors.outlineVariant.copy(alpha = 0.6f)
                                                    },
                                                    shape = CircleShape,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (selected) {
                                                val checkTint =
                                                    if (option.seed.luminance() > 0.5f) Color.Black else Color.White
                                                Icon(
                                                    imageVector = Icons.Filled.Check,
                                                    contentDescription = null,
                                                    tint = checkTint,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SettingDivider()
                        SettingSwitchItem(
                            icon = NavIcons.Compact,
                            title = "Compact cards",
                            subtitle = "Tighter story rows in the feed",
                            checked = settings.compactCards,
                            onCheckedChange = { checked -> onChange { it.copy(compactCards = checked) } },
                        )

                        SettingDivider()
                        SettingItemContainer(
                            icon = AppIcons.BarChart,
                            title = "Charts",
                            subtitle = "Growth chart style on cards",
                        ) {
                            val styles = ChartStyle.entries
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                styles.forEachIndexed { index, style ->
                                    val shortLabel = when (style) {
                                        ChartStyle.DOTS -> "Dots"
                                        ChartStyle.BARS -> "Bars"
                                        ChartStyle.LINE -> "Line"
                                        ChartStyle.OFF -> "Off"
                                    }
                                    SegmentedButton(
                                        selected = settings.chartStyle == style,
                                        onClick = { onChange { it.copy(chartStyle = style) } },
                                        shape = SegmentedButtonDefaults.itemShape(index = index, count = styles.size),
                                        icon = {},
                                    ) {
                                        Text(shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }

                        SettingDivider()
                        SettingItemContainer(
                            icon = AppIcons.TrendingUp,
                            title = "Chart data",
                            subtitle = when (settings.chartMethod) {
                                ChartMethod.ESTIMATE -> "Real snapshots use colour for speed. Short history draws a muted, gain-scaled estimate marked \"est.\""
                                ChartMethod.MEASURED -> "Real recorded snapshots only. Stories without enough history show no chart."
                            },
                            enabled = settings.chartStyle != ChartStyle.OFF,
                        ) {
                            val methods = ChartMethod.entries
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                methods.forEachIndexed { index, method ->
                                    val shortLabel = when (method) {
                                        ChartMethod.ESTIMATE -> "Real + est."
                                        ChartMethod.MEASURED -> "Real only"
                                    }
                                    SegmentedButton(
                                        selected = settings.chartMethod == method,
                                        enabled = settings.chartStyle != ChartStyle.OFF,
                                        onClick = { onChange { it.copy(chartMethod = method) } },
                                        shape = SegmentedButtonDefaults.itemShape(index = index, count = methods.size),
                                        icon = {},
                                    ) {
                                        Text(shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }

                        SettingDivider()
                        SettingSwitchItem(
                            icon = NavIcons.Motion,
                            title = "Reduce motion",
                            subtitle = "Keep dot animations still",
                            checked = settings.reduceMotion,
                            onCheckedChange = { checked -> onChange { it.copy(reduceMotion = checked) } },
                        )
                    }
                }

                // 2. Feed (tabs, sources, interests — rarely used options fold away)
                item(key = "feed", contentType = "section") {
                    SettingsCategoryCard(title = "Feed") {
                        SettingSwitchItem(
                            icon = NavIcons.Swipe,
                            title = "Swipe actions",
                            subtitle = "Swipe cards to save, mark read, or remove",
                            checked = settings.swipeActions,
                            onCheckedChange = { checked -> onChange { it.copy(swipeActions = checked) } },
                        )
                        SettingDivider()
                        SettingSwitchItem(
                            icon = AppIcons.TrendingUp,
                            title = "Movers chart",
                            subtitle = "Keep movers expanded in the feed",
                            checked = settings.showMovers,
                            onCheckedChange = { checked -> onChange { it.copy(showMovers = checked) } },
                        )
                        SettingDivider()
                        SettingSwitchItem(
                            icon = AppIcons.FilterList,
                            title = "Hide spam repos",
                            subtitle = "Skip low-signal GitHub repositories",
                            checked = settings.hideSpam,
                            onCheckedChange = { checked -> onChange { it.copy(hideSpam = checked) } },
                        )
                        SettingDivider()
                        SettingSwitchItem(
                            icon = AppIcons.OpenInNew,
                            title = "Open links in app",
                            subtitle = "Use Custom Tabs so Back returns here",
                            checked = settings.openInApp,
                            onCheckedChange = { checked -> onChange { it.copy(openInApp = checked) } },
                        )
                        SettingDivider()
                        Text(
                            text = "Tabs",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ChartAccentTeal,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
                        )
                        Text(
                            text = "HN and GitHub are the main tabs. World is optional. At least one stays on.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
                        )
                        SettingSwitchItem(
                            icon = AppIcons.Tag,
                            title = "Hacker News",
                            subtitle = "Top, rising, new, and spikes",
                            checked = settings.showHn,
                            onCheckedChange = { checked -> onChange { it.withFeedVisible(FeedId.HN, checked) } },
                        )
                        SettingDivider()
                        SettingSwitchItem(
                            icon = AppIcons.Layers,
                            title = "World (optional)",
                            subtitle = "Wikipedia news and most read",
                            checked = settings.showWorld,
                            onCheckedChange = { checked -> onChange { it.withFeedVisible(FeedId.WORLD, checked) } },
                        )
                        SettingDivider()
                        SettingsFoldHeader(
                            title = "GitHub sources",
                            subtitle = "Trending, Trendshift, and new repos",
                            expanded = showGithubSources,
                            onToggle = { showGithubSources = !showGithubSources },
                        )
                        AnimatedVisibility(
                            visible = showGithubSources,
                            enter = pageEnter(),
                            exit = pageExit(),
                        ) {
                            Column {
                                Text(
                                    text = "Combined into the GitHub tab. Turn all three off to hide GitHub.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
                                )
                                SettingSwitchItem(
                                    icon = AppIcons.TrendingUp,
                                    title = "Trending",
                                    subtitle = "Repos gaining stars fast",
                                    checked = settings.showTrending,
                                    onCheckedChange = { checked -> onChange { it.copy(showTrending = checked).withAtLeastOneFeed() } },
                                )
                                SettingDivider()
                                SettingSwitchItem(
                                    icon = AppIcons.TrendingUp,
                                    title = "Trendshift",
                                    subtitle = "Daily, weekly, and monthly engagements",
                                    checked = settings.showTrendshift,
                                    onCheckedChange = { checked -> onChange { it.copy(showTrendshift = checked).withAtLeastOneFeed() } },
                                )
                                SettingDivider()
                                SettingSwitchItem(
                                    icon = AppIcons.Code,
                                    title = "New repos",
                                    subtitle = "Freshly created GitHub projects",
                                    checked = settings.showNew,
                                    onCheckedChange = { checked -> onChange { it.copy(showNew = checked).withAtLeastOneFeed() } },
                                )
                            }
                        }
                        SettingDivider()
                        SettingsFoldHeader(
                            title = "Interests and mutes",
                            subtitle = "Highlights, hidden words, and tech stack",
                            expanded = showInterestsMutes,
                            onToggle = { showInterestsMutes = !showInterestsMutes },
                        )
                        AnimatedVisibility(
                            visible = showInterestsMutes,
                            enter = pageEnter(),
                            exit = pageExit(),
                        ) {
                            Column {
                                SettingItemContainer(
                                    icon = AppIcons.Tag,
                                    title = "Interests",
                                    subtitle = "Highlight matching stories in feeds and alerts",
                                ) {
                                    InterestsEditor(settings = settings, onChange = onChange)
                                }
                                SettingDivider()
                                SettingItemContainer(
                                    icon = AppIcons.Block,
                                    title = "Muted words and sites",
                                    subtitle = "Hide matching stories across feeds and alerts (${settings.muted.size}/$MAX_MUTED)",
                                ) {
                                    MutesEditor(muted = settings.muted, onChange = onChange)
                                }
                                SettingDivider()
                                SettingItemContainer(
                                    icon = AppIcons.Shield,
                                    title = "Tech stack",
                                    subtitle = "Show a feed card and alerts for advisories affecting your packages",
                                ) {
                                    StackDependenciesEditor(
                                        dependencies = settings.stackDependencies,
                                        onUpdate = { deps -> onChange { it.copy(stackDependencies = deps) } },
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Alerts
                item(key = "alerts", contentType = "section") {
                    SettingsCategoryCard(title = "Alerts") {
                        SettingSwitchItem(
                            icon = AppIcons.NotificationsActive,
                            title = "Trending alerts",
                            subtitle = "Check in the background for breakouts",
                            checked = settings.notify,
                            onCheckedChange = { enabled ->
                                if (enabled && !notificationsAllowed) onRequestNotifications()
                                onChange { it.copy(notify = enabled) }
                                if (enabled) showAlertTuning = true
                            },
                        )

                        AnimatedVisibility(
                            visible = settings.notify && !notificationsAllowed,
                            enter = pageEnter(),
                            exit = pageExit(),
                        ) {
                            Surface(
                                shape = PageRowCorner,
                                color = colors.errorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = colors.onErrorContainer,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "Permission off",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onErrorContainer,
                                        )
                                        Text(
                                            text = "Allow notifications to get alerts.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onErrorContainer.copy(alpha = 0.85f),
                                        )
                                    }
                                    Button(
                                        onClick = onRequestNotifications,
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.error,
                                            contentColor = colors.onError,
                                        ),
                                    ) {
                                        Text("Allow")
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = settings.notify,
                            enter = pageEnter(),
                            exit = pageExit(),
                        ) {
                            Column {
                                SettingDivider()
                                SettingSwitchItem(
                                    icon = AppIcons.Bolt,
                                    title = "Rising fast",
                                    subtitle = "Steep score or star acceleration",
                                    checked = settings.notifyBreaking,
                                    onCheckedChange = { checked -> onChange { it.copy(notifyBreaking = checked) } },
                                )
                                SettingDivider()
                                SettingSwitchItem(
                                    icon = AppIcons.Shield,
                                    title = "Security",
                                    subtitle = "CVEs, exploits, and zero-days",
                                    checked = settings.notifySecurity,
                                    onCheckedChange = { checked -> onChange { it.copy(notifySecurity = checked) } },
                                )
                                SettingDivider()
                                SettingsFoldHeader(
                                    title = "Alert options",
                                    subtitle = "Sources, sensitivity, and schedule",
                                    expanded = showAlertTuning,
                                    onToggle = { showAlertTuning = !showAlertTuning },
                                )
                                AnimatedVisibility(
                                    visible = showAlertTuning,
                                    enter = pageEnter(),
                                    exit = pageExit(),
                                ) {
                                    Column {
                                        SettingItemContainer(
                                            icon = AppIcons.Tune,
                                            title = "Sources",
                                        ) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                FilterChip(
                                                    selected = settings.notifyHn,
                                                    onClick = { onChange { it.copy(notifyHn = !it.notifyHn) } },
                                                    modifier = Modifier.chipSelectScale(settings.notifyHn),
                                                    label = { Text("Hacker News") },
                                                    leadingIcon = if (settings.notifyHn) {
                                                        { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(16.dp)) }
                                                    } else null,
                                                )
                                                FilterChip(
                                                    selected = settings.notifyGh,
                                                    onClick = { onChange { it.copy(notifyGh = !it.notifyGh) } },
                                                    modifier = Modifier.chipSelectScale(settings.notifyGh),
                                                    label = { Text("GitHub") },
                                                    leadingIcon = if (settings.notifyGh) {
                                                        { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(16.dp)) }
                                                    } else null,
                                                )
                                            }
                                        }
                                        SettingDivider()
                                        SettingItemContainer(
                                            icon = AppIcons.Tune,
                                            title = "Sensitivity",
                                        ) {
                                            val levels = listOf(0 to "Quiet", 1 to "Balanced", 2 to "More")
                                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                                levels.forEachIndexed { index, (lvl, label) ->
                                                    SegmentedButton(
                                                        selected = settings.sensitivity == lvl,
                                                        onClick = { onChange { it.copy(sensitivity = lvl) } },
                                                        shape = SegmentedButtonDefaults.itemShape(index = index, count = levels.size),
                                                        icon = {},
                                                    ) {
                                                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                        SettingDivider()
                                        SettingItemContainer(
                                            icon = AppIcons.Schedule,
                                            title = "Check every",
                                        ) {
                                            val intervals = listOf(15 to "15m", 30 to "30m", 60 to "1h", 180 to "3h")
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                for ((mins, label) in intervals) {
                                                    val selected = settings.intervalMin == mins
                                                    FilterChip(
                                                        selected = selected,
                                                        onClick = { onChange { it.copy(intervalMin = mins) } },
                                                        modifier = Modifier.chipSelectScale(selected),
                                                        label = { Text(label) },
                                                        leadingIcon = if (selected) {
                                                            { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(16.dp)) }
                                                        } else null,
                                                    )
                                                }
                                            }
                                        }
                                        SettingDivider()
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                        ) {
                                            OutlinedButton(
                                                onClick = onTestNotification,
                                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                            ) {
                                                Icon(AppIcons.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Test", maxLines = 1)
                                            }
                                            OutlinedButton(
                                                onClick = onCheckNow,
                                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                            ) {
                                                Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Check now", maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Data
                item(key = "data", contentType = "section") {
                    SettingsCategoryCard(title = "Data") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Save settings, interests, mutes, stack, saved stories, and read marks to one JSON file.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = onBackup,
                                    enabled = !backupBusy,
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Icon(NavIcons.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Back up", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onRestore,
                                    enabled = !backupBusy,
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Icon(NavIcons.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Restore", maxLines = 1)
                                }
                            }
                            if (backupMessage != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (backupIsError) colors.errorContainer else colors.secondaryContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = backupMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (backupIsError) colors.onErrorContainer else colors.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. About
                item(key = "about", contentType = "section") {
                    SettingsCategoryCard(title = "About") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = AppIcons.Radar,
                                    contentDescription = null,
                                    tint = colors.onPrimaryContainer,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "Trending",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.onSurface,
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = colors.secondaryContainer,
                                    ) {
                                        Text(
                                            text = "v" + appVersionName(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.about_tagline),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        AboutLinks()
                    }
                }
            }
        }
    }
}

@Composable
private fun MutesEditor(
    muted: List<String>,
    onChange: ((Settings) -> Settings) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var input by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    fun submit() {
        val key = normalizeMute(input)
        if (key == null) {
            feedback = null
            return
        }
        if (muted.any { it.equals(key, ignoreCase = true) }) {
            feedback = "\"$key\" is already muted."
            return
        }
        if (muted.size >= MAX_MUTED) {
            feedback = "Mute list is full ($MAX_MUTED entries)."
            return
        }
        onChange { it.copy(muted = addMute(it.muted, key)) }
        input = ""
        feedback = null
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = input,
            onValueChange = {
                input = it
                if (feedback != null) feedback = null
            },
            placeholder = { Text("Word, phrase, or site (e.g. example.com)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                IconButton(
                    onClick = { submit() },
                    enabled = input.isNotBlank(),
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add mute")
                }
            },
        )

        if (feedback != null) {
            Text(
                text = feedback.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.primary,
            )
        }

        if (muted.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (entry in muted) {
                    InputChip(
                        selected = true,
                        onClick = { onChange { s -> s.copy(muted = removeMute(s.muted, entry)) } },
                        label = { Text(entry, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Remove mute $entry",
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun InterestsEditor(
    settings: Settings,
    onChange: ((Settings) -> Settings) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (settings.interests.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (interest in settings.interests) {
                    InputChip(
                        selected = true,
                        onClick = {
                            onChange { s ->
                                s.copy(interests = s.interests.filterNot { it.equals(interest, ignoreCase = true) })
                            }
                        },
                        label = { Text(interest) },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Remove $interest",
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }
        }

        var newInterest by remember { mutableStateOf("") }
        val addInterest = {
            val trimmed = newInterest.trim()
            if (trimmed.isNotEmpty() && settings.interests.none { it.equals(trimmed, ignoreCase = true) }) {
                onChange { s -> s.copy(interests = s.interests + trimmed) }
                newInterest = ""
            }
        }

        OutlinedTextField(
            value = newInterest,
            onValueChange = { newInterest = it },
            placeholder = { Text("Add keyword (e.g. rust, zig)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { addInterest() }),
            trailingIcon = {
                IconButton(
                    onClick = { addInterest() },
                    enabled = newInterest.trim().isNotEmpty(),
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add keyword")
                }
            },
        )

        val allSuggestions = remember {
            listOf("android", "rust", "ai", "linux", "privacy", "open source", "self-hosted")
        }
        val remainingSuggestions = allSuggestions.filter { suggestion ->
            settings.interests.none { it.equals(suggestion, ignoreCase = true) }
        }

        if (remainingSuggestions.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (s in remainingSuggestions) {
                    SuggestionChip(
                        onClick = { onChange { current -> current.copy(interests = current.interests + s) } },
                        label = { Text("+ $s") },
                    )
                }
            }
        }
    }
}

@Composable
private fun StackDependenciesEditor(
    dependencies: List<String>,
    onUpdate: (List<String>) -> Unit,
) {
    var inputText by remember { mutableStateOf("") }

    fun addFromInput() {
        val parsed = TrendingCore.parseStack(inputText)
        if (parsed.isNotEmpty()) {
            onUpdate((dependencies + parsed).distinctBy { it.lowercase() })
            inputText = ""
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val presets = remember { listOf("tokio", "react", "fastapi", "postgres", "redis", "sqlite", "linux") }
        val unaddedPresets = presets.filter { p -> dependencies.none { it.equals(p, ignoreCase = true) } }
        if (unaddedPresets.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (preset in unaddedPresets.take(6)) {
                    AssistChip(
                        onClick = { onUpdate(dependencies + preset) },
                        label = { Text("+ $preset") },
                    )
                }
            }
        }

        if (dependencies.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (dep in dependencies) {
                    InputChip(
                        selected = true,
                        onClick = {
                            onUpdate(dependencies.filterNot { it.equals(dep, ignoreCase = true) })
                        },
                        label = { Text(dep) },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Remove $dep",
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Package name or lockfile") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { addFromInput() }),
            )
            Button(
                onClick = { addFromInput() },
                enabled = inputText.isNotBlank(),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Add")
            }
        }
    }
}

@Composable
private fun appVersionName(): String {
    val context = LocalContext.current
    return remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty()
    }
}

@Composable
private fun AboutLinks() {
    val context = LocalContext.current
    fun open(url: String) {
        runCatching {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
    val links = listOf(
        stringResource(R.string.about_rate) to "market://details?id=" + context.packageName,
        stringResource(R.string.about_share) to "",
        stringResource(R.string.about_feedback) to stringResource(R.string.about_feedback_url),
        stringResource(R.string.about_privacy) to stringResource(R.string.about_privacy_url),
        stringResource(R.string.about_licenses) to stringResource(R.string.about_source_url),
    )
    val shareText = stringResource(R.string.about_share_text, context.packageName)
    val shareTitle = stringResource(R.string.about_share)
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        for ((label, url) in links) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (url.isEmpty()) {
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(android.content.Intent.EXTRA_TEXT, shareText)
                            context.startActivity(
                                android.content.Intent.createChooser(send, shareTitle)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        } else if (url.startsWith("market:")) {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }.onFailure { open("https://play.google.com/store/apps/details?id=" + context.packageName) }
                        } else {
                            open(url)
                        }
                    }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        Text(
            text = stringResource(R.string.about_credits),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun SettingsFoldHeader(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pagePressGlow(pressed)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onToggle,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics {
                contentDescription = if (expanded) "Collapse $title" else "Expand $title"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = ChartAccentBlue,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun SettingsCategoryCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = ChartAccentTeal,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 6.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = SectionCardShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 1.dp,
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

@Composable
private fun SettingItemContainer(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        content()
    }
}

@Composable
private fun SettingSwitchItem(
    icon: ImageVector? = null,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val iconGlow by animateFloatAsState(
        targetValue = if (checked) 1f else 0.55f,
        animationSpec = tween(if (reduce) 0 else PageAnimMs),
        label = "switchIconGlow",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .pagePressGlow(pressed)
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (checked) {
                            ChartAccentTeal.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) {
                        ChartAccentTeal.copy(alpha = iconGlow.coerceIn(0.4f, 1f))
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = ChartAccentTeal,
            ),
            thumbContent = if (checked) {
                {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                }
            } else null,
        )
    }
}
