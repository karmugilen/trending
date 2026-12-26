package app.karmugil.trending.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.GrowthSeries
import app.karmugil.trending.logic.MIN_ESTIMATE_CHART_GAIN
import app.karmugil.trending.logic.MergedRepoMeta
import app.karmugil.trending.logic.PeriodGainKind
import app.karmugil.trending.logic.PeriodGainResult
import app.karmugil.trending.logic.SpeedLevel
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.TimedScore
import app.karmugil.trending.logic.buildDotChartColumns
import app.karmugil.trending.logic.buildPeriodDotColumns
import app.karmugil.trending.logic.computePeriodGain
import app.karmugil.trending.logic.estimateHeightScale
import app.karmugil.trending.logic.estimateHueLevel
import app.karmugil.trending.logic.formatCompactCount
import app.karmugil.trending.logic.isGithubStory
import app.karmugil.trending.logic.repoDisplayCreatedAt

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
 * Uses the exact same [computePeriodGain] function as the Top-5 overview so a
 * card and its overview row always agree on the gain for the selected period.
 * Recorded snapshot stretches render in the bright fixed speed ramp while
 * unrecorded stretches render softer in a fixed cool-to-warm hue.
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
    repoMeta: MergedRepoMeta? = null,
    periodSec: Long = 86_400L,
    samples: List<TimedScore> = emptyList(),
    read: Boolean = false,
) {
    if (style == ChartStyle.OFF) return
    val github = remember(story.id) { isGithubStory(story) }
    val rows = if (compact) 7 else 10
    val chartHeight = if (compact) 32.dp else if (style == ChartStyle.DOTS) 56.dp else 48.dp

    val periodGain = remember(
        story.id, story.score, story.extra, story.t, story.createdAt,
        repoMeta, samples, nowSec / 60, periodSec,
    ) {
        computePeriodGain(
            story = story,
            periodSec = periodSec,
            nowSec = nowSec,
            samples = samples,
            repoMeta = repoMeta,
        )
    }

    if (!periodGain.hasChart || (!allowEstimate && !periodGain.measured)) {
        if (github) {
            NoHistoryDotPlaceholder(
                rows = rows,
                chartHeight = chartHeight,
                read = read,
                modifier = modifier,
            )
        }
        return
    }

    val minGain = if (github) 1.0 else MIN_ESTIMATE_CHART_GAIN
    val effectiveGain = periodGain.gain ?: return
    val heightScale = remember(periodGain.kind, periodGain.measured, effectiveGain, maxListGain, rows, minGain) {
        when {
            periodGain.kind == PeriodGainKind.FULL_SNAPSHOTS -> 1f
            periodGain.measured -> estimateHeightScale(effectiveGain, maxListGain, rows, minGain = 1.0)
            else -> estimateHeightScale(effectiveGain, maxListGain, rows, minGain = minGain)
        }
    }
    if (!periodGain.measured && heightScale <= 0f) {
        if (github) {
            NoHistoryDotPlaceholder(
                rows = rows,
                chartHeight = chartHeight,
                read = read,
                modifier = modifier,
            )
        }
        return
    }

    val estimateHue = remember(effectiveGain, maxListGain, minGain) {
        estimateHueLevel(effectiveGain, maxListGain, minGain)
    }
    val unit = if (github) "stars" else "points"
    val startLabel = remember(story.id, story.t, story.createdAt, repoMeta, hours, clampToWindow, nowSec / 60) {
        sparkTimeStartLabel(story, repoMeta, hours, nowSec, clampToWindow)
    }
    val midLabel = remember(story.id, story.t, story.createdAt, repoMeta, hours, clampToWindow, nowSec / 60) {
        sparkTimeMidLabel(story, repoMeta, hours, nowSec, clampToWindow)
    }

    if (style == ChartStyle.DOTS) {
        DetailedPeriodDotChart(
            periodGain = periodGain,
            storyId = story.id,
            unit = unit,
            startLabel = startLabel,
            midLabel = midLabel,
            endLabel = "now",
            rows = rows,
            chartHeight = chartHeight,
            heightScale = heightScale.coerceAtLeast(3f / 7f),
            showTimeLabels = !compact,
            estimateHue = estimateHue,
            read = read,
            modifier = modifier,
        )
    } else {
        val series = remember(periodGain) { periodGainToGrowthSeries(periodGain) }
        GrowthSparkChart(
            series = series,
            style = style,
            unit = unit,
            startLabel = startLabel,
            midLabel = midLabel,
            endLabel = "now",
            color = color,
            trackColor = trackColor,
            chartHeight = chartHeight,
            showTimeLabels = !compact,
            estimateHue = estimateHue,
            read = read,
            spanLabel = periodGain.spanLabel,
            modifier = modifier,
        )
    }
}

