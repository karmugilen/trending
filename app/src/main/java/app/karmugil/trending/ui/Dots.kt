package app.karmugil.trending.ui

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.GrowthSeries
import app.karmugil.trending.logic.dotColumnHeights
import app.karmugil.trending.logic.dotProgressCounts
import app.karmugil.trending.ui.motion.MotionDuration
import app.karmugil.trending.ui.motion.loadingWaveDot
import app.karmugil.trending.ui.motion.progressDotPop
import app.karmugil.trending.ui.motion.rippleWave
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

// Round dots on a grid, in the theme's own colors and fixed chromatic accents.
// Idle screens draw nothing: looping motion runs only while loading or refreshing,
// pauses automatically off-screen, and stops completely with LocalReduceMotion on.

/** True when motion should stand still (in-app setting or system animator scale 0). */
val LocalReduceMotion = compositionLocalOf { false }

private const val STEPS = 6

/**
 * Seconds elapsed while [moving] is true and the host lifecycle is at least STARTED.
 *
 * Read ONLY inside draw scopes so frames never trigger recomposition. Stops completely
 * when [moving] is false, off-screen, or [LocalReduceMotion] is on.
 */
@Composable
internal fun rememberDotClock(
    moving: Boolean = true,
    startDelayMs: Long = 0L,
    frameDelayMs: Long = 24L,
): State<Float> {
    val clock = remember { mutableFloatStateOf(0f) }
    val still = LocalReduceMotion.current || !moving
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(still, lifecycleOwner, startDelayMs, frameDelayMs) {
        if (still) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (startDelayMs > 0L) delay(startDelayMs)
            val start = withFrameMillis { it } - (clock.floatValue * 1000f).toLong()
            while (true) {
                withFrameMillis { clock.floatValue = (it - start) / 1000f }
                if (frameDelayMs > 0L) delay(frameDelayMs)
            }
        }
    }
    return clock
}

/**
 * Single finite progress driver (`0f -> 1f`) for one-shot entrance ripples on empty
 * and first-load scenes. Stops completely when settled so idle screens do zero work.
 */
@Composable
internal fun rememberOneShotRipple(
    moving: Boolean,
    durationMillis: Int = MotionDuration.SceneRipple,
    key: Any = Unit,
): State<Float> {
    val reduceMotion = LocalReduceMotion.current
    val still = reduceMotion || !moving
    val anim = remember(key) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(key, still, durationMillis) {
        if (still) {
            anim.snapTo(1f)
        } else {
            anim.snapTo(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMillis, easing = LinearEasing),
            )
        }
    }
    return anim.asState()
}

/**
 * Dots sorted into brightness levels; each level is one native draw call. Compose's own
 * drawPoints makes one call per dot, which is slow for thousands. Reused every frame.
 */
internal class DotLevels(private val count: Int = STEPS) {
    private val points = Array(count) { FloatArray(256) }
    private val used = IntArray(count)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    fun clear() = used.fill(0)

    /** [value] 0 to 1 picks the level. */
    fun add(value: Float, x: Float, y: Float) {
        if (!value.isFinite() || !x.isFinite() || !y.isFinite()) return
        val level = (value * count).toInt().coerceIn(0, count - 1)
        val at = used[level]
        if (at + 2 > points[level].size) points[level] = points[level].copyOf(at * 2)
        points[level][at] = x
        points[level][at + 1] = y
        used[level] = at + 2
    }

    /** Draws every level; [alpha] and [width] get its brightness, 0 to 1. */
    inline fun flush(scope: DrawScope, color: Color, alpha: (Float) -> Float, width: (Float) -> Float) {
        for (level in 0 until size()) {
            val bright = if (size() == 1) 1f else level / (size() - 1f)
            paint(scope, level, color.copy(alpha = alpha(bright).coerceIn(0f, 1f)), width(bright))
        }
    }

    fun size() = count

    fun paint(scope: DrawScope, level: Int, color: Color, width: Float) {
        if (used[level] == 0) return
        paint.color = color.toArgb()
        paint.strokeWidth = width
        scope.drawContext.canvas.nativeCanvas.drawPoints(points[level], 0, used[level], paint)
    }

