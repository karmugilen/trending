package app.karmugil.trending.logic

import kotlin.math.roundToLong

/**
 * Single shared full-period gain & curve model used by BOTH story cards and the
 * Top-5 overview so a card and its overview row always show the exact same gain
 * for the same item and selected period.
 *
 * Pure JVM (no Android/Compose/JNI); unit-tested in `PeriodGainTest`.
 */

enum class PeriodGainKind {
    /** Case 1: Item created inside the selected period (gain = total; HN: score - 1). */
    CREATED_IN_PERIOD,
    /** Case 2: Recorded snapshots reach back within ~10% of period start (gain = snapshot diff). */
    FULL_SNAPSHOTS,
    /** Case 3: Reported period gain (Trendshift / Trending), max'd with snapshot diff if larger. */
    REPORTED_PERIOD,
    /** Case 4: Partial snapshots only; shows snapshot diff with span (e.g. "+760 in 6h"). */
    PARTIAL_SNAPSHOTS,
    /** Fallback for older HN story with zero snapshots: interpolated from (postTime, 1) to (now, score). */
    INTERPOLATED_PERIOD,
    /** Fallback for older GitHub repo with verified creation date and no snapshots/reported gain. */
    AVERAGE_FROM_AGE,
    /** Fallback when no gain, snapshots, or creation date exist ("no history yet"). */
    NONE,
}

/**
 * Result of computing an item's gain and curve across `[nowSec - periodSec, nowSec]`.
 */
data class PeriodGainResult(
    /** Period gain in points/stars, or null when unknown ([PeriodGainKind.NONE]). */
    val gain: Double?,
    val kind: PeriodGainKind,
    /** True when backed by real recorded snapshots (suppresses "est."). */
    val measured: Boolean,
    /** Non-null ONLY for [PeriodGainKind.PARTIAL_SNAPSHOTS], e.g. "6h" or "30m". */
    val spanLabel: String? = null,
    /**
     * Full-period timed curve in absolute scores (ascending by [TimedScore.t]),
     * starting at period start or creation time and passing through all snapshots.
     */
    val absolutePoints: List<TimedScore> = emptyList(),
    /**
     * Points shifted for Change mode (`deltaMode = true`), aligned 1:1 with [absolutePoints].
     * Ends at `gain` (0.0 for [PeriodGainKind.NONE]).
     */
    val deltaPoints: List<TimedScore> = emptyList(),
    /** Per-segment measured flags (`size = absolutePoints.size - 1`): true = recorded, false = softer. */
    val segmentMeasured: List<Boolean> = emptyList(),
    /** Current total score (points for HN, stars for GitHub). */
    val currentScore: Double = 0.0,
) {
    val hasChart: Boolean
        get() = gain != null && gain.isFinite() && gain >= 1.0 && absolutePoints.size >= 2

    val hasAnyUnrecordedStretch: Boolean
        get() = !measured || segmentMeasured.any { !it }

    /** Exact gain label shared by StoryCard and Overview row (e.g. "+2.5k", "+864", "+760 in 6h"). */
    fun formatGainLabel(): String {
        val g = gain ?: return ""
        if (!g.isFinite() || g < 1.0) return ""
        val base = "+${formatCompactCount(g)}"
        return if (!spanLabel.isNullOrEmpty()) "$base in $spanLabel" else base
    }
}

/** Format a snapshot coverage duration into a short span label such as "30m", "6h", or "2d". */
fun formatSpanLabel(spanSec: Long): String {
    val s = spanSec.coerceAtLeast(60L)
    return when {
        s < 3_600L -> "${(s / 60L).coerceAtLeast(1L)}m"
        s < 86_400L -> "${(s / 3_600.0).roundToLong().coerceAtLeast(1L)}h"
        else -> "${(s / 86_400.0).roundToLong().coerceAtLeast(1L)}d"
    }
}

