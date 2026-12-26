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
    /** 1-based rank matching the card list below (#1..#5). */
    val rank: Int = colorIndex + 1,
    /** Current total score (points on HN, stars on GitHub). */
    val currentScore: Double = 0.0,
    /** True when [delta] is a real or estimated gain; false when a repo has no known gain. */
    val hasGain: Boolean = true,
    /** True for GitHub repo rows so labels format stars instead of points. */
    val isGithub: Boolean = false,
    /**
     * Optional per-segment measured flags (size = `points.size - 1`): true for
     * stretches between recorded snapshots, false for interpolated stretches.
     */
    val segmentMeasured: List<Boolean> = emptyList(),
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
 * Derive the overview title, window span, and axis labels from the active feed
 * so HN's sort mode or hour window never leaks into GitHub or Spikes.
 */
fun moversAxisSpec(
    feedId: FeedId,
    mode: Mode,
    hours: Int,
    spikesCreatedWithin: Int = hours,
    count: Int = 5,
): MoversAxisSpec {
    val n = count.coerceIn(1, 5)
    return when (feedId) {
        FeedId.GITHUB -> when (hours) {
            24 -> MoversAxisSpec(
                title = "Top $n this month",
                windowSec = 30L * 86_400L,
                windowSubtitle = "30d → now",
                startLabel = "30d",
                midLabel = "15d",
            )
            6 -> MoversAxisSpec(
                title = "Top $n this week",
                windowSec = 7L * 86_400L,
                windowSubtitle = "7d → now",
                startLabel = "7d",
                midLabel = "3d",
            )
            else -> MoversAxisSpec(
                title = "Top $n today",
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
                title = "Spikes $n · ${h}h",
                windowSec = h * 3_600L,
                windowSubtitle = "${h}h → now",
                startLabel = "${h}h",
                midLabel = "${h / 2}h",
            )
        } else {
            val h = normalizeHours(hours)
            val title = when (mode) {
                Mode.HOT -> "Top $n · ${h}h"
                Mode.RISING -> "Rising $n · ${h}h"
                Mode.NEW -> "New $n · ${h}h"
                Mode.SPIKES -> "Spikes $n · ${h}h"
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
                title = "Top $n · ${h}h",
                windowSec = h * 3_600L,
                windowSubtitle = "${h}h → now",
                startLabel = "${h}h",
                midLabel = mid,
            )
        }
    }
}

/**
 * Primary overview builder: takes the EXACT first [plotLimit] stories from the
 * already-ordered visible list [stories] (same IDs, same order, numbered #1-#5).
 *
 * - On HN: each curve starts at `(post time, 1)`, visits all recorded snapshots,
 *   and ends at `(now, current score)`. Nothing is drawn before post time.
 *   Stories older than the window start at `windowStart` with an interpolated value.
 *   Rows are marked estimated (`measured = false`) only when zero snapshots exist
 *   between post time and now; interpolated segments are flagged in [MoverSeries.segmentMeasured].
 * - On GitHub: uses best data first (snapshots -> reported period gain ->
 *   created-in-period total -> creation-date average). A repo with no known gain
 *   still gets its row with `hasGain = false` and its star total.
 */
fun buildTopOverview(
    stories: List<Story>,
    feedId: FeedId,
    samplesById: Map<String, List<TimedScore>>,
    nowSec: Long,
    windowSec: Long,
    deltaMode: Boolean,
    mode: Mode = Mode.HOT,
    repoMetaById: Map<String, MergedRepoMeta> = emptyMap(),
    plotLimit: Int = 5,
): MoversOverTimeChart {
    val end = nowSec
    val start = nowSec - windowSec.coerceAtLeast(0L)
    if (plotLimit <= 0 || windowSec <= 0L || stories.isEmpty()) {
        return MoversOverTimeChart(emptyList(), start, end, deltaMode, mode)
    }

    val top = stories.distinctBy { it.id }.take(plotLimit)
    val out = ArrayList<MoverSeries>(top.size)
    top.forEachIndexed { idx, story ->
        val github = feedId.isGithub || isGithubStory(story)
        val built = if (github) {
            buildGithubOverviewSeries(
                story = story,
                repoMeta = repoMetaById[story.id],
                samples = samplesById[story.id],
                windowStart = start,
                windowEnd = end,
                nowSec = nowSec,
                windowSec = windowSec,
                deltaMode = deltaMode,
                rank = idx + 1,
                colorIndex = idx,
            )
        } else {
            buildHnOverviewSeries(
                story = story,
                samples = samplesById[story.id],
                windowStart = start,
                windowEnd = end,
                nowSec = nowSec,
                deltaMode = deltaMode,
                rank = idx + 1,
                colorIndex = idx,
            )
        }
        out.add(built)
    }
    return MoversOverTimeChart(out, start, end, deltaMode, mode)
}

