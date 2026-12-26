package app.karmugil.trending.logic

/**
 * Growth series for a story's chart: cumulative score points, per-step rates,
 * which steps are spikes, and whether it came from real [Story.spark] history
 * ([GrowthSeries.measured]) or is an estimate from score, heat and age.
 *
 * Pure: no Android or Compose, so it is unit-tested in `GrowthTest`.
 */

/** How growth charts draw on story cards. */
enum class ChartStyle(val key: String, val label: String) {
    /** Dot-matrix columns showing cumulative growth. */
    DOTS("dots", "Dots"),
    /** Per-step bars with the running total line on top. */
    BARS("bars", "Bars + line"),
    /** Only the running total line. */
    LINE("line", "Line"),
    /** No chart on cards. */
    OFF("off", "Off");

    companion object {
        fun from(key: String?): ChartStyle = entries.firstOrNull { it.key == key } ?: DOTS
    }
}

/** Where chart data may come from. */
enum class ChartMethod(val key: String, val label: String) {
    /** Real score history, else an estimate from score, heat and age (marked "est."). */
    ESTIMATE("estimate", "Real + estimated"),
    /** Only real score history; stories without it show no chart. */
    MEASURED("measured", "Real history only");

    val allowEstimate: Boolean get() = this == ESTIMATE

    companion object {
        fun from(key: String?): ChartMethod = entries.firstOrNull { it.key == key } ?: ESTIMATE
    }
}

data class GrowthSeries(
    val cumulative: List<Float>,
    val rates: List<Float>,
    val spikeMask: List<Boolean>,
    val delta: Float,
    val measured: Boolean,
) {
    val spikeCount: Int get() = spikeMask.count { it }

    companion object {
        val EMPTY = GrowthSeries(emptyList(), emptyList(), emptyList(), 0f, measured = false)
    }
}

/**
 * Compact story cards draw a dot spark only when real recorded snapshots exist
 * with at least 3 samples and meaningful variation (never synthetic estimates).
 */
fun compactMeasuredGrowth(story: Story, nowSec: Long): GrowthSeries? {
    if (story.spark.size < 3) return null
    val series = growthSeries(story, nowSec, allowEstimate = false)
    if (!series.measured || series.cumulative.size < 3) return null
    if (!series.delta.isFinite() || series.delta < 1f) return null
    val lo = series.cumulative.minOrNull() ?: return null
    val hi = series.cumulative.maxOrNull() ?: return null
    if (hi - lo < 1f) return null
    return series
}

/**
 * Prefer real spark history from on-device score snapshots (Rust [Story.spark]);
 * otherwise estimate when a genuine gain is known and [allowEstimate] is true.
 *
 * For GitHub repositories (`gh:*` / `ts:*`), total star count (`story.score`) is
 * NEVER used as gain unless passed explicitly via [knownGain] (e.g., a repo
 * genuinely created within the active period or carrying a reported period gain).
 */
fun growthSeries(
    story: Story,
    nowSec: Long,
    allowEstimate: Boolean = true,
    knownGain: Double? = null,
): GrowthSeries {
    fun fromCumulative(pts: List<Float>, measured: Boolean): GrowthSeries {
        if (pts.size < 2) return GrowthSeries(emptyList(), emptyList(), emptyList(), 0f, measured)
        val rates = List(pts.size) { i ->
            if (i == 0) 0f
            else (pts[i] - pts[i - 1]).coerceAtLeast(0f)
        }
        return withSpikes(pts, rates, measured)
    }

    val github = isGithubStory(story)
    if (github) {
        // 1) Real recorded snapshots on the repo (observed delta, never total stars).
        if (story.spark.size >= 2) {
            val pts = story.spark.filter { it.isFinite() && it >= 0.0 }.map { it.toFloat() }
            if (pts.size >= 2 && (pts.last() - pts.first()) >= 1f) {
                return fromCumulative(pts, measured = true)
            }
        }
        if (!allowEstimate) return GrowthSeries.EMPTY

        // 2) Only estimate when a genuine period gain is known (never raw total stars).
        val periodGain = when {
            knownGain != null && knownGain.isFinite() && knownGain >= 1.0 -> knownGain
            (story.id.startsWith("ts:") || story.id.startsWith("gh:trending:")) &&
                story.extra.isFinite() && story.extra >= 1.0 -> story.extra
            else -> null
        } ?: return GrowthSeries.EMPTY

        return trendingGrowthSeriesForGain(story, periodGain.toFloat())
    }

    val gain = (knownGain ?: story.score).toFloat().coerceAtLeast(0f)

    // Trust HN history when the span is a meaningful share of the score.
    // Recent-only samples (flat high line, tiny tip delta) fall through to estimate.
    if (story.spark.size >= 2 && gain > 0f) {
        val pts = story.spark.map { it.toFloat().coerceAtLeast(0f) }
        val lo = pts.minOrNull() ?: 0f
        val hi = pts.maxOrNull() ?: 0f
        val span = (hi - lo).coerceAtLeast(0f)
        val coversGrowth = span >= maxOf(5f, gain * 0.15f) && lo <= gain * 0.5f
        if (coversGrowth) return fromCumulative(pts, measured = true)
    }

    if (!allowEstimate) {
        return GrowthSeries.EMPTY
    }

    // Meaningful enough to draw: points or heat.
    if (gain < 1f && story.heat < 1.0 && story.extra < 1.0) {
        return GrowthSeries.EMPTY
    }

    val ageSec = if (story.t > 0L) (nowSec - story.t).coerceAtLeast(0L) else 0L
    if (story.t <= 0L || ageSec < 60L) {
        if (gain < 1f) return GrowthSeries.EMPTY
        return scaleRates(syntheticRates(story, ageH = 6.0), gain, measured = false)
    }

    val ageH = (ageSec / 3600.0).coerceAtLeast(0.15)
    return scaleRates(syntheticRates(story, ageH), gain, measured = false)
}

