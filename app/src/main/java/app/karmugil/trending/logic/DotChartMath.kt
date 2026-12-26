package app.karmugil.trending.logic

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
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
    /** True when derived from real recorded snapshots; false for estimates. */
    val measured: Boolean,
    /** Per-column measured flag: true = bright recorded stretch, false = softer unrecorded stretch. */
    val colMeasured: BooleanArray = BooleanArray(heights.size) { measured },
) {
    val size: Int get() = heights.size
    val isEmpty: Boolean get() = heights.isEmpty()

    companion object {
        val EMPTY = DotChartColumns(IntArray(0), IntArray(0), SpeedLevel.SLOW, measured = false, BooleanArray(0))
    }
}

/**
 * Normalized log position in `[0f, 1f]` of [storyGain] relative to the list's
 * 90th-percentile reference gain [refGain].
 */
internal fun logGainRatio(
    storyGain: Double,
    refGain: Double,
    minGain: Double = MIN_ESTIMATE_CHART_GAIN,
): Float {
    val floor = minGain.coerceAtLeast(1.0)
    if (!storyGain.isFinite() || storyGain < floor) return 0f
    if (!refGain.isFinite() || refGain <= floor) return 1f
    val logMin = ln(1.0 + floor)
    val logRef = ln(1.0 + refGain)
    val span = (logRef - logMin).coerceAtLeast(1e-6)
    val logGain = ln(1.0 + storyGain)
    return ((logGain - logMin) / span).toFloat().coerceIn(0f, 1f)
}

/**
 * Scale factor in `[minEndFrac, 1f]` for an estimated story's chart height
 * using a log scale capped at the 90th-percentile gain [refGain].
 * Guarantees at least 3 of 7 rows (proportionally for taller charts) at the end
 * of any drawn chart so shapes stay clearly readable.
 * Returns `0f` when [storyGain] is below [minGain] (no chart).
 */
fun estimateHeightScale(
    storyGain: Double,
    refGain: Double,
    rows: Int = 7,
    minGain: Double = MIN_ESTIMATE_CHART_GAIN,
): Float {
    val floor = minGain.coerceAtLeast(1.0)
    if (!storyGain.isFinite() || storyGain < floor) return 0f
    val safeRows = rows.coerceAtLeast(1)
    val minEndRows = ceil(safeRows * 3.0 / 7.0).toInt().coerceIn(1, safeRows)
    val minFrac = minEndRows.toFloat() / safeRows
    val ratio = logGainRatio(storyGain, refGain, floor)
    return (minFrac + (1f - minFrac) * ratio).coerceIn(minFrac, 1f)
}

/**
 * Pick one cool-to-warm hue from the fixed palette for an estimated card chart
 * based on how large [storyGain] is within the list (relative to 90th-percentile [refGain]).
 * Small gains = teal ([SpeedLevel.SLOW]), mid = green/lime, large = orange, top = pink/red.
 */
fun estimateHueLevel(
    storyGain: Double,
    refGain: Double,
    minGain: Double = MIN_ESTIMATE_CHART_GAIN,
): SpeedLevel {
    val ratio = logGainRatio(storyGain, refGain, minGain)
    return when {
        ratio >= 0.94f -> SpeedLevel.BURST
        ratio >= 0.70f -> SpeedLevel.FAST
        ratio >= 0.35f -> SpeedLevel.MEDIUM
        else -> SpeedLevel.SLOW
    }
}

/**
 * Honest gain for a story used for scaling and colouring card charts.
 * Returns `0.0` for GitHub repos with no known period/snapshot/age-average gain.
 */
fun storyDisplayGain(
    story: Story,
    repoMeta: MergedRepoMeta? = null,
    nowSec: Long = 0L,
    periodSec: Long = 86_400L,
): Double = knownRepoGain(story, repoMeta, nowSec, periodSec) ?: 0.0

/** 90th percentile of positive finite values (linearly interpolated), or 0.0 if empty. */
fun percentile90(values: List<Double>, minGain: Double = 1.0): Double {
    val floor = minGain.coerceAtLeast(1.0)
    val valid = values.filter { it.isFinite() && it >= floor }.sorted()
    if (valid.isEmpty()) return 0.0
    if (valid.size == 1) return valid[0]
    val pos = (valid.size - 1) * 0.90
    val lo = pos.toInt().coerceIn(0, valid.lastIndex)
    val hi = (lo + 1).coerceAtMost(valid.lastIndex)
    val frac = pos - lo
    return valid[lo] + (valid[hi] - valid[lo]) * frac
}

/**
 * Reference gain for scaling estimated charts across [stories], capped at the
 * 90th percentile of genuine known gains (never raw total stars on established repos).
 */
