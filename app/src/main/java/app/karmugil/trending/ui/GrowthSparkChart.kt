package app.karmugil.trending.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.GrowthSeries
import app.karmugil.trending.logic.SpeedLevel
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.buildDotChartColumns
import app.karmugil.trending.logic.estimateHeightScale
import app.karmugil.trending.logic.formatCompactCount
import app.karmugil.trending.logic.growthSeries
import app.karmugil.trending.logic.storyDisplayGain

/**
 * 4-step cool-to-warm speed ramp: slow (teal/blue) -> medium (green/yellow) ->
 * fast (orange) -> burst (red/pink). Light themes use darker saturated variants
 * so every dot remains readable on white/cream surfaces.
 */
internal fun speedRampColors(isLight: Boolean): Array<Color> = if (isLight) {
    arrayOf(
        Color(0xFF00796B), // slow: deep teal
        Color(0xFF558B2F), // medium: rich olive-green
        Color(0xFFE65100), // fast: deep orange
        Color(0xFFD81B60), // burst: vivid crimson-pink
    )
} else {
    arrayOf(
        Color(0xFF26C6DA), // slow: cyan-teal
        Color(0xFFC0CA33), // medium: lime-yellow
        Color(0xFFFF9800), // fast: amber-orange
        Color(0xFFFF4081), // burst: pink-red
    )
}

/**
 * Full-width growth chart strip for compact cards (~32dp, 7 rows) and
 * comfortable cards (~56dp, 10 rows, with time axis).
 *
 * - Measured series use the 4-colour cool-to-warm speed ramp with larger endpoint dot.
 * - Estimated series draw in one muted colour scaled by gain against [maxListGain],
 *   labelled "est.", and hidden below tiny gains (1-2 pts) or when [allowEstimate] is false.
 * - Bars and Line styles keep working at both compact and comfortable heights.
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
    maxListGain: Double = 0.0,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    clampToWindow: Boolean = false,
) {
    if (style == ChartStyle.OFF) return
    val series = remember(
        story.id, story.spark, story.sparkline, story.score, story.extra,
        story.meta, story.heat, story.flags, story.t, nowSec / 60, hours, clampToWindow, allowEstimate,
    ) {
        growthSeries(story, nowSec, allowEstimate)
    }
    if (series.cumulative.size < 2 || !series.delta.isFinite() || series.delta < 1f) return

    val rows = if (compact) 7 else 10
    val heightScale = remember(series.measured, story.id, story.score, story.extra, maxListGain, rows) {
        if (series.measured) 1f else estimateHeightScale(storyDisplayGain(story), maxListGain, rows)
    }
    if (!series.measured && heightScale <= 0f) return

    val unit = if (story.id.startsWith("gh:") || story.id.startsWith("ts:")) "stars" else "points"
    val startLabel = remember(story.id, story.t, hours, clampToWindow, nowSec / 60) {
        sparkTimeStartLabel(story, hours, nowSec, clampToWindow)
    }
    val midLabel = remember(story.id, story.t, hours, clampToWindow, nowSec / 60) {
        sparkTimeMidLabel(story, hours, nowSec, clampToWindow)
    }

    if (style == ChartStyle.DOTS) {
        DetailedDotMatrixChart(
            series = series,
            unit = unit,
            startLabel = startLabel,
            midLabel = midLabel,
            endLabel = "now",
            rows = rows,
            chartHeight = if (compact) 32.dp else 56.dp,
            heightScale = heightScale,
            showTimeLabels = !compact,
            estimateAccent = color,
            modifier = modifier,
        )
    } else {
        GrowthSparkChart(
            series = series,
            style = style,
            unit = unit,
            startLabel = startLabel,
            midLabel = midLabel,
            endLabel = "now",
            color = color,
            trackColor = trackColor,
            chartHeight = if (compact) 32.dp else 48.dp,
            showTimeLabels = !compact,
            modifier = modifier,
        )
    }
}

/**
 * Full-width detailed coloured dot-matrix chart.
 * Precomputes all columns in [remember] and draws in batched [DotLevels] calls
 * with zero per-dot allocations during draw.
 */
