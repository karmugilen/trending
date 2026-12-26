package app.karmugil.trending.logic

/**
 * Top movers for the feed overview chart: fastest [Story] rows by speed,
 * each with a share of total speed and a stable color index for the UI.
 *
 * Pure: no Android, unit-tested in `MoversTest`.
 */

/** One slice of the top-movers overview (donut + legend). */
data class Mover(
    val id: String,
    val title: String,
    val url: String,
    /** Speed used for ranking (heat, or period stars for GH Trending). */
    val speed: Double,
    /** Fraction of summed speed among the selected movers, 0..1. */
    val share: Float,
    /** 0-based index into the UI color palette. */
    val colorIndex: Int,
)

/**
 * How fast a story is moving for the overview chart.
 * GitHub Trending prefers period stars ([Story.extra]) when that beats heat.
 */
fun storySpeed(story: Story): Double {
    val heat = story.heat.coerceAtLeast(0.0)
    if (story.id.startsWith("gh:trending:")) {
        val period = story.extra.coerceAtLeast(0.0)
        return maxOf(heat, period)
    }
    return heat
}

/**
 * Top [limit] stories by [storySpeed], fastest first.
 * Drops rows under [minSpeed]. Shares sum to ~1 when the list is non-empty.
 */
fun topMovers(
    stories: List<Story>,
    limit: Int = 20,
    minSpeed: Double = 1.0,
): List<Mover> {
    if (limit <= 0) return emptyList()
    val ranked = stories
        .asSequence()
        .map { it to storySpeed(it) }
        .filter { it.second >= minSpeed }
        .sortedByDescending { it.second }
        .take(limit)
        .toList()
    if (ranked.isEmpty()) return emptyList()
    val total = ranked.sumOf { it.second }.coerceAtLeast(1e-9)
    return ranked.mapIndexed { i, (story, speed) ->
        Mover(
            id = story.id,
            title = story.title,
            url = story.url,
            speed = speed,
            share = (speed / total).toFloat(),
            colorIndex = i,
        )
    }
}