private fun periodGainToGrowthSeries(result: PeriodGainResult): GrowthSeries {
    val pts = result.deltaPoints
    if (pts.size < 2) return GrowthSeries.EMPTY
    val cumulative = pts.map { it.score.toFloat().coerceAtLeast(0f) }
    val rates = List(cumulative.size) { i ->
        if (i == 0) 0f else (cumulative[i] - cumulative[i - 1]).coerceAtLeast(0f)
    }
    val maxRate = rates.maxOrNull() ?: 0f
    val spikes = rates.map { maxRate > 0f && it >= maxRate * 0.85f && result.measured }
    return GrowthSeries(
        cumulative = cumulative,
        rates = rates,
        spikeMask = spikes,
        delta = (result.gain ?: 0.0).toFloat().coerceAtLeast(0f),
        measured = result.measured,
    )
}

/**
 * Full-width dot-matrix card chart driven directly by [PeriodGainResult].
 * Unrecorded stretches draw softer in [estimateHue], recorded stretches brighter.
 * Geometry is cached via [drawWithCache]; reveal / morph read Animatables in draw.
 */
@Composable
internal fun DetailedPeriodDotChart(
    periodGain: PeriodGainResult,
    storyId: String,
    unit: String,
    startLabel: String,
    midLabel: String,
    endLabel: String,
    rows: Int,
    chartHeight: Dp,
    heightScale: Float,
    showTimeLabels: Boolean,
    estimateHue: SpeedLevel = SpeedLevel.SLOW,
    read: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isLight = colors.background.luminance() > 0.5f
    val ramp = remember(isLight) { speedRampColors(isLight) }
    val estColor = ramp[estimateHue.index]
    val readMul = if (read) 0.60f else 1f
    val mutedColor = colors.onSurfaceVariant
    val unlitColor = colors.onSurfaceVariant
    val reduceMotion = LocalReduceMotion.current
    val scrolling = LocalFeedScrolling.current
    val reveal = rememberChartRevealProgress(
        storyId = storyId,
        reduceMotion = reduceMotion,
        forceFinished = scrolling,
        durationMs = 350,
    )
    val morph = rememberChartMorphProgress(
        key = Triple(periodGain.gain, heightScale, periodGain.kind),
        reduceMotion = reduceMotion,
        durationMs = 200,
    )

    val gainVal = periodGain.gain ?: 0.0
    val deltaText = remember(gainVal) { "+${formatCompactCount(gainVal)}" }
    val subLabel = remember(periodGain.spanLabel, periodGain.measured) {
        when {
            !periodGain.spanLabel.isNullOrEmpty() -> "in ${periodGain.spanLabel}"
            !periodGain.measured -> "est."
            else -> null
        }
    }
    val a11yDescription = remember(unit, periodGain, startLabel, endLabel) {
        buildString {
            append("$unit growth, ${periodGain.formatGainLabel()}, $startLabel to $endLabel")
            if (!periodGain.measured && periodGain.spanLabel == null) append(", estimated")
        }
    }

    val unlitLevels = remember { DotLevels(2) }
    val softLevels = remember { DotLevels(4) }
    val speedLevelsDraw = remember { Array(4) { DotLevels(4) } }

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
                val grid = remember(periodGain, cols, rows, heightScale) {
                    buildPeriodDotColumns(
                        result = periodGain,
                        cols = cols,
                        rows = rows,
                        heightScale = heightScale,
                    )
                }

                Box(
                    Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            if (grid.isEmpty) {
                                return@drawWithCache onDrawBehind { }
                            }
                            val padX = 1.dp.toPx()
                            val padY = 1.dp.toPx()
                            val geo = buildStoryDotGeometry(
                                heights = grid.heights,
                                speedLevels = grid.speedLevels,
                                measured = grid.measured,
                                peakSpeed = grid.peakSpeed.index,
                                rows = rows,
                                width = size.width,
                                height = size.height,
                                padX = padX,
                                padY = padY,
                                colMeasured = grid.colMeasured,
                            )
                            val tipMin = 1.9.dp.toPx()
                            onDrawBehind {
                                val progress = reveal.value
                                val morphT = morph.value.coerceIn(0f, 1f)
                                val heightMul = 0.82f + 0.18f * morphT
                                flushRevealedBatch(
                                    levels = unlitLevels,
                                    batch = geo.unlit,
                                    progress = 1f,
                                    totalCols = geo.cols,
                                    colHeights = geo.heights,
                                    color = unlitColor,
                                    alpha = { (if (isLight) 0.11f else 0.10f) * readMul },
                                    width = { geo.dotDiam * 0.68f },
                                )
                                flushRevealedBatch(
                                    levels = softLevels,
                                    batch = geo.muted,
                                    progress = progress,
                                    totalCols = geo.cols,
                                    colHeights = geo.heights,
                                    color = estColor,
                                    alpha = { ((if (isLight) 0.36f else 0.34f) + 0.34f * it) * readMul * (0.75f + 0.25f * morphT) },
                                    width = { geo.dotDiam * (0.74f + 0.18f * it) * heightMul },
                                )
                                for (s in 0 until 4) {
                                    flushRevealedBatch(
                                        levels = speedLevelsDraw[s],
                                        batch = geo.speed[s],
                                        progress = progress,
                                        totalCols = geo.cols,
                                        colHeights = geo.heights,
                                        color = ramp[s],
                                        alpha = { (0.42f + 0.56f * it) * readMul * (0.75f + 0.25f * morphT) },
                                        width = { geo.dotDiam * (0.78f + 0.22f * it) * heightMul },
                                    )
                                }
                                val tip = geo.tip
                                if (tip != null && columnRevealFrac(progress, tip.col, geo.cols) >= 0.98f) {
                                    val tipMeasured = tip.speedIndex < 4
                                    val spd = tip.speedIndex % 4
                                    val tipColor = if (tipMeasured) ramp[spd] else estColor
                                    val pop = tipPopScale(progress)
                                    val baseR = (geo.dotDiam * (if (tipMeasured) 0.78f else 0.70f))
                                        .coerceAtLeast(tipMin)
                                    drawCircle(
                                        color = tipColor.copy(alpha = (if (tipMeasured) 1f else 0.84f) * readMul),
                                        radius = baseR * pop,
                                        center = tip.center,
                                    )
                                }
                            }
                        },
                )
            }

            val peakForLabel = remember(periodGain, rows, heightScale) {
                buildPeriodDotColumns(periodGain, cols = 24, rows = rows, heightScale = heightScale)
                    .peakSpeed.index
            }
            val labelColor = if (periodGain.measured) {
                ramp[peakForLabel].copy(alpha = readMul)
            } else {
                estColor.copy(alpha = 0.90f * readMul)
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
                if (subLabel != null) {
                    Text(
                        text = subLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (periodGain.spanLabel != null) {
                            mutedColor.copy(alpha = 0.82f * readMul)
                        } else {
                            estColor.copy(alpha = 0.72f * readMul)
                        },
                        maxLines = 1,
                    )
                }
            }
        }

        if (showTimeLabels) {
            val axisColor = mutedColor.copy(alpha = 0.65f * readMul)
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

/** Faint dot-matrix placeholder for GitHub repos with no snapshots, period gain, or creation date yet. */
@Composable
internal fun NoHistoryDotPlaceholder(
    rows: Int,
    chartHeight: Dp,
    read: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isLight = colors.background.luminance() > 0.5f
    val unlitColor = colors.onSurfaceVariant
    val levels = remember { DotLevels(2) }
    val alphaMul = if (read) 0.65f else 1f

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight)
            .semantics { contentDescription = "No star history yet" },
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
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val padX = 1.dp.toPx()
                        val padY = 1.dp.toPx()
                        val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                        val chartH = (size.height - padY * 2f).coerceAtLeast(1f)
                        val cellW = chartW / cols
                        val cellH = chartH / rows
                        val step = minOf(cellW, cellH)
                        val dotDiam = (step * 0.62f).coerceIn(1.6.dp.toPx(), 3.6.dp.toPx())
                        val batch = CachedDotBatch(cols * rows)
                        for (c in 0 until cols) {
                            val cx = padX + (c + 0.5f) * cellW
                            for (r in 0 until rows) {
                                val cy = size.height - padY - (r + 0.5f) * cellH
                                batch.add(if (r == 0) 0.6f else 0.2f, cx, cy, c, r)
                            }
                        }
                        onDrawBehind {
                            levels.clear()
                            for (i in 0 until batch.count) {
                                levels.add(batch.brights[i], batch.xs[i], batch.ys[i])
                            }
                            levels.flush(
                                this,
                                unlitColor,
                                { ((if (isLight) 0.10f else 0.09f) + if (it > 0.4f) 0.09f else 0f) * alphaMul },
                                { dotDiam * 0.68f },
                            )
                        }
                    },
            )
        }
        Text(
            text = "no history yet",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant.copy(alpha = if (read) 0.48f else 0.70f),
            maxLines = 1,
        )
    }
}

