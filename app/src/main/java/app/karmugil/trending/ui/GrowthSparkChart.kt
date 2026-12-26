package app.karmugil.trending.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.GrowthSeries
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.compactMeasuredGrowth
import app.karmugil.trending.logic.dotColumnHeights
import app.karmugil.trending.logic.growthSeries

/**
 * Full-width score-over-time chart used on comfortable story cards.
 */
@Composable
internal fun StoryGrowthSpark(
    story: Story,
    style: ChartStyle,
    allowEstimate: Boolean,
    nowSec: Long,
    hours: Int,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    clampToWindow: Boolean = false,
) {
    val series = remember(
        story.id, story.spark, story.sparkline, story.score, story.extra,
        story.meta, story.heat, story.flags, story.t, nowSec / 60, hours, clampToWindow, allowEstimate,
    ) {
        growthSeries(story, nowSec, allowEstimate)
    }
    val unit = if (story.id.startsWith("gh:")) "stars" else "points"
    val startLabel = remember(story.id, story.t, hours, clampToWindow, nowSec / 60) {
        sparkTimeStartLabel(story, hours, nowSec, clampToWindow)
    }
    val midLabel = remember(story.id, story.t, hours, clampToWindow, nowSec / 60) {
        sparkTimeMidLabel(story, hours, nowSec, clampToWindow)
    }
    GrowthSparkChart(
        series = series,
        style = style,
        unit = unit,
        startLabel = startLabel,
        midLabel = midLabel,
        endLabel = "now",
        color = color,
        trackColor = trackColor,
        modifier = modifier,
    )
}

/**
 * Compact 56 x 24 dp dot-matrix spark for compact story cards.
 * Drawn ONLY when [story] has real recorded snapshot history with enough points
 * to form a shape (never synthetic estimates).
 */
