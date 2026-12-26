package app.karmugil.trending.logic

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure dot-matrix chart math for detailed story-card charts and the
 * multi-series Movers dot overview.
 *
 * Pure JVM (no Android/Compose) so every edge case is unit-tested in `DotChartMathTest`.
 */

/** Minimum gain needed to draw an estimated chart on a card (hides 1-2 pt noise). */
const val MIN_ESTIMATE_CHART_GAIN = 3.0

/** 4-step cool-to-warm growth speed ramp. */
enum class SpeedLevel(val index: Int) {
    SLOW(0),
    MEDIUM(1),
    FAST(2),
    BURST(3),
}

/**
 * Precomputed column layout for a single story's dot-matrix chart.
 * Uses primitive arrays so Canvas drawing allocates nothing per dot.
 */
class DotChartColumns(
    /** Lit dot count per column, in `0..rows`. */
    val heights: IntArray,
    /** Speed colour index per column, in `0..3` ([SpeedLevel.index]). */
    val speedLevels: IntArray,
    /** Highest speed colour present across columns (used to colour the `+gain` label). */
    val peakSpeed: SpeedLevel,
    /** True when derived from real recorded snapshots; false for muted estimates. */
    val measured: Boolean,
) {
    val size: Int get() = heights.size
    val isEmpty: Boolean get() = heights.isEmpty()

    companion object {
        val EMPTY = DotChartColumns(IntArray(0), IntArray(0), SpeedLevel.SLOW, measured = false)
    }
}

/**
 * Scale factor in `[minRowFrac, 1f]` for an estimated story's chart height
 * relative to the largest gain in the visible list (square-root scale).
 * Returns `0f` when [storyGain] is below [MIN_ESTIMATE_CHART_GAIN] (no chart).
 */
fun estimateHeightScale(
    storyGain: Double,
    maxListGain: Double,
    rows: Int = 7,
): Float {
    if (!storyGain.isFinite() || storyGain < MIN_ESTIMATE_CHART_GAIN) return 0f
    val safeRows = rows.coerceAtLeast(1)
    val minFrac = 1f / safeRows
    if (!maxListGain.isFinite() || maxListGain <= 0.0) return 1f
    val ratio = (storyGain / maxListGain).coerceIn(0.0, 1.0)
    return sqrt(ratio).toFloat().coerceIn(minFrac, 1f)
}

/** Gain proxy used to scale estimated card charts across a visible feed list. */
fun storyDisplayGain(story: Story): Double {
    val raw = if (hasPeriodStarGain(story)) story.extra else story.score
    return if (raw.isFinite() && raw > 0.0) raw else 0.0
}

/** Largest gain across [stories] for relative estimate height scaling. */
fun maxListGainForEstimates(stories: List<Story>): Double {
    var best = 0.0
    for (story in stories) {
        val g = storyDisplayGain(story)
        if (g > best) best = g
    }
    return best
}

/**
 * True when [StoryGrowthSpark] will render a chart (and therefore display `+gain`
 * beside the chart). Used by repo cards so the gain is not duplicated in the meta line.
 */
fun willShowGrowthChart(
    story: Story,
    style: ChartStyle,
    allowEstimate: Boolean,
    nowSec: Long,
    maxListGain: Double,
    compact: Boolean,
): Boolean {
    if (style == ChartStyle.OFF) return false
    val series = growthSeries(story, nowSec, allowEstimate)
    if (series.cumulative.size < 2 || !series.delta.isFinite() || series.delta < 1f) return false
    val rows = if (compact) 7 else 10
    if (!series.measured && estimateHeightScale(storyDisplayGain(story), maxListGain, rows) <= 0f) {
        return false
    }
    return true
}

/**
 * Bucket or linearly interpolate [cumulative] / [rates] / [spikeMask] into [cols]
 * columns of [rows] dots each.
 *
 * - More points than columns: buckets evenly, taking end-of-bucket cumulative value,
 *   peak rate in the bucket, and any recorded spike.
 * - Fewer points than columns: piecewise linear interpolation between real points;
 *   NEVER invents bursts between samples.
 * - Non-finite values are sanitized to safe finite values.
 * - Estimates (`measured == false`) stay at [SpeedLevel.SLOW] (single muted colour)
 *   and scale their max height by [heightScale].
 */
