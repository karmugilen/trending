package app.karmugil.trending.logic

/**
 * Multi-series overview of top movers using real recorded gains (snapshots,
 * spark history, or explicit period star gains on Shift / legacy GH Trending).
 *
 * Pure: no Android; unit-tested in `MoversOverTimeTest`.
 */

/** Minimum real gain (points or stars) required for Movers to show an item. */
const val MIN_REAL_MOVER_GAIN = 5.0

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
    /** True when points/gain came from real recorded data; false for estimates. */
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

/** Feed-aware title, time span, and axis labels for the Movers overview. */
data class MoversAxisSpec(
    val title: String,
    val windowSec: Long,
    val windowSubtitle: String,
    val startLabel: String,
    val midLabel: String,
    val endLabel: String = "now",
)

/**
 * Derive the Movers title, window span, and axis labels from the active feed
 * so HN's sort mode or hour window never leaks into Trending, Shift, or Spikes.
 */
fun moversAxisSpec(
    feedId: FeedId,
    mode: Mode,
    hours: Int,
    spikesCreatedWithin: Int = hours,
): MoversAxisSpec = when (feedId) {
    FeedId.GITHUB -> when (hours) {
        24 -> MoversAxisSpec(
            title = "Gainers this month",
            windowSec = 30L * 86_400L,
            windowSubtitle = "30d → now",
            startLabel = "30d",
            midLabel = "15d",
        )
        6 -> MoversAxisSpec(
            title = "Gainers this week",
            windowSec = 7L * 86_400L,
            windowSubtitle = "7d → now",
            startLabel = "7d",
            midLabel = "3d",
        )
        else -> MoversAxisSpec(
            title = "Gainers today",
            windowSec = 86_400L,
            windowSubtitle = "today → now",
            startLabel = "24h",
            midLabel = "12h",
        )
    }
    FeedId.HN -> if (mode == Mode.SPIKES) {
        val h = when (spikesCreatedWithin) {
            6, 12, 24 -> spikesCreatedWithin
            else -> 24
        }
        MoversAxisSpec(
            title = "Spikes over time",
            windowSec = h * 3_600L,
            windowSubtitle = "${h}h → now",
            startLabel = "${h}h",
            midLabel = "${h / 2}h",
        )
    } else {
        val h = normalizeHours(hours)
        val title = when (mode) {
            Mode.HOT -> "Top over time"
            Mode.RISING -> "Rising over time"
            Mode.NEW -> "New over time"
            Mode.SPIKES -> "Spikes over time"
        }
        val mid = if (h == 1) "30m" else "${h / 2}h"
        MoversAxisSpec(
            title = title,
            windowSec = h * 3_600L,
            windowSubtitle = "${h}h → now",
            startLabel = "${h}h",
            midLabel = mid,
        )
    }
    FeedId.WORLD -> {
        val h = normalizeHours(hours)
        val mid = if (h == 1) "30m" else "${h / 2}h"
        MoversAxisSpec(
            title = "Top over time",
            windowSec = h * 3_600L,
            windowSubtitle = "${h}h → now",
            startLabel = "${h}h",
            midLabel = mid,
        )
    }
}

/**
 * Shared real-gain Movers builder used by BOTH the collapsed Movers preview row
 * and the expanded Movers chart.
 *
 * Rules:
 * - Never counts total stars/score as growth and never shows purely estimated curves.
 * - Uses only real gain: timed snapshots within `[nowSec - windowSec, nowSec]`,
 *   recorded `story.spark` deltas (`last - first`), or explicit period star gains
 *   on Shift (`ts:*`) and legacy HTML Trending (`gh:trending:*`).
 * - Drops stories whose real gain is below [minGain] (default [MIN_REAL_MOVER_GAIN]),
 *   so when no story has a meaningful real gain the returned series list is empty
 *   and the UI hides Movers completely.
 * - Always picks stories with the largest real gain first.
 */
fun buildRealMovers(
    stories: List<Story>,
    samplesById: Map<String, List<TimedScore>>,
    nowSec: Long,
    windowSec: Long,
    plotLimit: Int = 5,
    deltaMode: Boolean = true,
    minGain: Double = MIN_REAL_MOVER_GAIN,
    mode: Mode = Mode.RISING,
): MoversOverTimeChart {
    val end = nowSec
    val start = nowSec - windowSec.coerceAtLeast(0L)
    if (plotLimit <= 0 || windowSec <= 0L || stories.isEmpty()) {
        return MoversOverTimeChart(emptyList(), start, end, deltaMode, mode)
    }

    data class Candidate(
        val story: Story,
        val curve: BuiltCurve,
        val delta: Double,
    )

    val candidates = ArrayList<Candidate>()
    val seenIds = HashSet<String>(stories.size)
    for (story in stories) {
        if (!seenIds.add(story.id)) continue
        val curve = realGainCurve(story, samplesById[story.id], start, end, nowSec) ?: continue
        val delta = curve.absolute.last().score - curve.absolute.first().score
        if (!delta.isFinite() || delta < minGain) continue
        candidates.add(Candidate(story, curve, delta))
    }

    candidates.sortWith(compareByDescending<Candidate> { it.delta }.thenBy { it.story.id })

    val out = ArrayList<MoverSeries>(plotLimit.coerceAtMost(candidates.size))
    for (candidate in candidates) {
        if (out.size >= plotLimit) break
        val (story, curve, delta) = candidate
        val firstScore = curve.absolute.first().score
        val points = if (deltaMode) {
            curve.absolute.map { TimedScore(it.t, it.score - firstScore) }
        } else {
            curve.absolute
        }
        out.add(
            MoverSeries(
                id = story.id,
                title = story.title,
                url = story.url,
                speed = storySpeed(story),
                colorIndex = out.size,
                points = points,
                measured = curve.measured,
                delta = delta,
                rates = curve.rates,
                spikeMask = curve.spikes,
            ),
        )
    }
    return MoversOverTimeChart(out, start, end, deltaMode, mode)
}

