package app.karmugil.trending.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.data.SnapshotStore
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.logic.Mode
import app.karmugil.trending.logic.MoverSeries
import app.karmugil.trending.logic.MoversAxisSpec
import app.karmugil.trending.logic.MoversOverTimeChart
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.TimedScore
import app.karmugil.trending.logic.buildRealMovers
import app.karmugil.trending.logic.collapsedMoversPreview
import app.karmugil.trending.logic.moversAxisSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Distinct hues for up to 20 movers — rank 0 is hottest. */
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

internal fun moverColor(index: Int): Color =
    MoverPalette[index.floorMod(MoverPalette.size)]

/** Title that follows the feed chip: Top, Rising, or New. */
internal fun moversChartTitle(mode: Mode): String = when (mode) {
    Mode.HOT -> "Top over time"
    Mode.RISING -> "Rising over time"
    Mode.NEW -> "New over time"
}

/**
 * Collapsible Movers section for the feed list.
 *
 * Collapsed by default to one slim line ("Movers · top title +171") with a chevron,
 * performing zero SnapshotStore database reads while collapsed. Only when expanded
 * does it load snapshots from disk and render the full [MoversChart].
 */
@Composable
internal fun MoversCollapsibleSection(
    stories: List<Story>,
    feedId: FeedId,
    mode: Mode,
    nowSec: Long,
    hours: Int,
    spikesCreatedWithin: Int,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    deltaMode: Boolean,
    onDeltaModeChange: (Boolean) -> Unit,
    selectedId: String?,
    onSelect: (MoverSeries) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spec = remember(feedId, mode, hours, spikesCreatedWithin) {
        moversAxisSpec(feedId, mode, hours, spikesCreatedWithin)
    }
    val windowSec = spec.windowSec

    if (!expanded) {
        val preview = remember(stories, mode, nowSec / 60, windowSec) {
            collapsedMoversPreview(
                stories = stories,
                mode = mode,
                nowSec = nowSec,
                windowSec = windowSec,
            )
        } ?: return
        val deltaText = remember(preview.delta) {
            "+${TrendingCore.fmtCompact(preview.delta)}"
        }
        CollapsedMoversRow(
            title = preview.title,
            deltaText = deltaText,
            expanded = false,
            onClick = { onExpandedChange(true) },
            modifier = modifier,
        )
        return
    }

    val context = LocalContext.current
    val samplesById by produceState(
        initialValue = emptyMap<String, List<TimedScore>>(),
        stories,
        nowSec / 60,
        windowSec,
    ) {
        val since = nowSec - windowSec
        val ids = stories.map { it.id }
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
    val chart = remember(stories, samplesById, nowSec / 60, windowSec, deltaMode, mode) {
        buildRealMovers(
            stories = stories,
            samplesById = samplesById,
            nowSec = nowSec,
            windowSec = windowSec,
            plotLimit = 5,
            deltaMode = deltaMode,
            mode = mode,
        )
    }
    if (chart.series.isEmpty()) return
    MoversChart(
        chart = chart,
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
    title: String?,
    deltaText: String?,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val description = buildString {
        append("Movers")
        if (!title.isNullOrEmpty()) {
            append(", ")
            append(title)
            if (!deltaText.isNullOrEmpty()) {
                append(" ")
                append(deltaText)
            }
        }
        append(if (expanded) ", collapse" else ", expand")
    }
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = description },
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerLow,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                AppIcons.TrendingUp,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(15.dp),
            )
            Text(
                "Movers",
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
                if (!deltaText.isNullOrEmpty()) {
                    Text(
                        deltaText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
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

/**
 * Multi-series wall-clock overview: score (or change) over a shared window,
 * one legend row per post, tap jumps to that post.
 */
@Composable
fun MoversChart(
    chart: MoversOverTimeChart,
    selectedId: String?,
    onSelect: (MoverSeries) -> Unit,
    deltaMode: Boolean,
    onDeltaModeChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    axisSpec: MoversAxisSpec? = null,
    onCollapse: (() -> Unit)? = null,
) {
    if (chart.series.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val series = chart.series.take(5)
    val windowLabel = remember(axisSpec, chart.windowStart, chart.windowEnd) {
        axisSpec?.windowSubtitle ?: windowSubtitle(chart.windowStart, chart.windowEnd)
    }
    val axis = remember(axisSpec, chart.windowStart, chart.windowEnd) {
        axisSpec?.let { Triple(it.startLabel, it.midLabel, it.endLabel) }
            ?: axisLabels(chart.windowStart, chart.windowEnd)
    }
    val anyEstimated = series.any { !it.measured }
    val fillSeries = series.firstOrNull { it.id == selectedId } ?: series.firstOrNull()
    val peakLabel = remember(series, deltaMode) { peakLabel(series, deltaMode) }
    val subtitle = if (peakLabel != null) "$windowLabel · $peakLabel" else windowLabel
    val title = axisSpec?.title ?: moversChartTitle(chart.mode)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription =
                    "$title, ${series.size} series, $subtitle"
            },
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    IconButton(onClick = onCollapse, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Collapse movers",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp).rotate(180f),
                        )
                    }
                }
            }

            val x0 = chart.windowStart.toFloat()
            val x1 = chart.windowEnd.toFloat().coerceAtLeast(x0 + 1f)
            val yBounds = remember(series, deltaMode) { yBounds(series, deltaMode) }
            val yMin = yBounds.first
            val yMax = yBounds.second

            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(168.dp)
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
                                    val lx = padX +
                                        xFrac(p.t.toFloat(), x0, x1) * chartW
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

                fun yOf(v: Double): Float =
                    padTop + chartH * (1f - yFrac(v, yMin, ySpan))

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
                    drawLine(
                        color = grid,
                        start = Offset(padX, y),
                        end = Offset(size.width - padX, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                if (yMin <= 0.0 && yMax >= 0.0) {
                    val y = yOf(0.0)
                    if (y.isFinite()) {
                        drawLine(
                            color = colors.onSurface.copy(alpha = 0.22f),
                            start = Offset(padX, y),
                            end = Offset(size.width - padX, y),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                }

                // Rate bars stay in a short band so the lines stay readable.
                fillSeries?.takeIf {
                    it.rates.isNotEmpty() && it.rates.size == it.points.size
                }?.let { s ->
                    val c = moverColor(s.colorIndex)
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
                    val c = moverColor(s.colorIndex)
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
                    val c = moverColor(s.colorIndex)
                    val focused = s.id == focusedId
                    val alpha = if (focused) 1f else 0.78f
                    val strokeW = if (focused) 2.8.dp.toPx() else 1.8.dp.toPx()
                    val dash = if (s.measured) {
                        null
                    } else {
                        PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))
                    }
                    drawPath(
                        linePath(s),
                        color = c.copy(alpha = alpha),
                        style = Stroke(
                            width = strokeW,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = dash,
                        ),
                    )
                    val last = s.points.lastOrNull { it.score.isFinite() } ?: continue
                    val center = Offset(xOf(last.t), yOf(last.score))
                    if (!center.x.isFinite() || !center.y.isFinite()) continue
                    if (focused) {
                        drawCircle(
                            color = colors.surfaceContainerLow,
                            radius = 5.dp.toPx(),
                            center = center,
                        )
                    }
                    drawCircle(
                        color = c.copy(alpha = alpha),
                        radius = if (focused) 3.4.dp.toPx() else 2.4.dp.toPx(),
                        center = center,
                    )
                }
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

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                series.forEach { s ->
                    MoverTimeRow(
                        series = s,
                        selected = s.id == (selectedId ?: fillSeries?.id),
                        onClick = { onSelect(s) },
                    )
                }
            }

            if (anyEstimated) {
                Text(
                    "Dashed lines are estimated",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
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

@Composable
private fun MoverTimeRow(
    series: MoverSeries,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val swatch = moverColor(series.colorIndex)
    val colors = MaterialTheme.colorScheme
    val deltaLabel = signedCompact(series.delta)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .background(if (selected) swatch.copy(alpha = 0.14f) else Color.Transparent)
            .semantics {
                contentDescription = buildString {
                    append(series.title)
                    append(", ")
                    append(deltaLabel)
                    if (!series.measured) append(", estimated")
                }
            }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .width(if (selected) 4.dp else 8.dp)
                .height(if (selected) 18.dp else 8.dp)
                .background(swatch, if (selected) RoundedCornerShape(2.dp) else CircleShape),
        )
        Text(
            series.title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!series.measured) {
            Text(
                "est.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
        Text(
            deltaLabel,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = swatch,
            maxLines = 1,
        )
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
    val text = TrendingCore.fmtCompact(peak)
    return if (deltaMode && peak >= 0.0) "peak +$text" else "peak $text"
}

private fun signedCompact(delta: Double): String {
    val value = if (delta.isFinite()) delta else 0.0
    val text = TrendingCore.fmtCompact(kotlin.math.abs(value))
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

/** Fraction across the window. Non-finite inputs draw at the start. */
private fun xFrac(t: Float, x0: Float, x1: Float): Float {
    val span = x1 - x0
    if (!t.isFinite() || !span.isFinite() || span == 0f) return 0f
    val frac = (t - x0) / span
    return if (frac.isFinite()) frac.coerceIn(0f, 1f) else 0f
}

/** Fraction up the plot. Non-finite scores sit on the baseline. */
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
