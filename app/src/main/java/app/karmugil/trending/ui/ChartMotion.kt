package app.karmugil.trending.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlinx.coroutines.delay
import java.util.Collections
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.sin

/**
 * True while the feed LazyColumn is scrolling or flinging. Charts that first
 * appear in this state snap to finished; tip pulses stay off.
 */
val LocalFeedScrolling = compositionLocalOf { false }

/**
 * Session-scoped "already revealed" set so card charts fill once per story
 * per process, never again when scrolling back.
 */
object ChartRevealSession {
    private val revealed = Collections.synchronizedSet(mutableSetOf<String>())

    /** True the first time [id] is seen this process; false on later visits. */
    fun claim(id: String): Boolean = revealed.add(id)

    fun has(id: String): Boolean = id in revealed

    fun clear() {
        revealed.clear()
    }
}

/** Ease-out for left-to-right column fills (~350ms). */
internal val ChartRevealEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Ease for Change/Score and selection morphs (~200ms). */
internal val ChartMorphEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/**
 * Progress 0→1 for a one-shot reveal. Skips when [reduceMotion], [forceFinished]
 * (fast fling / scrolling), or the story was already revealed this session.
 * Reads of [Animatable.value] belong in draw / graphicsLayer only.
 */
@Composable
internal fun rememberChartRevealProgress(
    storyId: String,
    reduceMotion: Boolean,
    forceFinished: Boolean,
    durationMs: Int = 350,
    staggerMs: Int = 0,
): Animatable<Float, *> {
    val already = remember(storyId) { ChartRevealSession.has(storyId) }
    val start = if (reduceMotion || forceFinished || already) 1f else 0f
    val progress = remember(storyId) { Animatable(start) }
    val force = rememberUpdatedState(forceFinished)
    LaunchedEffect(storyId, reduceMotion, forceFinished) {
        if (reduceMotion || force.value) {
            progress.snapTo(1f)
            ChartRevealSession.claim(storyId)
            return@LaunchedEffect
        }
        if (ChartRevealSession.has(storyId)) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        ChartRevealSession.claim(storyId)
        if (staggerMs > 0) delay(staggerMs.toLong())
        progress.snapTo(0f)
        progress.animateTo(
            1f,
            tween(durationMillis = durationMs, easing = ChartRevealEasing),
        )
    }
    return progress
}

/**
 * Soft 0..1 pulse for the newest tip, driven only while [active].
 * Stops the coroutine when inactive so idle screens burn no frames.
 */
@Composable
internal fun rememberTipPulse(
    active: Boolean,
    reduceMotion: Boolean,
): Animatable<Float, *> {
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(active, reduceMotion) {
        if (!active || reduceMotion) {
            pulse.snapTo(0f)
            return@LaunchedEffect
        }
        pulse.animateTo(
            1f,
            infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        )
    }
    return pulse
}

/**
 * One-shot 0→1 morph used when Change/Score or the selected story changes.
 * Skips the first composition so initial reveal is not double-animated.
 * Snaps finished under Reduce motion. Read [Animatable.value] only in draw.
 */