/**
 * Legacy multi-series movers-over-time builder kept for direct unit tests.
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

/** Same ordering the feed uses: Top by points/stars, Rising/Spikes by speed, New by time. */
private fun rankValue(story: Story, mode: Mode): Double = when (mode) {
    Mode.HOT -> story.score.coerceAtLeast(0.0)
    Mode.NEW -> story.t.coerceAtLeast(0L).toDouble()
    Mode.RISING, Mode.SPIKES -> storySpeed(story)
}

/**
 * Rising/Spikes hides slow rows. Top hides rows with almost no score.
 * New keeps the newest rows even when they have not picked up speed yet.
 */
private fun eligibleForMode(story: Story, mode: Mode, minSpeed: Double): Boolean = when (mode) {
    Mode.RISING, Mode.SPIKES -> storySpeed(story) >= minSpeed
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
 * Extract a strictly real (non-estimated) period gain curve for [story].
 * Never treats total score/stars as period growth.
 */
private fun realGainCurve(
    story: Story,
    timed: List<TimedScore>?,
    windowStart: Long,
    windowEnd: Long,
    nowSec: Long,
): BuiltCurve? {
    // 1) Explicit period star gain (Trendshift `ts:*` or legacy HTML `gh:trending:*`).
    if (story.id.startsWith("ts:") || story.id.startsWith("gh:trending:")) {
        val gained = story.extra
        if (!gained.isFinite() || gained < 1.0) return null
        val fromTimed = timed
            ?.asSequence()
            ?.filter { it.t in windowStart..windowEnd && it.score.isFinite() }
            ?.sortedBy { it.t }
            ?.toList()
            .orEmpty()
        if (fromTimed.size >= 2 && fromTimed.last().score - fromTimed.first().score >= 1.0) {
            return BuiltCurve(fromTimed, measured = true, rates = emptyList(), spikes = emptyList())
        }
        val shaped = growthSeries(story, nowSec, allowEstimate = true)
        val baseScore = (story.score - gained).coerceAtLeast(0.0)
        val cumulative = if (shaped.cumulative.size >= 2) {
            shaped.cumulative.map { (baseScore + it.toDouble()).toFloat() }
        } else {
            listOf(baseScore.toFloat(), (baseScore + gained).toFloat())
        }
        val absolute = spaceAcrossWindow(cumulative, windowStart, windowEnd)
        return BuiltCurve(
            absolute = absolute,
            measured = shaped.measured,
            rates = shaped.rates,
            spikes = shaped.spikeMask,
        )
    }

    // 2) Timed snapshots recorded inside the active window (most accurate period delta).
    val fromTimed = timed
        ?.asSequence()
        ?.filter { it.t in windowStart..windowEnd && it.score.isFinite() }
        ?.sortedBy { it.t }
        ?.toList()
        .orEmpty()
    if (fromTimed.size >= 2) {
        val delta = fromTimed.last().score - fromTimed.first().score
        if (delta.isFinite() && delta > 0.0) {
            return BuiltCurve(fromTimed, measured = true, rates = emptyList(), spikes = emptyList())
        }
    }

    // 3) Real recorded spark snapshots on the story (`last - first` is observed gain, never total score).
    if (story.spark.size >= 2) {
        val pts = story.spark.filter { it.isFinite() && it >= 0.0 }.map { it.toFloat() }
        if (pts.size >= 2) {
            val delta = pts.last().toDouble() - pts.first().toDouble()
            if (delta.isFinite() && delta > 0.0) {
                val growth = growthSeries(story, nowSec, allowEstimate = false)
                val absolute = spaceAcrossWindow(pts, windowStart, windowEnd)
                return BuiltCurve(
                    absolute = absolute,
                    measured = true,
                    rates = if (growth.measured && growth.rates.size == pts.size) growth.rates else emptyList(),
                    spikes = if (growth.measured && growth.spikeMask.size == pts.size) growth.spikeMask else emptyList(),
                )
            }
        }
    }

    return null
}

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