    /** Draws the dots of a [cols] x [rows] grid; [light] is a dot's brightness 0 to 1, or negative for no dot. */
    inline fun draw(scope: DrawScope, cols: Int, rows: Int, step: Float, start: Offset, color: Color, light: (Int, Int) -> Float) {
        clear()
        for (y in 0 until rows) for (x in 0 until cols) {
            val value = light(x, y)
            if (value >= 0f) add(value, start.x + (x + 0.5f) * step, start.y + (y + 0.5f) * step)
        }
        flush(scope, color, { 0.12f + 0.88f * it }, { step * (0.3f + 0.5f * it) })
    }
}

/**
 * First-load scanning dot field: gentle concentric ripple wakes scattered signal dots
 * from a glowing center. Runs a finite ripple by default so idle first-load screens
 * stop cleanly; pass [loop] = true only while actively loading.
 */
@Composable
fun DotRadar(
    modifier: Modifier = Modifier,
    moving: Boolean = true,
    loop: Boolean = false,
    accentColor: Color = LocalTrendingAccents.current.hn,
    signalColor: Color = LocalTrendingAccents.current.github,
) {
    val clock = rememberDotClock(moving = moving && loop, frameDelayMs = 28L)
    val ripple = rememberOneShotRipple(
        moving = moving && !loop,
        durationMillis = MotionDuration.SceneRipple + 320,
    )
    val levels = remember { DotLevels(8) }
    Canvas(modifier) {
        val step = 7.dp.toPx()
        // Odd counts, so one dot is the exact middle.
        val cols = ((size.width / step).toInt() - 1) / 2 * 2 + 1
        val rows = ((size.height / step).toInt() - 1) / 2 * 2 + 1
        if (cols < 3 || rows < 3) return@Canvas
        val start = Offset((size.width - cols * step) / 2f, (size.height - rows * step) / 2f)
        val reach = hypot(cols / 2f, rows / 2f).coerceAtMost(rows * 1.4f)
        val gap = (reach / 2f).coerceAtLeast(4f)
        val t = clock.value
        val rProg = ripple.value

        fun light(x: Int, y: Int): Float {
            val far = hypot(x - cols / 2f + 0.5f, y - rows / 2f + 0.5f)
            val baseFalloff = (1f - far / reach).coerceAtLeast(0f)
            return if (loop) {
                val behind = (t * 5.2f + gap * 0.6f - far).mod(gap)
                (0.08f * baseFalloff + exp(-behind * 0.9f) * baseFalloff).coerceIn(0f, 1f)
            } else {
                // Soft settled radial gradient plus gentle two-crest one-shot ripple.
                val w1 = rippleWave(far, reach, (rProg * 1.15f).coerceIn(0f, 1f), ringWidth = 0.22f)
                val w2 = rippleWave(far, reach, ((rProg - 0.24f) / 0.76f).coerceIn(0f, 1f), ringWidth = 0.18f) * 0.65f
                val boost = maxOf(w1, w2)
                (0.10f + 0.24f * baseFalloff * baseFalloff + 0.66f * boost * (0.4f + 0.6f * baseFalloff)).coerceIn(0f, 1f)
            }
        }
        fun signal(x: Int, y: Int) = (x * 73 + y * 151) % 41 == 7
        levels.draw(this, cols, rows, step, start, accentColor) { x, y -> if (signal(x, y)) -1f else light(x, y) }
        levels.draw(this, cols, rows, step, start, signalColor) { x, y -> if (signal(x, y)) 0.30f + 0.70f * light(x, y) else -1f }
        val centerPulse = if (loop) 0.10f * sin(t * 4f) else 0.14f * sin(rProg * Math.PI.toFloat())
        drawCircle(accentColor, step * (0.72f + centerPulse), Offset(size.width / 2f, size.height / 2f))
    }
}

/**
 * Quiet dot horizon for empty, error, and welcome scenes: hills under a warm sun
 * that sends out one gentle entrance ripple on appear, then rests cleanly with
 * zero looping animation on idle screens.
 */