fun buildDotChartColumns(
    cumulative: List<Float>,
    rates: List<Float>,
    spikeMask: List<Boolean>,
    cols: Int,
    rows: Int,
    measured: Boolean,
    heightScale: Float = 1f,
): DotChartColumns {
    if (cols <= 0 || rows <= 0 || cumulative.size < 2) return DotChartColumns.EMPTY
    val safeScale = if (heightScale.isFinite()) heightScale.coerceIn(0f, 1f) else 0f
    if (safeScale <= 0f) return DotChartColumns.EMPTY

    val n = cumulative.size
    val cleanCum = FloatArray(n) { i ->
        val v = cumulative[i]
        if (v.isFinite()) v.coerceAtLeast(0f) else 0f
    }
    val cleanRates = FloatArray(n) { i ->
        val raw = rates.getOrElse(i) {
            if (i == 0) 0f else (cleanCum[i] - cleanCum[i - 1]).coerceAtLeast(0f)
        }
        if (raw.isFinite() && raw > 0f) raw else 0f
    }
    val cleanSpikes = BooleanArray(n) { i ->
        measured && spikeMask.getOrElse(i) { false }
    }

    val colCum = FloatArray(cols)
    val colRate = FloatArray(cols)
    val colBurst = BooleanArray(cols)

    if (n > cols) {
        // Bucket: more points than columns.
        for (c in 0 until cols) {
            val lo = (c * n) / cols
            val hi = (((c + 1) * n) / cols).coerceIn(lo + 1, n)
            colCum[c] = cleanCum[hi - 1]
            var peakR = 0f
            var anyBurst = false
            for (j in lo until hi) {
                if (cleanRates[j] > peakR) peakR = cleanRates[j]
                if (cleanSpikes[j]) anyBurst = true
            }
            colRate[c] = peakR
            colBurst[c] = anyBurst
        }
    } else if (n == cols) {
        for (c in 0 until cols) {
            colCum[c] = cleanCum[c]
            colRate[c] = cleanRates[c]
            colBurst[c] = cleanSpikes[c]
        }
    } else {
        // Interpolate: fewer points than columns. Piecewise linear — never invents bursts.
        val denom = (cols - 1).coerceAtLeast(1).toFloat()
        for (c in 0 until cols) {
            val pos = (c / denom) * (n - 1)
            val lo = pos.toInt().coerceIn(0, n - 1)
            val hi = (lo + 1).coerceAtMost(n - 1)
            val frac = (pos - lo).coerceIn(0f, 1f)
            colCum[c] = cleanCum[lo] + (cleanCum[hi] - cleanCum[lo]) * frac

            // Segment rate between recorded points lo..hi (flat across interpolated columns).
            val segIdx = if (hi > lo) hi else lo
            val segRate = (cleanCum[hi] - cleanCum[lo]).coerceAtLeast(0f)
            colRate[c] = if (segRate > 0f) segRate else cleanRates[segIdx]

            // Only carry a real recorded burst if this column sits on a recorded burst interval
            // and the real series actually has ≥ 3 points with varying rates (never on a 2-point ramp).
            colBurst[c] = measured && n >= 3 && cleanSpikes[segIdx] && segRate > 0f
        }
    }

    // Map cumulative values to lit dot rows (0..rows), applying heightScale for estimates.
    var minVal = Float.POSITIVE_INFINITY
    var maxVal = Float.NEGATIVE_INFINITY
    for (v in colCum) {
        if (v < minVal) minVal = v
        if (v > maxVal) maxVal = v
    }
    val span = (maxVal - minVal).coerceAtLeast(0f)
    val effectiveMaxRows = (rows * safeScale).coerceAtLeast(1f)
    val heights = IntArray(cols)
    if (maxVal <= 0f) {
        heights.fill(0)
    } else if (span < 1e-4f) {
        // Flat positive series: draw a calm uniform row height proportional to scale.
        val flatH = ceil(effectiveMaxRows * 0.35f).toInt().coerceIn(1, rows)
        heights.fill(flatH)
    } else {
        // Normalize from 0 when series starts near 0, or relative to maxVal so tall
        // baselines still read cleanly while preserving real growth/drop shape.
        val floor = if (minVal <= maxVal * 0.15f) 0f else minVal * 0.85f
        val range = (maxVal - floor).coerceAtLeast(1e-4f)
        for (c in 0 until cols) {
            val frac = ((colCum[c] - floor) / range).coerceIn(0f, 1f)
            val lit = if (colCum[c] <= 0f) {
                0
            } else {
                (frac * effectiveMaxRows).roundToInt().coerceIn(1, rows)
            }
            heights[c] = lit
        }
    }

    // Assign speed colour levels (0..3). Estimates stay muted (SLOW=0).
    val speedLevels = IntArray(cols)
    var peakSpeed = SpeedLevel.SLOW
    if (measured) {
        var maxRate = 0f
        var minPosRate = Float.POSITIVE_INFINITY
        for (r in colRate) {
            if (r > maxRate) maxRate = r
            if (r > 0f && r < minPosRate) minPosRate = r
        }
        val hasRealRateVariation = maxRate > 0f && minPosRate.isFinite() && maxRate > minPosRate * 1.35f
        for (c in 0 until cols) {
            val r = colRate[c]
            val level = when {
                r <= 0f || maxRate <= 0f -> SpeedLevel.SLOW
                colBurst[c] && hasRealRateVariation -> SpeedLevel.BURST
                !hasRealRateVariation -> SpeedLevel.MEDIUM
                else -> {
                    val ratio = r / maxRate
                    when {
                        ratio >= 0.68f -> SpeedLevel.FAST
                        ratio >= 0.32f -> SpeedLevel.MEDIUM
                        else -> SpeedLevel.SLOW
                    }
                }
            }
            speedLevels[c] = level.index
            if (level.index > peakSpeed.index) peakSpeed = level
        }
    }

    return DotChartColumns(
        heights = heights,
        speedLevels = speedLevels,
        peakSpeed = peakSpeed,
        measured = measured,
    )
}

