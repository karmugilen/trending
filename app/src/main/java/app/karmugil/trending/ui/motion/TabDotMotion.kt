package app.karmugil.trending.ui.motion

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.karmugil.trending.ui.LocalReduceMotion
import app.karmugil.trending.ui.LocalTrendingAccents

/** Horizontal span in pixels for a single tab label, used by [FlowingTabDotTrack]. */
data class TabSpan(
    val leftPx: Float,
    val rightPx: Float,
) {
    val widthPx: Float get() = (rightPx - leftPx).coerceAtLeast(0f)
    val centerPx: Float get() = (leftPx + rightPx) * 0.5f
}

/**
 * Shared underline track where 5 dots flow smoothly from the previously selected tab
 * to the newly selected tab. Runs strictly in the draw phase and stops completely
 * when settled (~250ms). Instant when [LocalReduceMotion] is on.
 */
@Composable
fun FlowingTabDotTrack(
    selectedIndex: Int,
    spans: List<TabSpan?>,
    color: Color,
    modifier: Modifier = Modifier,
    dotCount: Int = 5,
) {
    val reduceMotion = LocalReduceMotion.current
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = MotionSpecs.tweenOrSnap(MotionDuration.Quick, reduceMotion),
        label = "tabDotColor",
    )

    val targetSpan = spans.getOrNull(selectedIndex)
    var fromStart by remember { mutableFloatStateOf(Float.NaN) }
    var fromEnd by remember { mutableFloatStateOf(Float.NaN) }
    var toStart by remember { mutableFloatStateOf(Float.NaN) }
    var toEnd by remember { mutableFloatStateOf(Float.NaN) }
    var lastIndex by remember { mutableIntStateOf(selectedIndex) }
    val flowProgress = remember { Animatable(1f) }

    LaunchedEffect(selectedIndex, targetSpan, reduceMotion) {
        val span = targetSpan ?: return@LaunchedEffect
        val halfCluster = (span.widthPx * 0.42f).coerceIn(10f, 34f)
        val nextStart = span.centerPx - halfCluster
        val nextEnd = span.centerPx + halfCluster

        if (!toStart.isFinite() || reduceMotion || selectedIndex == lastIndex) {
            fromStart = nextStart
            fromEnd = nextEnd
            toStart = nextStart
            toEnd = nextEnd
            lastIndex = selectedIndex
            flowProgress.snapTo(1f)
            return@LaunchedEffect
        }

        // Capture current in-flight span as the new origin so rapid tab taps stay fluid.
        val currentT = flowProgress.value
        val curStart = fromStart + (toStart - fromStart) * currentT
        val curEnd = fromEnd + (toEnd - fromEnd) * currentT
        fromStart = curStart
        fromEnd = curEnd
        toStart = nextStart
        toEnd = nextEnd
        lastIndex = selectedIndex

        flowProgress.snapTo(0f)
        flowProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = MotionDuration.TabFlow, easing = LinearEasing),
        )
    }

    Canvas(modifier = modifier.height(5.dp)) {
        if (!toStart.isFinite() || !toEnd.isFinite()) return@Canvas
        val fStart = if (fromStart.isFinite()) fromStart else toStart
        val fEnd = if (fromEnd.isFinite()) fromEnd else toEnd
        val progress = flowProgress.value
        val baseR = 1.65.dp.toPx()
        val cy = size.height / 2f

        for (i in 0 until dotCount) {
            val dot = tabFlowDot(
                index = i,
                dotCount = dotCount,
                fromStart = fStart,
                fromEnd = fEnd,
                toStart = toStart,
                toEnd = toEnd,
                progress = progress,
            )
            if (dot.alpha <= 0.01f || dot.radiusScale <= 0.01f) continue
            drawCircle(
                color = animatedColor.copy(alpha = dot.alpha),
                radius = baseR * dot.radiusScale,
                center = Offset(dot.x, cy),
            )
        }
    }
}

/**
 * Bottom navigation 3-dot indicator that spreads outward from the tapped icon with
 * a crisp spring. Runs strictly in the draw phase and stops completely when settled.
 */
@Composable
fun NavSpreadDots(
    active: Boolean,
    modifier: Modifier = Modifier,
    color: Color = LocalTrendingAccents.current.active,
) {
    val reduceMotion = LocalReduceMotion.current
    val progress = remember { Animatable(if (active) 1f else 0f) }

    LaunchedEffect(active, reduceMotion) {
        val target = if (active) 1f else 0f
        if (reduceMotion) {
            progress.snapTo(target)
        } else if (active) {
            progress.animateTo(target, MotionSpecs.popSpring(reduceMotion = false))
        } else {
            progress.animateTo(target, MotionSpecs.tweenOrSnap(MotionDuration.Quick, reduceMotion = false))
        }
    }

    Canvas(modifier = modifier.width(24.dp).height(5.dp)) {
        val p = progress.value
        if (p <= 0.005f) return@Canvas
        val baseR = 1.7.dp.toPx()
        val gap = 6.2.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f

        for (i in 0..2) {
            val dot = navSpreadDot(index = i, progress = p, gap = gap)
            if (dot.alpha <= 0.01f || dot.radiusScale <= 0.01f) continue
            drawCircle(
                color = color.copy(alpha = dot.alpha),
                radius = baseR * dot.radiusScale,
                center = Offset(cx + dot.xOffset, cy),
            )
        }
    }
}