@Composable
fun DotLandscape(
    modifier: Modifier = Modifier,
    moving: Boolean = true,
    accentColor: Color = LocalTrendingAccents.current.active,
) {
    val colors = MaterialTheme.colorScheme
    val ripple = rememberOneShotRipple(moving = moving, durationMillis = MotionDuration.SceneRipple)
    val levels = remember { DotLevels(12) }
    Canvas(modifier) {
        // Small cards get smaller dots.
        val step = (size.width / 44f).coerceIn(4.dp.toPx(), 9.dp.toPx())
        val cols = (size.width / step).toInt()
        val rows = (size.height / step).toInt()
        if (cols < 3 || rows < 3) return@Canvas
        val start = Offset((size.width - cols * step) / 2f, (size.height - rows * step) / 2f)
        val rProg = ripple.value
        val sunX = cols * 0.7f
        val sunY = rows * 0.3f
        val sun = rows * 0.12f
        val maxDist = hypot(maxOf(sunX, cols - sunX), maxOf(sunY, rows - sunY)).coerceAtLeast(1f)
        fun far(x: Int, y: Int) = hypot(x + 0.5f - sunX, y + 0.5f - sunY)
        fun back(x: Int) = rows * (0.62f - 0.13f * sin(x / cols.toFloat() * 5.2f + 0.6f))
        fun front(x: Int) = rows * (0.78f - 0.1f * sin(x / cols.toFloat() * 4.1f + 3.4f))
        fun star(x: Int, y: Int) = (x * 57 + y * 131 + x * y * 7) % 37 == 5 && y < back(x) - 1.5f && far(x, y) > sun * 2.4f

        // Hills and subtle sky grid wake softly as the one-shot ripple passes, then settle still.
        levels.draw(this, cols, rows, step, start, colors.onSurfaceVariant) { x, y ->
            val boost = rippleWave(far(x, y), maxDist, rProg, ringWidth = 0.18f) * 0.18f
            when {
                y >= front(x) -> (0.30f + boost).coerceIn(0f, 1f)
                y >= back(x) -> (0.15f + boost * 0.8f).coerceIn(0f, 1f)
                far(x, y) <= sun * 2.4f || star(x, y) -> -1f
                else -> (0.02f + boost * 0.5f).coerceIn(0f, 1f)
            }
        }
        // Sun glows gently during the entrance ripple, then settles warm and calm.
        val sunGlow = sin(rProg * Math.PI.toFloat()).coerceIn(0f, 1f)
        levels.draw(this, cols, rows, step, start, accentColor) { x, y ->
            val away = far(x, y)
            when {
                y >= back(x) || away > sun * 2.4f -> -1f
                away <= sun -> (0.56f + 0.16f * sunGlow).coerceIn(0f, 1f)
                else -> ((1f - (away - sun) / (sun * 1.4f)) * (0.16f + 0.18f * sunGlow)).coerceIn(0f, 1f)
            }
        }
        // Stars catch the passing ripple and settle into crisp scattered pinpoints.
        levels.draw(this, cols, rows, step, start, accentColor) { x, y ->
            if (!star(x, y)) -1f else {
                val boost = rippleWave(far(x, y), maxDist, rProg, ringWidth = 0.22f)
                val base = 0.16f + 0.16f * ((x * 13 + y * 7) % 5) / 4f
                (base + 0.42f * boost).coerceIn(0f, 1f)
            }
        }
    }
}

/**
 * Loading placeholder for one story card: two title lines, a meta line, and a small
 * rising dot chart with a soft travelling wave while loading. Stops automatically
 * when disposed, off-screen, or [LocalReduceMotion] is on.
 */