private data class Anchor(val t: Long, val score: Double, val snapshot: Boolean)

private fun buildHnOverviewSeries(
    story: Story,
    samples: List<TimedScore>?,
    windowStart: Long,
    windowEnd: Long,
    nowSec: Long,
    deltaMode: Boolean,
    rank: Int,
    colorIndex: Int,
): MoverSeries {
    val currentScore = story.score.let { if (it.isFinite() && it >= 0.0) it else 0.0 }
    val endScore = currentScore.coerceAtLeast(1.0)
    val postT = story.t

    // Collect finite recorded snapshots strictly between post time and now.
    val lowerBound = if (postT > 0L) postT else Long.MIN_VALUE
    val snapshots = samples
        .orEmpty()
        .asSequence()
        .filter { it.score.isFinite() && it.score >= 0.0 && it.t > lowerBound && it.t < nowSec }
        .sortedBy { it.t }
        .fold(mutableListOf<TimedScore>()) { acc, sample ->
            if (acc.isNotEmpty() && acc.last().t == sample.t) {
                acc[acc.lastIndex] = sample
            } else {
                acc.add(sample)
            }
            acc
        }
    val hasRealSnapshots = snapshots.isNotEmpty()

    // Assemble full timeline from (post time, 1) -> snapshots -> (now, score).
    val full = ArrayList<Anchor>(snapshots.size + 2)
    if (postT in 1L until nowSec) {
        full.add(Anchor(postT, 1.0, snapshot = false))
    } else if (postT <= 0L) {
        full.add(Anchor(windowStart, 1.0, snapshot = false))
    }
    for (s in snapshots) {
        full.add(Anchor(s.t, s.score, snapshot = true))
    }
    if (full.isEmpty()) {
        // Post time is >= nowSec (just posted): show a minimal segment right at now.
        val t0 = (nowSec - 60L).coerceAtLeast(windowStart)
        full.add(Anchor(t0, 1.0, snapshot = false))
    }
    if (full.last().t < nowSec) {
        full.add(Anchor(nowSec, endScore, snapshot = hasRealSnapshots))
    } else {
        full[full.lastIndex] = Anchor(nowSec, endScore, snapshot = hasRealSnapshots)
    }

    // Clamp to [windowStart, windowEnd] without drawing anything before post time.
    val visible = ArrayList<Anchor>(full.size)
    if (full.first().t < windowStart) {
        val lastBefore = full.lastOrNull { it.t <= windowStart } ?: full.first()
        val firstAfter = full.firstOrNull { it.t > windowStart } ?: full.last()
        val interpScore = if (firstAfter.t > lastBefore.t) {
            val frac = ((windowStart - lastBefore.t).toDouble() / (firstAfter.t - lastBefore.t).toDouble()).coerceIn(0.0, 1.0)
            lastBefore.score + (firstAfter.score - lastBefore.score) * frac
        } else {
            firstAfter.score
        }
        visible.add(Anchor(windowStart, interpScore, snapshot = lastBefore.snapshot && firstAfter.snapshot))
        for (a in full) {
            if (a.t > windowStart) visible.add(a)
        }
    } else {
        visible.addAll(full)
    }

    if (visible.size == 1) {
        val a = visible[0]
        visible.add(0, Anchor((a.t - 60L).coerceAtLeast(windowStart), a.score, snapshot = false))
    }

    val absolute = visible.map { TimedScore(it.t.coerceIn(windowStart, windowEnd), it.score) }
    val segMeasured = List(visible.size - 1) { i ->
        visible[i].snapshot && visible[i + 1].snapshot
    }
    val firstScore = absolute.first().score
    val delta = (absolute.last().score - firstScore).coerceAtLeast(0.0)
    val points = if (deltaMode) {
        absolute.map { TimedScore(it.t, it.score - firstScore) }
    } else {
        absolute
    }

    return MoverSeries(
        id = story.id,
        title = story.title,
        url = story.url,
        speed = storySpeed(story),
        colorIndex = colorIndex,
        points = points,
        measured = hasRealSnapshots,
        delta = delta,
        rank = rank,
        currentScore = currentScore,
        hasGain = true,
        isGithub = false,
        segmentMeasured = segMeasured,
    )
}

