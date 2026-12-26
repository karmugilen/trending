package app.karmugil.trending.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.karmugil.trending.data.SnapshotStore
import app.karmugil.trending.logic.ChartStyle
import app.karmugil.trending.logic.CollapsedMoverBar
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.MergedRepoMeta
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.MoverSeries
import app.karmugil.trending.logic.MoversAxisSpec
import app.karmugil.trending.logic.MoversDotFlags
import app.karmugil.trending.logic.MoversOverTimeChart
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.TimedScore
import app.karmugil.trending.logic.buildTopOverview
import app.karmugil.trending.logic.collapsedMoversBars
import app.karmugil.trending.logic.composeMoversDotGrid
import app.karmugil.trending.logic.formatCompactCount
import app.karmugil.trending.logic.formatPoints
import app.karmugil.trending.logic.moversAxisSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Distinct hues for up to 20 movers — rank 0 is hottest (dark/black themes). */
internal val MoverPalette: List<Color> = listOf(
    Color(0xFFE53935), // red
    Color(0xFFFB8C00), // orange
    Color(0xFFFDD835), // yellow
    Color(0xFF43A047), // green
    Color(0xFF00ACC1), // cyan
    Color(0xFF1E88E5), // blue
    Color(0xFF5E35B1), // deep purple
    Color(0xFFD81B60), // pink
    Color(0xFF6D4C41), // brown
    Color(0xFF546E7A), // blue grey
    Color(0xFF8E24AA), // purple
    Color(0xFF00897B), // teal
    Color(0xFF3949AB), // indigo
    Color(0xFFC0CA33), // lime
    Color(0xFFF4511E), // deep orange
    Color(0xFF039BE5), // light blue
    Color(0xFF7CB342), // light green
    Color(0xFFEC407A), // light pink
    Color(0xFF26A69A), // teal 2
    Color(0xFF7E57C2), // purple 2
)

/** Darker saturated variants for yellow/lime/cyan so dots stay crisp on white backgrounds. */
private val MoverPaletteLight: List<Color> = listOf(
    Color(0xFFC62828), // deep red
    Color(0xFFE65100), // deep orange
    Color(0xFFB28704), // dark gold (replaces pale yellow on white)
    Color(0xFF2E7D32), // forest green
    Color(0xFF00838F), // deep cyan
    Color(0xFF1565C0), // deep blue
    Color(0xFF4527A0), // deep purple
    Color(0xFFAD1457), // deep pink
    Color(0xFF5D4037), // brown
    Color(0xFF455A64), // blue grey
    Color(0xFF6A1B9A), // purple
    Color(0xFF00695C), // teal
    Color(0xFF283593), // indigo
    Color(0xFF689F38), // dark lime
    Color(0xFFD84315), // deep orange
    Color(0xFF0277BD), // ocean blue
    Color(0xFF558B2F), // olive green
    Color(0xFFC2185B), // magenta
    Color(0xFF00796B), // teal 2
    Color(0xFF512DA8), // purple 2
)

internal fun moverColor(index: Int, isLight: Boolean = false): Color {
    val palette = if (isLight) MoverPaletteLight else MoverPalette
    return palette[index.floorMod(palette.size)]
}

/** Title that follows the feed chip: Top, Rising, New, or Spikes. */
internal fun moversChartTitle(mode: Mode): String = when (mode) {
    Mode.HOT -> "Top over time"
    Mode.RISING -> "Rising over time"
    Mode.NEW -> "New over time"
    Mode.SPIKES -> "Spikes over time"
}

/**
 * Collapsible Top-5 overview section for the feed list.
 *
 * Always shows the EXACT first 5 stories of [stories] in the same order (#1-#5).
 * Collapsed shows a short coloured dotted strip + #1 title & value with zero
 * SnapshotStore reads. Expanded loads snapshots for those top 5 from disk and
 * draws all five coloured curves simultaneously.
 */