/** Bit flags stored in [MoversDotGrid.flags] for zero-allocation Canvas drawing. */
object MoversDotFlags {
    const val NONE: Byte = 0
    const val SELECTED: Byte = 1
    const val FILL: Byte = 2
    const val MEASURED: Byte = 4
    const val ENDPOINT: Byte = 8
}

/**
 * Flat grid representation of the multi-series Movers dot matrix.
 * Cell index is `row * cols + col` where `row = 0` is the bottom row and `row = rows - 1` is top.
 */
class MoversDotGrid(
    val cols: Int,
    val rows: Int,
    /** `-1` for unlit background grid dot, else `MoverSeries.colorIndex`. */
    val colorIndex: IntArray,
    /** Bitmask of [MoversDotFlags]. */
    val flags: ByteArray,
    val yMin: Double,
    val yMax: Double,
) {
    val isEmpty: Boolean get() = cols <= 0 || rows <= 0
}

/**
 * Project up to 5 [MoverSeries] onto one [cols] x [rows] dot grid.
 *
 * Overlap priority:
 * 1. Selected story curve wins over every other curve.
 * 2. Among non-selected curves, higher rank (lower [MoverSeries.colorIndex]) wins.
 * 3. Dotted fill sits under the selected story's curve without hiding other curves.
 * 4. Estimated (`!measured`) curves light only sparse columns (even columns + endpoint).
 */