@Composable
internal fun rememberChartMorphProgress(
    key: Any?,
    reduceMotion: Boolean,
    durationMs: Int = 200,
): Animatable<Float, *> {
    val progress = remember { Animatable(1f) }
    val bootstrapped = remember { booleanArrayOf(false) }
    LaunchedEffect(key, reduceMotion) {
        if (!bootstrapped[0]) {
            bootstrapped[0] = true
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (reduceMotion) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(
            1f,
            tween(durationMillis = durationMs, easing = ChartMorphEasing),
        )
    }
    return progress
}

/** Maps tip-pulse phase (0..1) to a gentle radius scale (~1.0..1.18). Phase ≤0 is still. */
internal fun tipPulseScale(phase: Float): Float {
    if (!phase.isFinite() || phase <= 0f) return 1f
    val wave = (0.5f - 0.5f * sin((phase * 2f * PI).toFloat())).coerceIn(0f, 1f)
    return 1f + 0.16f * wave
}

/**
 * Column-local reveal fraction for left-to-right fill with rising columns.
 * [progress] is overall 0..1; returns how far column [col] has risen (0..1).
 */
internal fun columnRevealFrac(progress: Float, col: Int, cols: Int): Float {
    if (cols <= 0) return 1f
    if (!progress.isFinite() || progress >= 1f) return 1f
    if (progress <= 0f) return 0f
    val wave = progress * (cols + 1f) - col
    return wave.coerceIn(0f, 1f)
}

/** Tip "pop" scale near the end of a reveal (peaks ~1.22 then settles to 1). */
internal fun tipPopScale(progress: Float): Float {
    if (!progress.isFinite() || progress < 0.82f || progress >= 1f) return 1f
    val t = ((progress - 0.82f) / 0.18f).coerceIn(0f, 1f)
    // Quick overshoot then settle.
    return 1f + 0.22f * sin(t * PI.toFloat())
}

/**
 * Precomputed lit-dot positions for one colour batch, built once per
 * (grid, size) so scrolling redraws do not recompute geometry.
 */
@Stable
internal class CachedDotBatch(capacity: Int = 64) {
    var xs: FloatArray = FloatArray(capacity)
        private set
    var ys: FloatArray = FloatArray(capacity)
        private set
    var brights: FloatArray = FloatArray(capacity)
        private set
    var cols: IntArray = IntArray(capacity)
        private set
    var rows: IntArray = IntArray(capacity)
        private set
    var count: Int = 0
        private set

    fun clear() {
        count = 0
    }

    fun add(bright: Float, x: Float, y: Float, col: Int = 0, row: Int = 0) {
        if (!bright.isFinite() || !x.isFinite() || !y.isFinite()) return
        ensure(count + 1)
        xs[count] = x
        ys[count] = y
        brights[count] = bright
        cols[count] = col
        rows[count] = row
        count++
    }

    private fun ensure(need: Int) {
        if (need <= xs.size) return
        var n = xs.size.coerceAtLeast(16)
        while (n < need) n *= 2
        xs = xs.copyOf(n)
        ys = ys.copyOf(n)
        brights = brights.copyOf(n)
        cols = cols.copyOf(n)
        rows = rows.copyOf(n)
    }
}

/**
 * Draw [batch] dots revealed by [progress]: full columns left of the frontier,
 * rising rows on the frontier column. Uses one [DotLevels] flush.
 */
internal inline fun DrawScope.flushRevealedBatch(
    levels: DotLevels,
    batch: CachedDotBatch,
    progress: Float,
    totalCols: Int,
    colHeights: IntArray,
    color: androidx.compose.ui.graphics.Color,
    crossinline alpha: (Float) -> Float,
    crossinline width: (Float) -> Float,
) {
    levels.clear()
    val finished = !progress.isFinite() || progress >= 1f || totalCols <= 0
    for (i in 0 until batch.count) {
        val c = batch.cols[i]
        if (!finished) {
            val frac = columnRevealFrac(progress, c, totalCols)
            if (frac <= 0f) continue
            if (frac < 1f) {
                val lit = colHeights.getOrElse(c) { 0 }
                val maxRow = ceil(lit * frac).toInt()
                if (batch.rows[i] >= maxRow) continue
            }
        }
        levels.add(batch.brights[i], batch.xs[i], batch.ys[i])
    }
    levels.flush(this, color, alpha, width)
}

/**
 * Draw [batch] dots whose column index is at or before [maxCol], using one
 * [DotLevels] flush.
 */
internal inline fun DrawScope.flushCachedBatch(
    levels: DotLevels,
    batch: CachedDotBatch,
    cols: IntArray,
    maxCol: Int,
    color: androidx.compose.ui.graphics.Color,
    crossinline alpha: (Float) -> Float,
    crossinline width: (Float) -> Float,
) {
    levels.clear()
    for (i in 0 until batch.count) {
        if (cols[i] > maxCol) continue
        levels.add(batch.brights[i], batch.xs[i], batch.ys[i])
    }
    levels.flush(this, color, alpha, width)
}

/** Tip marker stored with its column so reveal / pulse can gate it. */
@Stable
internal data class CachedTip(
    val col: Int,
    val row: Int,
    val center: Offset,
    val speedIndex: Int,
)

/**
 * Immutable pixel layout + batched dots for a story card chart, rebuilt only
 * when the grid or canvas size changes (never while scrolling).
 */
@Stable
internal class StoryDotGeometry(
    val cols: Int,
    val rows: Int,
    val measured: Boolean,
    val heights: IntArray,
    val unlit: CachedDotBatch,
    val muted: CachedDotBatch,
    val speed: Array<CachedDotBatch>,
    val tip: CachedTip?,
    val peakSpeed: Int,
    val dotDiam: Float,
)

/** Build [StoryDotGeometry] for the current canvas size and [heights]/[speedLevels]. */
internal fun buildStoryDotGeometry(
    heights: IntArray,
    speedLevels: IntArray,
    measured: Boolean,
    peakSpeed: Int,
    rows: Int,
    width: Float,
    height: Float,
    padX: Float,
    padY: Float,
): StoryDotGeometry {
    val cols = heights.size
    val empty = StoryDotGeometry(
        cols = 0,
        rows = rows,
        measured = measured,
        heights = IntArray(0),
        unlit = CachedDotBatch(0),
        muted = CachedDotBatch(0),
        speed = Array(4) { CachedDotBatch(0) },
        tip = null,
        peakSpeed = peakSpeed,
        dotDiam = 2f,
    )
    if (cols <= 0 || rows <= 0 || width <= 0f || height <= 0f) return empty

    val chartW = (width - padX * 2f).coerceAtLeast(1f)
    val chartH = (height - padY * 2f).coerceAtLeast(1f)
    val cellW = chartW / cols
    val cellH = chartH / rows
    val step = minOf(cellW, cellH)
    val dotDiam = (step * 0.62f).coerceIn(padX * 1.6f, padX * 3.6f).let {
        // padX is in px already (1.dp); keep a sane clamp when pad is tiny
        if (it.isFinite() && it > 0.5f) it else (step * 0.62f).coerceIn(1.5f, 4f)
    }

    val unlit = CachedDotBatch(cols * rows / 2 + 8)
    val muted = CachedDotBatch(cols * rows / 2 + 8)
    val speed = Array(4) { CachedDotBatch(cols * 2 + 8) }
    var tip: CachedTip? = null

    for (c in 0 until cols) {
        val lit = heights[c].coerceIn(0, rows)
        val cx = padX + (c + 0.5f) * cellW
        val spd = speedLevels.getOrElse(c) { 0 }.coerceIn(0, 3)
        val isLast = c == cols - 1
        for (r in 0 until rows) {
            val cy = height - padY - (r + 0.5f) * cellH
            if (r >= lit) {
                unlit.add(0.2f, cx, cy, c, r)
            } else if (!measured) {
                if (isLast && r == lit - 1) {
                    tip = CachedTip(c, r, Offset(cx, cy), spd)
                } else {
                    val bright = 0.25f + 0.60f * (r + 1f) / rows
                    muted.add(bright, cx, cy, c, r)
                }
            } else {
                if (isLast && r == lit - 1) {
                    tip = CachedTip(c, r, Offset(cx, cy), spd)
                } else {
                    val bright = 0.35f + 0.65f * (r + 1f) / rows
                    speed[spd].add(bright, cx, cy, c, r)
                }
            }
        }
    }

    return StoryDotGeometry(
        cols = cols,
        rows = rows,
        measured = measured,
        heights = heights.copyOf(),
        unlit = unlit,
        muted = muted,
        speed = speed,
        tip = tip,
        peakSpeed = peakSpeed,
        dotDiam = dotDiam,
    )
}

/**
 * Cached Movers overview dots for one (grid, size). Selection brightness is
 * applied at draw time so changing the focused story does not rebuild geometry.
 */
@Stable
internal class MoversDotGeometry(
    val cols: Int,
    val rows: Int,
    val unlit: CachedDotBatch,
    val fill: CachedDotBatch,
    val curves: Array<CachedDotBatch>,
    val selectedCurve: CachedDotBatch,
    val endpoints: List<CachedTip>,
    val selectedEndpoints: List<CachedTip>,
    val fillColorIndex: Int,
    val selectedColorIndex: Int,
    val curveColorIndex: IntArray,
    val dotDiam: Float,
    val selectedId: String?,
)

internal fun buildMoversDotGeometry(
    colorIndex: IntArray,
    flags: ByteArray,
    endpoints: List<app.karmugil.trending.logic.MoverEndpoint>,
    cols: Int,
    rows: Int,
    selectedId: String?,
    selectedColorIndex: Int,
    width: Float,
    height: Float,
    padX: Float,
    padY: Float,
): MoversDotGeometry {
    val empty = MoversDotGeometry(
        cols = 0,
        rows = 0,
        unlit = CachedDotBatch(0),
        fill = CachedDotBatch(0),
        curves = Array(5) { CachedDotBatch(0) },
        selectedCurve = CachedDotBatch(0),
        endpoints = emptyList(),
        selectedEndpoints = emptyList(),
        fillColorIndex = 0,
        selectedColorIndex = 0,
        curveColorIndex = IntArray(5),
        dotDiam = 2f,
        selectedId = selectedId,
    )
    if (cols <= 0 || rows <= 0 || width <= 0f || height <= 0f) return empty

    val chartW = (width - padX * 2f).coerceAtLeast(1f)
    val chartH = (height - padY * 2f).coerceAtLeast(1f)
    val cellW = chartW / cols
    val cellH = chartH / rows
    val step = minOf(cellW, cellH)
    val dotDiam = (step * 0.62f).coerceIn(1.8f, 3.6f)

    val unlit = CachedDotBatch(cols * rows / 3 + 8)
    val fill = CachedDotBatch(cols * rows / 4 + 8)
    val curves = Array(5) { CachedDotBatch(cols + 8) }
    val selectedCurve = CachedDotBatch(cols + 8)
    val curveColorIndex = IntArray(5) { -1 }

    for (r in 0 until rows) {
        val cy = height - padY - (r + 0.5f) * cellH
        for (c in 0 until cols) {
            val cx = padX + (c + 0.5f) * cellW
            val idx = r * cols + c
            val cIdx = colorIndex.getOrElse(idx) { -1 }
            if (cIdx < 0) {
                unlit.add(0.15f, cx, cy, c, r)
                continue
            }
            val f = flags.getOrElse(idx) { 0 }.toInt()
            val isSelected = (f and app.karmugil.trending.logic.MoversDotFlags.SELECTED.toInt()) != 0
            val isFill = (f and app.karmugil.trending.logic.MoversDotFlags.FILL.toInt()) != 0
            val isMeasured = (f and app.karmugil.trending.logic.MoversDotFlags.MEASURED.toInt()) != 0
            when {
                isFill -> fill.add((r + 1f) / rows, cx, cy, c, r)
                isSelected -> selectedCurve.add(if (isMeasured) 1f else 0.35f, cx, cy, c, r)
                else -> {
                    val slot = cIdx.floorMod(5)
                    curveColorIndex[slot] = cIdx
                    curves[slot].add(if (isMeasured) 0.9f else 0.25f, cx, cy, c, r)
                }
            }
        }
    }

    val nonSelEnds = ArrayList<CachedTip>(endpoints.size)
    val selEnds = ArrayList<CachedTip>(2)
    for (ep in endpoints) {
        val cx = padX + (ep.col + 0.5f) * cellW
        val cy = height - padY - (ep.row + 0.5f) * cellH
        val tip = CachedTip(ep.col, ep.row, Offset(cx, cy), ep.colorIndex)
        if (ep.selected) selEnds.add(tip) else nonSelEnds.add(tip)
    }

    return MoversDotGeometry(
        cols = cols,
        rows = rows,
        unlit = unlit,
        fill = fill,
        curves = curves,
        selectedCurve = selectedCurve,
        endpoints = nonSelEnds,
        selectedEndpoints = selEnds,
        fillColorIndex = selectedColorIndex,
        selectedColorIndex = selectedColorIndex,
        curveColorIndex = curveColorIndex,
        dotDiam = dotDiam,
        selectedId = selectedId,
    )
}

private fun Int.floorMod(m: Int): Int {
    val r = this % m
    return if (r < 0) r + m else r
}
