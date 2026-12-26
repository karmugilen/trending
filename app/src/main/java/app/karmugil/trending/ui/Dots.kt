package app.karmugil.trending.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.GrowthSeries
import app.karmugil.trending.logic.dotColumnHeights
import app.karmugil.trending.logic.dotProgressCounts
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

// Round dots on a grid, in the theme's own colors. Motion slows down or stops with Reduce motion on.

/** True when motion should stand still (in-app setting or system animator scale 0). */
val LocalReduceMotion = compositionLocalOf { false }

private const val STEPS = 6

/**
 * Seconds since the dots appeared, about 15 times a second: enough for slow light, easy on
 * the battery. Starts once the page has settled, so opening it stays smooth. Stands still with
 * Reduce motion on, or when not [moving]. Read it only while drawing.
 */
@Composable
internal fun rememberDotClock(moving: Boolean = true): State<Float> {
    val clock = remember { mutableFloatStateOf(0f) }
    val still = LocalReduceMotion.current || !moving
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        delay(350)
        val start = withFrameMillis { it } - (clock.floatValue * 1000).toLong()
        while (true) {
            withFrameMillis { clock.floatValue = (it - start) / 1000f }
            delay(55)
        }
    }
    return clock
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

/** Scanning for signals: rings of light go out from a bright middle dot and wake the dots they pass. */
@Composable
fun DotRadar(modifier: Modifier = Modifier, moving: Boolean = true) {
    val color = MaterialTheme.colorScheme.primary
    val found = MaterialTheme.colorScheme.tertiary
    val clock = rememberDotClock(moving)
    val levels = remember { DotLevels() }
    Canvas(modifier) {
        val step = 7.dp.toPx()
        // Odd counts, so one dot is the exact middle.
        val cols = ((size.width / step).toInt() - 1) / 2 * 2 + 1
        val rows = ((size.height / step).toInt() - 1) / 2 * 2 + 1
        if (cols < 3 || rows < 3) return@Canvas
        val start = Offset((size.width - cols * step) / 2, (size.height - rows * step) / 2)
        val t = clock.value
        val reach = hypot(cols / 2f, rows / 2f).coerceAtMost(rows * 1.4f)
        val gap = (reach / 2f).coerceAtLeast(4f)
        fun light(x: Int, y: Int): Float {
            val far = hypot(x - cols / 2f + 0.5f, y - rows / 2f + 0.5f)
            // How far this dot is behind the ring that passed it last.
            val behind = (t * 6f + gap * 0.6f - far).mod(gap)
            return (exp(-behind * 0.9f) * (1f - far / reach).coerceAtLeast(0f)).coerceIn(0f, 1f)
        }
        // A few scattered dots stand for signals and light up in the second color.
        fun signal(x: Int, y: Int) = (x * 73 + y * 151) % 41 == 7
        levels.draw(this, cols, rows, step, start, color) { x, y -> if (signal(x, y)) -1f else light(x, y) }
        levels.draw(this, cols, rows, step, start, found) { x, y -> if (signal(x, y)) 0.25f + 0.75f * light(x, y) else -1f }
        drawCircle(color, step * (0.75f + 0.12f * sin(t * 4f)), Offset(size.width / 2, size.height / 2))
    }
}

/**
 * Quiet horizon: hills under a small sun, in faint dots. Nothing travels across it,
 * moving bands are tiring to look at: the sun glows slowly and a few stars come and go.
 */
@Composable
fun DotLandscape(modifier: Modifier = Modifier, moving: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val clock = rememberDotClock(moving)
    val levels = remember { DotLevels(12) }
    Canvas(modifier) {
        // Small cards get smaller dots.
        val step = (size.width / 44f).coerceIn(4.dp.toPx(), 9.dp.toPx())
        val cols = (size.width / step).toInt()
        val rows = (size.height / step).toInt()
        if (cols < 3 || rows < 3) return@Canvas
        val start = Offset((size.width - cols * step) / 2, (size.height - rows * step) / 2)
        val t = clock.value
        val sunX = cols * 0.7f
        val sunY = rows * 0.3f
        val sun = rows * 0.12f
        fun far(x: Int, y: Int) = hypot(x + 0.5f - sunX, y + 0.5f - sunY)
        fun back(x: Int) = rows * (0.62f - 0.13f * sin(x / cols.toFloat() * 5.2f + 0.6f))
        fun front(x: Int) = rows * (0.78f - 0.1f * sin(x / cols.toFloat() * 4.1f + 3.4f))
        fun star(x: Int, y: Int) = (x * 57 + y * 131 + x * y * 7) % 37 == 5 && y < back(x) - 1.5f && far(x, y) > sun * 2.4f
        // Hills, a little lighter in front. They never change.
        levels.draw(this, cols, rows, step, start, colors.onSurfaceVariant) { x, y ->
            if (y >= front(x)) 0.3f else if (y >= back(x)) 0.15f else if (far(x, y) <= sun * 2.4f || star(x, y)) -1f else 0.02f
        }
        // One slow breath of the sun takes 7 seconds.
        val breath = 0.5f - 0.5f * cos(t * 0.9f)
        levels.draw(this, cols, rows, step, start, colors.primary) { x, y ->
            val away = far(x, y)
            when {
                y >= back(x) || away > sun * 2.4f -> -1f
                away <= sun -> 0.5f + 0.12f * breath
                else -> (1f - (away - sun) / (sun * 1.4f)) * (0.12f + 0.16f * breath)
            }
        }
        // Each star has its own slow pace.
        levels.draw(this, cols, rows, step, start, colors.primary) { x, y ->
            if (!star(x, y)) -1f else {
                val shine = 0.5f + 0.5f * sin(t * (0.5f + x % 4 * 0.12f) + x * 1.7f + y * 2.3f)
                0.04f + 0.34f * shine * shine
            }
        }
    }
}