@Composable
internal fun MoversCollapsibleSection(
    stories: List<Story>,
    feedId: FeedId,
    mode: Mode,
    nowSec: Long,
    hours: Int,
    spikesCreatedWithin: Int,
    chartStyle: ChartStyle,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    deltaMode: Boolean,
    onDeltaModeChange: (Boolean) -> Unit,
    selectedId: String?,
    onSelect: (MoverSeries) -> Unit,
    modifier: Modifier = Modifier,
    repoMetaById: Map<String, MergedRepoMeta> = emptyMap(),
    samplesById: Map<String, List<TimedScore>>? = null,
) {
    val topStories = remember(stories) { stories.distinctBy { it.id }.take(5) }
    if (topStories.isEmpty()) return

    val spec = remember(feedId, mode, hours, spikesCreatedWithin, topStories.size) {
        moversAxisSpec(feedId, mode, hours, spikesCreatedWithin, count = topStories.size)
    }
    val windowSec = spec.windowSec

    if (!expanded) {
        val effectiveSamples = samplesById ?: emptyMap()
        val collapsedChart = remember(topStories, feedId, mode, nowSec / 60, windowSec, deltaMode, repoMetaById, effectiveSamples) {
            buildTopOverview(
                stories = topStories,
                feedId = feedId,
                samplesById = effectiveSamples,
                nowSec = nowSec,
                windowSec = windowSec,
                deltaMode = deltaMode,
                mode = mode,
                repoMetaById = repoMetaById,
                plotLimit = 5,
            )
        }
        val top = collapsedChart.series.firstOrNull() ?: return
        val bars = remember(collapsedChart.series, deltaMode) {
            collapsedMoversBars(collapsedChart.series, maxDots = 5, deltaMode = deltaMode)
        }
        val metricText = remember(top, deltaMode) { primaryMetricLabel(top, deltaMode) }
        CollapsedMoversRow(
            heading = spec.title,
            title = top.title.trim(),
            metricText = metricText,
            bars = bars,
            expanded = false,
            onClick = { onExpandedChange(true) },
            modifier = modifier,
        )
        return
    }

    val context = LocalContext.current
    val loadedSamples by produceState(
        initialValue = emptyMap<String, List<TimedScore>>(),
        samplesById,
        topStories,
        nowSec / 60,
        windowSec,
    ) {
        if (samplesById != null) {
            value = samplesById
            return@produceState
        }
        val since = (nowSec - windowSec - 86_400L).coerceAtLeast(0L)
        val ids = topStories.flatMap { s ->
            buildList {
                add(s.id)
                repoMetaById[s.id]?.aliasIds?.let { addAll(it) }
            }
        }
        value = withContext(Dispatchers.IO) {
            try {
                SnapshotStore.get(context).samplesForIds(ids, since).mapValues { (_, samples) ->
                    samples.map { TimedScore(it.t, it.score) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }
    val effectiveSamples = samplesById ?: loadedSamples
    val chart = remember(topStories, feedId, effectiveSamples, nowSec / 60, windowSec, deltaMode, mode, repoMetaById) {
        buildTopOverview(
            stories = topStories,
            feedId = feedId,
            samplesById = effectiveSamples,
            nowSec = nowSec,
            windowSec = windowSec,
            deltaMode = deltaMode,
            mode = mode,
            repoMetaById = repoMetaById,
            plotLimit = 5,
        )
    }
    if (chart.series.isEmpty()) return
    MoversChart(
        chart = chart,
        chartStyle = chartStyle,
        selectedId = selectedId,
        onSelect = onSelect,
        deltaMode = deltaMode,
        onDeltaModeChange = onDeltaModeChange,
        axisSpec = spec,
        onCollapse = { onExpandedChange(false) },
        modifier = modifier,
    )
}

@Composable
private fun CollapsedMoversRow(
    heading: String,
    title: String?,
    metricText: String?,
    bars: List<CollapsedMoverBar>,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isLight = colors.background.luminance() > 0.5f
    val description = buildString {
        append(heading)
        if (!title.isNullOrEmpty()) {
            append(", number 1 ")
            append(title)
            if (!metricText.isNullOrEmpty()) {
                append(" ")
                append(metricText)
            }
        }
        append(if (expanded) ", collapse" else ", expand")
    }
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .semantics { contentDescription = description },
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerLow,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (bars.isNotEmpty()) {
                CollapsedMoversDotStrip(bars = bars, isLight = isLight)
            } else {
                Icon(
                    AppIcons.TrendingUp,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                heading,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
            )
            if (!title.isNullOrEmpty()) {
                Text(
                    "·",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    title,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!metricText.isNullOrEmpty()) {
                    Text(
                        metricText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = moverColor(0, isLight),
                        maxLines = 1,
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(if (expanded) 180f else 0f),
            )
        }
    }
}

/** Tiny stacked coloured dotted bars (one row per top mover, sized by gain). */
@Composable
private fun CollapsedMoversDotStrip(
    bars: List<CollapsedMoverBar>,
    isLight: Boolean,
) {
    val unlit = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)
    val rowCount = bars.size.coerceIn(1, 5)
    val maxDots = bars.firstOrNull()?.maxDots ?: 5
    Canvas(Modifier.width(26.dp).height(20.dp)) {
        val cellW = size.width / maxDots
        val cellH = size.height / rowCount
        val r = (minOf(cellW, cellH) * 0.36f).coerceIn(1.2.dp.toPx(), 2.2.dp.toPx())
        for (row in 0 until rowCount) {
            val bar = bars[row]
            val c = moverColor(bar.colorIndex, isLight)
            val cy = (row + 0.5f) * cellH
            for (d in 0 until maxDots) {
                val cx = (d + 0.5f) * cellW
                drawCircle(
                    color = if (d < bar.litDots) c else unlit,
                    radius = if (d < bar.litDots) r else r * 0.65f,
                    center = Offset(cx, cy),
                )
            }
        }
    }
}

/**
 * Multi-series wall-clock overview:
 * - In [ChartStyle.DOTS], renders one coloured dot matrix (~150dp tall) where the
 *   selected curve is brightest with a dotted fill underneath.
 * - In [ChartStyle.BARS] / [ChartStyle.LINE], keeps the classic line overview.
 */
@Composable
fun MoversChart(
    chart: MoversOverTimeChart,
    selectedId: String?,
    onSelect: (MoverSeries) -> Unit,
    deltaMode: Boolean,
    onDeltaModeChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    chartStyle: ChartStyle = ChartStyle.DOTS,
    axisSpec: MoversAxisSpec? = null,
    onCollapse: (() -> Unit)? = null,
) {
    if (chart.series.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val isLight = colors.background.luminance() > 0.5f
    val series = chart.series.take(5)
    val windowLabel = remember(axisSpec, chart.windowStart, chart.windowEnd) {
        axisSpec?.windowSubtitle ?: windowSubtitle(chart.windowStart, chart.windowEnd)
    }
    val axis = remember(axisSpec, chart.windowStart, chart.windowEnd) {
        axisSpec?.let { Triple(it.startLabel, it.midLabel, it.endLabel) }
            ?: axisLabels(chart.windowStart, chart.windowEnd)
    }
    val anyEstimated = series.any { !it.measured || it.segmentMeasured.any { m -> !m } }
    val fillSeries = series.firstOrNull { it.id == selectedId } ?: series.firstOrNull()
    val peakLabel = remember(series, deltaMode) { peakLabel(series, deltaMode) }
    val subtitle = if (peakLabel != null) "$windowLabel · $peakLabel" else windowLabel
    val title = axisSpec?.title ?: moversChartTitle(chart.mode)
    val topMetric = series.firstOrNull()?.let { primaryMetricLabel(it, deltaMode) }.orEmpty()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = buildString {
                    append("$title, ${series.size} stories, top $topMetric, $windowLabel")
                    if (anyEstimated) append(", includes estimated stretches")
                }
            },
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ModeToggle(deltaMode = deltaMode, onDeltaModeChange = onDeltaModeChange)
                if (onCollapse != null) {
                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Collapse movers",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp).rotate(180f),
                        )
                    }
                }
            }

            if (chartStyle == ChartStyle.DOTS) {
                MoversDotMatrixCanvas(
                    series = series,
                    selectedId = fillSeries?.id,
                    windowStart = chart.windowStart,
                    windowEnd = chart.windowEnd,
                    deltaMode = deltaMode,
                    isLight = isLight,
                    onSelect = onSelect,
                )
            } else {
                MoversClassicLineCanvas(
                    series = series,
                    fillSeries = fillSeries,
                    windowStart = chart.windowStart,
                    windowEnd = chart.windowEnd,
                    deltaMode = deltaMode,
                    isLight = isLight,
                    onSelect = onSelect,
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(axis.first, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                if (axis.second.isNotEmpty()) {
                    Text(axis.second, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                Text(axis.third, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                series.forEach { s ->
                    MoverTimeRow(
                        series = s,
                        selected = s.id == (selectedId ?: fillSeries?.id),
                        deltaMode = deltaMode,
                        isLight = isLight,
                        onClick = { onSelect(s) },
                    )
                }
            }

            if (anyEstimated) {
                Text(
                    if (chartStyle == ChartStyle.DOTS) "Softer curves are estimated" else "Dashed lines are estimated",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Coloured dot-matrix Movers canvas (~150dp tall, full width).
 * Geometry is cached per (grid, size); reveal / selection morph / tip pulse
 * read [Animatable] values only while drawing.
 */
@Composable
private fun MoversDotMatrixCanvas(
    series: List<MoverSeries>,
    selectedId: String?,
    windowStart: Long,
    windowEnd: Long,
    deltaMode: Boolean,
    isLight: Boolean,
    onSelect: (MoverSeries) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val overviewKey = "movers:" + series.joinToString(",") { it.id }
    val reveal = rememberChartRevealProgress(
        storyId = overviewKey,
        reduceMotion = reduceMotion,
        durationMs = 350,
        staggerMs = 0,
    )
    val selectMorph = rememberChartMorphProgress(
        key = selectedId,
        reduceMotion = reduceMotion,
        durationMs = 200,
    )
    val modeMorph = rememberChartMorphProgress(
        key = deltaMode,
        reduceMotion = reduceMotion,
        durationMs = 200,
    )
    // Three soft tip pulses after reveal or selection change, then idle (no frames).
    val tipPulse = rememberTipPulse(
        triggerKey = selectedId to overviewKey,
        reduceMotion = reduceMotion,
        cycles = 3,
    )

    val unlitLevels = remember { DotLevels(2) }
    val fillLevels = remember { DotLevels(3) }
    val dimLevels = remember { Array(5) { DotLevels(2) } }
    val selLevels = remember { DotLevels(2) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp),
    ) {
        val pitchDp = 5.0f
        val cols = (maxWidth.value / pitchDp).toInt().coerceIn(28, 76)
        val rows = (maxHeight.value / pitchDp).toInt().coerceIn(20, 32)
        val grid = remember(series, selectedId, windowStart, windowEnd, cols, rows, deltaMode) {
            composeMoversDotGrid(
                series = series,
                selectedId = selectedId,
                windowStart = windowStart,
                windowEnd = windowEnd,
                cols = cols,
                rows = rows,
                deltaMode = deltaMode,
            )
        }
        val selectedSeries = series.firstOrNull { it.id == selectedId } ?: series.first()
        val colHeights = remember(grid) {
            IntArray(grid.cols.coerceAtLeast(1)) { rows }
        }

        val x0 = windowStart.toFloat()
        val x1 = windowEnd.toFloat().coerceAtLeast(x0 + 1f)
        val yMin = grid.yMin
        val ySpan = (grid.yMax - grid.yMin).finiteSpan()

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(series, x0, x1, yMin, ySpan) {
                    detectTapGestures { offset ->
                        val padX = 4.dp.toPx()
                        val padY = 4.dp.toPx()
                        val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                        val chartH = (size.height - padY * 2f).coerceAtLeast(1f)
                        var best: MoverSeries? = null
                        var bestDist = Float.MAX_VALUE
                        for (s in series) {
                            for (p in s.points) {
                                if (!p.score.isFinite()) continue
                                val lx = padX + xFrac(p.t.toFloat(), x0, x1) * chartW
                                val ly = padY + chartH * (1f - yFrac(p.score, yMin, ySpan))
                                val dx = offset.x - lx
                                val dy = offset.y - ly
                                val d = dx * dx + dy * dy
                                if (d < bestDist) {
                                    bestDist = d
                                    best = s
                                }
                            }
                        }
                        best?.let(onSelect)
                    }
                }
                .drawWithCache {
                    if (grid.isEmpty) {
                        return@drawWithCache onDrawBehind { }
                    }
                    val padX = 4.dp.toPx()
                    val padY = 4.dp.toPx()
                    val geo = buildMoversDotGeometry(
                        colorIndex = grid.colorIndex,
                        flags = grid.flags,
                        endpoints = grid.endpoints,
                        cols = grid.cols,
                        rows = grid.rows,
                        selectedId = selectedId,
                        selectedColorIndex = selectedSeries.colorIndex,
                        width = size.width,
                        height = size.height,
                        padX = padX,
                        padY = padY,
                    )
                    val tipHalo = 2.4.dp.toPx()
                    val tipCore = 1.9.dp.toPx()
                    val selHalo = 3.2.dp.toPx()
                    val selCore = 2.4.dp.toPx()
                    val heights = if (colHeights.size == geo.cols) colHeights else IntArray(geo.cols) { rows }
                    onDrawBehind {
                        val progress = reveal.value
                        val selectT = selectMorph.value.coerceIn(0f, 1f)
                        val modeT = modeMorph.value.coerceIn(0f, 1f)
                        val brightMul = 0.55f + 0.45f * selectT
                        val heightMul = 0.82f + 0.18f * modeT
                        // Rank stagger: lower colorIndex (hotter rank) leads the reveal slightly.
                        val staggerLead = 0.08f

                        flushRevealedBatch(
                            levels = unlitLevels,
                            batch = geo.unlit,
                            progress = 1f,
                            totalCols = geo.cols,
                            colHeights = heights,
                            color = colors.onSurfaceVariant,
                            alpha = { if (isLight) 0.09f else 0.08f },
                            width = { geo.dotDiam * 0.55f },
                        )

                        val fillMul = (if (selectedSeries.measured) 1f else 0.72f) * brightMul
                        flushRevealedBatch(
                            levels = fillLevels,
                            batch = geo.fill,
                            progress = progress,
                            totalCols = geo.cols,
                            colHeights = heights,
                            color = moverColor(geo.fillColorIndex, isLight),
                            alpha = { ((if (isLight) 0.14f else 0.12f) + 0.22f * it) * fillMul },
                            width = { geo.dotDiam * (0.56f + 0.14f * it) * heightMul },
                        )

                        for (slot in 0 until 5) {
                            if (geo.curves[slot].count == 0) continue
                            val rankDelay = (slot * staggerLead).coerceAtMost(0.32f)
                            val slotProgress = ((progress - rankDelay) / (1f - rankDelay).coerceAtLeast(0.01f))
                                .coerceIn(0f, 1f)
                            flushRevealedBatch(
                                levels = dimLevels[slot],
                                batch = geo.curves[slot],
                                progress = slotProgress,
                                totalCols = geo.cols,
                                colHeights = heights,
                                color = moverColor(geo.curveColorIndex[slot].takeIf { it >= 0 } ?: slot, isLight),
                                alpha = { (if (it > 0.5f) 0.86f else 0.62f) * (0.7f + 0.3f * brightMul) },
                                width = { (if (it > 0.5f) geo.dotDiam * 0.86f else geo.dotDiam * 0.76f) * heightMul },
                            )
                        }

                        flushRevealedBatch(
                            levels = selLevels,
                            batch = geo.selectedCurve,
                            progress = progress,
                            totalCols = geo.cols,
                            colHeights = heights,
                            color = moverColor(geo.selectedColorIndex, isLight),
                            alpha = { (if (it > 0.5f) 1.0f else 0.82f) * brightMul },
                            width = { (if (it > 0.5f) geo.dotDiam * 1.05f else geo.dotDiam * 0.94f) * heightMul },
                        )

                        val pop = tipPopScale(progress)
                        val pulse = tipPulseScale(tipPulse.value)
                        for (ep in geo.endpoints) {
                            if (columnRevealFrac(progress, ep.col, geo.cols) < 0.98f) continue
                            val c = moverColor(ep.speedIndex, isLight)
                            drawCircle(
                                color = colors.surfaceContainerLow,
                                radius = (geo.dotDiam * 0.76f).coerceAtLeast(tipHalo) * pop,
                                center = ep.center,
                            )
                            drawCircle(
                                color = c.copy(alpha = 0.90f),
                                radius = (geo.dotDiam * 0.58f).coerceAtLeast(tipCore) * pop,
                                center = ep.center,
                            )
                        }
                        for (ep in geo.selectedEndpoints) {
                            if (columnRevealFrac(progress, ep.col, geo.cols) < 0.98f) continue
                            val c = moverColor(ep.speedIndex, isLight)
                            drawCircle(
                                color = colors.surfaceContainerLow,
                                radius = (geo.dotDiam * 0.98f).coerceAtLeast(selHalo) * pop * pulse,
                                center = ep.center,
                            )
                            drawCircle(
                                color = c,
                                radius = (geo.dotDiam * 0.74f).coerceAtLeast(selCore) * pop * pulse,
                                center = ep.center,
                            )
                        }
                    }
                },
        )
    }
}

/** Classic Bars / Line Movers drawing preserved when chart style is Bars or Line. */
@Composable
private fun MoversClassicLineCanvas(
    series: List<MoverSeries>,
    fillSeries: MoverSeries?,
    windowStart: Long,
    windowEnd: Long,
    deltaMode: Boolean,
    isLight: Boolean,
    onSelect: (MoverSeries) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val x0 = windowStart.toFloat()
    val x1 = windowEnd.toFloat().coerceAtLeast(x0 + 1f)
    val yBounds = remember(series, deltaMode) { yBounds(series, deltaMode) }
    val yMin = yBounds.first
    val yMax = yBounds.second

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(152.dp)
            .pointerInput(series, x0, x1, yMin, yMax) {
                detectTapGestures { offset ->
                    val padX = 8.dp.toPx()
                    val padTop = 10.dp.toPx()
                    val padBottom = 8.dp.toPx()
                    val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                    val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
                    val ySpan = (yMax - yMin).finiteSpan()
                    var best: MoverSeries? = null
                    var bestDist = Float.MAX_VALUE
                    for (s in series) {
                        for (p in s.points) {
                            if (!p.score.isFinite()) continue
                            val lx = padX + xFrac(p.t.toFloat(), x0, x1) * chartW
                            val ly = padTop + chartH * (1f - yFrac(p.score, yMin, ySpan))
                            val dx = offset.x - lx
                            val dy = offset.y - ly
                            val d = dx * dx + dy * dy
                            if (d < bestDist) {
                                bestDist = d
                                best = s
                            }
                        }
                    }
                    best?.let(onSelect)
                }
            },
    ) {
        val padX = 8.dp.toPx()
        val padTop = 10.dp.toPx()
        val padBottom = 8.dp.toPx()
        val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
        val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
        val ySpan = (yMax - yMin).finiteSpan()
        val plotBottom = size.height - padBottom

        fun xOf(t: Long): Float = padX + xFrac(t.toFloat(), x0, x1) * chartW
        fun yOf(v: Double): Float = padTop + chartH * (1f - yFrac(v, yMin, ySpan))

        fun linePath(s: MoverSeries): Path = Path().apply {
            var started = false
            for (p in s.points) {
                if (!p.score.isFinite()) continue
                val x = xOf(p.t)
                val y = yOf(p.score)
                if (!x.isFinite() || !y.isFinite()) continue
                if (!started) {
                    moveTo(x, y)
                    started = true
                } else {
                    lineTo(x, y)
                }
            }
        }

        val grid = colors.onSurface.copy(alpha = 0.08f)
        for (frac in listOf(0.25f, 0.5f, 0.75f)) {
            val y = padTop + chartH * (1f - frac)
            drawLine(color = grid, start = Offset(padX, y), end = Offset(size.width - padX, y), strokeWidth = 1.dp.toPx())
        }
        if (yMin <= 0.0 && yMax >= 0.0) {
            val y = yOf(0.0)
            if (y.isFinite()) {
                drawLine(color = colors.onSurface.copy(alpha = 0.22f), start = Offset(padX, y), end = Offset(size.width - padX, y), strokeWidth = 1.dp.toPx())
            }
        }

        fillSeries?.takeIf { it.rates.isNotEmpty() && it.rates.size == it.points.size }?.let { s ->
            val c = moverColor(s.colorIndex, isLight)
            val rates = s.rates
            val spikes = s.spikeMask
            val n = s.points.size
            val maxRate = (rates.maxOfOrNull { if (it.isFinite()) it else 0f } ?: 1f)
                .let { if (it.isFinite() && it > 1e-6f) it else 1f }
            val gap = (chartW / n) * 0.28f
            val barW = ((chartW / n) - gap).coerceAtLeast(1.6.dp.toPx())
            val bandTop = padTop + chartH * 0.62f
            val bandH = (plotBottom - bandTop).coerceAtLeast(1f)
            rates.forEachIndexed { i, rate ->
                if (!rate.isFinite() || rate <= 0f) return@forEachIndexed
                val isSpike = spikes.getOrElse(i) { false }
                val frac = (rate / maxRate).let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
                val heightFrac = if (isSpike) frac else frac * 0.7f
                val barH = (bandH * heightFrac).coerceAtLeast(1.dp.toPx())
                val top = plotBottom - barH
                val left = xOf(s.points[i].t) - barW / 2f
                if (!left.isFinite() || !top.isFinite()) return@forEachIndexed
                drawRoundRect(
                    color = c.copy(alpha = if (isSpike) 0.42f else 0.16f),
                    topLeft = Offset(left, top),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                )
            }
        }

        fillSeries?.takeIf { it.points.count { p -> p.score.isFinite() } >= 2 }?.let { s ->
            val c = moverColor(s.colorIndex, isLight)
            val line = linePath(s)
            val first = s.points.firstOrNull { it.score.isFinite() } ?: return@let
            val last = s.points.lastOrNull { it.score.isFinite() } ?: return@let
            val fill = Path().apply {
                addPath(line)
                lineTo(xOf(last.t), plotBottom)
                lineTo(xOf(first.t), plotBottom)
                close()
            }
            drawPath(
                fill,
                brush = Brush.verticalGradient(
                    colors = listOf(c.copy(alpha = 0.20f), c.copy(alpha = 0.02f)),
                    startY = padTop,
                    endY = size.height,
                ),
            )
        }

        val focusedId = fillSeries?.id
        val ordered = series.sortedBy { it.id == focusedId }
        for (s in ordered) {
            if (s.points.count { it.score.isFinite() } < 2) continue
            val c = moverColor(s.colorIndex, isLight)
            val focused = s.id == focusedId
            val alpha = if (focused) 1f else 0.78f
            val strokeW = if (focused) 2.8.dp.toPx() else 1.8.dp.toPx()
            val dash = if (s.measured) null else PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))
            drawPath(
                linePath(s),
                color = c.copy(alpha = alpha),
                style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash),
            )
            val last = s.points.lastOrNull { it.score.isFinite() } ?: continue
            val center = Offset(xOf(last.t), yOf(last.score))
            if (!center.x.isFinite() || !center.y.isFinite()) continue
            if (focused) {
                drawCircle(color = colors.surfaceContainerLow, radius = 5.dp.toPx(), center = center)
            }
            drawCircle(color = c.copy(alpha = alpha), radius = if (focused) 3.4.dp.toPx() else 2.4.dp.toPx(), center = center)
        }
    }
}

@Composable
private fun ModeToggle(
    deltaMode: Boolean,
    onDeltaModeChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.72f))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ModeChip(
            label = "Change",
            selected = deltaMode,
            onClick = { onDeltaModeChange(true) },
        )
        ModeChip(
            label = "Score",
            selected = !deltaMode,
            onClick = { onDeltaModeChange(false) },
        )
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .background(if (selected) colors.secondaryContainer else Color.Transparent)
            .semantics { contentDescription = if (selected) "$label, selected" else label }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        maxLines = 1,
    )
}

