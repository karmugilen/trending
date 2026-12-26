package app.karmugil.trending.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.karmugil.trending.ui.motion.HapticKind
import app.karmugil.trending.ui.motion.MotionDuration
import app.karmugil.trending.ui.motion.MotionSpecs
import app.karmugil.trending.ui.motion.NavSpreadDots
import app.karmugil.trending.ui.motion.ScreenFadeThroughContainer
import app.karmugil.trending.ui.motion.pressScale
import app.karmugil.trending.ui.motion.rememberHapticFeedback

/** Top-level destinations in the bottom bar / side rail. */
enum class AppTab(val label: String) {
    FEED("Feed"),
    SAVED("Saved"),
    SETTINGS("Settings"),
}

val AppNavBarMinHeight: Dp = 60.dp
val AppNavWideBreakpoint: Dp = 700.dp

/**
 * Adaptive navigation chrome: slim 3-item bottom bar on phones and a side rail at 700dp+.
 * Supplies [bottomBarPadding] to [content] so scrollable pages never hide behind the bar,
 * and transitions between tabs with a fast ~200ms fade-through + subtle directional slide
 * that never blocks touch.
 */
@Composable
fun AppNavShell(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    content: @Composable (bottomBarPadding: Dp) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val performHaptic = rememberHapticFeedback()

    // Track travel direction so screen switches slide subtly in the direction of the tapped tab.
    // Compute from the previous ordinal, then publish the update in SideEffect so composition
    // never writes mutable state (which would schedule an extra recomposition).
    val previousOrdinal = remember { mutableIntStateOf(selected.ordinal) }
    val direction = when {
        selected.ordinal > previousOrdinal.intValue -> 1
        selected.ordinal < previousOrdinal.intValue -> -1
        else -> 0
    }
    SideEffect { previousOrdinal.intValue = selected.ordinal }

    val handleSelect: (AppTab) -> Unit = remember(onSelect, performHaptic) {
        { next ->
            performHaptic(HapticKind.TAB_CHANGE)
            onSelect(next)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        val useRail = maxWidth >= AppNavWideBreakpoint
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        if (useRail) {
            Row(Modifier.fillMaxSize()) {
                AppNavRail(
                    selected = selected,
                    onSelect = handleSelect,
                )
                ScreenFadeThroughContainer(
                    targetKey = selected,
                    direction = direction,
                    vertical = true,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) {
                    // Wide screens use the side rail; pass the plain system nav inset.
                    content(navBottom)
                }
            }
        } else {
            val density = LocalDensity.current
            var barTotalHeight by remember { mutableStateOf(AppNavBarMinHeight + navBottom) }
            Box(Modifier.fillMaxSize()) {
                ScreenFadeThroughContainer(
                    targetKey = selected,
                    direction = direction,
                    vertical = false,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Bottom bar height already includes the system navigation bar inset.
                    content(barTotalHeight)
                }
                AppNavBar(
                    selected = selected,
                    onSelect = handleSelect,
                    onMeasuredTotalHeight = { px ->
                        val dp = with(density) { px.toDp() }
                        if (dp >= AppNavBarMinHeight) barTotalHeight = dp
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

@Composable
private fun AppNavBar(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    onMeasuredTotalHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { onMeasuredTotalHeight(it.height) },
        color = colors.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = colors.outlineVariant.copy(alpha = 0.45f),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppNavBarMinHeight)
                    .padding(horizontal = TrendingSpacing.xs, vertical = TrendingSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (tab in AppTab.entries) {
                    AppNavItem(
                        tab = tab,
                        selected = tab == selected,
                        onClick = { onSelect(tab) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppNavRail(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val railInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Start)
    Row(Modifier.fillMaxHeight()) {
        Surface(
            modifier = Modifier.fillMaxHeight(),
            color = colors.surfaceContainerLow,
            tonalElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .windowInsetsPadding(railInsets)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .width(84.dp)
                    .padding(vertical = TrendingSpacing.lg, horizontal = TrendingSpacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (tab in AppTab.entries) {
                    AppNavItem(
                        tab = tab,
                        selected = tab == selected,
                        onClick = { onSelect(tab) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        VerticalDivider(
            thickness = 0.5.dp,
            color = colors.outlineVariant.copy(alpha = 0.45f),
        )
    }
}

@Composable
private fun AppNavItem(
    tab: AppTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalTrendingAccents.current
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }

    val tint by animateColorAsState(
        targetValue = if (selected) accents.active else colors.onSurfaceVariant,
        animationSpec = MotionSpecs.tweenOrSnap(MotionDuration.Quick, reduceMotion),
        label = "navTint",
    )

    val iconPop = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(selected, reduceMotion) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        if (reduceMotion || !selected) {
            iconPop.snapTo(1f)
            return@LaunchedEffect
        }
        iconPop.snapTo(0.88f)
        iconPop.animateTo(1f, MotionSpecs.popSpring(reduceMotion = false))
    }

    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(TrendingCorners.chip)
            .pressScale(interactionSource, pressedScale = 0.92f)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                this.contentDescription = tab.label
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = accents.active),
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = TrendingSpacing.xs, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = navIconFor(tab, selected),
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    val s = iconPop.value
                    scaleX = s
                    scaleY = s
                },
        )
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        NavSpreadDots(active = selected, color = accents.active)
    }
}

private fun navIconFor(tab: AppTab, selected: Boolean): ImageVector = when (tab) {
    AppTab.FEED -> NavIcons.Feed
    AppTab.SAVED -> if (selected) AppIcons.Bookmark else AppIcons.BookmarkBorder
    AppTab.SETTINGS -> Icons.Filled.Settings
}