/** Rate profile for estimated growth charts (HN / New Repos). */
private fun syntheticRates(story: Story, ageH: Double): FloatArray {
    val bars = 14
    val accelerating = story.has(Flags.ACCELERATING) || story.has(Flags.BREAKOUT) ||
        (story.has(Flags.RISING) && story.heat >= 20.0)
    val heat = story.heat.toFloat().coerceAtLeast(0f)
    val seed = storyFingerprint(story.id)

    return FloatArray(bars) { i ->
        val t = i.toFloat() / (bars - 1).coerceAtLeast(1)
        val base = if (ageH >= 12.0) {
            (1.15f - t).coerceAtLeast(0.15f)
        } else {
            0.45f + 0.35f * (1f - kotlin.math.abs(t - (0.30f + seed.frac(0) * 0.15f)))
        }
        var rate = base

        val spikeCenter = when {
            accelerating -> 0.72f + seed.frac(1) * 0.14f
            heat >= 20f -> 0.55f + seed.frac(1) * 0.18f
            heat >= 8f -> 0.40f + seed.frac(1) * 0.20f
            else -> 0.28f + seed.frac(1) * 0.35f
        }
        val width = (if (accelerating) 0.09f else 0.13f) + seed.frac(2) * 0.04f
        val dist = kotlin.math.abs(t - spikeCenter) / width
        if (dist < 1.8f) {
            val amp = when {
                story.has(Flags.BREAKOUT) || accelerating -> 2.8f + seed.frac(3) * 1.0f
                story.has(Flags.RISING) || heat >= 20f -> 2.0f + seed.frac(3) * 0.9f
                else -> 1.1f + seed.frac(3) * 0.8f
            }
            rate += amp * kotlin.math.exp(-dist * dist * 2.2f)
        }

        val bump2Center = 0.14f + seed.frac(4) * 0.22f
        val bump2 = kotlin.math.abs(t - bump2Center) / (0.08f + seed.frac(5) * 0.04f)
        if (bump2 < 1.6f) {
            rate += (0.40f + seed.frac(6) * 0.45f) * kotlin.math.exp(-bump2 * bump2 * 2.0f)
        }

        rate += seed.signed(i) * 0.06f
        rate.coerceAtLeast(0.05f)
    }
}

/**
 * Build a deterministic estimated period-gain curve for a GitHub repository.
 * Never uses total star count as gain.
 */