@Composable
fun DotSkeleton(
    modifier: Modifier = Modifier,
    seed: Int = 0,
    accentColor: Color = LocalTrendingAccents.current.active,
) {
    val colors = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    // Loading-only placeholder: callers compose this only while content is loading, so the
    // looping clock is disposed with the skeleton and never runs on a settled idle screen.
    // LocalReduceMotion still freezes the clock via rememberDotClock.
    val clock = rememberDotClock(moving = true, frameDelayMs = 28L)
    val levels = remember { DotLevels(8) }
    Canvas(modifier.defaultMinSize(minWidth = 120.dp, minHeight = 92.dp)) {
        val step = 6.dp.toPx()
        val cols = (size.width / step).toInt()
        val rows = (size.height / step).toInt()
        if (cols < 10 || rows < 8) return@Canvas
        val start = Offset((size.width - cols * step) / 2f, (size.height - rows * step) / 2f)

        val hash = ((seed * 1103515245 + 12345) ushr 16) and 0x7fff
        val title1End = (cols * (0.78f + (hash % 17) / 100f)).toInt().coerceIn(6, cols - 1)
        val title2End = (cols * (0.48f + ((hash ushr 4) % 24) / 100f)).toInt().coerceIn(4, cols - 2)
        val metaEnd = (cols * (0.36f + ((hash ushr 8) % 18) / 100f)).toInt().coerceIn(5, cols - 3)
        val metaGap1 = (metaEnd * 0.34f).toInt().coerceAtLeast(2)
        val metaGap2 = (metaEnd * 0.68f).toInt().coerceAtLeast(metaGap1 + 2)

        val title1Row = 1
        val title2Row = 3
        val metaRow = 5
        val chartTop = (metaRow + 2).coerceAtMost(rows - 3)
        val chartBottom = rows - 2
        val chartRows = (chartBottom - chartTop + 1).coerceAtLeast(2)
        val chartCols = (cols * 0.78f).toInt().coerceIn(6, cols - 3)

        // Subtle horizontal wave shimmer staggered by card seed; static under Reduce Motion.
        val phase = if (reduceMotion) 0.5f else (clock.value * 0.65f + (seed % 6) * 0.14f) % 1f
        fun waveAt(x: Int): Float = if (reduceMotion) {
            0.35f
        } else {
            loadingWaveDot(x, cols, phase).liftFraction
        }

        // Title lines, meta segments, and faint chart background dots.
        levels.draw(this, cols, rows, step, start, colors.onSurfaceVariant) { x, y ->
            val w = waveAt(x)
            when {
                y == title1Row && x in 1 until title1End -> 0.28f + 0.24f * w
                y == title2Row && x in 1 until title2End -> 0.22f + 0.20f * w
                y == metaRow && x in 1 until metaEnd && x != metaGap1 && x != metaGap2 -> 0.14f + 0.14f * w
                y in chartTop..chartBottom && x in 1..chartCols -> 0.05f
                y == chartBottom - 1 && x in (cols - 4) until (cols - 1) -> 0.18f + 0.16f * w
                else -> -1f
            }
        }

        // Small rising chart silhouette in chromatic accent color.
        val curveBias = ((hash ushr 10) % 5) * 0.08f
        levels.draw(this, cols, rows, step, start, accentColor) { x, y ->
            if (y !in chartTop..chartBottom || x !in 1..chartCols) {
                -1f
            } else {
                val progress = (x - 1).toFloat() / (chartCols - 1).coerceAtLeast(1)
                val rise = (0.15f + 0.85f * progress * (0.72f + curveBias + 0.28f * progress)).coerceIn(0f, 1f)
                val lit = (rise * chartRows).toInt().coerceIn(1, chartRows)
                val fromBottom = chartBottom - y
                if (fromBottom < lit) {
                    (0.18f + 0.22f * (fromBottom + 1f) / chartRows + 0.22f * waveAt(x)).coerceIn(0f, 1f)
                } else {
                    -1f
                }
            }
        }
    }
}

/**
 * Single row of small dots (~8.dp high) with a wave travelling smoothly along the dots
 * while [active]. Keeps its height when inactive so the layout never jumps, and draws
 * nothing with zero clock ticks when idle.
 */
@Composable
fun DotLoadingLine(
    active: Boolean,
    modifier: Modifier = Modifier,
    color: Color = LocalTrendingAccents.current.active,
) {
    val reduceMotion = LocalReduceMotion.current
    val clock = rememberDotClock(moving = active, frameDelayMs = 20L)
    Canvas(modifier.fillMaxWidth().defaultMinSize(minHeight = 8.dp)) {
        if (!active) return@Canvas
        val step = 6.dp.toPx()
        val cols = (size.width / step).toInt()
        if (cols < 2) return@Canvas
        val startX = (size.width - cols * step) / 2f
        val baseY = size.height * 0.62f
        val baseRadius = 1.45.dp.toPx()
        val maxLift = 2.0.dp.toPx()
        val phase = if (reduceMotion) 0.5f else (clock.value * 0.95f) % 1f

        for (x in 0 until cols) {
            val cx = startX + (x + 0.5f) * step
            if (reduceMotion) {
                drawCircle(
                    color = color.copy(alpha = 0.58f),
                    radius = baseRadius,
                    center = Offset(cx, size.height / 2f),
                )
            } else {
                val sample = loadingWaveDot(x, cols, phase)
                drawCircle(
                    color = color.copy(alpha = sample.alpha),
                    radius = baseRadius * sample.radiusScale,
                    center = Offset(cx, baseY - sample.liftFraction * maxLift),
                )
            }
        }
    }
}

/**
 * Row of read-progress dots that fill one by one with a small pop as [done] increases.
 * Groups evenly when [total] does not fit in the available width. Animates strictly in
 * the draw phase and stops completely once settled.
 */