fun maxListGainForEstimates(
    stories: List<Story>,
    repoMetaById: Map<String, MergedRepoMeta> = emptyMap(),
    nowSec: Long = 0L,
    periodSec: Long = 86_400L,
    samplesById: Map<String, List<TimedScore>> = emptyMap(),
): Double {
    val gains = stories.mapNotNull { story ->
        val floor = if (isGithubStory(story)) 1.0 else MIN_ESTIMATE_CHART_GAIN
        val gain = if (nowSec > 0L) {
            val meta = repoMetaById[story.id]
            val samples = mergeSamplesForStory(story.id, meta?.aliasIds.orEmpty(), samplesById)
            computePeriodGain(story, periodSec, nowSec, samples, meta).gain
        } else {
            knownRepoGain(story, repoMetaById[story.id], nowSec, periodSec)
        }
        gain?.takeIf { it >= floor }
    }
    return percentile90(gains, minGain = 1.0)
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
    repoMeta: MergedRepoMeta? = null,
    periodSec: Long = 86_400L,
    samples: List<TimedScore> = emptyList(),
): Boolean {
    if (style == ChartStyle.OFF) return false
    val result = computePeriodGain(story, periodSec, nowSec, samples, repoMeta)
    if (!result.hasChart) return false
    if (!allowEstimate && !result.measured) return false
    val gain = result.gain ?: return false
    val rows = if (compact) 7 else 10
    val floor = if (isGithubStory(story)) 1.0 else MIN_ESTIMATE_CHART_GAIN
    if (!result.measured && estimateHeightScale(gain, maxListGain, rows, minGain = floor) <= 0f) {
        return false
    }
    return true
}

/**
 * Build card dot-matrix columns directly from a shared [PeriodGainResult],
 * preserving exact per-column recorded vs unrecorded stretches (`colMeasured`)
 * so unrecorded stretches draw softer and recorded stretches draw brighter.
 */