@Composable
internal fun CompactDotSpark(
    story: Story,
    nowSec: Long,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val series = remember(
        story.id, story.spark, story.score, story.t, nowSec / 60,
    ) {
        compactMeasuredGrowth(story, nowSec)
    } ?: return

    val sampled = remember(series) { downsampleSeries(series, maxCols = 10) }
    val colors = MaterialTheme.colorScheme
    val spikeColor = colors.tertiary
    val unlitColor = colors.onSurfaceVariant
    val levels = remember { DotLevels(6) }

    Canvas(
        modifier
            .size(width = 56.dp, height = 24.dp)
            .semantics { contentDescription = "Growth chart" },
    ) {
        val cols = sampled.cumulative.size
        if (cols < 2) return@Canvas
        val rows = 5
        val padX = 1.dp.toPx()
        val padY = 1.dp.toPx()
        val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
        val chartH = (size.height - padY * 2f).coerceAtLeast(1f)
        val cellW = chartW / cols
        val cellH = chartH / rows
        val dotStep = minOf(cellW, cellH)
        val dotDiameter = (dotStep * 0.56f).coerceIn(1.8.dp.toPx(), 3.4.dp.toPx())
        val heights = dotColumnHeights(sampled.cumulative, rows)

        // Faint unlit grid dots.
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

        // Lit regular columns.
        var lastTopCenter: Offset? = null
        var lastTopSpike = false
        levels.clear()
        for (c in 0 until cols) {
            val lit = heights[c]
            val isSpike = sampled.spikeMask.getOrElse(c) { false }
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
        levels.flush(this, color, { 0.38f + 0.58f * it }, { dotDiameter * (0.80f + 0.22f * it) })

        // Spike columns in tertiary.
        levels.clear()
        for (c in 0 until cols) {
            val lit = heights[c]
            val isSpike = sampled.spikeMask.getOrElse(c) { false }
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
        levels.flush(this, spikeColor, { 0.50f + 0.50f * it }, { dotDiameter * (0.84f + 0.22f * it) })

        val tip = lastTopCenter
        if (tip != null && tip.x.isFinite() && tip.y.isFinite()) {
            drawCircle(
                color = if (lastTopSpike) spikeColor else color,
                radius = (dotDiameter * 0.68f).coerceAtLeast(1.8.dp.toPx()),
                center = tip,
            )
        }
    }
}

private data class SampledDots(
    val cumulative: List<Float>,
    val spikeMask: List<Boolean>,
)

private fun downsampleSeries(series: GrowthSeries, maxCols: Int): SampledDots {
    val n = series.cumulative.size
    if (n <= maxCols) return SampledDots(series.cumulative, series.spikeMask)
    val cum = ArrayList<Float>(maxCols)
    val spikes = ArrayList<Boolean>(maxCols)
    for (i in 0 until maxCols) {
        val lo = (i * n) / maxCols
        val hi = (((i + 1) * n) / maxCols).coerceIn(lo + 1, n)
        val idx = if (i == maxCols - 1) n - 1 else (hi - 1)
        cum.add(series.cumulative[idx])
        var anySpike = false
        for (j in lo until hi) {
            if (series.spikeMask.getOrElse(j) { false }) {
                anySpike = true
                break
            }
        }
        spikes.add(anySpike)
    }
    return SampledDots(cum, spikes)
}

/**
 * Shared growth chart used by HN/GitHub story cards and World Most-read.
 * Kept in package `app.karmugil.trending.ui` with its original signature for [worldFeedList].
 */
@Composable
internal fun GrowthSparkChart(
    series: GrowthSeries,
    style: ChartStyle,
    unit: String,
    startLabel: String,
    midLabel: String,
    endLabel: String,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    if (series.cumulative.size < 2 || series.rates.size < 2) return
    if (!series.delta.isFinite() || series.delta < 1f) return
    if (style == ChartStyle.DOTS) {
        DotGrowthChart(
            series = series,
            unit = unit,
            startLabel = startLabel,
            midLabel = midLabel,
            endLabel = endLabel,
            color = color,
            modifier = modifier,
        )
        return
    }
    val deltaText = remember(series.delta, series.cumulative.lastOrNull()) {
        val d = series.delta
        when {
            d >= 1f -> "+${TrendingCore.fmtCompact(d.toDouble())}"
            d > 0f -> "+${"%.1f".format(d)}"
            else -> "+${TrendingCore.fmtCompact(series.cumulative.last().toDouble())}"
        }
    }
    val estimateDim = if (series.measured) 1f else 0.48f
    val drawColor = color.copy(alpha = color.alpha * estimateDim)
    val spikeColor = MaterialTheme.colorScheme.error.copy(alpha = estimateDim)
    val axisColor = drawColor.copy(alpha = 0.55f)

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
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(trackColor),
            ) {
                val cumulative = series.cumulative
                val rates = series.rates
                val spikes = series.spikeMask
                val n = cumulative.size
                val padX = 6.dp.toPx()
                val padTop = 5.dp.toPx()
                val padBottom = 4.dp.toPx()
                val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
                fun finiteAtLeast(v: Float, floor: Float): Float {
                    val safe = if (v.isFinite()) v else floor
                    return if (safe < floor) floor else safe
                }
                val maxCum = finiteAtLeast(cumulative.maxOrNull() ?: 1f, 1f)
                val maxRate = finiteAtLeast(rates.maxOrNull() ?: 1f, 1f)
                val gap = (chartW / n) * 0.22f
                val barW = ((chartW / n) - gap).coerceAtLeast(1.8.dp.toPx())
                val stepX = chartW / (n - 1).coerceAtLeast(1)

                fun yOf(v: Float, max: Float): Float {
                    val frac = (if (v.isFinite()) v else 0f) / max
                    val clamped = if (frac.isFinite()) frac.coerceIn(0f, 1f) else 0f
                    return padTop + chartH * (1f - clamped)
                }
                fun yCum(v: Float): Float = yOf(v, maxCum)
                fun yRate(v: Float): Float = yOf(v, maxRate)

                for (frac in listOf(0.25f, 0.5f, 0.75f)) {
                    val y = padTop + chartH * (1f - frac)
                    drawLine(
                        color = drawColor.copy(alpha = 0.10f),
                        start = Offset(padX, y),
                        end = Offset(size.width - padX, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                if (style == ChartStyle.BARS) rates.forEachIndexed { i, rate ->
                    if (!rate.isFinite()) return@forEachIndexed
                    val xCenter = padX + i * stepX
                    val top = yRate(rate)
                    if (!xCenter.isFinite() || !top.isFinite()) return@forEachIndexed
                    val barH = (size.height - padBottom - top).coerceAtLeast(1.dp.toPx())
                    val left = xCenter - barW / 2f
                    val isSpike = spikes.getOrElse(i) { false }
                    val fill = if (isSpike) spikeColor.copy(alpha = 0.78f * estimateDim) else drawColor.copy(alpha = (0.28f + 0.35f * (rate / maxRate)) * estimateDim)
                    drawRoundRect(
                        color = fill,
                        topLeft = Offset(left, top),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                    )
                }

                val line = Path().apply {
                    cumulative.forEachIndexed { i, v ->
                        val x = padX + i * stepX
                        val y = yCum(v)
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                }
                val fill = Path().apply {
                    addPath(line)
                    lineTo(padX + (n - 1) * stepX, size.height - padBottom)
                    lineTo(padX, size.height - padBottom)
                    close()
                }
                drawPath(
                    fill,
                    brush = Brush.verticalGradient(
                        colors = listOf(drawColor.copy(alpha = 0.20f * estimateDim), drawColor.copy(alpha = 0.02f * estimateDim)),
                        startY = padTop,
                        endY = size.height,
                    ),
                )
                drawPath(
                    line,
                    color = drawColor.copy(alpha = 0.95f * estimateDim),
                    style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )

                cumulative.forEachIndexed { i, v ->
                    val x = padX + i * stepX
                    val y = yCum(v)
                    val isSpike = spikes.getOrElse(i) { false }
                    val r = when {
                        i == n - 1 -> 2.8.dp.toPx()
                        isSpike -> 2.4.dp.toPx()
                        else -> 1.3.dp.toPx()
                    }
                    drawCircle(
                        color = if (isSpike) spikeColor else drawColor.copy(alpha = (if (i == n - 1) 1f else 0.55f) * estimateDim),
                        radius = r,
                        center = Offset(x, y),
                    )
                }
            }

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

private fun sparkTimeStartLabel(
    story: Story,
    hours: Int,
    nowSec: Long,
    clampToWindow: Boolean,
): String {
    if (clampToWindow) {
        return when (hours) {
            6 -> "6h"
            12 -> "12h"
            24 -> "24h"
            else -> "${hours}h"
        }
    }
    if (story.id.startsWith("gh:trending:") || story.id.startsWith("ts:")) {
        return when (hours) {
            24 -> "month"
            6 -> "week"
            else -> "today"
        }
    }
    if (story.t > 0L) {
        return fmtAgoShort(story.t, nowSec)
    }
    return "start"
}

private fun sparkTimeMidLabel(
    story: Story,
    hours: Int,
    nowSec: Long,
    clampToWindow: Boolean,
): String {
    if (clampToWindow) {
        return when (hours) {
            6 -> "3h"
            12 -> "6h"
            24 -> "12h"
            else -> ""
        }
    }
    if (story.id.startsWith("gh:trending:") || story.id.startsWith("ts:")) {
        return when (hours) {
            24 -> "~2w"
            6 -> "~3d"
            else -> "~12h"
        }
    }
    if (story.t <= 0L) return ""
    val mid = story.t + ((nowSec - story.t) / 2).coerceAtLeast(0L)
    if (mid <= story.t || mid >= nowSec) return ""
    return fmtAgoShort(mid, nowSec)
}

private fun fmtAgoShort(t: Long, now: Long): String {
    val ago = TrendingCore.fmtAgo(t, now)
    return if (ago == "now") "just now" else ago
}