/** Tight legend row numbered #1-#5 matching the list below, with colour swatch and honest metrics. */
@Composable
private fun MoverTimeRow(
    series: MoverSeries,
    selected: Boolean,
    deltaMode: Boolean,
    isLight: Boolean,
    onClick: () -> Unit,
) {
    val swatch = moverColor(series.colorIndex, isLight)
    val colors = MaterialTheme.colorScheme
    val primary = primaryMetricLabel(series, deltaMode)
    val secondary = secondaryMetricLabel(series, deltaMode)
    val showEst = !series.measured && series.hasGain && series.gainSpanLabel == null
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .background(if (selected) swatch.copy(alpha = 0.14f) else Color.Transparent)
            .semantics {
                contentDescription = buildString {
                    append("Number ${series.rank}, ${series.title}")
                    if (primary.isNotEmpty()) append(", $primary")
                    if (!secondary.isNullOrEmpty()) append(", $secondary")
                    if (showEst) append(", estimated")
                }
            }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "#${series.rank}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = swatch,
            maxLines = 1,
            modifier = Modifier.width(20.dp),
        )
        Canvas(Modifier.width(16.dp).height(6.dp)) {
            val r = if (selected) 2.2.dp.toPx() else 1.7.dp.toPx()
            val cy = size.height / 2f
            val step = size.width / 3f
            for (i in 0 until 3) {
                val alpha = if (selected) 1f else if (i == 1) 0.9f else 0.55f
                drawCircle(swatch.copy(alpha = alpha), r, Offset((i + 0.5f) * step, cy))
            }
        }
        Text(
            series.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (showEst) {
            Text(
                "est.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (!secondary.isNullOrEmpty()) {
            Text(
                secondary,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Text(
            primary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = swatch,
            maxLines = 1,
        )
    }
}

private fun gainLabel(series: MoverSeries): String {
    val base = signedCompact(series.delta)
    return if (!series.gainSpanLabel.isNullOrEmpty()) "$base in ${series.gainSpanLabel}" else base
}

private fun primaryMetricLabel(series: MoverSeries, deltaMode: Boolean): String = if (series.isGithub) {
    when {
        !series.hasGain -> "${formatCompactCount(series.currentScore)}★"
        deltaMode -> gainLabel(series)
        else -> "${formatCompactCount(series.currentScore)}★"
    }
} else {
    if (deltaMode) gainLabel(series) else formatPoints(series.currentScore)
}

private fun secondaryMetricLabel(series: MoverSeries, deltaMode: Boolean): String? = if (series.isGithub) {
    when {
        !series.hasGain -> null
        deltaMode && series.currentScore >= 1.0 -> "${formatCompactCount(series.currentScore)}★"
        !deltaMode && series.delta >= 1.0 -> gainLabel(series)
        else -> null
    }
} else {
    when {
        !deltaMode && series.delta >= 1.0 -> gainLabel(series)
        deltaMode && series.currentScore >= 1.0 -> formatPoints(series.currentScore)
        else -> null
    }
}

private fun peakLabel(series: List<MoverSeries>, deltaMode: Boolean): String? {
    var peak = Double.NEGATIVE_INFINITY
    for (s in series) {
        for (p in s.points) {
            if (p.score.isFinite() && p.score > peak) peak = p.score
        }
    }
    if (!peak.isFinite()) return null
    val text = formatCompactCount(peak)
    return if (deltaMode && peak >= 0.0) "peak +$text" else "peak $text"
}

private fun signedCompact(delta: Double): String {
    val value = if (delta.isFinite()) delta else 0.0
    val text = formatCompactCount(kotlin.math.abs(value))
    return when {
        value > 0.0 -> "+$text"
        value < 0.0 -> "-$text"
        else -> text
    }
}

private fun yBounds(series: List<MoverSeries>, deltaMode: Boolean): Pair<Double, Double> {
    var lo = Double.POSITIVE_INFINITY
    var hi = Double.NEGATIVE_INFINITY
    for (s in series) {
        for (p in s.points) {
            if (!p.score.isFinite()) continue
            if (p.score < lo) lo = p.score
            if (p.score > hi) hi = p.score
        }
    }
    if (deltaMode) {
        if (0.0 < lo) lo = 0.0
        if (0.0 > hi) hi = 0.0
    }
    if (!lo.isFinite() || !hi.isFinite()) return 0.0 to 1.0
    return lo to (lo + (hi - lo).finiteSpan())
}

private fun xFrac(t: Float, x0: Float, x1: Float): Float {
    val span = x1 - x0
    if (!t.isFinite() || !span.isFinite() || span == 0f) return 0f
    val frac = (t - x0) / span
    return if (frac.isFinite()) frac.coerceIn(0f, 1f) else 0f
}

private fun yFrac(v: Double, yMin: Double, ySpan: Double): Float {
    if (!v.isFinite() || !yMin.isFinite() || !ySpan.isFinite() || ySpan == 0.0) return 0f
    val frac = ((v - yMin) / ySpan).toFloat()
    return if (frac.isFinite()) frac.coerceIn(0f, 1f) else 0f
}

private fun Double.finiteSpan(): Double = if (isFinite() && this > 1e-6) this else 1.0

private fun windowSubtitle(windowStart: Long, windowEnd: Long): String {
    val span = (windowEnd - windowStart).coerceAtLeast(0L)
    return when (span) {
        3_600L -> "1h → now"
        21_600L -> "6h → now"
        43_200L -> "12h → now"
        86_400L -> "24h → now"
        else -> "past → now"
    }
}

private fun axisLabels(windowStart: Long, windowEnd: Long): Triple<String, String, String> {
    val span = (windowEnd - windowStart).coerceAtLeast(0L)
    return when (span) {
        3_600L -> Triple("1h", "30m", "now")
        21_600L -> Triple("6h", "3h", "now")
        43_200L -> Triple("12h", "6h", "now")
        86_400L -> Triple("24h", "12h", "now")
        else -> Triple("start", "", "now")
    }
}

private fun Int.floorMod(m: Int): Int {
    val r = this % m
    return if (r >= 0) r else r + m
}