/**
 * Loading placeholder for one story card: two title lines, a meta line, and a small
 * rising dot chart, breathing slowly together with no travelling bands.
 */
@Composable
fun DotSkeleton(modifier: Modifier = Modifier, seed: Int = 0) {
    val colors = MaterialTheme.colorScheme
    val clock = rememberDotClock()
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

        // Uniform calm breath (~7s cycle), offset slightly by seed so cards feel gentle in a list.
        val breath = 0.5f - 0.5f * cos(clock.value * 0.9f + (seed % 7) * 0.45f)

        // Title lines, meta segments, and faint chart background dots.
        levels.draw(this, cols, rows, step, start, colors.onSurfaceVariant) { x, y ->
            when {
                y == title1Row && x in 1 until title1End -> 0.32f + 0.18f * breath
                y == title2Row && x in 1 until title2End -> 0.26f + 0.15f * breath
                y == metaRow && x in 1 until metaEnd && x != metaGap1 && x != metaGap2 -> 0.16f + 0.10f * breath
                y in chartTop..chartBottom && x in 1..chartCols -> 0.05f
                y == chartBottom - 1 && x in (cols - 4) until (cols - 1) -> 0.20f + 0.12f * breath
                else -> -1f
            }
        }

        // Small rising chart silhouette in primary color.
        val curveBias = ((hash ushr 10) % 5) * 0.08f
        levels.draw(this, cols, rows, step, start, colors.primary) { x, y ->
            if (y !in chartTop..chartBottom || x !in 1..chartCols) {
                -1f
            } else {
                val progress = (x - 1).toFloat() / (chartCols - 1).coerceAtLeast(1)
                val rise = (0.15f + 0.85f * progress * (0.72f + curveBias + 0.28f * progress)).coerceIn(0f, 1f)
                val lit = (rise * chartRows).toInt().coerceIn(1, chartRows)
                val fromBottom = chartBottom - y
                if (fromBottom < lit) {
                    (0.18f + 0.22f * (fromBottom + 1f) / chartRows + 0.14f * breath).coerceIn(0f, 1f)
                } else {
                    -1f
                }
            }
        }
    }
}

/**
 * Single row of small dots (~6.dp high) with a soft bright spot gliding along while [active].
 * Keeps its height when inactive so the layout never jumps.
 */
@Composable
fun DotLoadingLine(active: Boolean, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val clock = rememberDotClock(moving = active)
    val levels = remember { DotLevels(8) }
    Canvas(modifier.fillMaxWidth().defaultMinSize(minHeight = 6.dp)) {
        if (!active) return@Canvas
        val step = 6.dp.toPx()
        val cols = (size.width / step).toInt()
        if (cols < 2) return@Canvas
        val start = Offset((size.width - cols * step) / 2f, (size.height - step) / 2f)
        val span = (cols - 1).toFloat()
        val spot = span * (0.5f - 0.5f * cos(clock.value * 1.8f))
        levels.clear()
        val cy = start.y + 0.5f * step
        for (x in 0 until cols) {
            val d = (x - spot) / 2.6f
            val bright = (0.14f + 0.86f * exp(-d * d)).coerceIn(0f, 1f)
            levels.add(bright, start.x + (x + 0.5f) * step, cy)
        }
        levels.flush(this, color, { 0.12f + 0.88f * it }, { step * (0.28f + 0.34f * it) })
    }
}

/**
 * Row of dots: filled for [done], outlined for what is left.
 * Groups evenly when [total] does not fit in the available width.
 */
@Composable
fun DotProgress(done: Int, total: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val safeTotal = total.coerceAtLeast(0)
    val safeDone = done.coerceIn(0, safeTotal)
    val naturalWidth = (safeTotal.coerceIn(1, 24) * 10).dp
    Canvas(
        modifier
            .defaultMinSize(minWidth = naturalWidth, minHeight = 10.dp)
            .semantics { contentDescription = "$safeDone of $safeTotal done" },
    ) {
        val step = 10.dp.toPx()
        val maxDots = (size.width / step).toInt()
        val layout = dotProgressCounts(safeDone, safeTotal, maxDots)
        if (layout.dots <= 0) return@Canvas
        val radius = 2.8.dp.toPx()
        val stroke = 1.3.dp.toPx()
        val cy = size.height / 2f
        val filledColor = colors.primary
        val outlineColor = colors.onSurfaceVariant.copy(alpha = 0.45f)
        for (i in 0 until layout.dots) {
            val cx = (i + 0.5f) * step
            if (i < layout.filled) {
                drawCircle(color = filledColor, radius = radius, center = Offset(cx, cy))
            } else {
                drawCircle(
                    color = outlineColor,
                    radius = (radius - stroke / 2f).coerceAtLeast(1f),
                    center = Offset(cx, cy),
                    style = Stroke(width = stroke),
                )
            }
        }
    }
}

/**
 * Static dot-matrix growth chart. Each column is a time step; lit dots show the
 * cumulative value, unlit dots stay faint, spike columns use tertiary, and the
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
    val estimateDim = if (series.measured) 1f else 0.48f
    val drawColor = color.copy(alpha = color.alpha * estimateDim)
    val spikeColor = colors.tertiary.copy(alpha = estimateDim)
    val unlitColor = colors.onSurfaceVariant
    val axisColor = drawColor.copy(alpha = 0.55f)
    val levels = remember { DotLevels(6) }

    Column(
        modifier.semantics {
            contentDescription = "$unit growth chart, $deltaText, ${series.spikeCount} spikes, $startLabel to $endLabel"
        },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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

                // Spike columns in theme tertiary color.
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