/** Merge and deduplicate timed samples across a story's primary id and any merged alias ids. */
fun mergeSamplesForStory(
    storyId: String,
    aliasIds: Set<String>,
    samplesById: Map<String, List<TimedScore>>,
): List<TimedScore> {
    if (samplesById.isEmpty()) return emptyList()
    if (aliasIds.isEmpty() || (aliasIds.size == 1 && storyId in aliasIds)) {
        return samplesById[storyId].orEmpty()
    }
    val combined = ArrayList<TimedScore>()
    samplesById[storyId]?.let { combined.addAll(it) }
    for (alias in aliasIds) {
        if (alias != storyId) {
            samplesById[alias]?.let { combined.addAll(it) }
        }
    }
    if (combined.size <= 1) return combined
    combined.sortBy { it.t }
    val deduped = ArrayList<TimedScore>(combined.size)
    for (sample in combined) {
        if (!sample.score.isFinite() || sample.score < 0.0) continue
        if (deduped.isNotEmpty() && deduped.last().t == sample.t) {
            if (sample.score > deduped.last().score) deduped[deduped.lastIndex] = sample
        } else {
            deduped.add(sample)
        }
    }
    return deduped
}

/**
 * Compute one consistent gain and full-period curve for [story] over
 * `[nowSec - periodSec, nowSec]`, used identically by story cards and the Top-5 overview.
 *
 * Rules (in strict priority order):
 * 1. Item created inside the period -> gain = current total (HN: `score - 1`),
 *    curve starts at creation time and passes through all recorded snapshots.
 * 2. Recorded snapshots reaching back within ~10% of period start -> gain = snapshot difference.
 * 3. Reported period gain (Trendshift / Trending) -> gain = `max(reported, snapshotDiff)`,
 *    curve starts at period start and uses snapshots to shape the recent part.
 * 4. Partial snapshots only -> gain = snapshot difference with span label (e.g. "+760 in 6h"),
 *    curve starts at period start with a softer unrecorded lead-in and bright recorded tail.
 * 5. Fallbacks when zero snapshots & no reported gain:
 *    - HN older than period: interpolated over period from `(postTime, 1)` to `(now, score)` ("est.").
 *    - GitHub with verified creation date: average `stars / age * period` ("est.").
 *    - GitHub without creation date: NONE ("no history yet").
 */
