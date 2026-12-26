package app.karmugil.trending.logic

/**
 * Multi-series overview of top movers using the **same past curve as each
 * post card** ([growthSeries] / GrowthSpark). Timed snapshots only fill in
 * when the card path has nothing to draw.
 *
 * Pure: no Android; unit-tested in `MoversOverTimeTest`.
 */

/** One score sample at unix time [t] (seconds). */
data class TimedScore(
    val t: Long,
    val score: Double,
)

/** One plotted mover line for the overview time chart. */
data class MoverSeries(
    val id: String,
    val title: String,
    val url: String,
    /** Speed used for ranking (same as [storySpeed]). */
    val speed: Double,
    /** 0-based index into the UI color palette among plotted series. */
    val colorIndex: Int,
    /**
     * Points in the shared window, ascending by [TimedScore.t].
     * When [MoversOverTimeChart.deltaMode] is true, [TimedScore.score] is
     * already `absolute - firstInWindow`; otherwise absolute scores.
     */
    val points: List<TimedScore>,
    /** True when points came from measured spark/snapshots; false for estimates. */
    val measured: Boolean,
    /** Last absolute score minus first absolute score in the window. */
    val delta: Double,
    /**
     * Per-step gain rates aligned with [points] (same as [GrowthSeries.rates]).
     * Empty when the series came from sparse timed samples without rates.
     */
    val rates: List<Float> = emptyList(),
    /**
     * Spike mask aligned with [points] (same as [GrowthSeries.spikeMask]).
     * Empty when unavailable.
     */
    val spikeMask: List<Boolean> = emptyList(),
)

/** Chart payload: up to [MoversOverTimeChart.series] series plus shared window. */
data class MoversOverTimeChart(
    val series: List<MoverSeries>,
    val windowStart: Long,
    val windowEnd: Long,
    val deltaMode: Boolean,
    /** Feed mode these series were ranked with. Top, Rising, and New pick different posts. */
    val mode: Mode = Mode.RISING,
)

/**
 * Build a multi-series movers-over-time chart.
 *
 * Ranks like the feed for [mode]: Top by score, Rising by [storySpeed], New by
 * post time. Keeps the first [plotLimit] stories that yield ≥2 curve points.
 * Rising still drops rows under [minSpeed]; Top drops rows under that score.
 *
 * **Same data as the post card:** prefers [growthSeries] (spark / estimate).
 * Timed [samplesById] are used only when the card path is empty.
 */
fun buildMoversOverTime(
    stories: List<Story>,
    samplesById: Map<String, List<TimedScore>>,
    nowSec: Long,
    windowSec: Long,
    plotLimit: Int = 5,
    deltaMode: Boolean = true,
    minSpeed: Double = 1.0,
    allowEstimate: Boolean = true,
    mode: Mode = Mode.RISING,
): MoversOverTimeChart {
    val end = nowSec
    val start = nowSec - windowSec.coerceAtLeast(0L)
    if (plotLimit <= 0 || windowSec <= 0L) {
        return MoversOverTimeChart(emptyList(), start, end, deltaMode, mode)
    }

    val ranked = stories
        .asSequence()
        .filter { eligibleForMode(it, mode, minSpeed) }
        .sortedWith(compareByDescending<Story> { rankValue(it, mode) }.thenBy { it.id })
        .toList()

    val out = ArrayList<MoverSeries>(plotLimit.coerceAtMost(ranked.size))
    for (story in ranked) {
        val speed = storySpeed(story)
        if (out.size >= plotLimit) break
        val built = seriesFromCardCurve(story, samplesById[story.id], start, end, nowSec, allowEstimate)
            ?: continue
        val (absolute, measured, rates, spikes) = built
        val firstScore = absolute.first().score
        val lastScore = absolute.last().score
        val points = if (deltaMode) {
            absolute.map { TimedScore(it.t, it.score - firstScore) }
        } else {
            absolute
        }
        out.add(
            MoverSeries(
                id = story.id,
                title = story.title,
                url = story.url,
                speed = speed,
                colorIndex = out.size,
                points = points,
                measured = measured,
                delta = lastScore - firstScore,
                rates = rates,
                spikeMask = spikes,
            ),
        )
    }
    return MoversOverTimeChart(out, start, end, deltaMode, mode)
}

/** Same ordering the feed uses: Top by points/stars, Rising by speed, New by time. */
private fun rankValue(story: Story, mode: Mode): Double = when (mode) {
    Mode.HOT -> story.score.coerceAtLeast(0.0)
    Mode.NEW -> story.t.coerceAtLeast(0L).toDouble()
    Mode.RISING -> storySpeed(story)
}

/**
 * Rising hides slow rows. Top hides rows with almost no score.
 * New keeps the newest rows even when they have not picked up speed yet.
 */
private fun eligibleForMode(story: Story, mode: Mode, minSpeed: Double): Boolean = when (mode) {
    Mode.RISING -> storySpeed(story) >= minSpeed
    Mode.HOT -> story.score.coerceAtLeast(0.0) >= minSpeed
    Mode.NEW -> true
}

private data class BuiltCurve(
    val absolute: List<TimedScore>,
    val measured: Boolean,
    val rates: List<Float>,
    val spikes: List<Boolean>,
)

/**
 * Prefer the card's [growthSeries] curve (spark / estimate with rates + spikes).
 * Fall back to timed snapshots only when the card has nothing to draw.
 */
private fun seriesFromCardCurve(
    story: Story,
    timed: List<TimedScore>?,
    windowStart: Long,
    windowEnd: Long,
    nowSec: Long,
    allowEstimate: Boolean,
): BuiltCurve? {
    // 1) Same path as GrowthSpark on the post card — do not waste this.
    val growth = growthSeries(story, nowSec, allowEstimate)
    if (growth.cumulative.size >= 2) {
        val absolute = spaceAcrossWindow(growth.cumulative, windowStart, windowEnd)
        return BuiltCurve(
            absolute = absolute,
            measured = growth.measured,
            rates = growth.rates,
            spikes = growth.spikeMask,
        )
    }

    // 2) Timed snapshots only if the card curve is empty.
    val fromTimed = timed
        ?.asSequence()
        ?.filter { it.t in windowStart..windowEnd && it.score.isFinite() }
        ?.sortedBy { it.t }
        ?.toList()
        .orEmpty()
    if (fromTimed.size >= 2) {
        return BuiltCurve(fromTimed, measured = true, rates = emptyList(), spikes = emptyList())
    }

    // 3) Raw spark even when coverGrowth rejected it (still better than nothing).
    if (story.spark.size >= 2) {
        val absolute = spaceAcrossWindow(
            story.spark.map { it.toFloat().coerceAtLeast(0f) },
            windowStart,
            windowEnd,
        )
        return BuiltCurve(absolute, measured = false, rates = emptyList(), spikes = emptyList())
    }
    return null
}

/** Map cumulative score samples evenly across [[windowStart], [windowEnd]]. */
private fun spaceAcrossWindow(
    values: List<Float>,
    windowStart: Long,
    windowEnd: Long,
): List<TimedScore> {
    val n = values.size
    val span = (windowEnd - windowStart).coerceAtLeast(0L)
    return List(n) { i ->
        val t = if (n <= 1) {
            windowStart
        } else {
            windowStart + span * i / (n - 1)
        }
        TimedScore(t, values[i].let { if (it.isFinite()) it.toDouble() else 0.0 })
    }
}