@Composable
fun DotProgress(
    done: Int,
    total: Int,
    modifier: Modifier = Modifier,
    color: Color = LocalTrendingAccents.current.progress,
) {
    val colors = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current
    val safeTotal = total.coerceAtLeast(0)
    val safeDone = done.coerceIn(0, safeTotal)
    val naturalWidth = (safeTotal.coerceIn(1, 24) * 10).dp

    BoxWithConstraints(
        modifier = modifier
            .defaultMinSize(minWidth = naturalWidth, minHeight = 14.dp)
            .semantics { contentDescription = "$safeDone of $safeTotal done" },
    ) {
        val stepPx = with(density) { 10.dp.toPx() }
        val maxDots = (with(density) { maxWidth.toPx() } / stepPx).toInt().coerceAtLeast(0)
        val layout = remember(safeDone, safeTotal, maxDots) {
            dotProgressCounts(safeDone, safeTotal, maxDots)
        }

        var prevFilled by remember { mutableIntStateOf(layout.filled) }
        var targetFilled by remember { mutableIntStateOf(layout.filled) }
        val popAnim = remember { Animatable(1f) }

        LaunchedEffect(layout.filled, layout.dots, reduceMotion) {
            if (reduceMotion || layout.filled == targetFilled) {
                prevFilled = layout.filled
                targetFilled = layout.filled
                popAnim.snapTo(1f)
                return@LaunchedEffect
            }
            prevFilled = targetFilled.coerceIn(0, layout.dots)
            targetFilled = layout.filled
            popAnim.snapTo(0f)
            popAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = MotionDuration.ProgressPop, easing = LinearEasing),
            )
            prevFilled = targetFilled
        }

        Canvas(Modifier.fillMaxSize()) {
            if (layout.dots <= 0) return@Canvas
            val step = 10.dp.toPx()
            val radius = 2.8.dp.toPx()
            val stroke = 1.3.dp.toPx()
            val cy = size.height / 2f
            val outlineColor = colors.onSurfaceVariant.copy(alpha = 0.42f)
            val progress = popAnim.value

            for (i in 0 until layout.dots) {
                val cx = (i + 0.5f) * step
                val state = progressDotPop(
                    index = i,
                    prevFilled = prevFilled,
                    targetFilled = targetFilled,
                    progress = progress,
                )
                if (state.fillFraction < 0.99f) {
                    drawCircle(
                        color = outlineColor.copy(alpha = outlineColor.alpha * (1f - state.fillFraction * 0.7f)),
                        radius = (radius - stroke / 2f).coerceAtLeast(1f),
                        center = Offset(cx, cy),
                        style = Stroke(width = stroke),
                    )
                }
                if (state.fillFraction > 0.01f) {
                    drawCircle(
                        color = color.copy(alpha = (0.35f + 0.65f * state.fillFraction).coerceIn(0f, 1f)),
                        radius = radius * state.popScale * (0.45f + 0.55f * state.fillFraction),
                        center = Offset(cx, cy),
                    )
                }
            }
        }
    }
}

/**
 * Static dot-matrix growth chart. Each column is a time step; lit dots show the
 * cumulative value, unlit dots stay faint, spike columns use burst accent, and the
 * last column's top dot is slightly bigger.
 */