/**
 * Full-width detailed coloured dot-matrix chart.
 * Builds lit-dot geometry once per (series, width, theme) via [drawWithCache];
 * reveal / tip-pop read [Animatable] values only in the draw phase.
 */
@Composable
internal fun DetailedDotMatrixChart(
    series: GrowthSeries,
    storyId: String,
    unit: String,
    startLabel: String,
    midLabel: String,
    endLabel: String,
    rows: Int,
    chartHeight: Dp,
    heightScale: Float,
    showTimeLabels: Boolean,
    estimateHue: SpeedLevel = SpeedLevel.SLOW,
    read: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isLight = colors.background.luminance() > 0.5f
    val ramp = remember(isLight) { speedRampColors(isLight) }
    val estColor = ramp[estimateHue.index]
    val readMul = if (read) 0.60f else 1f
    val mutedColor = colors.onSurfaceVariant
    val unlitColor = colors.onSurfaceVariant
    val reduceMotion = LocalReduceMotion.current
    val scrolling = LocalFeedScrolling.current
    val reveal = rememberChartRevealProgress(
        storyId = storyId,
        reduceMotion = reduceMotion,
        forceFinished = scrolling,
        durationMs = 350,
    )
    val morph = rememberChartMorphProgress(
        key = Triple(series.delta, heightScale, series.measured),
        reduceMotion = reduceMotion,
        durationMs = 200,
    )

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

    val unlitLevels = remember { DotLevels(2) }
    val speedLevels = remember { Array(4) { DotLevels(4) } }
    val mutedLevels = remember { DotLevels(4) }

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

                Box(
                    Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            if (grid.isEmpty) {
                                return@drawWithCache onDrawBehind { }
                            }
                            val padX = 1.dp.toPx()
                            val padY = 1.dp.toPx()
                            val geo = buildStoryDotGeometry(
                                heights = grid.heights,
                                speedLevels = grid.speedLevels,
                                measured = grid.measured,
                                peakSpeed = grid.peakSpeed.index,
                                rows = rows,
                                width = size.width,
                                height = size.height,
                                padX = padX,
                                padY = padY,
                            )
                            val tipMin = 1.9.dp.toPx()
                            val tipMinMeasured = 2.2.dp.toPx()
                            onDrawBehind {
                                val progress = reveal.value
                                val morphT = morph.value.coerceIn(0f, 1f)
                                val heightMul = 0.82f + 0.18f * morphT
                                // Unlit background always full (cheap; already cached).
                                flushRevealedBatch(
                                    levels = unlitLevels,
                                    batch = geo.unlit,
                                    progress = 1f,
                                    totalCols = geo.cols,
                                    colHeights = geo.heights,
                                    color = unlitColor,
                                    alpha = { (if (isLight) 0.11f else 0.10f) * readMul },
                                    width = { geo.dotDiam * 0.68f },
                                )
                                if (!geo.measured) {
                                    flushRevealedBatch(
                                        levels = mutedLevels,
                                        batch = geo.muted,
                                        progress = progress,
                                        totalCols = geo.cols,
                                        colHeights = geo.heights,
                                        color = estColor,
                                        alpha = { ((if (isLight) 0.38f else 0.36f) + 0.36f * it) * readMul * (0.75f + 0.25f * morphT) },
                                        width = { geo.dotDiam * (0.76f + 0.18f * it) * heightMul },
                                    )
                                } else {
                                    for (s in 0 until 4) {
                                        flushRevealedBatch(
                                            levels = speedLevels[s],
                                            batch = geo.speed[s],
                                            progress = progress,
                                            totalCols = geo.cols,
                                            colHeights = geo.heights,
                                            color = ramp[s],
                                            alpha = { (0.42f + 0.56f * it) * readMul * (0.75f + 0.25f * morphT) },
                                            width = { geo.dotDiam * (0.78f + 0.22f * it) * heightMul },
                                        )
                                    }
                                }
                                val tip = geo.tip
                                if (tip != null && columnRevealFrac(progress, tip.col, geo.cols) >= 0.98f) {
                                    val pop = tipPopScale(progress)
                                    val tipColor = if (geo.measured) {
                                        ramp[tip.speedIndex].copy(alpha = readMul)
                                    } else {
                                        estColor.copy(alpha = 0.84f * readMul)
                                    }
                                    val baseR = if (geo.measured) {
                                        (geo.dotDiam * 0.78f).coerceAtLeast(tipMinMeasured)
                                    } else {
                                        (geo.dotDiam * 0.70f).coerceAtLeast(tipMin)
                                    }
                                    drawCircle(
                                        color = tipColor,
                                        radius = baseR * pop,
                                        center = tip.center,
                                    )
                                }
                            }
                        },
                )
            }

            val peakForLabel = remember(series, rows, heightScale) {
                buildDotChartColumns(
                    cumulative = series.cumulative,
                    rates = series.rates,
                    spikeMask = series.spikeMask,
                    cols = 24,
                    rows = rows,
                    measured = series.measured,
                    heightScale = heightScale,
                ).peakSpeed.index
            }
            val labelColor = if (series.measured) {
                ramp[peakForLabel].copy(alpha = readMul)
            } else {
                estColor.copy(alpha = 0.90f * readMul)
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
                        color = estColor.copy(alpha = 0.72f * readMul),
                        maxLines = 1,
                    )
                }
            }
        }

        if (showTimeLabels) {
            val axisColor = mutedColor.copy(alpha = 0.65f * readMul)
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
    estimateHue: SpeedLevel = SpeedLevel.SLOW,
    read: Boolean = false,
    spanLabel: String? = null,
) {
    if (series.cumulative.size < 2 || series.rates.size < 2) return
    if (!series.delta.isFinite() || series.delta < 1f) return
    if (style == ChartStyle.DOTS) {
        DetailedDotMatrixChart(
            series = series,
            storyId = "spark:${unit}:${series.delta}:${series.cumulative.size}",
            unit = unit,
            startLabel = startLabel,
            midLabel = midLabel,
            endLabel = endLabel,
            rows = if (showTimeLabels) 10 else 7,
            chartHeight = if (showTimeLabels) 52.dp else chartHeight,
            heightScale = 1f,
            showTimeLabels = showTimeLabels,
            estimateHue = estimateHue,
            read = read,
            modifier = modifier,
        )
        return
    }
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val ramp = remember(isLight) { speedRampColors(isLight) }
    val deltaText = remember(series.delta, series.cumulative.lastOrNull()) {
        val d = series.delta
        when {
            d >= 1f -> "+${formatCompactCount(d.toDouble())}"
            d > 0f -> "+${"%.1f".format(d)}"
            else -> "+${formatCompactCount(series.cumulative.last().toDouble())}"
        }
    }
    val readMul = if (read) 0.60f else 1f
    val estimateDim = (if (series.measured) 1f else 0.72f) * readMul
    val baseColor = if (series.measured) ramp[SpeedLevel.FAST.index] else ramp[estimateHue.index]
    val drawColor = baseColor.copy(alpha = estimateDim)
    val spikeColor = ramp[SpeedLevel.BURST.index].copy(alpha = estimateDim)
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f * readMul)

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
                if (!spanLabel.isNullOrEmpty()) {
                    Text(
                        "in $spanLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f * readMul),
                        maxLines = 1,
                    )
                } else if (!series.measured) {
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
    repoMeta: MergedRepoMeta?,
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
    if (isGithubStory(story)) {
        return when (hours) {
            24 -> "month"
            6 -> "week"
            else -> "today"
        }
    }
    val created = repoDisplayCreatedAt(story, repoMeta)
    if (created != null && created > 0L) {
        return fmtAgoShort(created, nowSec)
    }
    return "start"
}

private fun sparkTimeMidLabel(
    story: Story,
    repoMeta: MergedRepoMeta?,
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
    if (isGithubStory(story)) {
        return when (hours) {
            24 -> "~2w"
            6 -> "~3d"
            else -> "~12h"
        }
    }
    val created = repoDisplayCreatedAt(story, repoMeta) ?: return ""
    if (created <= 0L) return ""
    val mid = created + ((nowSec - created) / 2).coerceAtLeast(0L)
    if (mid <= created || mid >= nowSec) return ""
    return fmtAgoShort(mid, nowSec)
}

private fun fmtAgoShort(t: Long, now: Long): String {
    val ago = TrendingCore.fmtAgo(t, now)
    return if (ago == "now") "just now" else ago
}