private fun buildGithubOverviewSeries(
    story: Story,
    repoMeta: MergedRepoMeta?,
    samples: List<TimedScore>?,
    windowStart: Long,
    windowEnd: Long,
    nowSec: Long,
    windowSec: Long,
    deltaMode: Boolean,
    rank: Int,
    colorIndex: Int,
): MoverSeries {
    val currentStars = story.score.let { if (it.isFinite() && it >= 0.0) it else 0.0 }

    // 1) Timed snapshots inside window (measured).
    val fromTimed = samples
        .orEmpty()
        .asSequence()
        .filter { it.t in windowStart..windowEnd && it.score.isFinite() && it.score >= 0.0 }
        .sortedBy { it.t }
        .toList()
    if (fromTimed.size >= 2) {
        val delta = fromTimed.last().score - fromTimed.first().score
        if (delta.isFinite() && delta >= 1.0) {
            val firstScore = fromTimed.first().score
            val pts = if (deltaMode) fromTimed.map { TimedScore(it.t, it.score - firstScore) } else fromTimed
            return MoverSeries(
                id = story.id,
                title = story.title,
                url = story.url,
                speed = storySpeed(story),
                colorIndex = colorIndex,
                points = pts,
                measured = true,
                delta = delta,
                rank = rank,
                currentScore = currentStars,
                hasGain = true,
                isGithub = true,
            )
        }
    }

    // 2) Best available gain tier (snapshots spark -> reported period -> created-in-period -> age average).
    val resolved = resolveRepoGain(story, repoMeta, nowSec, windowSec)
    if (resolved.hasChart) {
        val gain = resolved.gain!!
        val shaped = growthSeries(story, nowSec, allowEstimate = true, knownGain = gain)
        val baseScore = (currentStars - gain).coerceAtLeast(0.0)
        val cumulative = if (shaped.cumulative.size >= 2) {
            shaped.cumulative.map { (baseScore + it.toDouble()).toFloat() }
        } else {
            listOf(baseScore.toFloat(), (baseScore + gain).toFloat())
        }
        val createdAt = repoDisplayCreatedAt(story, repoMeta)
        val curveStart = if (createdAt != null && createdAt in (windowStart + 1)..(windowEnd - 60L)) {
            createdAt
        } else {
            windowStart
        }
        val absolute = spaceAcrossWindow(cumulative, curveStart, windowEnd)
        val firstScore = absolute.first().score
        val pts = if (deltaMode) absolute.map { TimedScore(it.t, it.score - firstScore) } else absolute
        return MoverSeries(
            id = story.id,
            title = story.title,
            url = story.url,
            speed = storySpeed(story),
            colorIndex = colorIndex,
            points = pts,
            measured = resolved.measured,
            delta = gain,
            rates = shaped.rates,
            spikeMask = shaped.spikeMask,
            rank = rank,
            currentScore = currentStars,
            hasGain = true,
            isGithub = true,
        )
    }

    // 3) No known gain: still keeps its #rank row with star total and NO "+N".
    val flatScore = if (deltaMode) 0.0 else currentStars
    val flat = listOf(TimedScore(windowStart, flatScore), TimedScore(windowEnd, flatScore))
    return MoverSeries(
        id = story.id,
        title = story.title,
        url = story.url,
        speed = storySpeed(story),
        colorIndex = colorIndex,
        points = flat,
        measured = false,
        delta = 0.0,
        rank = rank,
        currentScore = currentStars,
        hasGain = false,
        isGithub = true,
    )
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
    repoMetaById: Map<String, MergedRepoMeta> = emptyMap(),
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
        val curve = realGainCurve(story, repoMetaById[story.id], samplesById[story.id], start, end, nowSec) ?: continue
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
    repoMeta: MergedRepoMeta?,
    timed: List<TimedScore>?,
    windowStart: Long,
    windowEnd: Long,
    nowSec: Long,
): BuiltCurve? {
    // 1) Timed snapshots recorded inside the active window (most accurate measured curve).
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

    // 2) Real recorded spark snapshots on the story (`last - first` is observed gain, never total score).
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

    // 3) Explicit period star gain (Trendshift, merged Trendshift, or legacy HTML Trending).
    val periodGain = repoMeta?.starsGained?.takeIf { it.isFinite() && it >= 1.0 }
        ?: if (hasPeriodStarGain(story) && story.extra.isFinite() && story.extra >= 1.0) story.extra else null
    if (periodGain != null) {
        val shaped = growthSeries(story, nowSec, allowEstimate = true, knownGain = periodGain)
        val baseScore = (story.score - periodGain).coerceAtLeast(0.0)
        val cumulative = if (shaped.cumulative.size >= 2) {
            shaped.cumulative.map { (baseScore + it.toDouble()).toFloat() }
        } else {
            listOf(baseScore.toFloat(), (baseScore + periodGain).toFloat())
        }
        val absolute = spaceAcrossWindow(cumulative, windowStart, windowEnd)
        return BuiltCurve(
            absolute = absolute,
            measured = shaped.measured,
            rates = shaped.rates,
            spikes = shaped.spikeMask,
        )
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