fun composeMoversDotGrid(
    series: List<MoverSeries>,
    selectedId: String?,
    windowStart: Long,
    windowEnd: Long,
    cols: Int,
    rows: Int,
    deltaMode: Boolean,
): MoversDotGrid {
    if (cols <= 0 || rows <= 0 || series.isEmpty()) {
        return MoversDotGrid(0, 0, IntArray(0), ByteArray(0), 0.0, 1.0)
    }

    val clamped = series.take(5)
    var lo = Double.POSITIVE_INFINITY
    var hi = Double.NEGATIVE_INFINITY
    for (s in clamped) {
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
    if (!lo.isFinite() || !hi.isFinite()) {
        lo = 0.0
        hi = 1.0
    }
    val ySpan = (hi - lo).let { if (it.isFinite() && it > 1e-6) it else 1.0 }
    val yMax = lo + ySpan

    val size = cols * rows
    val colorIdx = IntArray(size) { -1 }
    val flags = ByteArray(size)

    val x0 = windowStart.toDouble()
    val xSpan = (windowEnd - windowStart).coerceAtLeast(1L).toDouble()

    fun sampleRowForSeries(s: MoverSeries): IntArray {
        val out = IntArray(cols) { -1 }
        val valid = s.points.filter { it.score.isFinite() }
        if (valid.isEmpty()) return out
        if (valid.size == 1) {
            val fracX = ((valid[0].t - x0) / xSpan).coerceIn(0.0, 1.0)
            val c = (fracX * (cols - 1)).roundToInt().coerceIn(0, cols - 1)
            val fracY = ((valid[0].score - lo) / ySpan).coerceIn(0.0, 1.0)
            out[c] = (fracY * (rows - 1)).roundToInt().coerceIn(0, rows - 1)
            return out
        }
        val firstT = valid.first().t.toDouble()
        val lastT = valid.last().t.toDouble()
        var seg = 0
        for (c in 0 until cols) {
            val colT = if (cols == 1) x0 else x0 + xSpan * c / (cols - 1)
            if (colT < firstT - xSpan / cols || colT > lastT + xSpan / cols) continue
            val clampedT = colT.coerceIn(firstT, lastT)
            while (seg < valid.size - 2 && valid[seg + 1].t < clampedT) {
                seg++
            }
            val p0 = valid[seg]
            val p1 = valid[seg + 1]
            val dt = (p1.t - p0.t).toDouble()
            val score = if (dt <= 0.0) {
                p1.score
            } else {
                val f = ((clampedT - p0.t) / dt).coerceIn(0.0, 1.0)
                p0.score + (p1.score - p0.score) * f
            }
            val fracY = ((score - lo) / ySpan).coerceIn(0.0, 1.0)
            out[c] = (fracY * (rows - 1)).roundToInt().coerceIn(0, rows - 1)
        }
        return out
    }

    val chosenSelected = clamped.firstOrNull { it.id == selectedId } ?: clamped.first()
    val rowsBySeries = clamped.associateWith { sampleRowForSeries(it) }

    // 1) Paint dotted fill under the selected curve first (so curves paint cleanly on top).
    val selRows = rowsBySeries[chosenSelected]!!
    val selBaseFlag = (
        MoversDotFlags.SELECTED.toInt() or
            MoversDotFlags.FILL.toInt() or
            (if (chosenSelected.measured) MoversDotFlags.MEASURED.toInt() else 0)
        ).toByte()
    for (c in 0 until cols) {
        val topR = selRows[c]
        if (topR <= 0) continue
        // Sparse checkerboard fill under estimated selected curves; gentle fill under measured.
        for (r in 0 until topR) {
            if (!chosenSelected.measured && (c + r) % 2 != 0) continue
            val idx = r * cols + c
            colorIdx[idx] = chosenSelected.colorIndex
            flags[idx] = selBaseFlag
        }
    }

    fun paintCurve(s: MoverSeries, isSelected: Boolean) {
        val curveRows = rowsBySeries[s] ?: return
        var lastCol = -1
        for (c in cols - 1 downTo 0) {
            if (curveRows[c] >= 0) {
                lastCol = c
                break
            }
        }
        if (lastCol < 0) return

        val baseBits = (if (isSelected) MoversDotFlags.SELECTED.toInt() else 0) or
            (if (s.measured) MoversDotFlags.MEASURED.toInt() else 0)

        var prevR = -1
        for (c in 0 until cols) {
            val r = curveRows[c]
            if (r < 0) continue
            val isEnd = c == lastCol
            // Unmeasured curves are drawn sparser (every 2nd column + endpoint).
            if (!s.measured && !isEnd && c % 2 != 0) {
                prevR = r
                continue
            }
            val bit = (baseBits or (if (isEnd) MoversDotFlags.ENDPOINT.toInt() else 0)).toByte()
            val idx = r * cols + c
            colorIdx[idx] = s.colorIndex
            flags[idx] = bit

            // Connect steep vertical jumps on measured curves so lines look continuous in dots.
            if (s.measured && prevR >= 0 && abs(r - prevR) > 1) {
                val step = if (r > prevR) 1 else -1
                var mid = prevR + step
                while (mid != r) {
                    val midIdx = mid * cols + c
                    colorIdx[midIdx] = s.colorIndex
                    flags[midIdx] = baseBits.toByte()
                    mid += step
                }
            }
            prevR = r
        }
    }

    // 2) Paint non-selected curves from lowest rank to highest rank (so higher rank wins overlaps).
    val nonSelected = clamped
        .filter { it.id != chosenSelected.id }
        .sortedByDescending { it.colorIndex }
    for (s in nonSelected) {
        paintCurve(s, isSelected = false)
    }

    // 3) Paint selected curve last so it ALWAYS wins every overlap.
    paintCurve(chosenSelected, isSelected = true)

    return MoversDotGrid(
        cols = cols,
        rows = rows,
        colorIndex = colorIdx,
        flags = flags,
        yMin = lo,
        yMax = yMax,
    )
}

/** One short coloured dotted bar in the collapsed Movers header strip. */
data class CollapsedMoverBar(
    val colorIndex: Int,
    val litDots: Int,
    val maxDots: Int,
)

/** Size short coloured dotted bars (1..[maxDots]) for the collapsed Movers row. */
fun collapsedMoversBars(
    series: List<MoverSeries>,
    maxDots: Int = 5,
): List<CollapsedMoverBar> {
    if (series.isEmpty() || maxDots <= 0) return emptyList()
    val top = series.take(5)
    val maxDelta = top.maxOfOrNull { if (it.delta.isFinite() && it.delta > 0.0) it.delta else 0.0 } ?: 0.0
    if (maxDelta <= 0.0) return emptyList()
    return top.map { s ->
        val d = if (s.delta.isFinite() && s.delta > 0.0) s.delta else 0.0
        val lit = (sqrt(d / maxDelta) * maxDots).roundToInt().coerceIn(1, maxDots)
        CollapsedMoverBar(colorIndex = s.colorIndex, litDots = lit, maxDots = maxDots)
    }
}