fun buildPeriodDotColumns(
    result: PeriodGainResult,
    cols: Int,
    rows: Int,
    heightScale: Float = 1f,
): DotChartColumns {
    if (cols <= 0 || rows <= 0 || !result.hasChart) return DotChartColumns.EMPTY
    val pts = result.deltaPoints.filter { it.score.isFinite() }
    if (pts.size < 2) return DotChartColumns.EMPTY
    val safeScale = if (heightScale.isFinite()) heightScale.coerceIn(0f, 1f) else 0f
    if (safeScale <= 0f) return DotChartColumns.EMPTY

    val firstT = pts.first().t.toDouble()
    val lastT = pts.last().t.toDouble()
    val spanT = (lastT - firstT).coerceAtLeast(1.0)
    val hasSegFlags = result.segmentMeasured.size == pts.size - 1

    val colCum = FloatArray(cols)
    val colRate = FloatArray(cols)
    val colMeas = BooleanArray(cols) { result.measured }

    var seg = 0
    for (c in 0 until cols) {
        val colT = if (cols == 1) firstT else firstT + spanT * c / (cols - 1)
        while (seg < pts.size - 2 && pts[seg + 1].t < colT) {
            seg++
        }
        val p0 = pts[seg]
        val p1 = pts[seg + 1]
        val dt = (p1.t - p0.t).toDouble()
        val value = if (dt <= 0.0) {
            p1.score
        } else {
            val f = ((colT - p0.t) / dt).coerceIn(0.0, 1.0)
            p0.score + (p1.score - p0.score) * f
        }
        colCum[c] = value.toFloat().coerceAtLeast(0f)
        val segRate = if (dt > 0.0) ((p1.score - p0.score) / dt).coerceAtLeast(0.0).toFloat() else 0f
        colRate[c] = segRate
        colMeas[c] = if (hasSegFlags) result.segmentMeasured[seg] else result.measured
    }

    var minVal = Float.POSITIVE_INFINITY
    var maxVal = Float.NEGATIVE_INFINITY
    for (v in colCum) {
        if (v < minVal) minVal = v
        if (v > maxVal) maxVal = v
    }
    val effectiveMaxRows = (rows * safeScale).coerceAtLeast(1f)
    val heights = IntArray(cols)
    if (maxVal <= 0f) {
        heights.fill(0)
    } else if (maxVal - minVal < 1e-4f) {
        val flatH = ceil(effectiveMaxRows * 0.35f).toInt().coerceIn(1, rows)
        heights.fill(flatH)
    } else {
        val floor = if (minVal <= maxVal * 0.15f) 0f else minVal * 0.85f
        val range = (maxVal - floor).coerceAtLeast(1e-4f)
        for (c in 0 until cols) {
            val frac = ((colCum[c] - floor) / range).coerceIn(0f, 1f)
            heights[c] = if (colCum[c] <= 0f && c == 0) {
                1 // keep start visible at bottom row
            } else {
                (frac * effectiveMaxRows).roundToInt().coerceIn(1, rows)
            }
        }
    }

    val speedLevels = IntArray(cols)
    var peakSpeed = SpeedLevel.SLOW
    if (colMeas.any { it }) {
        var maxRate = 0f
        var minPosRate = Float.POSITIVE_INFINITY
        for (c in 0 until cols) {
            if (!colMeas[c]) continue
            val r = colRate[c]
            if (r > maxRate) maxRate = r
            if (r > 0f && r < minPosRate) minPosRate = r
        }
        val hasVariation = maxRate > 0f && minPosRate.isFinite() && maxRate > minPosRate * 1.35f
        for (c in 0 until cols) {
            if (!colMeas[c]) {
                speedLevels[c] = SpeedLevel.SLOW.index
                continue
            }
            val r = colRate[c]
            val level = when {
                r <= 0f || maxRate <= 0f -> SpeedLevel.SLOW
                !hasVariation -> SpeedLevel.MEDIUM
                else -> {
                    val ratio = r / maxRate
                    when {
                        ratio >= 0.85f -> SpeedLevel.BURST
                        ratio >= 0.60f -> SpeedLevel.FAST
                        ratio >= 0.30f -> SpeedLevel.MEDIUM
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
        measured = result.measured,
        colMeasured = colMeas,
    )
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

/** De-overlapped rightmost endpoint marker so all plotted colours remain countable. */
data class MoverEndpoint(
    val seriesIndex: Int,
    val colorIndex: Int,
    val col: Int,
    val row: Int,
    val selected: Boolean,
    val measured: Boolean,
)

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
    /** One visible endpoint marker per plotted series, nudged vertically when overlapping. */
    val endpoints: List<MoverEndpoint> = emptyList(),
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
 * 4. Every curve is connected across columns; measured stretches set [MoversDotFlags.MEASURED]
 *    and interpolated/estimated stretches clear it so they render softer.
 * 5. Overlapping right-edge endpoints are vertically nudged into distinct rows so
 *    all five series colours can always be counted.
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

    data class SampledCurve(
        val rowPerCol: IntArray,
        val measuredPerCol: BooleanArray,
        val lastCol: Int,
        val endScore: Double,
    )

    fun sampleSeries(s: MoverSeries): SampledCurve {
        val outRow = IntArray(cols) { -1 }
        val outMeasured = BooleanArray(cols) { s.measured }
        val valid = s.points.filter { it.score.isFinite() }
        if (valid.isEmpty()) return SampledCurve(outRow, outMeasured, -1, 0.0)
        if (valid.size == 1) {
            val fracX = ((valid[0].t - x0) / xSpan).coerceIn(0.0, 1.0)
            val c = (fracX * (cols - 1)).roundToInt().coerceIn(0, cols - 1)
            val fracY = ((valid[0].score - lo) / ySpan).coerceIn(0.0, 1.0)
            outRow[c] = (fracY * (rows - 1)).roundToInt().coerceIn(0, rows - 1)
            outMeasured[c] = s.measured
            return SampledCurve(outRow, outMeasured, c, valid[0].score)
        }
        val firstT = valid.first().t.toDouble()
        val lastT = valid.last().t.toDouble()
        val hasSegFlags = s.segmentMeasured.size == valid.size - 1
        var seg = 0
        var lastCol = -1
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
            outRow[c] = (fracY * (rows - 1)).roundToInt().coerceIn(0, rows - 1)
            outMeasured[c] = if (hasSegFlags) s.segmentMeasured[seg] else s.measured
            lastCol = c
        }
        return SampledCurve(outRow, outMeasured, lastCol, valid.last().score)
    }

    val chosenSelected = clamped.firstOrNull { it.id == selectedId } ?: clamped.first()
    val sampledBySeries = clamped.associateWith { sampleSeries(it) }

    // De-overlap endpoints that land on the same column so all five colours remain countable.
    val endpoints = ArrayList<MoverEndpoint>(clamped.size)
    val byCol = LinkedHashMap<Int, MutableList<Int>>()
    clamped.forEachIndexed { idx, s ->
        val sample = sampledBySeries[s]!!
        if (sample.lastCol >= 0) {
            byCol.getOrPut(sample.lastCol) { mutableListOf() }.add(idx)
        }
    }
    for ((col, indices) in byCol) {
        // Order lowest natural row first; break ties so higher rank (lower colorIndex) stays higher.
        val ordered = indices.sortedWith(
            compareBy<Int> { sampledBySeries[clamped[it]]!!.rowPerCol[col] }
                .thenBy { sampledBySeries[clamped[it]]!!.endScore }
                .thenByDescending { clamped[it].colorIndex },
        )
        val assigned = IntArray(ordered.size) { i ->
            sampledBySeries[clamped[ordered[i]]]!!.rowPerCol[col]
        }
        if (ordered.size <= rows) {
            for (i in 1 until assigned.size) {
                if (assigned[i] <= assigned[i - 1]) {
                    assigned[i] = assigned[i - 1] + 1
                }
            }
            if (assigned.last() >= rows) {
                assigned[assigned.lastIndex] = rows - 1
                for (i in assigned.lastIndex - 1 downTo 0) {
                    if (assigned[i] >= assigned[i + 1]) {
                        assigned[i] = assigned[i + 1] - 1
                    }
                }
            }
        }
        for (i in ordered.indices) {
            val sIdx = ordered[i]
            val s = clamped[sIdx]
            val sample = sampledBySeries[s]!!
            val nudgedRow = assigned[i].coerceIn(0, rows - 1)
            sample.rowPerCol[col] = nudgedRow
            endpoints.add(
                MoverEndpoint(
                    seriesIndex = sIdx,
                    colorIndex = s.colorIndex,
                    col = col,
                    row = nudgedRow,
                    selected = s.id == chosenSelected.id,
                    measured = sample.measuredPerCol[col],
                ),
            )
        }
    }
    endpoints.sortBy { it.seriesIndex }

    // 1) Paint dotted fill under the selected curve first (so curves paint cleanly on top).
    val selSample = sampledBySeries[chosenSelected]!!
    val selRows = selSample.rowPerCol
    val selBaseFlag = (
        MoversDotFlags.SELECTED.toInt() or
            MoversDotFlags.FILL.toInt() or
            (if (chosenSelected.measured) MoversDotFlags.MEASURED.toInt() else 0)
        ).toByte()
    for (c in 0 until cols) {
        val topR = selRows[c]
        if (topR <= 0) continue
        for (r in 0 until topR) {
            val idx = r * cols + c
            colorIdx[idx] = chosenSelected.colorIndex
            flags[idx] = selBaseFlag
        }
    }

    fun paintCurve(s: MoverSeries, isSelected: Boolean) {
        val sample = sampledBySeries[s] ?: return
        val curveRows = sample.rowPerCol
        val measuredCols = sample.measuredPerCol
        val lastCol = sample.lastCol
        if (lastCol < 0) return

        val selBit = if (isSelected) MoversDotFlags.SELECTED.toInt() else 0

        var prevR = -1
        for (c in 0 until cols) {
            val r = curveRows[c]
            if (r < 0) continue
            val isEnd = c == lastCol
            val measBit = if (measuredCols[c]) MoversDotFlags.MEASURED.toInt() else 0
            val baseBits = selBit or measBit
            val bit = (baseBits or (if (isEnd) MoversDotFlags.ENDPOINT.toInt() else 0)).toByte()
            val idx = r * cols + c
            colorIdx[idx] = s.colorIndex
            flags[idx] = bit

            // Connect steep vertical jumps on both measured and estimated curves so every curve stays continuous.
            if (prevR >= 0 && abs(r - prevR) > 1) {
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
        endpoints = endpoints,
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
    deltaMode: Boolean = true,
): List<CollapsedMoverBar> {
    if (series.isEmpty() || maxDots <= 0) return emptyList()
    val top = series.take(5)
    fun metric(s: MoverSeries): Double = when {
        deltaMode && s.hasGain && s.delta.isFinite() && s.delta > 0.0 -> s.delta
        !deltaMode && s.currentScore.isFinite() && s.currentScore > 0.0 -> s.currentScore
        s.hasGain && s.delta.isFinite() && s.delta > 0.0 -> s.delta
        s.currentScore.isFinite() && s.currentScore > 0.0 -> s.currentScore
        else -> 0.0
    }
    val maxVal = top.maxOfOrNull(::metric) ?: 0.0
    if (maxVal <= 0.0) {
        return top.map { CollapsedMoverBar(colorIndex = it.colorIndex, litDots = 1, maxDots = maxDots) }
    }
    return top.map { s ->
        val v = metric(s)
        val lit = (sqrt(v / maxVal) * maxDots).roundToInt().coerceIn(1, maxDots)
        CollapsedMoverBar(colorIndex = s.colorIndex, litDots = lit, maxDots = maxDots)
    }
}
