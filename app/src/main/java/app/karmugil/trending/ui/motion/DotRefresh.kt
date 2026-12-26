package app.karmugil.trending.ui.motion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.karmugil.trending.ui.LocalReduceMotion
import app.karmugil.trending.ui.LocalTrendingAccents
import app.karmugil.trending.ui.rememberDotClock
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Draw-phase canvas where [dotCount] dots gather smoothly into a ring as [pullFraction]
 * advances `0f -> 1f`, then orbit with a travelling bright pulse while [isRefreshing].
 *
 * Reads [pullFraction] and the clock strictly inside `Canvas`, so pulling or refreshing
 * never triggers recomposition. Draws nothing and runs no clock when idle.
 */
@Composable
fun DotRefreshRing(
    pullFraction: () -> Float,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
    color: Color = LocalTrendingAccents.current.active,
    dotCount: Int = 8,
    dotRadius: Dp = 2.1.dp,
) {
    val reduceMotion = LocalReduceMotion.current
    val clock = rememberDotClock(moving = isRefreshing, frameDelayMs = 20L)

    Canvas(
        modifier = modifier.semantics {
            if (isRefreshing) contentDescription = "Refreshing"
        },
    ) {
        val pull = pullFraction()
        if (!isRefreshing && (!pull.isFinite() || pull <= 0.001f)) return@Canvas
        val cx = size.width / 2f
        val cy = size.height / 2f
        val ringRadius = (minOf(size.width, size.height) * 0.34f).coerceAtLeast(4.dp.toPx())
        val baseR = dotRadius.toPx()
        val spinPhase = if (isRefreshing && !reduceMotion) (clock.value * 1.15f) % 1f else 0f

        for (i in 0 until dotCount) {
            val dot = refreshRingDot(
                index = i,
                count = dotCount,
                pullFraction = if (reduceMotion && isRefreshing) 1f else pull,
                spinPhase = spinPhase,
                radius = ringRadius,
                isRefreshing = isRefreshing && !reduceMotion,
            )
            if (dot.alpha <= 0.01f || dot.radiusScale <= 0.01f) continue
            drawCircle(
                color = color.copy(alpha = dot.alpha),
                radius = baseR * dot.radiusScale,
                center = Offset(cx + dot.x, cy + dot.y),
            )
        }
    }
}

/**
 * Drop-in Material 3 `PullToRefreshBox` indicator where dots gather into a ring as you pull
 * and pulse smoothly while refreshing.
 *
 * Positions itself strictly in `graphicsLayer`, fires a light system-respecting refresh
 * haptic on threshold crossing, and draws nothing when idle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DotRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
    color: Color = LocalTrendingAccents.current.active,
    maxDropDistance: Dp = 72.dp,
) {
    val colors = MaterialTheme.colorScheme
    val performHaptic = rememberHapticFeedback()
    var crossed by remember { mutableStateOf(false) }

    LaunchedEffect(state) {
        snapshotFlow { state.distanceFraction >= 1f }
            .distinctUntilChanged()
            .collect { pastThreshold ->
                if (pastThreshold && !crossed) {
                    performHaptic(HapticKind.REFRESH)
                }
                crossed = pastThreshold
            }
    }

    Box(
        modifier = modifier
            .size(44.dp)
            .graphicsLayer {
                val pull = if (isRefreshing) maxOf(1f, state.distanceFraction) else state.distanceFraction
                if (!isRefreshing && pull <= 0.005f) {
                    alpha = 0f
                    translationY = -size.height
                    return@graphicsLayer
                }
                val easedDrop = dampOverPull(pull)
                val maxPx = maxDropDistance.toPx()
                translationY = -size.height * 0.65f + easedDrop * maxPx
                alpha = easeOutCubic((pull * 2.2f).coerceIn(0f, 1f))
                val s = 0.82f + 0.18f * easeOutCubic(pull.coerceIn(0f, 1f))
                scaleX = s
                scaleY = s
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = CircleShape,
            color = colors.surfaceContainerHigh,
            border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.55f)),
            shadowElevation = 3.dp,
        ) {
            DotRefreshRing(
                pullFraction = { state.distanceFraction },
                isRefreshing = isRefreshing,
                color = color,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