private fun trendingGrowthSeriesForGain(story: Story, gain: Float): GrowthSeries {
    if (!gain.isFinite() || gain < 1f) return GrowthSeries.EMPTY
    val total = story.score.toFloat().coerceAtLeast(0f)
    val seed = storyFingerprint(story.id + "|" + story.meta + "|" + gain.toInt() + "|" + total.toInt())
    val burstiness = if (total > 0f) (gain / total).coerceIn(0f, 2f) else 0.4f
    // 5 clearly different silhouettes, chosen by data + id.
    val profile = when {
        burstiness >= 0.45f -> 0 // late rocket
        burstiness >= 0.18f -> 1 // mid surge
        burstiness >= 0.06f -> 2 // early then taper
        gain >= 5000f -> 3 // double hump (big movers)
        else -> 4 // steady grind
    }.let { base -> (base + seed.int(0, 5)) % 5 }

    val bars = 14
    val rates = FloatArray(bars) { i ->
        val t = i.toFloat() / (bars - 1).coerceAtLeast(1)
        var rate = when (profile) {
            0 -> { // quiet then sharp late spike
                val spike = kotlin.math.exp(-((t - (0.78f + seed.frac(1) * 0.12f)) / 0.07f).let { it * it } * 2.4f)
                0.12f + 0.15f * t + (2.8f + seed.frac(2) * 1.6f) * spike
            }
            1 -> { // mid-period surge
                val c = 0.42f + seed.frac(1) * 0.22f
                val spike = kotlin.math.exp(-((t - c) / 0.10f).let { it * it } * 2.0f)
                0.25f + 0.35f * kotlin.math.sin(t * Math.PI.toFloat()) + (2.0f + seed.frac(2)) * spike
            }
            2 -> { // early rush, then cools
                val c = 0.16f + seed.frac(1) * 0.18f
                val spike = kotlin.math.exp(-((t - c) / 0.09f).let { it * it } * 2.0f)
                0.20f + (2.2f + seed.frac(2)) * spike + 0.35f * (1f - t)
            }
            3 -> { // two clear peaks
                val c1 = 0.22f + seed.frac(1) * 0.15f
                val c2 = 0.68f + seed.frac(2) * 0.18f
                val s1 = kotlin.math.exp(-((t - c1) / 0.08f).let { it * it } * 2.2f)
                val s2 = kotlin.math.exp(-((t - c2) / 0.08f).let { it * it } * 2.2f)
                0.18f + (1.6f + seed.frac(3)) * s1 + (1.9f + seed.frac(4)) * s2
            }
            else -> { // steady with mild wobble
                0.55f + 0.25f * t + 0.20f * kotlin.math.sin((t * 5.5f + seed.frac(1) * 6.28f))
            }
        }
        rate += seed.signed(i) * 0.12f
        rate.coerceAtLeast(0.05f)
    }

    return scaleRates(rates, gain, measured = false)
}

private fun scaleRates(rates: FloatArray, gain: Float, measured: Boolean): GrowthSeries {
    val rateSum = rates.sum().coerceAtLeast(1e-3f)
    val scaledRates = rates.map { it / rateSum * gain }
    // Start cumulative at 0 so the side label matches full score / period gain.
    var running = 0f
    val cumulative = ArrayList<Float>(scaledRates.size + 1).apply {
        add(0f)
        scaledRates.forEach { step ->
            running += step
            add(running)
        }
    }
    val alignedRates = List(cumulative.size) { i ->
        if (i == 0) 0f else scaledRates[i - 1]
    }
    return withSpikes(cumulative, alignedRates, measured)
}
/** Stable mix of a string for deterministic chart fingerprints. */
private class StorySeed(private val bits: Int) {
    fun frac(lane: Int): Float {
        var x = bits xor (lane + 1) * 0x9e3779b9.toInt()
        x = x xor (x ushr 16)
        x *= 0x85ebca6b.toInt()
        x = x xor (x ushr 13)
        x *= 0xc2b2ae35.toInt()
        x = x xor (x ushr 16)
        return (x and 0xffff) / 65535f
    }

    fun signed(lane: Int): Float = frac(lane) * 2f - 1f

    fun int(lane: Int, bound: Int): Int {
        if (bound <= 1) return 0
        return (frac(lane) * bound).toInt().coerceIn(0, bound - 1)
    }
}

private fun storyFingerprint(key: String): StorySeed {
    var h = -2128831035
    for (ch in key) {
        h = (h xor ch.code) * 16777619
    }
    return StorySeed(h)
}

private fun withSpikes(cumulative: List<Float>, rates: List<Float>, measured: Boolean): GrowthSeries {
    val positive = rates.filter { it > 0f }
    val median = if (positive.isEmpty()) 0f else {
        val sorted = positive.sorted()
        sorted[sorted.size / 2]
    }
    val threshold = when {
        median <= 0f -> (rates.maxOrNull() ?: 0f) * 0.7f
        else -> median * 1.65f
    }
    val spikes = rates.map { it >= threshold && it > 0f && threshold > 0f }
    // Keep at least the tallest bar marked when heat-driven series has one clear peak.
    val maxRate = rates.maxOrNull() ?: 0f
    val spikeMask = if (spikes.none { it } && maxRate > 0f) {
        rates.map { it >= maxRate * 0.92f }
    } else {
        spikes
    }
    val delta = (cumulative.last() - cumulative.first()).coerceAtLeast(0f).let {
        if (it > 0f) it else cumulative.last().coerceAtLeast(0f)
    }
    return GrowthSeries(cumulative, rates, spikeMask, delta, measured)
}