@Composable
internal fun DetailedDotMatrixChart(
    series: GrowthSeries,
    unit: String,
    startLabel: String,
    midLabel: String,
    endLabel: String,
    rows: Int,
    chartHeight: Dp,
    heightScale: Float,
    showTimeLabels: Boolean,
    estimateAccent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isLight = colors.background.luminance() > 0.5f
    val ramp = remember(isLight) { speedRampColors(isLight) }
    // Soft, low-saturation themed tint for estimated charts — clearly dimmer than measured ramp.
    val softEstimateColor = remember(colors.onSurfaceVariant, estimateAccent) {
        lerp(colors.onSurfaceVariant, estimateAccent, 0.44f)
    }
    val mutedColor = colors.onSurfaceVariant
    val unlitColor = colors.onSurfaceVariant

    val deltaText = remember(series.delta, series.cumulative.lastOrNull()) {
        val d = series.delta
        when {
            d.isFinite() && d >= 1f -> "+${formatCompactCount(d.toDouble())}"
            d.isFinite() && d > 0f -> "+${"%.1f".format(d)}"
            else -> "+${formatCompactCount((series.cumulative.lastOrNull() ?: 0f).toDouble())}"
        }
    }
    val a11yDescription = remember(unit, deltaText, startLabel, endLabel, series.measured) {
        buildString {
            append("$unit growth, $deltaText, $startLabel to $endLabel")
            if (!series.measured) append(", estimated")
        }
    }

    val unlitBatch = remember { DotLevels(2) }
    val speedBatches = remember { Array(4) { DotLevels(4) } }
    val mutedBatch = remember { DotLevels(4) }

    Column(
        modifier = modifier.semantics { contentDescription = a11yDescription },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                val pitchDp = 4.6f
                val cols = (maxWidth.value / pitchDp).toInt().coerceIn(18, 78)
                val grid = remember(series, cols, rows, heightScale) {
                    buildDotChartColumns(
                        cumulative = series.cumulative,
                        rates = series.rates,
                        spikeMask = series.spikeMask,
                        cols = cols,
                        rows = rows,
                        measured = series.measured,
                        heightScale = heightScale,
                    )
                }

                Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
                    if (grid.isEmpty) return@Canvas
                    val cCount = grid.size
                    val padX = 1.dp.toPx()
                    val padY = 1.dp.toPx()
                    val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                    val chartH = (size.height - padY * 2f).coerceAtLeast(1f)
                    val cellW = chartW / cCount
                    val cellH = chartH / rows
                    val step = minOf(cellW, cellH)
                    val dotDiam = (step * 0.62f).coerceIn(1.6.dp.toPx(), 3.6.dp.toPx())

                    // 1) Very faint unlit background dot matrix.
                    unlitBatch.clear()
                    for (c in 0 until cCount) {
                        val lit = grid.heights[c]
                        val cx = padX + (c + 0.5f) * cellW
                        for (r in lit until rows) {
                            val cy = size.height - padY - (r + 0.5f) * cellH
                            unlitBatch.add(0.2f, cx, cy)
                        }
                    }
                    unlitBatch.flush(this, unlitColor, { if (isLight) 0.11f else 0.10f }, { dotDiam * 0.68f })

                    var tipCenter: Offset? = null
                    var tipSpeed = SpeedLevel.SLOW.index

                    if (!grid.measured) {
                        // 2a) Estimated series: one muted colour at lower brightness.
                        mutedBatch.clear()
                        for (c in 0 until cCount) {
                            val lit = grid.heights[c]
                            if (lit <= 0) continue
                            val cx = padX + (c + 0.5f) * cellW
                            val isLast = c == cCount - 1
                            for (r in 0 until lit) {
                                val cy = size.height - padY - (r + 0.5f) * cellH
                                if (isLast && r == lit - 1) {
                                    tipCenter = Offset(cx, cy)
                                } else {
                                    val bright = 0.25f + 0.55f * (r + 1f) / rows
                                    mutedBatch.add(bright, cx, cy)
                                }
                            }
                        }
                        mutedBatch.flush(
                            this,
                            softEstimateColor,
                            { (if (isLight) 0.28f else 0.24f) + 0.28f * it },
                            { dotDiam * (0.74f + 0.16f * it) },
                        )
                        val tip = tipCenter
                        if (tip != null) {
                            drawCircle(
                                color = softEstimateColor.copy(alpha = 0.64f),
                                radius = (dotDiam * 0.66f).coerceAtLeast(1.8.dp.toPx()),
                                center = tip,
                            )
                        }
                    } else {
                        // 2b) Measured series: batched cool-to-warm speed colours.
                        for (s in 0 until 4) speedBatches[s].clear()
                        for (c in 0 until cCount) {
                            val lit = grid.heights[c]
                            if (lit <= 0) continue
                            val spd = grid.speedLevels[c].coerceIn(0, 3)
                            val cx = padX + (c + 0.5f) * cellW
                            val isLast = c == cCount - 1
                            for (r in 0 until lit) {
                                val cy = size.height - padY - (r + 0.5f) * cellH
                                if (isLast && r == lit - 1) {
                                    tipCenter = Offset(cx, cy)
                                    tipSpeed = spd
                                } else {
                                    val bright = 0.35f + 0.65f * (r + 1f) / rows
                                    speedBatches[spd].add(bright, cx, cy)
                                }
                            }
                        }
                        for (s in 0 until 4) {
                            speedBatches[s].flush(
                                this,
                                ramp[s],
                                { 0.42f + 0.56f * it },
                                { dotDiam * (0.78f + 0.22f * it) },
                            )
                        }
                        val tip = tipCenter
                        if (tip != null) {
                            drawCircle(
                                color = ramp[tipSpeed],
                                radius = (dotDiam * 0.78f).coerceAtLeast(2.2.dp.toPx()),
                                center = tip,
                            )
                        }
                    }
                }
            }

            // Right-end gain label, coloured by peak speed (or muted + "est." for estimates).
            val labelColumns = remember(series, rows, heightScale) {
                buildDotChartColumns(
                    cumulative = series.cumulative,
                    rates = series.rates,
                    spikeMask = series.spikeMask,
                    cols = 24,
                    rows = rows,
                    measured = series.measured,
                    heightScale = heightScale,
                )
            }
            val labelColor = if (series.measured) {
                ramp[labelColumns.peakSpeed.index]
            } else {
                softEstimateColor.copy(alpha = 0.80f)
            }

            Column(
                modifier = Modifier.widthIn(min = 38.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = deltaText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = labelColor,
                    maxLines = 1,
                )
                if (!series.measured) {
                    Text(
                        text = "est.",
                        style = MaterialTheme.typography.labelSmall,
                        color = softEstimateColor.copy(alpha = 0.68f),
                        maxLines = 1,
                    )
                }
            }
        }

        if (showTimeLabels) {
            val axisColor = mutedColor.copy(alpha = 0.65f)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(end = 46.dp),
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

/**
 * Shared growth chart used by Bars/Line styles and World Most-read.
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
    chartHeight: Dp = 48.dp,
    showTimeLabels: Boolean = true,
) {
    if (series.cumulative.size < 2 || series.rates.size < 2) return
    if (!series.delta.isFinite() || series.delta < 1f) return
    if (style == ChartStyle.DOTS) {
        DetailedDotMatrixChart(
            series = series,
            unit = unit,
            startLabel = startLabel,
            midLabel = midLabel,
            endLabel = endLabel,
            rows = if (showTimeLabels) 10 else 7,
            chartHeight = if (showTimeLabels) 52.dp else chartHeight,
            heightScale = 1f,
            showTimeLabels = showTimeLabels,
            estimateAccent = color,
            modifier = modifier,
        )
        return
    }
    val deltaText = remember(series.delta, series.cumulative.lastOrNull()) {
        val d = series.delta
        when {
            d >= 1f -> "+${formatCompactCount(d.toDouble())}"
            d > 0f -> "+${"%.1f".format(d)}"
            else -> "+${formatCompactCount(series.cumulative.last().toDouble())}"
        }
    }
    val estimateDim = if (series.measured) 1f else 0.48f
    val drawColor = color.copy(alpha = color.alpha * estimateDim)
    val spikeColor = MaterialTheme.colorScheme.error.copy(alpha = estimateDim)
    val axisColor = drawColor.copy(alpha = 0.55f)

    Column(
        modifier.semantics {
            contentDescription = buildString {
                append("$unit growth, $deltaText, $startLabel to $endLabel")
                if (!series.measured) append(", estimated")
            }
        },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(chartHeight),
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
                if (!series.measured) {
                    Text(
                        "est.",
                        style = MaterialTheme.typography.labelSmall,
                        color = drawColor.copy(alpha = 0.65f),
                        maxLines = 1,
                    )
                } else if (showTimeLabels && series.spikeCount > 0) {
                    Text(
                        "${series.spikeCount} spike${if (series.spikeCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = spikeColor.copy(alpha = 0.9f),
                        maxLines = 1,
                    )
                }
            }
        }
        if (showTimeLabels) {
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