fun computePeriodGain(
    story: Story,
    periodSec: Long,
    nowSec: Long,
    samples: List<TimedScore> = emptyList(),
    repoMeta: MergedRepoMeta? = null,
): PeriodGainResult {
    val safePeriod = periodSec.coerceAtLeast(60L)
    val windowStart = nowSec - safePeriod
    val windowEnd = nowSec
    val coverageTolerance = (safePeriod * 0.10).toLong().coerceAtLeast(60L)

    val github = isGithubStory(story)
    val currentScore = story.score.let { if (it.isFinite() && it >= 0.0) it else 0.0 }
    val createdAt = repoDisplayCreatedAt(story, repoMeta)?.takeIf { it > 0L && it <= nowSec }

    // Normalize valid timed snapshots (ignore points before verified creation or after nowSec).
    val lowerBound = createdAt ?: Long.MIN_VALUE
    val validSnaps = samples
        .asSequence()
        .filter { it.score.isFinite() && it.score >= 0.0 && it.t in lowerBound..windowEnd }
        .sortedBy { it.t }
        .fold(mutableListOf<TimedScore>()) { acc, sample ->
            if (acc.isNotEmpty() && acc.last().t == sample.t) {
                acc[acc.lastIndex] = sample
            } else {
                acc.add(sample)
            }
            acc
        }

    // --- CASE 1: Item created inside the selected period ---------------------
    val createdInsidePeriod = (createdAt != null && (nowSec - createdAt) in 0L..safePeriod) ||
        (github && repoMeta?.createdInPeriod == true)
    if (createdInsidePeriod) {
        val startT = (createdAt ?: windowStart).coerceIn(windowStart, windowEnd)
        val startScore = if (github) 0.0 else 1.0
        val endScore = currentScore.coerceAtLeast(startScore)
        val gain = (endScore - startScore).coerceAtLeast(0.0)
        val innerSnaps = validSnaps.filter { it.t in (startT + 1L) until windowEnd }
        val hasSnaps = innerSnaps.isNotEmpty()

        val absPts = ArrayList<TimedScore>(innerSnaps.size + 2)
        val segMeas = ArrayList<Boolean>(innerSnaps.size + 1)
        val curveStartT = if (startT >= windowEnd) (windowEnd - 60L).coerceAtLeast(windowStart) else startT
        absPts.add(TimedScore(curveStartT, startScore))
        for (s in innerSnaps) {
            absPts.add(TimedScore(s.t, s.score))
        }
        absPts.add(TimedScore(windowEnd, endScore))

        // Unrecorded stretch from creation -> first snapshot (or -> now if no snapshots) is softer.
        if (innerSnaps.isEmpty()) {
            segMeas.add(false)
        } else {
            segMeas.add(false) // creation -> first snapshot
            repeat(innerSnaps.size) { segMeas.add(true) } // snapshot -> ... -> now
        }

        val deltaPts = absPts.map { TimedScore(it.t, (it.score - startScore).coerceAtLeast(0.0)) }
        return PeriodGainResult(
            gain = gain,
            kind = PeriodGainKind.CREATED_IN_PERIOD,
            measured = hasSnaps,
            spanLabel = null,
            absolutePoints = absPts,
            deltaPoints = deltaPts,
            segmentMeasured = segMeas,
            currentScore = currentScore,
        )
    }

    // Prepare window snapshot coverage for Cases 2, 3, and 4.
    val lastAtOrBeforeStart = validSnaps.lastOrNull { it.t <= windowStart }
    val strictlyInWindow = validSnaps.filter { it.t in (windowStart + 1L) until windowEnd }
    val earliestInWindow = strictlyInWindow.firstOrNull()
    val reachesPeriodStart = lastAtOrBeforeStart != null ||
        (earliestInWindow != null && (earliestInWindow.t - windowStart) <= coverageTolerance)

    // --- CASE 2: Snapshots reaching back to within ~10% of period start ------
    if (reachesPeriodStart) {
        val absPts = ArrayList<TimedScore>(strictlyInWindow.size + 2)
        val segMeas = ArrayList<Boolean>(strictlyInWindow.size + 1)

        if (lastAtOrBeforeStart != null) {
            val nextPt = earliestInWindow ?: TimedScore(windowEnd, currentScore)
            val startScore = interpolateScore(lastAtOrBeforeStart, nextPt, windowStart)
            absPts.add(TimedScore(windowStart, startScore))
            for (s in strictlyInWindow) absPts.add(s)
            absPts.add(TimedScore(windowEnd, currentScore))
            repeat(absPts.size - 1) { segMeas.add(true) }
        } else {
            val firstSnap = earliestInWindow!!
            if (firstSnap.t > windowStart) {
                absPts.add(TimedScore(windowStart, firstSnap.score))
                absPts.add(firstSnap)
                segMeas.add(false) // short <=10% lead-in stub
            } else {
                absPts.add(firstSnap)
            }
            for (i in 1 until strictlyInWindow.size) {
                absPts.add(strictlyInWindow[i])
                segMeas.add(true)
            }
            absPts.add(TimedScore(windowEnd, currentScore))
            segMeas.add(true)
        }

        val firstScore = absPts.first().score
        val gain = (absPts.last().score - firstScore).coerceAtLeast(0.0)
        val deltaPts = absPts.map { TimedScore(it.t, it.score - firstScore) }
        return PeriodGainResult(
            gain = gain,
            kind = PeriodGainKind.FULL_SNAPSHOTS,
            measured = true,
            spanLabel = null,
            absolutePoints = absPts,
            deltaPoints = deltaPts,
            segmentMeasured = segMeas,
            currentScore = currentScore,
        )
    }

    // Partial snapshot difference & span (for Cases 3 and 4).
    val snapStart = earliestInWindow
    val snapDelta: Double? = if (snapStart != null) {
        (currentScore - snapStart.score).coerceAtLeast(0.0)
    } else null
    val snapSpanSec: Long = if (snapStart != null) (windowEnd - snapStart.t).coerceAtLeast(60L) else 0L

    // --- CASE 3: Reported period gain (Trendshift / HTML Trending) -----------
    val reportedGain: Double? = if (github) {
        repoMeta?.starsGained?.takeIf { it.isFinite() && it >= 1.0 }
            ?: if (hasPeriodStarGain(story) && story.extra.isFinite() && story.extra >= 1.0) story.extra else null
    } else null

    if (reportedGain != null) {
        // If observed snapshot diff is larger than reported gain, use the larger.
        val effectiveGain = if (snapDelta != null && snapDelta > reportedGain) snapDelta else reportedGain
        val startScore = (currentScore - effectiveGain).coerceAtLeast(0.0)

        if (strictlyInWindow.isNotEmpty()) {
            val absPts = ArrayList<TimedScore>(strictlyInWindow.size + 2)
            val segMeas = ArrayList<Boolean>(strictlyInWindow.size + 1)
            absPts.add(TimedScore(windowStart, startScore))
            for (s in strictlyInWindow) absPts.add(s)
            absPts.add(TimedScore(windowEnd, currentScore))

            segMeas.add(false) // unrecorded early stretch before first snapshot is softer
            repeat(strictlyInWindow.size) { segMeas.add(true) } // recorded recent stretch is bright

            val deltaPts = absPts.map { TimedScore(it.t, it.score - startScore) }
            return PeriodGainResult(
                gain = effectiveGain,
                kind = PeriodGainKind.REPORTED_PERIOD,
                measured = true,
                spanLabel = null,
                absolutePoints = absPts,
                deltaPoints = deltaPts,
                segmentMeasured = segMeas,
                currentScore = currentScore,
            )
        } else {
            val shaped = growthSeries(story, nowSec, allowEstimate = true, knownGain = effectiveGain)
            val cumulative = if (shaped.cumulative.size >= 2) {
                shaped.cumulative.map { (startScore + it.toDouble()) }
            } else {
                listOf(startScore, currentScore)
            }
            val absPts = spaceDoublesAcrossWindow(cumulative, windowStart, windowEnd)
            val deltaPts = absPts.map { TimedScore(it.t, it.score - startScore) }
            val segMeas = List((absPts.size - 1).coerceAtLeast(0)) { false }
            return PeriodGainResult(
                gain = effectiveGain,
                kind = PeriodGainKind.REPORTED_PERIOD,
                measured = false,
                spanLabel = null,
                absolutePoints = absPts,
                deltaPoints = deltaPts,
                segmentMeasured = segMeas,
                currentScore = currentScore,
            )
        }
    }

    // --- CASE 4: Partial snapshots only (with span label, e.g. "+760 in 6h") -
    if (snapStart != null && snapDelta != null && snapDelta >= 1.0) {
        val absStartScore = if (createdAt != null && createdAt < windowStart) {
            val originScore = if (github) 0.0 else 1.0
            interpolateScore(TimedScore(createdAt, originScore), snapStart, windowStart)
        } else {
            snapStart.score
        }
        val absPts = ArrayList<TimedScore>(strictlyInWindow.size + 2)
        val deltaPts = ArrayList<TimedScore>(strictlyInWindow.size + 2)
        val segMeas = ArrayList<Boolean>(strictlyInWindow.size + 1)

        // Start at period start with a softer unrecorded lead-in, then pass brightly through all snapshots.
        absPts.add(TimedScore(windowStart, absStartScore))
        deltaPts.add(TimedScore(windowStart, 0.0))
        for (s in strictlyInWindow) {
            absPts.add(s)
            deltaPts.add(TimedScore(s.t, s.score - snapStart.score))
        }
        absPts.add(TimedScore(windowEnd, currentScore))
        deltaPts.add(TimedScore(windowEnd, currentScore - snapStart.score))

        segMeas.add(false) // unrecorded lead-in from windowStart -> first snapshot is softer
        repeat(strictlyInWindow.size) { segMeas.add(true) } // recorded snapshot tail is bright

        return PeriodGainResult(
            gain = snapDelta,
            kind = PeriodGainKind.PARTIAL_SNAPSHOTS,
            measured = true,
            spanLabel = formatSpanLabel(snapSpanSec),
            absolutePoints = absPts,
            deltaPoints = deltaPts,
            segmentMeasured = segMeas,
            currentScore = currentScore,
        )
    }

    // --- FALLBACK A: Older HN story with zero snapshots ----------------------
    if (!github) {
        val endScore = currentScore.coerceAtLeast(1.0)
        val startScore = if (createdAt != null && createdAt < windowStart) {
            interpolateScore(TimedScore(createdAt, 1.0), TimedScore(windowEnd, endScore), windowStart)
        } else {
            1.0
        }
        val gain = (endScore - startScore).coerceAtLeast(0.0)
        val absPts = listOf(TimedScore(windowStart, startScore), TimedScore(windowEnd, endScore))
        val deltaPts = listOf(TimedScore(windowStart, 0.0), TimedScore(windowEnd, gain))
        return PeriodGainResult(
            gain = gain,
            kind = PeriodGainKind.INTERPOLATED_PERIOD,
            measured = false,
            spanLabel = null,
            absolutePoints = absPts,
            deltaPoints = deltaPts,
            segmentMeasured = listOf(false),
            currentScore = currentScore,
        )
    }

    // --- FALLBACK B: Older GitHub repo with real creation date (average est.) -
    if (createdAt != null && createdAt < nowSec && currentScore >= 1.0) {
        val ageSec = (nowSec - createdAt).toDouble()
        val avgGain = currentScore * (safePeriod.toDouble() / ageSec)
        if (avgGain.isFinite() && avgGain >= 1.0) {
            val startScore = (currentScore - avgGain).coerceAtLeast(0.0)
            val shaped = growthSeries(story, nowSec, allowEstimate = true, knownGain = avgGain)
            val cumulative = if (shaped.cumulative.size >= 2) {
                shaped.cumulative.map { startScore + it.toDouble() }
            } else {
                listOf(startScore, currentScore)
            }
            val absPts = spaceDoublesAcrossWindow(cumulative, windowStart, windowEnd)
            val deltaPts = absPts.map { TimedScore(it.t, it.score - startScore) }
            val segMeas = List((absPts.size - 1).coerceAtLeast(0)) { false }
            return PeriodGainResult(
                gain = avgGain,
                kind = PeriodGainKind.AVERAGE_FROM_AGE,
                measured = false,
                spanLabel = null,
                absolutePoints = absPts,
                deltaPoints = deltaPts,
                segmentMeasured = segMeas,
                currentScore = currentScore,
            )
        }
    }

    // --- FALLBACK C: No known gain or creation date --------------------------
    return PeriodGainResult(
        gain = null,
        kind = PeriodGainKind.NONE,
        measured = false,
        spanLabel = null,
        absolutePoints = listOf(TimedScore(windowStart, currentScore), TimedScore(windowEnd, currentScore)),
        deltaPoints = listOf(TimedScore(windowStart, 0.0), TimedScore(windowEnd, 0.0)),
        segmentMeasured = listOf(false),
        currentScore = currentScore,
    )
}

private fun interpolateScore(a: TimedScore, b: TimedScore, targetT: Long): Double {
    val dt = b.t - a.t
    if (dt <= 0L) return b.score
    val frac = ((targetT - a.t).toDouble() / dt.toDouble()).coerceIn(0.0, 1.0)
    return a.score + (b.score - a.score) * frac
}

private fun spaceDoublesAcrossWindow(
    values: List<Double>,
    windowStart: Long,
    windowEnd: Long,
): List<TimedScore> {
    val n = values.size
    val span = (windowEnd - windowStart).coerceAtLeast(0L)
    return List(n) { i ->
        val t = if (n <= 1) windowStart else windowStart + span * i / (n - 1)
        TimedScore(t, values[i].let { if (it.isFinite()) it else 0.0 })
    }
}
