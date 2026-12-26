package app.karmugil.trending.logic

import kotlin.math.roundToInt

/**
 * Pure dot-grid math for [app.karmugil.trending.ui.DotGrowthChart] and
 * [app.karmugil.trending.ui.DotProgress].
 */

/**
 * Lit dot counts (0..[rows]) per column for a cumulative series.
 *
 * Non-finite (NaN / infinite) or non-positive values light 0 dots.
 * Any finite positive value lights at least 1 dot when [rows] > 0.
 */
fun dotColumnHeights(values: List<Float>, rows: Int): List<Int> {
    if (values.isEmpty()) return emptyList()
    if (rows <= 0) return List(values.size) { 0 }
    var max = 0f
    for (v in values) {
        if (v.isFinite() && v > max) max = v
    }
    if (max <= 0f) return List(values.size) { 0 }
    return List(values.size) { i ->
        val v = values[i]
        if (!v.isFinite() || v <= 0f) {
            0
        } else {
            val frac = (v / max).coerceIn(0f, 1f)
            (frac * rows).roundToInt().coerceIn(1, rows)
        }
    }
}

/** Dot count and how many are filled for a progress row. */
data class DotProgressCounts(
    val dots: Int,
    val filled: Int,
)

/**
 * Map [done] of [total] items into at most [maxDots] dots.
 *
 * When [total] fits, each dot is one item. When it does not, items are grouped
 * evenly across [maxDots] dots; the last dot stays outlined until [done] reaches [total].
 */
fun dotProgressCounts(done: Int, total: Int, maxDots: Int): DotProgressCounts {
    if (total <= 0 || maxDots <= 0) return DotProgressCounts(dots = 0, filled = 0)
    val clampedDone = done.coerceIn(0, total)
    if (total <= maxDots) {
        return DotProgressCounts(dots = total, filled = clampedDone)
    }
    val filled = when {
        clampedDone == 0 -> 0
        clampedDone >= total -> maxDots
        maxDots == 1 -> 0
        else -> ((clampedDone.toDouble() / total.toDouble()) * maxDots)
            .roundToInt()
            .coerceIn(0, maxDots - 1)
    }
    return DotProgressCounts(dots = maxDots, filled = filled)
}
