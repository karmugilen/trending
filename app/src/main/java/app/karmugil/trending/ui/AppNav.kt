package app.karmugil.trending.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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

/** Top-level destinations in the bottom bar / side rail. */
enum class AppTab(val label: String) {
    FEED("Feed"),
    RADAR("Radar"),
    SAVED("Saved"),
    SETTINGS("Settings"),
}

val AppNavBarMinHeight: Dp = 60.dp
val AppNavWideBreakpoint: Dp = 700.dp

/**
 * Adaptive navigation chrome: slim bottom bar on phones and a side rail at 700dp+.
 * Supplies [bottomBarPadding] to [content] so scrollable pages never hide behind the bar.
 */
@Composable
fun AppNavShell(
    selected: AppTab,
    radarCount: Int,
    onSelect: (AppTab) -> Unit,
    content: @Composable (bottomBarPadding: Dp) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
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
                    radarCount = radarCount,
                    onSelect = onSelect,
                )
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    // Wide screens use the side rail; pass the plain system nav inset.
                    content(navBottom)
                }
            }
        } else {
            val density = LocalDensity.current
            var barTotalHeight by remember { mutableStateOf(AppNavBarMinHeight + navBottom) }
            Box(Modifier.fillMaxSize()) {
                // Bottom bar height already includes the system navigation bar inset.
                content(barTotalHeight)
                AppNavBar(
                    selected = selected,
                    radarCount = radarCount,
                    onSelect = onSelect,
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
    radarCount: Int,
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
        tonalElevation = 2.dp,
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
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (tab in AppTab.entries) {
                    val badge = if (tab == AppTab.RADAR) radarCount else 0
                    AppNavItem(
                        tab = tab,
                        selected = tab == selected,
                        badgeCount = badge,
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
    radarCount: Int,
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
                    .padding(vertical = 16.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (tab in AppTab.entries) {
                    val badge = if (tab == AppTab.RADAR) radarCount else 0
                    AppNavItem(
                        tab = tab,
                        selected = tab == selected,
                        badgeCount = badge,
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
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) colors.primary else colors.onSurfaceVariant
    val a11yLabel = if (badgeCount > 0) "${tab.label}, $badgeCount new" else tab.label

    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                this.contentDescription = a11yLabel
            }
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = navIconFor(tab, selected),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
            if (badgeCount > 0) {
                val text = if (badgeCount > 99) "99+" else badgeCount.toString()
                Surface(
                    shape = CircleShape,
                    color = colors.primary,
                    contentColor = colors.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 12.dp, y = (-5).dp),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.5.dp),
                    )
                }
            }
        }
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        NavDotRow(active = selected)
    }
}

/** Small row of dots marking the selected navigation destination instead of a heavy pill. */
@Composable
private fun NavDotRow(active: Boolean) {
    val reduceMotion = LocalReduceMotion.current
    val alpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 160),
        label = "navDots",
    )
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier = Modifier.width(20.dp).height(4.dp)) {
        if (alpha <= 0.01f) return@Canvas
        val r = 1.6.dp.toPx()
        val cy = size.height / 2f
        val cx = size.width / 2f
        val gap = 6.dp.toPx()
        drawCircle(color.copy(alpha = alpha * 0.55f), r * 0.85f, Offset(cx - gap, cy))
        drawCircle(color.copy(alpha = alpha), r, Offset(cx, cy))
        drawCircle(color.copy(alpha = alpha * 0.55f), r * 0.85f, Offset(cx + gap, cy))
    }
}

private fun navIconFor(tab: AppTab, selected: Boolean): ImageVector = when (tab) {
    AppTab.FEED -> NavIcons.Feed
    AppTab.RADAR -> AppIcons.Radar
    AppTab.SAVED -> if (selected) AppIcons.Bookmark else AppIcons.BookmarkBorder
    AppTab.SETTINGS -> Icons.Filled.Settings
}