@Composable
fun DotGrowthChart(
    series: GrowthSeries,
    unit: String,
    startLabel: String,
    midLabel: String,
    endLabel: String,
    color: Color,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
) {
    if (series.cumulative.size < 2 || series.rates.size < 2) return
    if (!series.delta.isFinite() || series.delta < 1f) return

    val deltaText = remember(series.delta, series.cumulative.lastOrNull()) {
        val d = series.delta
        when {
            d.isFinite() && d >= 1f -> "+${TrendingCore.fmtCompact(d.toDouble())}"
            d.isFinite() && d > 0f -> "+${"%.1f".format(d)}"
            else -> {
                val last = series.cumulative.lastOrNull()?.takeIf { it.isFinite() } ?: 0f
                "+${TrendingCore.fmtCompact(last.toDouble())}"
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    val accents = LocalTrendingAccents.current
    val estimateDim = if (series.measured) 1f else 0.48f
    val drawColor = color.copy(alpha = color.alpha * estimateDim)
    val spikeColor = accents.badge.copy(alpha = estimateDim)
    val unlitColor = colors.onSurfaceVariant
    val axisColor = drawColor.copy(alpha = 0.55f)
    val levels = remember { DotLevels(6) }

    Column(
        modifier.semantics {
            contentDescription = "$unit growth chart, $deltaText, ${series.spikeCount} spikes, $startLabel to $endLabel"
        },
        verticalArrangement = Arrangement.spacedBy(TrendingSpacing.xxs),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TrendingSpacing.sm),
        ) {
            Canvas(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                val cols = series.cumulative.size
                val rows = 6
                val padX = 4.dp.toPx()
                val padY = 4.dp.toPx()
                val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                val chartH = (size.height - padY * 2f).coerceAtLeast(1f)
                val cellW = chartW / cols
                val cellH = chartH / rows
                val dotStep = minOf(cellW, cellH)
                val dotDiameter = (dotStep * 0.56f).coerceIn(2.2.dp.toPx(), 5.dp.toPx())
                val heights = dotColumnHeights(series.cumulative, rows)

                // Unlit grid dots stay faint in the background.
                levels.clear()
                for (c in 0 until cols) {
                    val lit = heights[c]
                    val cx = padX + (c + 0.5f) * cellW
                    for (r in lit until rows) {
                        val cy = size.height - padY - (r + 0.5f) * cellH
                        levels.add(0.2f, cx, cy)
                    }
                }
                levels.flush(this, unlitColor, { 0.14f }, { dotDiameter * 0.72f })

                // Lit non-spike columns in primary / caller color.
                var lastTopCenter: Offset? = null
                var lastTopSpike = false
                levels.clear()
                for (c in 0 until cols) {
                    val lit = heights[c]
                    val isSpike = series.spikeMask.getOrElse(c) { false }
                    val isLast = c == cols - 1
                    val cx = padX + (c + 0.5f) * cellW
                    for (r in 0 until lit) {
                        val cy = size.height - padY - (r + 0.5f) * cellH
                        if (isLast && r == lit - 1) {
                            lastTopCenter = Offset(cx, cy)
                            lastTopSpike = isSpike
                        } else if (!isSpike) {
                            val bright = 0.45f + 0.55f * (r + 1f) / rows
                            levels.add(bright, cx, cy)
                        }
                    }
                }
                levels.flush(this, drawColor, { 0.35f + 0.60f * it }, { dotDiameter * (0.78f + 0.24f * it) })

                // Spike columns in burst accent color.
                levels.clear()
                for (c in 0 until cols) {
                    val lit = heights[c]
                    val isSpike = series.spikeMask.getOrElse(c) { false }
                    if (!isSpike) continue
                    val isLast = c == cols - 1
                    val cx = padX + (c + 0.5f) * cellW
                    for (r in 0 until lit) {
                        if (isLast && r == lit - 1) continue
                        val cy = size.height - padY - (r + 0.5f) * cellH
                        val bright = 0.5f + 0.5f * (r + 1f) / rows
                        levels.add(bright, cx, cy)
                    }
                }
                levels.flush(this, spikeColor, { 0.48f + 0.52f * it }, { dotDiameter * (0.82f + 0.24f * it) })

                // Last column's top dot sits slightly bigger as the current endpoint.
                val tip = lastTopCenter
                if (tip != null && tip.x.isFinite() && tip.y.isFinite()) {
                    drawCircle(
                        color = if (lastTopSpike) spikeColor else drawColor,
                        radius = (dotDiameter * 0.72f).coerceAtLeast(2.2.dp.toPx()),
                        center = tip,
                    )
                }
            }

            if (showLabels) {
                Column(
                    Modifier.widthIn(min = 42.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        deltaText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = drawColor,
                        maxLines = 1,
                    )
                    when {
                        !series.measured && series.spikeCount > 0 -> Text(
                            "est. · ${series.spikeCount} spike${if (series.spikeCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = color.copy(alpha = 0.55f),
                            maxLines = 1,
                        )
                        series.spikeCount > 0 -> Text(
                            "${series.spikeCount} spike${if (series.spikeCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = spikeColor.copy(alpha = 0.9f),
                            maxLines = 1,
                        )
                        !series.measured -> Text(
                            "est.",
                            style = MaterialTheme.typography.labelSmall,
                            color = color.copy(alpha = 0.45f),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (showLabels) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(end = 50.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(startLabel, style = MaterialTheme.typography.labelSmall, color = axisColor, maxLines = 1)
                if (midLabel.isNotEmpty()) {
                    Text(midLabel, style = MaterialTheme.typography.labelSmall, color = axisColor.copy(alpha = 0.75f), maxLines = 1)
                }
                Text(endLabel, style = MaterialTheme.typography.labelSmall, color = axisColor, maxLines = 1)
            }
        }
    }
}
